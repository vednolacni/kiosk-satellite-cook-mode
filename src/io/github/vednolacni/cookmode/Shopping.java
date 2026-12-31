// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import me.jxl.kiosk.plugins.PluginHost;

/**
 * Puts a recipe's ingredients on a shopping list: on one of the recipe app's own, where the plugin can write to them, or
 * on any to-do list in Home Assistant, through the kiosk's connection to it. The ones ticked off are at hand, so they
 * stay off the list, and so does what the app says the household has.
 *
 * <p>What went on a list is remembered for a day, whichever recipe is open since, so that a second tap does not buy it
 * twice. Home Assistant takes one item at a time, as some of the recipe apps do, and after a failure halfway the next try
 * goes on with the rest.
 *
 * <p>Used under the plugin's lock. The recipe app answers on the network thread and KS on the plugin's worker, and what
 * has to wait runs on the main thread.
 */
final class Shopping {
    /**
     * What there is to do: put the ingredients on the list, or the rest of them once some are ticked or on it. Else it is
     * under way, or they are all there, or there is nothing to buy, since all of them are ticked or in the house. None is
     * for a panel without a list and a recipe without ingredients.
     */
    enum State { NONE, ADD, REST, BUSY, DONE, ON_HAND }

    /** The panel, as far as the shopping needs it. */
    interface Owner {
        /** Runs network work on the plugin's own thread. */
        void background(Runnable task);

        /** What there is to do may be something else now. */
        void changed();

        /** The app has several lists, so somebody has to say which. No answer is an answer too. False when nobody can be asked now. */
        boolean choose(Recipe recipe, List<RecipeSource.ShoppingList> lists, Consumer<RecipeSource.ShoppingList> chosen);

        /** Not everything went on the list, and why. */
        void failed(Recipe recipe, RecipeSource.SourceException problem);

        /** Everything did, for one recipe. */
        void done();
    }

    /** How long what went on a list counts as being there. After that it may be bought and eaten. */
    static final long KEPT_MS = 24 * 60 * 60_000L;
    /** Between two items for Home Assistant. KS lets a plugin make twenty calls in a second, and the rest of it makes some too. */
    static final long NEXT_MS = 80L;
    /** How long to wait when KS takes no call now, or is still connecting to Home Assistant, and how many times. */
    static final long AGAIN_MS = 1_100L;
    static final int TRIES = 5;
    /** What a to-do list in Home Assistant can do, as it says in supported_features: take new items, and a description with them. */
    private static final long CREATES = 1;
    private static final long DESCRIBES = 64;

    /** A line that went on a list. */
    private static final class Went {
        final Recipe.Ingredient line;
        final long at;
        /** The recipe as it was in hand when the app said that this food is on hand after all, or null for one that did go on the list. */
        final Recipe onHand;

        Went(Recipe.Ingredient line, long at, Recipe onHand) {
            this.line = line;
            this.at = at;
            this.onHand = onHand;
        }
    }

    /** One recipe's way to the list. */
    private final class Errand {
        final Recipe recipe;
        final double servings;
        /** What is still to go, and what is to stay off the list. */
        final List<Recipe.Ingredient> lines;
        final List<Recipe.Ingredient> without;
        /** It is all there and goes once more, so what is remembered of the recipe starts anew with the first of it that goes or proves to be on hand. */
        boolean again;
        /** The app's list it goes on, or null until that is known. */
        String list;
        /** The items for Home Assistant, or null until its list is known to take them, and how many of them it has. */
        List<ShoppingItem> items;
        boolean describes;
        int sent;
        int tries;
        final Runnable goOn = () -> goOn(this);

        Errand(Recipe recipe, double servings, List<Recipe.Ingredient> lines, List<Recipe.Ingredient> without) {
            this.recipe = recipe;
            this.servings = servings;
            this.lines = lines;
            this.without = without;
        }
    }

    private final Object lock;
    private final Clock clock;
    private final Awake.Scheduler scheduler;
    private final Owner owner;
    private PluginHost host;
    private RecipeSource source;
    private Settings settings;
    private Strings strings = Strings.ENGLISH;
    /** By the recipe's id. */
    private final Map<String, List<Went>> went = new HashMap<>();
    private final Map<String, Errand> running = new HashMap<>();
    /** The one that failed last, for another try. */
    private Errand failed;

    Shopping(Object lock, Clock clock, Awake.Scheduler scheduler, Owner owner) {
        this.lock = lock;
        this.clock = clock;
        this.scheduler = scheduler;
        this.owner = owner;
    }

    void start(PluginHost host) {
        this.host = host;
    }

    void stop() {
        drop();
        went.clear();
        host = null;
        source = null;
        settings = null;
    }

    /** Whether the ingredients go another way now, so that a question or a failure from before means nothing any more. */
    boolean use(RecipeSource source, Settings settings, Strings strings) {
        Settings before = this.settings;
        boolean otherList = before == null || settings.otherServer(before) || !settings.todoList.equals(before.todoList) || settings.appShopping != before.appShopping;
        boolean other = otherList || source != this.source;
        if (other) drop();
        if (otherList) went.clear();
        this.source = source;
        this.settings = settings;
        this.strings = strings;
        return other;
    }

    private void drop() {
        for (Errand errand : running.values()) scheduler.cancel(errand.goOn);
        running.clear();
        failed = null;
    }

    State state(Recipe recipe, Set<Recipe.Ingredient> ticked) {
        if (host == null || source == null || recipe == null || (settings.todoList.isEmpty() && !settings.appShopping)) return State.NONE;
        if (running.containsKey(recipe.id)) return State.BUSY;
        List<Went> gone = gone(recipe);
        boolean bought = false;
        boolean onHand = false;
        boolean some = false;
        boolean rest = false;
        for (Recipe.Ingredient line : recipe.ingredients()) {
            if (line.header) continue;
            boolean have = ticked.contains(line);
            Went before = have ? null : takeOut(line, gone);
            if (have || before != null) some = true;
            if (before != null && before.onHand == null) bought = true;
            else if (have || before != null || line.onHand) onHand = true;
            else if (buys(line)) rest = true;
        }
        if (rest || missed(recipe)) return some ? State.REST : State.ADD;
        return bought ? State.DONE : onHand ? State.ON_HAND : State.NONE;
    }

    /** What is not ticked and not on the list yet goes there now, for so many servings. */
    void add(Recipe recipe, double servings, Set<Recipe.Ingredient> ticked) {
        add(recipe, servings, ticked, gone(recipe), false);
    }

    /** The same once more, though it is all there. */
    void addAgain(Recipe recipe, double servings, Set<Recipe.Ingredient> ticked) {
        add(recipe, servings, ticked, new ArrayList<>(), true);
    }

    private void add(Recipe recipe, double servings, Set<Recipe.Ingredient> ticked, List<Went> gone, boolean again) {
        State state = state(recipe, ticked);
        if (state == State.NONE || state == State.BUSY) return;
        List<Recipe.Ingredient> lines = new ArrayList<>();
        List<Recipe.Ingredient> without = new ArrayList<>();
        for (Recipe.Ingredient line : recipe.ingredients()) {
            if (line.header) continue;
            if (ticked.contains(line) || takeOut(line, gone) != null) without.add(line);
            else if (!line.onHand && buys(line)) lines.add(line);
        }
        // The app may have sent something that the recipe in hand does not have, and would send it once more with the rest.
        for (Went each : gone) without.add(each.line);
        if (lines.isEmpty() && !missed(recipe)) return;
        Errand errand = new Errand(recipe, servings, lines, without);
        errand.again = again;
        begin(errand);
    }

    /** The one that failed last goes on with what is still to go. */
    void retry() {
        Errand before = failed;
        if (before == null || running.containsKey(before.recipe.id)) return;
        Errand again = new Errand(before.recipe, before.servings, before.lines, before.without);
        again.again = before.again;
        again.list = before.list;
        begin(again);
    }

    /** Whether something did not go on the list, and has not since. */
    boolean failed() {
        return failed != null;
    }

    /** All of the recipe in hand went the last time, and then something failed that the app has in it since. So that is still to go. */
    private boolean missed(Recipe recipe) {
        return failed != null && failed.recipe.id.equals(recipe.id) && failed.lines.isEmpty();
    }

    private void begin(Errand errand) {
        running.put(errand.recipe.id, errand);
        if (settings.todoList.isEmpty()) send(errand);
        else goOn(errand);
    }

    private boolean runs(Errand errand) {
        return host != null && running.get(errand.recipe.id) == errand;
    }

    private void finish(Errand errand) {
        running.remove(errand.recipe.id);
        // Not before, since the next try can be called off when it asks for the list.
        if (failed != null && failed.recipe.id.equals(errand.recipe.id)) failed = null;
        owner.done();
        owner.changed();
    }

    private void fail(Errand errand, RecipeSource.SourceException problem) {
        running.remove(errand.recipe.id);
        failed = errand;
        owner.failed(errand.recipe, problem);
        owner.changed();
    }

    /** Whether there is anything to buy in this line, on the list it would go on. An empty one has nothing to say. */
    private boolean buys(Recipe.Ingredient line) {
        return !line.line(1, Language.ENGLISH).isEmpty() && (!settings.todoList.isEmpty() || source.takes(line));
    }

    /** What went on the list of a recipe's lines, as far as that still counts. */
    private List<Went> gone(Recipe recipe) {
        List<Went> still = new ArrayList<>();
        for (Went each : went.containsKey(recipe.id) ? went.get(recipe.id) : Collections.<Went>emptyList()) {
            if (counts(each) && (each.onHand == null || each.onHand == recipe)) still.add(each);
        }
        return still;
    }

    private boolean counts(Went each) {
        return Math.abs(clock.millis() - each.at) < KEPT_MS;
    }

    /**
     * Takes out one that went with a line that says the same, or gives null. The recipe may have been read again since,
     * and of two lines that say the same each goes for itself.
     */
    private static Went takeOut(Recipe.Ingredient line, List<Went> gone) {
        for (int i = 0; i < gone.size(); i++) if (gone.get(i).line.same(line)) return gone.remove(i);
        return null;
    }

    /** These are on the list, or proved to be on hand. Either way they do not go again with the rest. */
    private void went(Errand errand, List<Recipe.Ingredient> lines, boolean onHand) {
        // What no longer counts goes, whichever recipe it was of.
        for (Iterator<List<Went>> all = went.values().iterator(); all.hasNext();) {
            List<Went> of = all.next();
            for (Iterator<Went> each = of.iterator(); each.hasNext();) if (!counts(each.next())) each.remove();
            if (of.isEmpty()) all.remove();
        }
        if (errand.again) went.remove(errand.recipe.id);
        errand.again = false;
        List<Went> now = went.get(errand.recipe.id);
        if (now == null) went.put(errand.recipe.id, now = new ArrayList<>());
        for (Recipe.Ingredient line : lines) {
            now.add(new Went(line, clock.millis(), onHand ? errand.recipe : null));
            line.takeFrom(errand.lines);
            errand.without.add(line);
        }
    }

    // The recipe app's own list.

    /**
     * It is the recipe as the app has it by then, so what counts as gone is what the app says went. Once it is all there,
     * the other lines in hand were taken out of the recipe since, or are on hand after all, and there is nothing to buy
     * in them. Mealie and Tandoor take the recipe as a whole. The others take it item by item, so some of it can be there
     * when something fails, and then only the rest goes with the next try.
     */
    private void send(Errand errand) {
        final RecipeSource from = source;
        final String chosen = errand.list;
        final String name = strings.shoppingList;
        final List<Recipe.Ingredient> without = new ArrayList<>(errand.without);
        owner.background(() -> {
            synchronized (lock) {
                // It had to wait for its turn, and the ingredients may go another way by now.
                if (!runs(errand)) return;
            }
            String list = chosen;
            List<RecipeSource.ShoppingList> lists = Collections.emptyList();
            RecipeSource.SourceException problem = null;
            try {
                if (list == null) {
                    lists = from.shoppingLists();
                    synchronized (lock) {
                        // It goes another way since, or nowhere.
                        if (!runs(errand)) return;
                    }
                    if (lists.isEmpty()) list = from.newShoppingList(name).id;
                    else if (lists.size() == 1) list = lists.get(0).id;
                }
                if (list != null) from.shop(list, errand.recipe.id, errand.servings, without, lines -> bought(errand, lines));
            } catch (RecipeSource.SourceException refused) {
                problem = refused;
            } catch (RuntimeException | Error bug) {
                problem = Cook.unexpected(bug);
            }
            synchronized (lock) {
                if (!runs(errand)) return;
                if (problem != null) {
                    // The list may be what is gone, so the next try looks for one again.
                    errand.list = problem.kind == RecipeSource.SourceException.Kind.NOT_FOUND ? null : list;
                    fail(errand, problem);
                } else if (list == null) {
                    if (owner.choose(errand.recipe, lists, each -> chosen(errand, each))) {
                        running.remove(errand.recipe.id);
                        owner.changed();
                    } else {
                        fail(errand, no(RecipeSource.SourceException.Kind.NOT_FOUND, "There are several shopping lists, and nobody was there to choose one."));
                    }
                } else {
                    went(errand, new ArrayList<>(errand.lines), true);
                    finish(errand);
                }
            }
        });
    }

    /** The app has these on its list. The rest is to follow only while the ingredients still go there. */
    private boolean bought(Errand errand, List<Recipe.Ingredient> lines) {
        synchronized (lock) {
            if (!runs(errand)) return false;
            went(errand, lines, false);
            return true;
        }
    }

    private void chosen(Errand errand, RecipeSource.ShoppingList list) {
        if (host == null || running.containsKey(errand.recipe.id)) return;
        errand.list = list.id;
        begin(errand);
    }

    // A to-do list in Home Assistant.

    /** The next thing to do for this one. Runs on the main thread when it had to wait. */
    private void goOn(Errand errand) {
        synchronized (lock) {
            if (!runs(errand)) return;
            try {
                if (errand.items == null) look(errand);
                else next(errand);
            } catch (RuntimeException sessionEnded) {
                // KS revokes the host before stop.
            }
        }
    }

    /**
     * Whether the list takes items, and whether they can have a description. Home Assistant says nothing when it is told
     * to add to a list that is not there, so that is found out first.
     */
    private void look(Errand errand) {
        try {
            host.executeCommand("getHaEntityState", Collections.<String, Object>singletonMap("entityId", settings.todoList), (ok, data, error) -> looked(errand, ok, data, error));
        } catch (RuntimeException refused) {
            later(errand, refused.getMessage());
        }
    }

    private void looked(Errand errand, boolean ok, Object data, String error) {
        synchronized (lock) {
            if (!runs(errand)) return;
            try {
                Map<String, Object> entity = Json.object(data);
                String status = ok ? Json.text(entity.get("status")) : "";
                switch (status) {
                    case "available":
                    case "unknown":
                    case "too_large":
                        break;
                    case "missing":
                        fail(errand, no(RecipeSource.SourceException.Kind.NOT_FOUND, "Home Assistant has no " + settings.todoList + ", or the user of the kiosk's token may not see it. Choose the list again under Shopping list."));
                        return;
                    case "unavailable":
                        fail(errand, no(RecipeSource.SourceException.Kind.SERVER, "The list " + settings.todoList + " is unavailable in Home Assistant."));
                        return;
                    case "not_configured":
                        fail(errand, no(RecipeSource.SourceException.Kind.HOST, "The list " + settings.todoList + " is in Home Assistant, and Kiosk Satellite has no address and token for it yet."));
                        return;
                    default:
                        // Connecting, or not connected just now, or a request that got nowhere.
                        later(errand, ok ? "Kiosk Satellite is not connected to it" : error);
                        return;
                }
                Object features = Json.path(entity, "attributes", "supported_features");
                // One that does not say what it can do is asked to do it.
                long can = Json.integer(features, CREATES);
                if ((can & CREATES) == 0) {
                    fail(errand, no(RecipeSource.SourceException.Kind.READ_ONLY, "The list " + settings.todoList + " takes no new items from Home Assistant."));
                    return;
                }
                errand.describes = (can & DESCRIBES) != 0;
                errand.items = ShoppingItem.of(errand.lines);
                errand.sent = 0;
                errand.tries = 0;
                if (errand.items.isEmpty()) finish(errand);
                else next(errand);
            } catch (RuntimeException sessionEnded) {
                // KS revokes the host before stop.
            }
        }
    }

    private void next(Errand errand) {
        final ShoppingItem item = errand.items.get(errand.sent);
        double factor = errand.recipe.factor(errand.servings);
        Map<String, Object> data = new LinkedHashMap<>();
        if (errand.describes) {
            data.put("item", item.food());
            String description = item.description(factor, strings.language);
            if (!description.isEmpty()) data.put("description", description);
        } else {
            data.put("item", item.text(factor, strings.language));
        }
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("type", "call_service");
        message.put("domain", "todo");
        message.put("service", "add_item");
        message.put("service_data", data);
        message.put("target", Collections.singletonMap("entity_id", settings.todoList));
        try {
            host.haCall(message, (ok, result, error) -> added(errand, item, ok, error));
        } catch (RuntimeException refused) {
            later(errand, refused.getMessage());
        }
    }

    /** An answer that took too long says nothing of the item, which may be on the list all the same. It counts as one that is not. */
    private void added(Errand errand, ShoppingItem item, boolean ok, String error) {
        synchronized (lock) {
            if (!runs(errand)) return;
            try {
                if (!ok) {
                    fail(errand, no(RecipeSource.SourceException.Kind.SERVER, "Home Assistant did not put " + item.food() + " on " + settings.todoList + ": " + error));
                    return;
                }
                errand.tries = 0;
                errand.sent++;
                went(errand, item.lines, false);
                if (errand.sent < errand.items.size()) scheduler.post(errand.goOn, NEXT_MS);
                else finish(errand);
            } catch (RuntimeException sessionEnded) {
                // KS revokes the host before stop.
            }
        }
    }

    /** Not now, so once more a little later, and after a few times not at all. */
    private void later(Errand errand, String why) {
        if (++errand.tries > TRIES) fail(errand, no(RecipeSource.SourceException.Kind.NETWORK, "Home Assistant could not be asked for " + settings.todoList + ": " + (why == null ? "no answer" : why)));
        else scheduler.post(errand.goOn, AGAIN_MS);
    }

    private static RecipeSource.SourceException no(RecipeSource.SourceException.Kind kind, String message) {
        return new RecipeSource.SourceException(kind, message);
    }
}

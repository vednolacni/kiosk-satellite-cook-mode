// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import java.time.*;
import java.util.*;
import java.util.concurrent.Executor;
import me.jxl.kiosk.plugins.KsViewHeader;
import me.jxl.kiosk.plugins.OverlayFactory;
import me.jxl.kiosk.plugins.OverlaySpec;
import me.jxl.kiosk.plugins.PluginHost;
import me.jxl.kiosk.plugins.PluginViewFactory;

/** The controller end to end against a fake host, view and recipe source: everything but the Android views. */
public final class CookTest {
    static final ZoneId ZONE = ZoneId.of("Europe/Ljubljana");

    static final class TestClock extends Clock {
        Instant now = ZonedDateTime.of(2026, 11, 1, 11, 0, 0, 0, ZONE).toInstant();
        @Override public ZoneId getZone() { return ZONE; }
        @Override public Clock withZone(ZoneId zone) { throw new UnsupportedOperationException(); }
        @Override public Instant instant() { return now; }
        void seconds(long seconds) { now = now.plusSeconds(seconds); }
        void minutes(long minutes) { seconds(minutes * 60); }
    }

    static class Host implements PluginHost {
        final List<String> commands = new ArrayList<>();
        final List<Map<String, Object>> commandArguments = new ArrayList<>();
        final Set<String> subscriptions = new HashSet<>();
        final Map<String, OverlaySpec> overlays = new LinkedHashMap<>();
        final Map<String, Object> entities = new HashMap<>();
        final List<String> triggers = new ArrayList<>();
        final List<Map<String, Object>> haCalls = new ArrayList<>();
        final List<String> setup = new ArrayList<>();
        final List<CommandCallback> haAnswers = new ArrayList<>();
        final Map<String, Object> saved = new HashMap<>();
        String deviceName = "Kitchen";
        String status = "";
        boolean statusError;
        /** How many times KS cannot say which kiosk this is. */
        int deviceFailures;
        /** KS refuses commands and calls, as it does with too many pending. */
        boolean refuse;
        boolean refuseOverlays;
        /** The kiosk views KS took, and whether it takes any, which a release before 2026.12.29 does not. */
        final Map<String, PluginViewFactory> views = new HashMap<>();
        boolean viewsOn = !olderKiosk;
        /** Whether KS says the kiosk view has a place in Compass that this user may go to. Null as before 2026.12.30, which does not say. */
        Boolean inCompass = false;
        /** Why KS does not bring the kiosk view, or null when it does. */
        String viewRefused;
        /** KS's answers about the view wait until answer(), as on a kiosk, where each comes a moment later. They say what was so when it was asked. */
        boolean slow;
        final List<Runnable> answers = new ArrayList<>();
        void answer() {
            List<Runnable> now = new ArrayList<>(answers);
            answers.clear();
            for (Runnable each : now) each.run();
        }
        private void answered(Runnable answer) {
            if (slow) answers.add(answer);
            else answer.run();
        }
        /** Every plugin's views, as KS lists them. */
        private List<Object> pluginViews() {
            Map<String, Object> other = new HashMap<>();
            other.put("id", "hello-world/cook");
            other.put("inCompass", inCompass == null ? null : !inCompass);
            Map<String, Object> own = new HashMap<>();
            own.put("id", "cook-mode/cook");
            own.put("available", true);
            if (inCompass != null) own.put("inCompass", inCompass);
            return Arrays.<Object>asList(other, own);
        }
        public void executeCommand(String command, Map<String, Object> arguments, CommandCallback callback) {
            assert arguments.size() <= 2 && callback != null;
            if (refuse) throw new IllegalStateException("At most 8 KS commands may be pending");
            commands.add(command);
            commandArguments.add(arguments);
            if ("getDeviceInfo".equals(command)) {
                if (deviceFailures > 0) {
                    deviceFailures--;
                    callback.onResult(false, null, "KS could not complete this command");
                } else {
                    callback.onResult(true, Collections.singletonMap("name", deviceName), null);
                }
            } else if ("getPluginViews".equals(command)) {
                assert viewsOn && arguments.isEmpty();
                List<Object> found = pluginViews();
                answered(() -> callback.onResult(true, found, null));
            } else if ("openPluginView".equals(command)) {
                assert arguments.equals(Collections.singletonMap("id", "cook-mode/cook")) : arguments;
                String refusal = viewRefused;
                answered(() -> callback.onResult(refusal == null, null, refusal));
            }
        }
        public void updateSettings(Map<String, Object> values) { saved.putAll(values); }
        public void subscribe(String event) { subscriptions.add(event); }
        public void haCall(Map<String, Object> message, CommandCallback callback) {
            assert !message.containsKey("id");
            if (refuse) throw new IllegalStateException("At most 8 KS commands may be pending");
            haCalls.add(message);
            haAnswers.add(callback);
        }
        public void showOverlay(String key, OverlaySpec spec, OverlayFactory factory) {
            assert key.matches("[a-z][a-z0-9_]{0,39}") && factory != null;
            if (refuseOverlays) throw new IllegalStateException("Too many overlays in a second");
            overlays.put(key, spec);
        }
        public void hideOverlay(String key) { overlays.remove(key); }
        /** The overlays KS has for while another app is in front, which it keeps apart from its own. */
        final Map<String, OverlaySpec> systemOverlays = new LinkedHashMap<>();
        /** What builds the last of them, and how many times one was shown or taken away. */
        OverlayFactory systemFactory;
        int systemChanges;
        /** What KS throws at such a change, or null when it takes it. */
        Throwable systemRefused;
        public void showSystemOverlay(String key, OverlaySpec spec, OverlayFactory factory) {
            assert key.matches("[a-z][a-z0-9_]{0,39}") && factory != null;
            systemChange();
            systemOverlays.put(key, spec);
            systemFactory = factory;
        }
        public void hideSystemOverlay(String key) {
            systemChange();
            systemOverlays.remove(key);
        }
        private void systemChange() {
            if (systemRefused instanceof Error) throw (Error) systemRefused;
            if (systemRefused != null) throw (RuntimeException) systemRefused;
            systemChanges++;
        }
        public void registerView(String key, PluginViewFactory factory) {
            if (!viewsOn) throw new UnsupportedOperationException("Plugin views are unavailable");
            assert key.matches("[a-z][a-z0-9_-]{0,39}") && factory != null;
            views.put(key, factory);
        }
        public void status(String message, boolean error) { assert message.length() <= 1000; status = message; statusError = error; }
        public void publishSelect(String key, String name, String[] options, String state) { assert Arrays.asList(options).contains(state); entities.put(key, state); }
        public void publishBinarySensor(String key, String name, String deviceClass, Boolean state) { entities.put(key, state); }
        public void publishSensor(String key, String name, Map<String, Object> metadata, Double state) { entities.put(key, state); }
        public void publishTextSensor(String key, String name, String state) { assert state.length() <= Cook.STATE_MOST : "Home Assistant would show unknown"; entities.put(key, state); }
        public void fireTrigger(String id) { triggers.add(id); }
        public boolean setupResult(String run, String state, String message) { setup.add(run + " " + state + " " + message); return true; }
        public void showWindow(String title, String message, String buttonLabel) {}
        public void hideWindow() {}
        public void log(String message) {}
        /** What the cards on a native dashboard read, as KS keeps it for the session. */
        final Map<String, Map<String, Object>> cards = new LinkedHashMap<>();
        /** Each change KS took, by its key. */
        final List<String> cardChanges = new ArrayList<>();
        /** What KS throws at a change, as an older release does, or one that has had too many in its second. */
        RuntimeException cardsThrow;
        int cardsRefused;
        private long cardSecond = -2_000;
        private int cardSecondChanges;
        /** The clock KS counts its seconds on, which nobody can set. */
        long now() { return clock.millis(); }
        public void publishCardData(String key, Map<String, Object> data) {
            if (cardsThrow != null) {
                cardsRefused++;
                throw cardsThrow;
            }
            // KS's own limits, so that data it would refuse fails here: 16 keys, 64 KB for them all, ten changes a second.
            assert key.matches("[a-z][a-z0-9_]{0,39}") && (cards.containsKey(key) || cards.size() < 16) : key;
            int size = cardSize(data, 0);
            for (Map.Entry<String, Map<String, Object>> other : cards.entrySet()) if (!other.getKey().equals(key)) size += cardSize(other.getValue(), 0);
            assert size <= 65_536 : key + " makes " + size;
            long now = now();
            if (now - cardSecond >= 1_000) {
                cardSecond = now;
                cardSecondChanges = 0;
            }
            assert ++cardSecondChanges <= 10 : "KS takes ten changes of card data a second";
            cards.put(key, data);
            cardChanges.add(key);
        }
        public void removeCardData(String key) { cards.remove(key); }
        /** A value's size as KS counts it, with KS's rules for what a value may be. */
        static int cardSize(Object value, int depth) {
            assert depth <= 8 : "Card data is nested too deeply";
            int size = 4;
            if (value == null || value instanceof Boolean) return size;
            if (value instanceof Number) {
                double number = ((Number) value).doubleValue();
                assert !Double.isNaN(number) && !Double.isInfinite(number);
                return size + 8;
            }
            if (value instanceof String) {
                assert ((String) value).length() <= 4096 : value;
                return size + ((String) value).length();
            }
            if (value instanceof Map) {
                assert ((Map<?, ?>) value).size() <= 256;
                for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                    assert entry.getKey() instanceof String && ((String) entry.getKey()).length() <= 64 : entry.getKey();
                    size += ((String) entry.getKey()).length() + cardSize(entry.getValue(), depth + 1);
                }
                return size;
            }
            if (value instanceof List) {
                assert ((List<?>) value).size() <= 4096;
                for (Object item : (List<?>) value) size += cardSize(item, depth + 1);
                return size;
            }
            throw new AssertionError("Card data holds only maps, lists, text, numbers, booleans and null: " + value.getClass());
        }
        int count(String command) {
            int count = 0;
            for (String name : commands) if (name.equals(command)) count++;
            return count;
        }
    }

    static class FakeUi implements Ui {
        Model model;
        Ui.Actions actions;
        String dock = "";
        int renders;
        boolean alarm;
        int alarmStarts;
        int silences;
        boolean shutdown;
        boolean screenOn;
        long elapsed = -1;
        Settings.Tone tone;
        final List<String> spoken = new ArrayList<>();
        final Map<Runnable, Long> tasks = new LinkedHashMap<>();
        public OverlayFactory main(Ui.Actions actions) { this.actions = actions; return (context, theme) -> null; }
        public OverlayFactory dock(Ui.Actions actions) { this.actions = actions; return (context, theme) -> null; }
        final OverlayFactory overApps = (context, theme) -> null;
        public OverlayFactory dockOverApps(Ui.Actions actions) { this.actions = actions; return overApps; }
        public PluginViewFactory view(Ui.Actions actions) { this.actions = actions; return (context, theme, viewContext) -> null; }
        /** What the kiosk view's header shows now, and how many times it changed. */
        KsViewHeader header;
        int headers;
        public void viewHeader(KsViewHeader next) { checkHeader(next); header = next; headers++; }
        /** KS's own limits, at which it throws: 40 characters after the view's name, six tabs and three buttons of 32 characters. */
        static void checkHeader(KsViewHeader header) {
            assert header.trail().trim().length() <= 40 : header.trail();
            assert header.tabs().size() <= 6 && header.actions().size() <= 3;
            List<Map<String, Object>> buttons = new ArrayList<>(header.tabs());
            buttons.addAll(header.actions());
            for (Map<String, Object> button : buttons) {
                String label = ((String) button.get("label")).trim();
                assert !label.isEmpty() && label.length() <= 32 : label;
                assert ((String) button.get("id")).matches("[a-z][a-z0-9_-]{0,39}") && ((String) button.get("icon")).matches("mdi:[a-z0-9]+(?:-[a-z0-9]+)*") : button;
            }
            assert header.activeTab() == null || header.activeTab().matches("[a-z][a-z0-9_-]{0,39}") : header.activeTab();
        }
        /** How many times the view was asked to close. KS then hides it, unless it is Compass's center. */
        int viewCloses;
        boolean centerOfCompass;
        public void closeView() { viewCloses++; if (!centerOfCompass && actions != null) actions.viewHidden(); }
        public void render(Model model) { this.model = model; renders++; }
        public void renderDock(String cooking, Strings strings) { dock = cooking; }
        public void sound(Settings.Tone tone, boolean mediaStream, int minutes) { this.tone = tone; }
        public void alarm(boolean on) { alarm = on; if (on) alarmStarts++; }
        public void testAlarm(Ui.Report report) { report.result(true, "Ringing."); }
        public void speak(String text, Locale locale) { spoken.add(text); }
        public void silence() { silences++; }
        public void keepScreenOn(boolean on) { screenOn = on; }
        public void shutdown() { shutdown = true; }
        public long elapsed() { return elapsed; }
        public void post(Runnable task, long delayMs) { assert delayMs > 0; tasks.put(task, delayMs); }
        public void cancel(Runnable task) { tasks.remove(task); }
        boolean posted(long delay) { return tasks.containsValue(delay); }
        void run(long delay) {
            for (Map.Entry<Runnable, Long> task : tasks.entrySet()) {
                if (task.getValue() == delay) {
                    Runnable found = task.getKey();
                    tasks.remove(found);
                    found.run();
                    return;
                }
            }
            throw new AssertionError("No task posted with delay " + delay + ": " + tasks.values());
        }
    }

    /** Network work waits here until the test lets it run. */
    static final class Net implements Executor {
        final List<Runnable> queue = new ArrayList<>();
        public void execute(Runnable task) { queue.add(task); }
        void runAll() {
            while (!queue.isEmpty()) queue.remove(0).run();
        }
    }

    static final class Source implements RecipeSource {
        List<Planned> plan = new ArrayList<>();
        List<Summary> list = new ArrayList<>();
        Recipe recipe;
        SourceException fail;
        RuntimeException bug;
        final List<String> calls = new ArrayList<>();
        public String probe() throws SourceException { calls.add("probe"); if (bug != null) throw bug; if (fail != null) throw fail; return "Connected to Tandoor 2.7.2, 2 recipes."; }
        /** Answers only the days asked for, as both apps do. */
        boolean byRange;
        public List<Planned> mealPlan(LocalDate first, LocalDate last) throws SourceException {
            calls.add("plan " + first + " " + last);
            if (fail != null) throw fail;
            if (!byRange) return plan;
            List<Planned> days = new ArrayList<>();
            for (Planned meal : plan) if (!meal.date.isBefore(first) && !meal.date.isAfter(last)) days.add(meal);
            return days;
        }
        public Page recipes(String query, Order order, int page) throws SourceException {
            calls.add("recipes " + query + " " + order + " " + page);
            if (fail != null) throw fail;
            return new Page(list, page < 2, 30);
        }
        /** The app's cookbooks, and how often they were read. A list out of one that is not among them is refused. */
        List<Cookbook> books = new ArrayList<>();
        int bookReads;
        public List<Cookbook> cookbooks() throws SourceException { bookReads++; if (bug != null) throw bug; if (fail != null) throw fail; return new ArrayList<>(books); }
        public Page recipes(String query, Order order, String cookbook, int page) throws SourceException {
            if (cookbook.isEmpty()) return recipes(query, order, page);
            calls.add("recipes " + query + " " + order + " " + page + " in " + cookbook);
            if (fail != null) throw fail;
            for (Cookbook book : books) if (book.id.equals(cookbook)) return new Page(list.subList(0, 1), false, 1);
            throw new SourceException(SourceException.Kind.NOT_FOUND, "The app no longer has this cookbook.");
        }
        public Recipe recipe(String id) throws SourceException { calls.add("recipe " + id); if (fail != null) throw fail; return recipe; }
        public void viewed(String id) { calls.add("viewed " + id); }
        public void cooked(String id, double servings) throws SourceException { calls.add("cooked " + id + " " + servings); if (fail != null) throw fail; }
        /** The app's shopping lists, and whether all of a recipe is on hand when it is to go on one. The recipe is then as the app has it now. */
        final List<ShoppingList> lists = new ArrayList<>();
        boolean allOnHand;
        /** What goes wrong after so many lines, for an app that takes them one by one, and a food that its list has no place for. */
        SourceException halfway;
        int goBefore;
        String takesNo = "";
        public boolean takes(Recipe.Ingredient line) { return !line.food.equals(takesNo); }
        /** Something that happens while they are read. */
        Runnable whileListed = () -> {};
        public List<ShoppingList> shoppingLists() throws SourceException { calls.add("lists"); whileListed.run(); if (bug != null) throw bug; if (fail != null) throw fail; return new ArrayList<>(lists); }
        public ShoppingList newShoppingList(String name) {
            calls.add("new list " + name);
            lists.add(new ShoppingList("made", name));
            return lists.get(lists.size() - 1);
        }
        /** Something that happens after the first line went, for an app that takes them one by one. */
        Runnable afterOne;
        public void shop(String list, String recipeId, double servings, List<Recipe.Ingredient> without, Basket went) throws SourceException {
            StringBuilder names = new StringBuilder();
            for (Recipe.Ingredient line : without) names.append(" ").append(line.food);
            calls.add("shop " + recipeId + " for " + servings + " on " + list + " without" + (names.length() == 0 ? " nothing" : names));
            if (bug != null) throw bug;
            if (fail != null) throw fail;
            List<Recipe.Ingredient> left = new ArrayList<>(without);
            int gone = 0;
            if (!allOnHand) for (Recipe.Ingredient line : recipe.ingredients()) {
                if (line.header || line.takeFrom(left) || !takes(line)) continue;
                if (halfway != null && gone == goBefore) throw halfway;
                if (++gone == 2 && afterOne != null) calls.add("a second one");
                if (gone == 1 && afterOne != null) afterOne.run();
                if (!went.add(Collections.singletonList(line))) return;
            }
        }
        /** What a picture needs sent along. Tandoor's and Mealie's need nothing, Norish's its key. */
        Map<String, String> headers = Collections.emptyMap();
        public Map<String, String> imageHeaders(String url) { return headers; }
        LocalDate reach = LocalDate.MAX;
        LocalDate reachFrom;
        public LocalDate planReach(LocalDate serverDay) { reachFrom = serverDay; return reach; }
        long refresh;
        public long planRefresh(long usual) { return refresh > 0 ? refresh : usual; }
        boolean counts;
        public boolean countsRequests() { return counts; }
        RecipeSource twinSource;
        public RecipeSource twin() { calls.add("twin"); return twinSource; }
        public void cancel() { calls.add("cancel"); }
    }

    static final TestClock clock = new TestClock();
    /** The next host is a Kiosk Satellite without plugin views. */
    static boolean olderKiosk;
    static final LocalDate TODAY = LocalDate.of(2026, 11, 1);
    static Host host;
    static FakeUi ui;
    static Net net;
    static Source source;
    static Cook cook;
    /** How many sources the plugin has made. */
    static int created;

    static Map<String, Object> settings() {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("serverUrl", "http://tandoor.local:8080/");
        values.put("apiToken", "tda_secret");
        values.put("planDays", 7.0);
        values.put("textSize", "Large");
        values.put("language", "English");
        values.put("readAloud", "Off");
        values.put("kioskNode", "");
        values.put("autoRead", false);
        values.put("markCooked", "Ask");
        values.put("keepAwake", true);
        values.put("awakeMinutes", 90.0);
        values.put("alarmTone", "Alarm tone");
        values.put("closeOnScreensaver", true);
        values.put("splitSteps", true);
        values.put("dockCorner", "Top right");
        return values;
    }

    static Recipe recipe() {
        Recipe.Ingredient flour = new Recipe.Ingredient(false, 200, "g", "", "flour", "", "sifted", "");
        Recipe.Ingredient eggs = new Recipe.Ingredient(false, 2, "", "", "egg", "eggs", "", "");
        List<Recipe.Step> steps = Arrays.asList(
            new Recipe.Step("Dough", "<p>Mix <scalable-number v-bind:number=\"200.0\"></scalable-number> g flour for 5 min.</p>", Recipe.Format.TANDOOR_HTML, Arrays.asList(flour, eggs), 0),
            new Recipe.Step("", "Bake.", Recipe.Format.PLAIN, Collections.<Recipe.Ingredient>emptyList(), 25 * 60));
        return new Recipe("7", "Pancakes", "", "http://tandoor.local:8080/media/a.jpg", 4, "", 20, 10, "http://tandoor.local:8080/view/recipe/7", "", steps);
    }

    static RecipeSource.Planned meal(String id, String title, String recipeId, int slotOrder, double servings) {
        return new RecipeSource.Planned(id, TODAY, "Lunch", slotOrder, 0, recipeId, title, "", servings, "", 30);
    }

    static void fresh(Map<String, Object> values) {
        clock.now = ZonedDateTime.of(2026, 11, 1, 11, 0, 0, 0, ZONE).toInstant();
        host = new Host();
        ui = new FakeUi();
        net = new Net();
        source = new Source();
        source.recipe = recipe();
        source.plan = new ArrayList<>(Arrays.asList(meal("1", "Pancakes", "7", 12 * 60, 2), meal("2", "Leftovers", null, 19 * 60, 0)));
        source.list = new ArrayList<>(Arrays.asList(new RecipeSource.Summary("7", "Pancakes", "", 30), new RecipeSource.Summary("8", "Soup", "", 45)));
        cook = new Cook(ui, clock, net, settings -> {
            created++;
            return source;
        });
        cook.start(host, values);
    }

    static Map<String, Object> event(String key, Object value) {
        return Collections.singletonMap(key, value);
    }

    public static void main(String[] args) {
        startAndHome();
        cookbooks();
        missingList();
        kioskView();
        kioskViewHeader();
        olderKioskView();
        opensInCompass();
        opensTheWindow();
        closedOnItsWay();
        cookingFlow();
        timers();
        overApps();
        screen();
        voice();
        commands();
        problems();
        acrossMidnight();
        questions();
        restart();
        secondTimer();
        refused();
        restartWaiting();
        banners();
        covered();
        resting();
        stepTimers();
        finishing();
        switching();
        paging();
        everyStep();
        everyStepTimers();
        everyStepKept();
        stepPictures();
        otherRecipe();
        settingsChange();
        readingBusy();
        clockBehind();
        longRest();
        norish();
        cards();
        System.out.println("CookTest passed");
    }

    static Map<String, Object> card(String key) {
        return host.cards.get(key);
    }

    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> rows(Object list) {
        return (List<Map<String, Object>>) list;
    }

    static Map<String, Object> day(int index) {
        return rows(card("plan").get("days")).get(index);
    }

    static List<Map<String, Object>> meals(int day) {
        return rows(day(day).get("meals"));
    }

    static List<Map<String, Object>> timerRows() {
        return rows(card("timers").get("list"));
    }

    /** The changes of card data held back since the last ones go out. */
    static void cardsOut() {
        if (ui.posted(Cook.CARDS_GAP_MS)) ui.run(Cook.CARDS_GAP_MS);
    }

    static int recipeReads() {
        int count = 0;
        for (String call : source.calls) if (call.startsWith("recipe ")) count++;
        return count;
    }

    /** The cards on a native dashboard: what they read, how often it goes out, and what their links do. */
    static void cards() {
        fresh(settings());
        // From the start each card has something to draw: the words, a day that is loading, nothing cooking and no timers.
        assert host.subscriptions.contains("dashboard.cards");
        assert host.cardChanges.equals(Arrays.asList("words", "plan", "cooking", "timers")) : host.cardChanges;
        assert "Timers".equals(card("words").get("timers")) && "Nothing is cooking.".equals(card("words").get("idle")) : card("words");
        assert "+1 min".equals(card("words").get("minute")) && Strings.ENGLISH.stop.equals(card("words").get("stop")) : card("words");
        assert "Today".equals(day(0).get("label")) && Integer.valueOf(0).equals(day(0).get("offset")) && meals(0).isEmpty() : day(0);
        assert Strings.ENGLISH.loading.equals(day(0).get("note")) : day(0);
        assert Boolean.FALSE.equals(card("cooking").get("active")) && card("cooking").size() == 1 : card("cooking");
        assert Integer.valueOf(0).equals(card("timers").get("count")) && timerRows().isEmpty() : card("timers");
        assert Boolean.FALSE.equals(card("timers").get("running")) && Boolean.FALSE.equals(card("timers").get("ringing"));

        // The plan comes in the same moment and goes out with whatever else that moment changes, as its own key only.
        net.runAll();
        assert ui.posted(Cook.CARDS_GAP_MS) && meals(0).isEmpty();
        int changes = host.cardChanges.size();
        ui.run(Cook.CARDS_GAP_MS);
        assert host.cardChanges.subList(changes, host.cardChanges.size()).equals(Collections.singletonList("plan")) : host.cardChanges;
        assert rows(card("plan").get("days")).size() == 1 && meals(0).size() == 2 && "".equals(day(0).get("note")) : card("plan");
        Map<String, Object> pancakes = meals(0).get(0);
        assert "Pancakes".equals(pancakes.get("title")) && "Lunch".equals(pancakes.get("slot")) && "30 min".equals(pancakes.get("time")) && "1".equals(pancakes.get("id")) : pancakes;
        assert !pancakes.containsKey("image") && !pancakes.containsKey("color") : pancakes;
        // Nothing changed is nothing sent, however often the state is told.
        clock.seconds(5);
        changes = host.cardChanges.size();
        cook.execute("openCookMode");
        net.runAll();
        cook.close();
        cardsOut();
        assert host.cardChanges.size() == changes : host.cardChanges;
        // With nothing being cooked, the link of the card that says so only opens the panel.
        clock.seconds(1);
        cook.execute("openCookMode", Collections.singletonList("cooking"));
        assert host.overlays.containsKey(Cook.MAIN) && ui.model.page == Model.Page.HOME : ui.model.page;
        cook.close();

        // A tap on a meal opens the panel at its recipe, with the servings planned.
        clock.seconds(1);
        cook.execute("openCookMode", Arrays.asList("meal", "1"));
        assert host.overlays.containsKey(Cook.MAIN) && ui.model.page == Model.Page.RECIPE && "Pancakes".equals(ui.model.recipeName);
        net.runAll();
        assert recipeReads() == 1 && ui.model.recipe != null && ui.model.servings == 2 : source.calls;
        // Only a meal of the plan in hand counts. Whatever else a link says, the panel just opens where it was.
        for (List<String> other : Arrays.asList(Arrays.asList("meal", "9"), Arrays.asList("recipe", "8"), Collections.singletonList("meal"), Arrays.asList("meal", "1", "more"), Arrays.asList("meal", ""),
            Collections.singletonList("cooking"), Arrays.asList("cooking", "more"))) {
            cook.close();
            clock.seconds(1);
            cook.execute("openCookMode", other);
            net.runAll();
            assert host.overlays.containsKey(Cook.MAIN) && ui.model.page == Model.Page.RECIPE && recipeReads() == 1 : other + " " + source.calls;
        }
        // A note has no recipe, and its search belongs to the first page: it does not pull the cook from a recipe.
        cook.close();
        clock.seconds(1);
        cook.execute("openCookMode", Arrays.asList("meal", "2"));
        net.runAll();
        assert ui.model.page == Model.Page.RECIPE && "".equals(ui.model.query) : ui.model.query;
        cook.home();
        cook.close();
        // A recipe that is open and not being cooked is not what the cooking card means: its link leaves the panel where it was.
        clock.seconds(1);
        cook.execute("openCookMode", Collections.singletonList("cooking"));
        assert ui.model.page == Model.Page.HOME && ui.model.recipe != null && !cook.cooking() : ui.model.page;
        cook.close();
        clock.seconds(1);
        cook.execute("openCookMode", Arrays.asList("meal", "2"));
        net.runAll();
        assert ui.model.page == Model.Page.HOME && "Leftovers".equals(ui.model.query) && source.calls.contains("recipes Leftovers NAME 1") : source.calls;

        // What is being cooked: the recipe, its step in words and how far along it is.
        clock.seconds(1);
        cook.execute("openCookMode", Arrays.asList("meal", "1"));
        cook.startCooking();
        cardsOut();
        Map<String, Object> cooking = card("cooking");
        assert Boolean.TRUE.equals(cooking.get("active")) && "Pancakes".equals(cooking.get("recipe")) && "Step 1/2".equals(cooking.get("label")) : cooking;
        assert Integer.valueOf(1).equals(cooking.get("step")) && Integer.valueOf(2).equals(cooking.get("steps")) && ((String) cooking.get("text")).startsWith("Mix 100 g flour") : cooking;
        // Taps through the steps in one moment go out together, as the place they end at.
        changes = host.cardChanges.size();
        for (int i = 0; i < 12; i++) {
            cook.next();
            cook.previous();
        }
        cook.next();
        assert host.cardChanges.size() <= changes + 1 && ui.posted(Cook.CARDS_GAP_MS) : host.cardChanges;
        ui.run(Cook.CARDS_GAP_MS);
        assert "Step 2/2".equals(card("cooking").get("label")) && "Bake.".equals(card("cooking").get("text")) : card("cooking");
        // A touch on that card leads to the step from wherever the panel was left. The plain link opens the panel where it was.
        cook.home();
        cook.close();
        clock.seconds(1);
        cook.execute("openCookMode");
        assert ui.model.page == Model.Page.HOME && ui.model.resumeAt == 2 : ui.model.page;
        cook.close();
        clock.seconds(1);
        cook.execute("openCookMode", Collections.singletonList("cooking"));
        assert host.overlays.containsKey(Cook.MAIN) && ui.model.page == Model.Page.STEP && ui.model.pageNumber == 2 : ui.model.page + " " + ui.model.pageNumber;
        // On the last page the cook is done with the steps, and stays there.
        cook.next();
        assert ui.model.page == Model.Page.FINISH;
        cook.execute("openCookMode", Collections.singletonList("cooking"));
        assert ui.model.page == Model.Page.FINISH;
        cook.previous();
        assert ui.model.page == Model.Page.STEP && ui.model.pageNumber == 2;
        cardsOut();

        // A timer goes out when it starts, with its end, and then counts down on the card by itself.
        clock.seconds(1);
        long started = clock.millis();
        cook.startTimer("5 min", 300);
        cardsOut();
        Map<String, Object> timer = timerRows().get(0);
        assert Integer.valueOf(1).equals(card("timers").get("count")) && Boolean.TRUE.equals(card("timers").get("running")) : card("timers");
        assert "running".equals(timer.get("state")) && Long.valueOf(started + 300_000).equals(timer.get("ends")) && Integer.valueOf(300).equals(timer.get("total")) && !timer.containsKey("left") : timer;
        assert "Step 2 · 5 min".equals(timer.get("label")) : timer;
        changes = host.cardChanges.size();
        clock.seconds(30);
        cook.home();
        cook.resumeCooking();
        cardsOut();
        assert host.cardChanges.size() == changes : "A second that passes is no change: " + host.cardChanges;
        // Paused, it says what is left. Ringing, it says so, and Stop on its row takes it away at once, as a touch on it does.
        int id = cook.timers().get(0).id;
        cook.pauseTimer(id);
        cardsOut();
        assert "paused".equals(timerRows().get(0).get("state")) && Integer.valueOf(270).equals(timerRows().get(0).get("left")) && Boolean.FALSE.equals(card("timers").get("running")) : card("timers");
        cook.resumeTimer(id);
        clock.seconds(300);
        ui.run(Cook.DUE_CHECK_MS);
        cardsOut();
        assert ui.alarm && Boolean.TRUE.equals(card("timers").get("ringing")) && "ringing".equals(timerRows().get(0).get("state")) : card("timers");
        assert Integer.valueOf(id).equals(timerRows().get(0).get("id")) : card("timers");
        cook.execute("stopAlarm", Arrays.asList("dismiss", String.valueOf(id)));
        cardsOut();
        assert !ui.alarm && cook.timers().isEmpty() && timerRows().isEmpty() && Boolean.FALSE.equals(card("timers").get("ringing")) : card("timers");

        // Two that ring together each have their row. Stop on one leaves the other ringing, and one more minute on that
        // one starts it again.
        clock.seconds(1);
        cook.startTimer("Eggs", 60);
        cook.startTimer("Rice", 60);
        clock.seconds(60);
        ui.run(Cook.DUE_CHECK_MS);
        cardsOut();
        assert timerRows().size() == 2 && "ringing".equals(timerRows().get(0).get("state")) && "ringing".equals(timerRows().get(1).get("state")) : card("timers");
        int eggs = (Integer) timerRows().get(0).get("id");
        int rice = (Integer) timerRows().get(1).get("id");
        cook.execute("stopAlarm", Arrays.asList("dismiss", String.valueOf(eggs)));
        assert ui.alarm && cook.timers().size() == 1 && cook.timers().get(0).id == rice : cook.timers().size();
        // The other row's button in the same moment is another touch.
        cook.execute("addMinute", Collections.singletonList(String.valueOf(rice)));
        cardsOut();
        assert !ui.alarm && cook.timers().size() == 1 && cook.timers().get(0).state == Timers.State.RUNNING && cook.timers().get(0).left == 60 : cook.timers().get(0).left;
        assert timerRows().size() == 1 && "running".equals(timerRows().get(0).get("state")) : card("timers");
        // A touch that comes late, on a row that is gone or rings no more, does nothing. It must not lengthen a timer that runs.
        clock.seconds(1);
        cook.execute("addMinute", Collections.singletonList(String.valueOf(rice)));
        cook.execute("addMinute", Collections.singletonList(String.valueOf(eggs)));
        cook.execute("stopAlarm", Arrays.asList("dismiss", String.valueOf(rice)));
        cook.execute("stopAlarm", Arrays.asList("dismiss", String.valueOf(eggs)));
        assert cook.timers().size() == 1 && cook.timers().get(0).state == Timers.State.RUNNING && cook.timers().get(0).left == 59 : cook.timers().get(0).left;
        // A number names a timer, and one that no timer has names none: nothing happens, however long the number is.
        for (String nobody : Arrays.asList("0", "000", "999999", "1000000000", "12345678901", "99999999999999999999")) {
            cook.execute("addMinute", Collections.singletonList(nobody));
            assert cook.timers().size() == 1 && cook.timers().get(0).left == 59 : nobody + " " + cook.timers().get(0).left;
        }
        // What is no number is no row of the card: the command is then the plain one, as a gesture gives it.
        clock.seconds(1);
        cook.execute("addMinute", Collections.singletonList("x"));
        assert cook.timers().get(0).left == 118 : cook.timers().get(0).left;
        cook.cancelTimer(rice);
        for (List<String> other : Arrays.asList(Collections.singletonList("now"), Arrays.asList("dismiss", "x"), Arrays.asList("dismiss", "1", "2"), Arrays.asList("dismiss", "-1"), Arrays.asList("dismiss", ""),
            Arrays.asList("dismiss", "1x"))) {
            clock.seconds(1);
            cook.startTimer("Eggs", 60);
            clock.seconds(60);
            ui.run(Cook.DUE_CHECK_MS);
            assert ui.alarm : other;
            cook.execute("stopAlarm", other);
            assert !ui.alarm && cook.timers().size() == 1 : "Only silenced by " + other;
            cook.stopAlarm();
            assert cook.timers().isEmpty();
        }
        // Stop on a number that no timer has leaves what rings ringing: it is another row's touch, come late.
        clock.seconds(1);
        cook.startTimer("Eggs", 60);
        clock.seconds(60);
        ui.run(Cook.DUE_CHECK_MS);
        for (String nobody : Arrays.asList("0", "999999", "1000000000", "12345678901")) {
            cook.execute("stopAlarm", Arrays.asList("dismiss", nobody));
            assert ui.alarm && cook.timers().size() == 1 && cook.timers().get(0).state == Timers.State.RINGING : nobody;
        }
        cook.stopAlarm();
        assert cook.timers().isEmpty();
        // The same button on two rows in one moment is two touches: each timer gets its minute, and each its Stop.
        clock.seconds(1);
        cook.startTimer("Eggs", 60);
        cook.startTimer("Rice", 60);
        clock.seconds(60);
        ui.run(Cook.DUE_CHECK_MS);
        eggs = cook.timers().get(0).id;
        rice = cook.timers().get(1).id;
        cook.execute("addMinute", Collections.singletonList(String.valueOf(eggs)));
        cook.execute("addMinute", Collections.singletonList(String.valueOf(rice)));
        assert !ui.alarm && cook.timers().get(0).state == Timers.State.RUNNING && cook.timers().get(1).state == Timers.State.RUNNING : cook.timers().size();
        // The same row's button twice gives one minute: the second touch finds the timer ringing no more.
        clock.seconds(60);
        ui.run(Cook.DUE_CHECK_MS);
        cook.execute("addMinute", Collections.singletonList(String.valueOf(eggs)));
        cook.execute("addMinute", Collections.singletonList(String.valueOf(eggs)));
        clock.seconds(30);
        cook.execute("addMinute", Collections.singletonList(String.valueOf(eggs)));
        assert cook.timers().size() == 2 && cook.timers().get(0).id == rice && cook.timers().get(0).state == Timers.State.RINGING && cook.timers().get(1).left == 30 : cook.timers().get(1).left;
        clock.seconds(30);
        ui.run(Cook.DUE_CHECK_MS);
        assert cook.timers().get(0).state == Timers.State.RINGING && cook.timers().get(1).state == Timers.State.RINGING;
        cook.execute("stopAlarm", Arrays.asList("dismiss", String.valueOf(eggs)));
        cook.execute("stopAlarm", Arrays.asList("dismiss", String.valueOf(rice)));
        assert !ui.alarm && cook.timers().isEmpty();
        // dismiss with no number takes away all that ring at once, as the panel's Stop does.
        clock.seconds(1);
        cook.startTimer("Eggs", 60);
        cook.startTimer("Rice", 60);
        clock.seconds(60);
        ui.run(Cook.DUE_CHECK_MS);
        cook.execute("stopAlarm", Collections.singletonList("dismiss"));
        assert !ui.alarm && cook.timers().isEmpty();
        cardsOut();

        // A recipe on its way to replace the one being cooked may not come, so the card keeps that one until it has: at
        // the step it was set aside at, also when that step had not gone out yet.
        clock.seconds(1);
        cook.previous();
        cardsOut();
        assert "Step 1/2".equals(card("cooking").get("label")) : card("cooking");
        cook.next();
        assert ui.posted(Cook.CARDS_GAP_MS);
        cook.home();
        cook.openRecipe(new RecipeSource.Summary("8", "Soup", "", 45));
        cook.confirm(true);
        cardsOut();
        assert "Pancakes".equals(card("cooking").get("recipe")) && Boolean.TRUE.equals(card("cooking").get("active")) && "Step 2/2".equals(card("cooking").get("label")) : card("cooking");
        net.runAll();
        cardsOut();
        assert Boolean.FALSE.equals(card("cooking").get("active")) : card("cooking");

        // A card that comes on screen reads a plan nobody has read for a while. One that was there all along does not.
        cook.home();
        cook.refresh();
        net.runAll();
        clock.seconds(1);
        int plans = planCalls();
        cook.onEvent("ks.dashboard.cards", event("shown", 1));
        net.runAll();
        assert planCalls() == plans : "Read a moment ago";
        cook.onEvent("ks.dashboard.cards", event("shown", 0));
        clock.minutes(6);
        cook.onEvent("ks.dashboard.cards", event("shown", 2));
        net.runAll();
        assert planCalls() == plans + 1;
        clock.minutes(6);
        cook.onEvent("ks.dashboard.cards", event("shown", 1));
        cook.onEvent("ks.dashboard.cards", event("placed", 3));
        net.runAll();
        assert planCalls() == plans + 1 : "It only went from two cards to one, and then to none";
        // An app that needs pauses between its reads keeps its own pace.
        source.refresh = 2 * Cook.PLAN_REFRESH_MS;
        cook.onEvent("ks.dashboard.cards", event("shown", 1));
        net.runAll();
        assert planCalls() == plans + 1;
        source.refresh = 0;

        // KS refuses a change too many in its second: it goes out when that second has passed.
        cardsOut();
        clock.seconds(2);
        host.cardsThrow = new IllegalStateException("At most 10 card data changes per second are supported");
        cook.startTimer("2 min", 120);
        assert host.cardsRefused == 1 && timerRows().isEmpty() && ui.posted(Cook.CARDS_AGAIN_MS) : ui.tasks.values();
        host.cardsThrow = null;
        clock.seconds(2);
        ui.run(Cook.CARDS_AGAIN_MS);
        assert timerRows().size() == 1 && "running".equals(timerRows().get(0).get("state")) && !ui.posted(Cook.CARDS_AGAIN_MS) : card("timers");
        // A KS that keeps refusing is asked a few times and then left alone until something changes again.
        host.cardsThrow = new IllegalStateException("Plugin session has ended");
        clock.seconds(2);
        cook.startTimer("3 min", 180);
        int refused = host.cardsRefused;
        for (int i = 0; i < Cook.CARDS_TRIES; i++) {
            clock.seconds(2);
            ui.run(Cook.CARDS_AGAIN_MS);
        }
        assert host.cardsRefused == refused + Cook.CARDS_TRIES && !ui.posted(Cook.CARDS_AGAIN_MS) && !ui.posted(Cook.CARDS_GAP_MS) : ui.tasks.values();
        host.cardsThrow = null;
        clock.seconds(2);
        cook.home();
        cardsOut();
        assert timerRows().size() == 2 : card("timers");
        // Data past one of KS's limits stays out, and is not offered again as it is.
        host.cardsThrow = new IllegalArgumentException("Card data exceeds 64 KB");
        clock.seconds(2);
        cook.startTimer("4 min", 240);
        refused = host.cardsRefused;
        clock.seconds(2);
        cook.home();
        cardsOut();
        assert host.cardsRefused == refused && timerRows().size() == 2 : host.cardsRefused + " " + refused;
        host.cardsThrow = null;
        clock.seconds(2);
        cook.startTimer("5 min", 300);
        cardsOut();
        assert timerRows().size() == 4 : card("timers");
        // Stopping takes along a change that was still waiting, and nothing goes out after it.
        cook.pauseTimer(cook.timers().get(0).id);
        cook.resumeTimer(cook.timers().get(0).id);
        assert ui.posted(Cook.CARDS_GAP_MS) : ui.tasks.values();
        changes = host.cardChanges.size();
        cook.stop();
        assert !ui.posted(Cook.CARDS_GAP_MS) && !ui.posted(Cook.CARDS_AGAIN_MS) && host.cardChanges.size() == changes : ui.tasks.values();
        // And one that KS had put off.
        fresh(settings());
        net.runAll();
        cardsOut();
        clock.seconds(2);
        host.cardsThrow = new IllegalStateException("At most 10 card data changes per second are supported");
        cook.startTimer("2 min", 120);
        assert ui.posted(Cook.CARDS_AGAIN_MS) : ui.tasks.values();
        cook.stop();
        assert !ui.posted(Cook.CARDS_AGAIN_MS) && !ui.posted(Cook.CARDS_GAP_MS) : ui.tasks.values();
        host.cardsThrow = null;

        // Pictures a card can load by itself go to it, and a slot's color. A picture that needs the key stays with the panel.
        fresh(settings());
        source.plan = new ArrayList<>(Arrays.asList(
            new RecipeSource.Planned("a-1", TODAY, "Dinner", 18 * 60, 0xFF3366CC, "8", "Soup", "", 2, "http://tandoor.local:8080/media/soup.jpg", 45),
            new RecipeSource.Planned("b/2", TODAY, "Dinner", 18 * 60, 0, "7", "Pancakes", "", 2, "/media/a.jpg", 0),
            new RecipeSource.Planned("c", TODAY.plusDays(1), "", 12 * 60, 0, null, "Out", "", 0, "", 90),
            new RecipeSource.Planned("d", TODAY.plusDays(3), "Lunch", 12 * 60, 0, "7", "Pancakes", "", 2, "", 30)));
        net.runAll();
        cardsOut();
        Map<String, Object> soup = meals(0).get(0);
        assert "http://tandoor.local:8080/media/soup.jpg".equals(soup.get("image")) && "#3366cc".equals(soup.get("color")) && "a-1".equals(soup.get("id")) && "45 min".equals(soup.get("time")) : soup;
        // An id that could not be a part of a link is left out, so its row only opens the panel. A path is no address.
        assert !meals(0).get(1).containsKey("id") && !meals(0).get(1).containsKey("image") && "".equals(meals(0).get(1).get("time")) : meals(0).get(1);
        // Later days come with how far from today they are, so a card set to three days shows today and the two after it.
        assert rows(card("plan").get("days")).size() == 3 && "Tomorrow".equals(day(1).get("label")) && Integer.valueOf(1).equals(day(1).get("offset")) : card("plan");
        assert Integer.valueOf(3).equals(day(2).get("offset")) && "".equals(meals(1).get(0).get("slot")) && "1 h 30 min".equals(meals(1).get(0).get("time")) : card("plan");
        source.headers = Collections.singletonMap("x-api-key", "secret");
        clock.minutes(31);
        ui.run(Cook.PLAN_REFRESH_MS);
        net.runAll();
        cardsOut();
        assert !meals(0).get(0).containsKey("image") : meals(0).get(0);
        source.headers = Collections.emptyMap();
        // Just after midnight the days move on with the plan in hand.
        clock.now = ZonedDateTime.of(2026, 11, 2, 0, 0, 5, 0, ZONE).toInstant();
        ui.run(13 * 3_600_000L + 5_000L);
        cardsOut();
        assert "Today".equals(day(0).get("label")) && "Out".equals(meals(0).get(0).get("title")) && Integer.valueOf(2).equals(day(1).get("offset")) : card("plan");

        // With one day of plan, the plan in hand ends before the new day. When the read at midnight fails, the day says what
        // is in the way, not that nothing is planned: nobody has read today.
        Map<String, Object> oneDay = settings();
        oneDay.put("planDays", 1.0);
        fresh(oneDay);
        source.plan.clear();
        net.runAll();
        cardsOut();
        assert Strings.ENGLISH.nothingToday.equals(day(0).get("note")) : day(0);
        source.fail = down();
        clock.now = ZonedDateTime.of(2026, 11, 2, 0, 0, 5, 0, ZONE).toInstant();
        ui.run(13 * 3_600_000L + 5_000L);
        cardsOut();
        assert Strings.ENGLISH.loading.equals(day(0).get("note")) : day(0);
        net.runAll();
        cardsOut();
        assert Strings.ENGLISH.problemNetwork.equals(day(0).get("note")) : day(0);
        source.fail = null;
        clock.minutes(31);
        ui.run(Cook.PLAN_REFRESH_MS);
        net.runAll();
        cardsOut();
        assert Strings.ENGLISH.nothingToday.equals(day(0).get("note")) : day(0);

        // The words are the panel's, and the day says what is in the way when there are no meals to show.
        Map<String, Object> slovenian = settings();
        slovenian.put("language", "Slovenščina");
        fresh(slovenian);
        source.plan.clear();
        assert "Časovniki".equals(card("words").get("timers")) && "Danes".equals(day(0).get("label")) : card("words");
        assert Strings.SLOVENIAN.stop.equals(card("words").get("stop")) && !Strings.ENGLISH.stop.equals(card("words").get("stop")) : card("words");
        net.runAll();
        cardsOut();
        assert Strings.SLOVENIAN.nothingToday.equals(day(0).get("note")) : day(0);
        Map<String, Object> unset = settings();
        unset.put("serverUrl", "");
        fresh(unset);
        assert Strings.ENGLISH.notConfigured.equals(day(0).get("note")) : day(0);
        fresh(settings());
        source.fail = new RecipeSource.SourceException(RecipeSource.SourceException.Kind.AUTH, "Tandoor refused the API token.");
        net.runAll();
        cardsOut();
        assert Strings.ENGLISH.problemAuth.equals(day(0).get("note")) : day(0);

        // A Kiosk Satellite from before the cards takes no card data. Nothing else is in the way, and nothing is tried again.
        clock.seconds(5);
        Host older = new Host();
        older.cardsThrow = new UnsupportedOperationException();
        FakeUi olderUi = new FakeUi();
        Net olderNet = new Net();
        source.fail = null;
        Cook olderCook = new Cook(olderUi, clock, olderNet, settings -> source);
        olderCook.start(older, settings());
        olderNet.runAll();
        olderCook.execute("openCookMode", Arrays.asList("meal", "1"));
        olderNet.runAll();
        assert older.cardsRefused == 1 && older.cards.isEmpty() && !olderUi.posted(Cook.CARDS_GAP_MS) && !olderUi.posted(Cook.CARDS_AGAIN_MS) : older.cardsRefused;
        assert "Open".equals(older.entities.get("view")) && olderUi.model.recipe != null;
        olderCook.stop();

        // What follows the command in a link comes as a list of text. Anything else counts as nothing.
        Map<String, Object> link = new HashMap<>();
        assert Cook.linkArguments(null).isEmpty() && Cook.linkArguments(link).isEmpty();
        link.put("args", Arrays.asList("meal", "12"));
        assert Cook.linkArguments(link).equals(Arrays.asList("meal", "12"));
        link.put("args", Arrays.<Object>asList("meal", 12));
        assert Cook.linkArguments(link).isEmpty();
        link.put("args", "meal/12");
        assert Cook.linkArguments(link).isEmpty();
    }

    static void norish() {
        // Norish: the panel names it, nothing offers to record a meal, and a key that asked too much waits.
        Map<String, Object> values = settings();
        values.put("recipeApp", "Norish");
        values.put("markCooked", "Always");
        fresh(values);
        net.runAll();
        cook.execute("openCookMode");
        net.runAll();
        assert "Open in Norish".equals(ui.model.strings.openInApp) && "Newest".equals(ui.model.strings.recent);
        source.fail = new RecipeSource.SourceException(RecipeSource.SourceException.Kind.LIMIT, "Norish asks to wait 31 minutes.");
        cook.refresh();
        net.runAll();
        assert ui.model.strings.problemLimit.equals(ui.model.banner) && host.statusError && "Norish asks to wait 31 minutes.".equals(host.status) : ui.model.banner;
        // Midnight does not tell over a trouble that is still there, and neither does a change of settings.
        ui.run(13 * 3_600_000L + 5_000L);
        assert host.statusError && "Norish asks to wait 31 minutes.".equals(host.status) : host.status;
        Map<String, Object> other = new LinkedHashMap<>(values);
        other.put("closeOnScreensaver", false);
        cook.configure(other);
        assert host.statusError && "Norish asks to wait 31 minutes.".equals(host.status) : host.status;
        cook.configure(values);
        // A key Norish 0.25 refuses may only be in its hour after too many requests, and the panel says that too.
        source.fail = new RecipeSource.SourceException(RecipeSource.SourceException.Kind.AUTH, "Norish refused the API key.", true);
        cook.refresh();
        net.runAll();
        assert ui.model.strings.problemAuthPassing.equals(ui.model.banner) && ui.model.banner.startsWith("Norish refused the API key. If it has worked before, wait up to an hour") : ui.model.banner;
        source.fail = new RecipeSource.SourceException(RecipeSource.SourceException.Kind.AUTH, "Norish refused the API key.");
        cook.refresh();
        net.runAll();
        assert ui.model.strings.problemAuth.equals(ui.model.banner) : ui.model.banner;
        source.fail = null;
        cook.refresh();
        net.runAll();
        assert ui.model.banner == null && !host.statusError;
        cook.openRecipe(new RecipeSource.Summary("7", "Pancakes", "", 30));
        net.runAll();
        cook.startCooking();
        cook.next();
        cook.next();
        net.runAll();
        assert ui.model.page == Model.Page.FINISH && !ui.model.canLogCooked && !ui.model.logged;
        for (String call : source.calls) assert !call.startsWith("cooked") && !call.startsWith("viewed") : call;
        // Tandoor at the same address is another server, where the recipe in hand means nothing.
        Map<String, Object> tandoor = new LinkedHashMap<>(values);
        tandoor.put("recipeApp", "Tandoor");
        cook.configure(tandoor);
        net.runAll();
        assert ui.model.page == Model.Page.HOME && ui.model.recipe == null && !cook.cooking() && "Open in Tandoor".equals(ui.model.strings.openInApp);
        assert host.triggers.contains("cookingFinished");
        cook.close();

        // Cook today's meal goes to the meal that comes next, though Norish's slots have no time of their own.
        String[][] times = {{"7", "30", "1"}, {"12", "30", "2"}, {"13", "59", "2"}, {"18", "30", "3"}, {"23", "30", "3"}};
        for (String[] at : times) {
            fresh(values);
            source.plan = new ArrayList<>(Arrays.asList(
                new RecipeSource.Planned("b", TODAY, "Breakfast", NorishSource.slotOrder("Breakfast"), 0, "1", "Kruh", "", 0, "", 0),
                new RecipeSource.Planned("l", TODAY, "Lunch", NorishSource.slotOrder("Lunch"), 0, "2", "Jota", "", 0, "", 0),
                new RecipeSource.Planned("d", TODAY, "Dinner", NorishSource.slotOrder("Dinner"), 0, "3", "Ričet", "", 0, "", 0)));
            net.runAll();
            clock.now = ZonedDateTime.of(2026, 11, 1, Integer.parseInt(at[0]), Integer.parseInt(at[1]), 0, 0, ZONE).toInstant();
            cook.execute("cookToday");
            net.runAll();
            String asked = "";
            for (String call : source.calls) if (call.startsWith("recipe ")) asked = call;
            assert ("recipe " + at[2]).equals(asked) : at[0] + ":" + at[1] + " asked " + asked;
            cook.close();
        }

        // A meal for the whole week is today's meal only when nothing else is planned.
        for (boolean alone : new boolean[] {false, true}) {
            fresh(values);
            source.plan = new ArrayList<>();
            source.plan.add(new RecipeSource.Planned("w", TODAY, "dinner", 18 * 60, 0, "9", "Juha", "", 0, "", 0, true));
            if (!alone) source.plan.add(new RecipeSource.Planned("d", TODAY, "dinner", 18 * 60, 0, "3", "Ričet", "", 0, "", 0));
            net.runAll();
            clock.now = ZonedDateTime.of(2026, 11, 1, 17, 0, 0, 0, ZONE).toInstant();
            cook.execute("cookToday");
            net.runAll();
            assert source.calls.contains(alone ? "recipe 9" : "recipe 3") && !source.calls.contains(alone ? "recipe 3" : "recipe 9") : source.calls;
            cook.close();
        }

        // Cook today's meal from a plan read more than five minutes ago reads it again first: someone may have changed
        // tonight's dinner since. With the panel closed, and with it up on the first page.
        for (boolean up : new boolean[] {false, true}) {
            fresh(values);
            source.plan = new ArrayList<>(Arrays.asList(new RecipeSource.Planned("d", TODAY, "Dinner", NorishSource.slotOrder("Dinner"), 0, "3", "Ričet", "", 0, "", 0)));
            net.runAll();
            if (up) {
                cook.execute("openCookMode");
                net.runAll();
            }
            clock.now = ZonedDateTime.of(2026, 11, 1, 17, 50, 0, 0, ZONE).toInstant();
            source.plan = new ArrayList<>(Arrays.asList(new RecipeSource.Planned("d2", TODAY, "Dinner", NorishSource.slotOrder("Dinner"), 0, "2", "Jota", "", 0, "", 0)));
            int asked = source.calls.size();
            cook.execute("cookToday");
            net.runAll();
            List<String> since = source.calls.subList(asked, source.calls.size());
            assert since.contains("recipe 2") && !since.contains("recipe 3") && since.indexOf("recipe 2") > since.indexOf("plan 2026-11-01 2026-11-07") : up + " " + since;
            assert ui.model.page == Model.Page.RECIPE;
            cook.close();
        }
        // A touch on the panel meanwhile is the cook doing something else, so the meal is not opened over it.
        fresh(values);
        net.runAll();
        cook.execute("openCookMode");
        net.runAll();
        clock.now = ZonedDateTime.of(2026, 11, 1, 17, 50, 0, 0, ZONE).toInstant();
        int touchedAt = source.calls.size();
        cook.execute("cookToday");
        cook.touched();
        net.runAll();
        List<String> meanwhile = source.calls.subList(touchedAt, source.calls.size());
        assert meanwhile.stream().noneMatch(call -> call.startsWith("recipe ")) && ui.model.page == Model.Page.HOME : meanwhile;
        cook.close();
        // So is closing the panel, also when it opens again before the plan is in.
        fresh(values);
        net.runAll();
        clock.now = ZonedDateTime.of(2026, 11, 1, 17, 50, 0, 0, ZONE).toInstant();
        int closedAt = source.calls.size();
        cook.execute("cookToday");
        cook.close();
        cook.execute("openCookMode");
        net.runAll();
        List<String> reopened = source.calls.subList(closedAt, source.calls.size());
        assert reopened.stream().noneMatch(call -> call.startsWith("recipe ")) && ui.model.page == Model.Page.HOME : reopened;
        cook.close();
        // Opening the panel while the plan is on its way waits for that read rather than starting another.
        fresh(values);
        net.runAll();
        clock.minutes(10);
        ui.run(Cook.PLAN_REFRESH_MS);
        cook.execute("openCookMode");
        // And so does the next tick.
        ui.run(Cook.PLAN_REFRESH_MS);
        long reads = source.calls.stream().filter(call -> call.startsWith("plan ")).count();
        net.runAll();
        assert source.calls.stream().filter(call -> call.startsWith("plan ")).count() == reads + 1 : source.calls;
        cook.close();
        // A plan read just now is chosen from at once, with no read of its own.
        fresh(values);
        net.runAll();
        clock.minutes(2);
        int before = source.calls.size();
        cook.execute("cookToday");
        net.runAll();
        List<String> then = source.calls.subList(before, source.calls.size());
        assert then.contains("recipe 7") && then.stream().noneMatch(call -> call.startsWith("plan ")) : then;
        cook.close();

        // An app that needs pauses between plan reads gets them.
        fresh(values);
        net.runAll();
        source.refresh = 65 * 60_000L;
        ui.run(Cook.PLAN_REFRESH_MS);
        net.runAll();
        assert ui.posted(65 * 60_000L) && !ui.posted(Cook.PLAN_REFRESH_MS);
        // But a first page in use is read half-hourly, once for each half hour.
        cook.execute("openCookMode");
        net.runAll();
        int plans = 0;
        for (String call : source.calls) if (call.startsWith("plan ")) plans++;
        clock.minutes(31);
        cook.touched();
        net.runAll();
        clock.minutes(1);
        cook.touched();
        net.runAll();
        int after = 0;
        for (String call : source.calls) if (call.startsWith("plan ")) after++;
        assert after == plans + 1 : plans + " " + after;
        cook.close();

        // Where Norish's plan ends before the days asked for, the first page says so.
        fresh(values);
        net.runAll();
        cook.execute("openCookMode");
        net.runAll();
        assert "".equals(ui.model.planNote);
        source.reach = TODAY.plusDays(2);
        cook.refresh();
        net.runAll();
        assert ui.model.strings.planCut.equals(ui.model.planNote) && "Norish shares only this week and this month of the meal plan.".equals(ui.model.planNote);
        source.reach = TODAY.plusDays(6);
        cook.refresh();
        net.runAll();
        assert "".equals(ui.model.planNote) && TODAY.equals(source.reachFrom) : source.reachFrom;
        // Norish's day is the tablet's or, as it runs by default, UTC's. At 0:30 on the first of December in Ljubljana a UTC
        // Norish is still in November, and from 1:00 on it is not.
        clock.now = ZonedDateTime.of(2026, 12, 1, 0, 30, 0, 0, ZONE).toInstant();
        cook.refresh();
        net.runAll();
        assert LocalDate.of(2026, 11, 30).equals(source.reachFrom) : source.reachFrom;
        // Until it is read again, the plan reaches as far as it did when it was read.
        clock.now = ZonedDateTime.of(2026, 12, 1, 1, 10, 0, 0, ZONE).toInstant();
        cook.home();
        assert LocalDate.of(2026, 11, 30).equals(source.reachFrom) : source.reachFrom;
        clock.now = ZonedDateTime.of(2026, 12, 1, 1, 0, 0, 0, ZONE).toInstant();
        cook.refresh();
        net.runAll();
        assert LocalDate.of(2026, 12, 1).equals(source.reachFrom) : source.reachFrom;
        cook.close();
    }

    static List<String> tabs(KsViewHeader header) {
        List<String> ids = new ArrayList<>();
        for (Map<String, Object> tab : header.tabs()) ids.add(tab.get("id") + " " + tab.get("label"));
        return ids;
    }

    /** The kiosk view shows the same state as the window, and one of them is on screen at a time. */
    static void kioskView() {
        fresh(settings());
        net.runAll();
        assert host.views.containsKey(Cook.VIEW_KEY) && host.views.size() == 1;

        // A swipe in Compass brings it: no window, the select says it is open, and the first page loads.
        ui.actions.viewShown(Collections.<String>emptyList());
        assert !host.overlays.containsKey(Cook.MAIN) && "Open".equals(host.entities.get("view")) : host.overlays;
        assert ui.model.recipesLoading && ui.model.page == Model.Page.HOME;
        net.runAll();
        assert ui.model.recipes.size() == 2;
        // A command acts in it, rather than open the window under it.
        cook.execute("openCookMode");
        cook.execute("nextStep");
        assert !host.overlays.containsKey(Cook.MAIN) : host.overlays;
        net.runAll();
        assert ui.model.page == Model.Page.RECIPE && "Pancakes".equals(ui.model.recipe.name);
        cook.startCooking();
        assert ui.model.page == Model.Page.STEP && ui.screenOn;
        // Past the gap in which the same command is an echo.
        clock.seconds(1);
        cook.execute("nextStep");
        assert ui.model.pageNumber == 2 && !host.overlays.containsKey(Cook.MAIN) : ui.model.pageNumber;

        // Swiped away: closed, the dock takes over, and the place stays.
        ui.actions.viewHidden();
        assert "Closed".equals(host.entities.get("view")) && host.overlays.containsKey(Cook.DOCK) && !ui.screenOn;
        // A step command with nothing on screen opens the window, as before.
        cook.execute("previousStep");
        assert host.overlays.containsKey(Cook.MAIN) && !host.overlays.containsKey(Cook.DOCK) && ui.model.pageNumber == 2;
        // The view comes while the window is up, from its Quick Controls tile: the window goes, and nothing else does.
        clock.seconds(1);
        ui.actions.viewShown(Collections.<String>emptyList());
        assert !host.overlays.containsKey(Cook.MAIN) && !host.overlays.containsKey(Cook.DOCK) && "Open".equals(host.entities.get("view"));
        cook.onEvent("overlay.closed", event("key", Cook.MAIN));
        assert "Open".equals(host.entities.get("view")) && ui.model.page == Model.Page.STEP && ui.screenOn;

        // Its link leads where openCookMode's does.
        cook.home();
        ui.actions.viewShown(Arrays.asList("cooking"));
        assert ui.model.page == Model.Page.STEP && ui.model.pageNumber == 2;
        // Whatever else someone typed after it counts as nothing.
        ui.actions.viewShown(Arrays.asList("meal", "1", "extra"));
        assert ui.model.page == Model.Page.STEP;

        // Close in Compass's center leaves it there, and elsewhere KS takes it away.
        ui.centerOfCompass = true;
        cook.close();
        assert ui.viewCloses == 1 && "Open".equals(host.entities.get("view"));
        ui.centerOfCompass = false;
        cook.close();
        assert ui.viewCloses == 2 && "Closed".equals(host.entities.get("view")) && host.overlays.containsKey(Cook.DOCK);
        assert ui.model.page == Model.Page.STEP : "Closing keeps the place";

        // End cooking keeps the view where the cook put it, on its first page. The dock goes as soon as the view is back.
        ui.actions.viewShown(Collections.<String>emptyList());
        assert host.overlays.isEmpty() : host.overlays;
        cook.endCooking();
        assert "Open".equals(host.entities.get("view")) && ui.model.page == Model.Page.HOME && ui.viewCloses == 2;

        // A meal from the link, and the last page: leaving the view then ends cooking, as closing the window does.
        ui.actions.viewShown(Arrays.asList("meal", "1"));
        net.runAll();
        assert ui.model.page == Model.Page.RECIPE && "Pancakes".equals(ui.model.recipe.name) && ui.model.servings == 2;
        cook.startCooking();
        cook.next();
        cook.next();
        assert ui.model.page == Model.Page.FINISH;
        ui.actions.viewHidden();
        assert ui.model.page == Model.Page.HOME && Boolean.FALSE.equals(host.entities.get("cooking"));
        // Gone twice, or gone without having come, changes nothing.
        ui.actions.viewHidden();
        assert "Closed".equals(host.entities.get("view"));
    }

    /** The header: the recipe after the view's name, Back past the first page, and two tabs while a recipe is cooked. */
    static void kioskViewHeader() {
        fresh(settings());
        net.runAll();
        assert ui.header != null && ui.header.trail().isEmpty() && !ui.header.canGoBack() && ui.header.tabs().isEmpty();
        assert ui.header.actions().size() == 1 && Cook.ACTION_TIMERS.equals(ui.header.actions().get(0).get("id")) && "Timers".equals(ui.header.actions().get(0).get("label"));
        assert Boolean.FALSE.equals(ui.header.actions().get(0).get("primary"));
        ui.actions.viewShown(Collections.<String>emptyList());
        net.runAll();
        // Only a change goes to KS.
        int headers = ui.headers;
        cook.touched();
        net.runAll();
        assert ui.headers == headers;
        assert !ui.actions.viewBack() : "On the first page KS closes the view";

        cook.openRecipe(new RecipeSource.Summary("7", "Pancakes", "", 30));
        net.runAll();
        assert "Pancakes".equals(ui.header.trail()) && ui.header.canGoBack() && ui.header.tabs().isEmpty() : ui.header.trail();
        cook.startCooking();
        assert tabs(ui.header).equals(Arrays.asList("today Today", "cooking Cooking")) && "cooking".equals(ui.header.activeTab()) : tabs(ui.header);
        ui.actions.viewTab("today");
        assert ui.model.page == Model.Page.HOME && "today".equals(ui.header.activeTab()) && !ui.header.canGoBack() && ui.header.trail().isEmpty();
        ui.actions.viewTab("cooking");
        assert ui.model.page == Model.Page.STEP && "cooking".equals(ui.header.activeTab());
        ui.actions.viewTab("nonsense");
        assert ui.model.page == Model.Page.STEP;

        // Back goes where each page's own back button goes.
        assert ui.actions.viewBack() && ui.model.page == Model.Page.RECIPE;
        assert ui.actions.viewBack() && ui.model.page == Model.Page.HOME;
        cook.resumeCooking();
        cook.next();
        cook.next();
        assert ui.model.page == Model.Page.FINISH && ui.header.canGoBack();
        assert ui.actions.viewBack() && ui.model.page == Model.Page.STEP;

        // In the panel's language, and named for the first page as it is.
        Map<String, Object> values = settings();
        values.put("language", "Slovenščina");
        values.put("showPlan", false);
        cook.configure(values);
        assert tabs(ui.header).equals(Arrays.asList("today Recepti", "cooking Kuhanje")) && "Časovniki".equals(ui.header.actions().get(0).get("label")) : tabs(ui.header);

        // KS throws at a name over 40 characters, so a longer one is cut, while it loads and after, and never inside a character.
        String whole = "Slow-cooked beef goulash with potatoes and dumplings";
        fresh(settings());
        net.runAll();
        source.recipe = named(whole);
        cook.openRecipe(new RecipeSource.Summary("7", whole, "", 30));
        assert "Slow-cooked beef goulash with potatoes…".equals(ui.header.trail()) && ui.model.recipeLoading : ui.header.trail();
        net.runAll();
        assert "Slow-cooked beef goulash with potatoes…".equals(ui.header.trail()) && whole.equals(ui.model.recipe.name) : ui.header.trail();
        String fits = "Forty characters of a name are not cut!!";
        cook.openRecipe(new RecipeSource.Summary("8", fits, "", 30));
        assert fits.length() == 40 && fits.equals(ui.header.trail()) : ui.header.trail();
        cook.openRecipe(new RecipeSource.Summary("9", "Thirty-eight characters and then this \uD83E\uDD57 salad", "", 30));
        assert "Thirty-eight characters and then this…".equals(ui.header.trail()) : ui.header.trail();
    }

    /** The recipe the tests cook, by another name. */
    static Recipe named(String name) {
        Recipe made = recipe();
        return new Recipe(made.id, name, made.description, made.image, made.servings, made.servingsText, made.workingMinutes, made.waitingMinutes, made.webUrl, made.sourceUrl, made.steps);
    }

    /** A Kiosk Satellite without plugin views: the window alone, and nothing asked of a view. */
    static void olderKioskView() {
        olderKiosk = true;
        try {
            fresh(settings());
        } finally {
            olderKiosk = false;
        }
        net.runAll();
        assert host.views.isEmpty() && ui.headers == 0;
        cook.execute("openCookMode");
        assert host.overlays.containsKey(Cook.MAIN) && "Open".equals(host.entities.get("view"));
        cook.openRecipe(new RecipeSource.Summary("7", "Pancakes", "", 30));
        net.runAll();
        cook.startCooking();
        assert ui.headers == 0 && ui.model.page == Model.Page.STEP;
    }

    /** The view comes up, as KS brings it: with no arguments, since the panel follows a link on its own. */
    static void viewComes() {
        ui.actions.viewShown(Collections.<String>emptyList());
    }

    static int recipeLists() {
        int count = 0;
        for (String call : source.calls) if (call.startsWith("recipes ")) count++;
        return count;
    }

    /** With a place in Compass the kiosk view comes, whatever asks for the panel, and what asked for it is done at once. */
    static void opensInCompass() {
        fresh(settings());
        net.runAll();
        host.slow = true;
        host.inCompass = true;
        cook.execute("openCookMode");
        // KS is asked where the view is. The panel counts as open and reads what it needs while KS brings it.
        assert host.count("getPluginViews") == 1 && host.count("openPluginView") == 0 && host.overlays.isEmpty();
        assert "Open".equals(host.entities.get("view")) && ui.model.recipesLoading;
        host.answer();
        assert host.count("openPluginView") == 1 && host.overlays.isEmpty();
        host.answer();
        // KS ends a screensaver itself when it brings a view.
        assert host.overlays.isEmpty() && host.count("stopScreensaver") == 0;
        viewComes();
        net.runAll();
        assert host.overlays.isEmpty() && "Open".equals(host.entities.get("view")) && !ui.posted(Cook.OPEN_WAIT_MS);
        assert recipeLists() == 1 && ui.model.recipes.size() == 2 : source.calls;
        // From here on commands act in it, and KS is not asked again.
        cook.execute("openCookMode");
        assert host.count("getPluginViews") == 1 && host.answers.isEmpty();
        cook.execute("closeCookMode");
        assert ui.viewCloses == 1 && "Closed".equals(host.entities.get("view")) && host.overlays.isEmpty();

        // A card's link to a meal: the recipe loads while the view comes, and is there when it does.
        clock.seconds(1);
        cook.execute("openCookMode", Arrays.asList("meal", "1"));
        assert ui.model.page == Model.Page.RECIPE && ui.model.recipeLoading;
        host.answer();
        host.answer();
        net.runAll();
        viewComes();
        assert ui.model.page == Model.Page.RECIPE && "Pancakes".equals(ui.model.recipe.name) && ui.model.servings == 2 && host.overlays.isEmpty();
        cook.startCooking();
        cook.next();
        ui.actions.viewHidden();
        assert host.overlays.keySet().equals(Collections.singleton(Cook.DOCK)) && !ui.screenOn;

        // The dock brings the step back. It stays until KS says that the view comes, and the screen is held from the touch on.
        cook.openFromDock();
        assert host.overlays.containsKey(Cook.DOCK) && ui.screenOn && ui.model.page == Model.Page.STEP;
        cook.startTimer("Sauce", 600);
        assert host.overlays.containsKey(Cook.DOCK) : "A timer in that moment does not take it either";
        host.answer();
        assert host.overlays.containsKey(Cook.DOCK);
        cook.startTimer("Rice", 700);
        assert host.overlays.containsKey(Cook.DOCK) : "KS can still refuse the view";
        host.answer();
        assert host.overlays.isEmpty();
        viewComes();
        assert host.overlays.isEmpty() && ui.model.pageNumber == 2;

        // A step command, twice, with the view closed: it comes once, and nothing moves unseen.
        ui.actions.viewHidden();
        clock.seconds(1);
        cook.execute("nextStep");
        clock.seconds(1);
        cook.execute("previousStep");
        host.answer();
        clock.seconds(1);
        cook.execute("previousStep");
        host.answer();
        viewComes();
        assert ui.model.page == Model.Page.STEP && ui.model.pageNumber == 2 && host.overlays.isEmpty();
        assert host.count("getPluginViews") == 4 && host.count("openPluginView") == 4 : host.commands;
        clock.seconds(1);
        cook.execute("previousStep");
        assert ui.model.pageNumber == 1;

        // The card of what is being cooked leads to its step, and the select opens the same view.
        cook.home();
        ui.actions.viewHidden();
        cook.execute("openCookMode", Arrays.asList("cooking"));
        host.answer();
        host.answer();
        viewComes();
        assert ui.model.page == Model.Page.STEP && host.overlays.isEmpty();
        ui.actions.viewHidden();
        cook.onEvent("select.view", event("option", "Open"));
        host.answer();
        host.answer();
        viewComes();
        assert "Open".equals(host.entities.get("view")) && host.overlays.isEmpty();

        // Cook today's meal with a plan read long ago: the plan comes before the view does, and the meal is there with it.
        fresh(settings());
        net.runAll();
        host.slow = true;
        host.inCompass = true;
        clock.minutes(6);
        int plans = planCalls();
        cook.execute("cookToday");
        host.answer();
        net.runAll();
        host.answer();
        viewComes();
        assert planCalls() == plans + 1 && ui.model.page == Model.Page.RECIPE && "Pancakes".equals(ui.model.recipe.name) && host.overlays.isEmpty();

        // A swipe can be there before KS answers. Then nothing more is asked of KS.
        ui.actions.viewHidden();
        cook.execute("openCookMode");
        viewComes();
        int asked = host.commands.size();
        host.answer();
        assert host.commands.size() == asked && host.overlays.isEmpty() && !ui.posted(Cook.OPEN_WAIT_MS);
    }

    /** Without a place in Compass, or where KS does not bring the view, the window opens as it always has. */
    static void opensTheWindow() {
        // No place, or a side this user may not go to. KS says nothing when that changes, so it is asked each time.
        fresh(settings());
        net.runAll();
        host.slow = true;
        cook.execute("openCookMode");
        assert host.overlays.isEmpty();
        host.answer();
        assert host.overlays.containsKey(Cook.MAIN) && host.count("openPluginView") == 0 && host.count("stopScreensaver") == 1;
        net.runAll();
        assert recipeLists() == 1 && !ui.posted(Cook.OPEN_WAIT_MS);
        // The view gets a place while the window is up: the window keeps the commands, and the next opening finds the view.
        host.inCompass = true;
        cook.execute("openCookMode");
        assert host.answers.isEmpty() && host.overlays.containsKey(Cook.MAIN);
        cook.close();
        cook.execute("openCookMode");
        host.answer();
        host.answer();
        assert host.overlays.isEmpty() && host.count("openPluginView") == 1;
        viewComes();
        ui.actions.viewHidden();
        host.inCompass = false;
        cook.execute("openCookMode");
        host.answer();
        assert host.overlays.containsKey(Cook.MAIN) && host.count("openPluginView") == 1;

        // A Kiosk Satellite with views that does not say where they are.
        fresh(settings());
        host.inCompass = null;
        cook.execute("openCookMode");
        assert host.overlays.containsKey(Cook.MAIN) && host.count("openPluginView") == 0;

        // KS knows a place but does not bring the view, as in Lockdown Mode.
        fresh(settings());
        net.runAll();
        host.slow = true;
        host.inCompass = true;
        host.viewRefused = "Lockdown Mode is active";
        cook.execute("openCookMode", Arrays.asList("meal", "1"));
        host.answer();
        assert host.overlays.isEmpty();
        host.answer();
        net.runAll();
        assert host.overlays.containsKey(Cook.MAIN) && ui.model.page == Model.Page.RECIPE && "Pancakes".equals(ui.model.recipe.name);
        assert !host.statusError && !ui.posted(Cook.OPEN_WAIT_MS) : "The window is no trouble to tell of";

        // Too many commands at once, at either question.
        fresh(settings());
        host.inCompass = true;
        host.refuse = true;
        cook.execute("openCookMode");
        assert host.overlays.containsKey(Cook.MAIN) && host.answers.isEmpty();
        fresh(settings());
        host.slow = true;
        host.inCompass = true;
        cook.execute("openCookMode");
        host.refuse = true;
        host.answer();
        assert host.overlays.containsKey(Cook.MAIN) && host.count("openPluginView") == 0;

        // No answer in time, and no view in time. What comes later changes nothing, except the view itself, which takes the window's place.
        fresh(settings());
        net.runAll();
        host.slow = true;
        host.inCompass = true;
        cook.execute("openCookMode");
        ui.run(Cook.OPEN_WAIT_MS);
        assert host.overlays.containsKey(Cook.MAIN);
        host.answer();
        assert host.count("openPluginView") == 0 && host.overlays.containsKey(Cook.MAIN);
        cook.close();
        cook.execute("openCookMode");
        host.answer();
        host.answer();
        assert host.overlays.isEmpty() && "Open".equals(host.entities.get("view"));
        ui.run(Cook.OPEN_WAIT_MS);
        assert host.overlays.containsKey(Cook.MAIN) && "Open".equals(host.entities.get("view"));
        viewComes();
        assert host.overlays.isEmpty() && "Open".equals(host.entities.get("view"));

        // KS refuses the window once it has said that the view has no place: the dock is still there, the plugin's page says
        // why nothing opened, and the next try opens.
        fresh(settings());
        cooking();
        cook.close();
        host.slow = true;
        host.refuseOverlays = true;
        cook.openFromDock();
        assert "Open".equals(host.entities.get("view")) && ui.screenOn;
        host.answer();
        assert host.overlays.keySet().equals(Collections.singleton(Cook.DOCK)) && "Closed".equals(host.entities.get("view")) && !ui.screenOn;
        assert host.statusError && host.status.contains("Too many overlays") : host.status;
        host.refuseOverlays = false;
        cook.openFromDock();
        host.answer();
        assert host.overlays.keySet().equals(Collections.singleton(Cook.MAIN)) && ui.model.page == Model.Page.STEP;
    }

    /** Closed, asked again or stopped while KS is still bringing the panel. */
    static void closedOnItsWay() {
        // Closed before KS has said where: nothing opens.
        fresh(settings());
        net.runAll();
        host.slow = true;
        host.inCompass = true;
        cook.execute("openCookMode");
        cook.execute("closeCookMode");
        assert "Closed".equals(host.entities.get("view")) && !ui.posted(Cook.OPEN_WAIT_MS);
        host.answer();
        assert host.overlays.isEmpty() && host.count("openPluginView") == 0;

        // An answer to an opening that was taken back is not the next one's, whose own comes right after it.
        host.inCompass = false;
        cook.execute("openCookMode");
        Runnable earlier = host.answers.remove(0);
        cook.execute("closeCookMode");
        host.inCompass = true;
        cook.execute("openCookMode");
        earlier.run();
        assert host.overlays.isEmpty() : "The view has its place since";
        host.viewRefused = "Plugin view is not available";
        host.answer();
        assert host.count("openPluginView") == 1;
        host.viewRefused = null;
        ui.run(Cook.OPEN_WAIT_MS);
        assert host.overlays.containsKey(Cook.MAIN);
        cook.close();
        earlier = host.answers.remove(0);
        cook.execute("openCookMode");
        host.answer();
        assert host.count("openPluginView") == 2;
        earlier.run();
        assert host.overlays.isEmpty() : "The first view did not come, and this one still can";
        host.answer();
        viewComes();
        assert "Open".equals(host.entities.get("view")) && host.overlays.isEmpty() && ui.viewCloses == 0;
        ui.actions.viewHidden();

        // Closed when the view is already coming: it goes as soon as it is here.
        cook.execute("openCookMode");
        host.answer();
        cook.onEvent("select.view", event("option", "Closed"));
        assert "Closed".equals(host.entities.get("view")) && ui.viewCloses == 0;
        host.answer();
        viewComes();
        assert ui.viewCloses == 1 && "Closed".equals(host.entities.get("view")) && host.overlays.isEmpty();
        // Only that one. The next is the cook's own swipe.
        viewComes();
        assert ui.viewCloses == 1 && "Open".equals(host.entities.get("view"));
        ui.actions.viewHidden();

        // Closed, and wanted again before it came: the same view stays, and it was asked for once.
        int opened = host.count("openPluginView"), asked = host.count("getPluginViews");
        cook.execute("openCookMode");
        host.answer();
        cook.execute("closeCookMode");
        cook.execute("openCookMode");
        assert host.count("openPluginView") == opened + 1 && host.count("getPluginViews") == asked + 1 : host.commands;
        host.answer();
        viewComes();
        assert ui.viewCloses == 1 && "Open".equals(host.entities.get("view")) && host.overlays.isEmpty();
        ui.actions.viewHidden();

        // Closed, and then a link of the kiosk's own leads to a page of the view: that one stays, also when the first comes after it.
        cook.execute("openCookMode");
        host.answer();
        cook.execute("closeCookMode");
        ui.actions.viewShown(Arrays.asList("meal", "1"));
        assert ui.viewCloses == 1 && "Open".equals(host.entities.get("view")) && ui.model.page == Model.Page.RECIPE;
        host.answer();
        viewComes();
        assert ui.viewCloses == 1 && "Open".equals(host.entities.get("view")) && ui.model.page == Model.Page.RECIPE;
        cook.home();
        ui.actions.viewHidden();

        // Closed, and it never came: a swipe later on is not mistaken for it, and no window opens.
        cook.execute("openCookMode");
        host.answer();
        cook.execute("closeCookMode");
        ui.run(Cook.OPEN_WAIT_MS);
        assert host.overlays.isEmpty() && "Closed".equals(host.entities.get("view"));
        viewComes();
        assert ui.viewCloses == 1 && "Open".equals(host.entities.get("view"));
        ui.actions.viewHidden();
        host.answer();
        // Nor after KS has said that it does not come.
        host.viewRefused = "Plugin view is not available";
        cook.execute("openCookMode");
        host.answer();
        cook.execute("closeCookMode");
        host.answer();
        assert host.overlays.isEmpty() && !ui.posted(Cook.OPEN_WAIT_MS);
        viewComes();
        assert ui.viewCloses == 1 && "Open".equals(host.entities.get("view"));
        ui.actions.viewHidden();
        host.viewRefused = null;

        // Toggle pressed again by someone who saw nothing yet: the view still comes.
        clock.seconds(1);
        cook.execute("toggleCookMode");
        host.answer();
        clock.seconds(1);
        cook.execute("toggleCookMode");
        host.answer();
        viewComes();
        assert "Open".equals(host.entities.get("view")) && ui.viewCloses == 1;
        clock.seconds(1);
        cook.execute("toggleCookMode");
        assert "Closed".equals(host.entities.get("view")) && ui.viewCloses == 2;

        // In Compass's center the view stays when it is closed on its way, and then it is on screen.
        ui.centerOfCompass = true;
        cook.execute("openCookMode");
        host.answer();
        cook.execute("closeCookMode");
        host.answer();
        viewComes();
        assert ui.viewCloses == 3 && "Open".equals(host.entities.get("view"));

        // Cooking ends while the panel is on its way back: it stays closed, the window as well as the view.
        fresh(settings());
        cooking();
        cook.close();
        host.slow = true;
        cook.openFromDock();
        cook.execute("endCooking");
        host.answer();
        assert host.overlays.isEmpty() && "Closed".equals(host.entities.get("view")) && !ui.screenOn;
        fresh(settings());
        cooking();
        cook.close();
        host.slow = true;
        host.inCompass = true;
        cook.openFromDock();
        host.answer();
        cook.execute("endCooking");
        host.answer();
        viewComes();
        assert ui.viewCloses == 1 && host.overlays.isEmpty() && "Closed".equals(host.entities.get("view")) && !ui.screenOn;

        // The session ends in between: nothing is left to run, and KS's last answers open nothing.
        fresh(settings());
        host.slow = true;
        host.inCompass = true;
        cook.execute("openCookMode");
        cook.stop();
        assert !ui.posted(Cook.OPEN_WAIT_MS);
        host.answer();
        assert host.overlays.isEmpty() && host.count("openPluginView") == 0;
    }

    static void startAndHome() {
        fresh(settings());
        // Start: entities exist, the screensaver and the stop word are followed, the plan is read for the home page.
        assert "Closed".equals(host.entities.get("view")) && Boolean.FALSE.equals(host.entities.get("cooking"));
        assert host.subscriptions.containsAll(Arrays.asList("screensaver.state", "screensaver.countdown", "stopword.detected"));
        net.runAll();
        assert source.calls.contains("plan 2026-11-01 2026-11-07") : source.calls;
        assert "Lunch: Pancakes; Lunch: Leftovers".equals(host.entities.get("today_meals")) : host.entities.get("today_meals");
        assert host.status.startsWith("Connected. 2 meals planned today. Read at 11:00") && !host.statusError : host.status;
        // Just after midnight today moves on with the plan in hand, for Home Assistant and the plugin's page too, with no read.
        int reads = source.calls.size();
        clock.now = ZonedDateTime.of(2026, 11, 2, 0, 0, 5, 0, ZONE).toInstant();
        ui.run(13 * 3_600_000L + 5_000L);
        assert "".equals(host.entities.get("today_meals")) && source.calls.size() == reads : host.entities.get("today_meals") + " " + source.calls;
        assert host.status.startsWith("Connected. 0 meals planned today. Read at 11:00") : host.status;
        assert ui.posted(24 * 3_600_000L) : ui.tasks.values();
        clock.now = ZonedDateTime.of(2026, 11, 1, 11, 0, 0, 0, ZONE).toInstant();
        ui.run(24 * 3_600_000L);
        assert "Lunch: Pancakes; Lunch: Leftovers".equals(host.entities.get("today_meals")) : host.entities.get("today_meals");

        // Opening: full screen, the screensaver goes, the select follows and the recipe list loads.
        cook.execute("openCookMode");
        OverlaySpec main = host.overlays.get(Cook.MAIN);
        assert main.width() == OverlaySpec.FILL && main.height() == OverlaySpec.FILL && main.closeOnBack() && !main.onTop();
        assert host.count("stopScreensaver") == 1 && "Open".equals(host.entities.get("view"));
        assert ui.model.recipesLoading && ui.model.page == Model.Page.HOME;
        net.runAll();
        assert ui.model.recipes.size() == 2 && ui.model.recipesMore && !ui.model.recipesLoading;
        assert ui.model.days.size() == 1 && ui.model.days.get(0).meals.size() == 2 && "Today".equals(ui.model.days.get(0).label);
        assert "Sunday, November 1".equals(ui.model.date) : ui.model.date;
        // A plan read a moment ago is not read again.
        int plans = planCalls();
        cook.close();
        cook.execute("openCookMode");
        net.runAll();
        assert planCalls() == plans;
        clock.minutes(6);
        cook.close();
        cook.execute("toggleCookMode");
        net.runAll();
        assert planCalls() == plans + 1;

        // Search and order reload the list, and paging appends without doubles.
        cook.search(" soup ");
        net.runAll();
        assert source.calls.contains("recipes soup NAME 1") && "soup".equals(ui.model.query);
        cook.showOrder(RecipeSource.Order.RECENT);
        net.runAll();
        assert source.calls.contains("recipes soup RECENT 1");
        cook.loadMore();
        net.runAll();
        assert source.calls.contains("recipes soup RECENT 2") && ui.model.recipes.size() == 2 && !ui.model.recipesMore;

        // Back closes the view and says so. The select opens and closes it. The screensaver closes the home page.
        cook.onEvent("overlay.closed", event("key", Cook.MAIN));
        assert "Closed".equals(host.entities.get("view"));
        cook.onEvent("select.view", event("option", "Open"));
        assert "Open".equals(host.entities.get("view")) && host.overlays.containsKey(Cook.MAIN);
        cook.onEvent("ks.screensaver.state", event("active", true));
        assert !host.overlays.containsKey(Cook.MAIN) && "Closed".equals(host.entities.get("view"));
        cook.onEvent("ks.screensaver.state", event("active", false));
        boolean refused = false;
        try {
            cook.onEvent("select.view", event("option", "Half"));
        } catch (IllegalArgumentException expected) {
            refused = true;
        }
        assert refused;

        // Test connection reports through the run, off the callback's thread.
        cook.onEvent("settings.button", new HashMap<String, Object>() {{ put("id", "testConnection"); put("run", "r1"); }});
        assert host.setup.isEmpty();
        net.runAll();
        assert host.setup.equals(Arrays.asList("r1 running Connecting to http://tandoor.local:8080", "r1 success Connected to Tandoor 2.7.2, 2 recipes.")) : host.setup;
        // It asks the running source for a twin that knows what it has learned, and makes a new one only when there is none.
        assert source.calls.contains("twin");
        // The twin's own answer is the one reported, and no new source is made.
        Source twin = new Source();
        twin.fail = new RecipeSource.SourceException(RecipeSource.SourceException.Kind.LIMIT, "The plugin waits 42 minutes before it uses this API key again.");
        source.twinSource = twin;
        int made = created;
        cook.onEvent("settings.button", new HashMap<String, Object>() {{ put("id", "testConnection"); put("run", "r2"); }});
        net.runAll();
        assert host.setup.contains("r2 error The plugin waits 42 minutes before it uses this API key again.") && twin.calls.contains("probe") && created == made : host.setup;
        source.twinSource = null;
        cook.stop();
        assert ui.shutdown && source.calls.contains("cancel");
    }

    static String last(List<String> calls) {
        return calls.get(calls.size() - 1);
    }

    /** A list that does not come: what was on show, and how the first page gets it after all. */
    static void missingList() {
        RecipeSource.Cookbook sunday = new RecipeSource.Cookbook("b1", "Sunday");
        fresh(settings());
        source.books = new ArrayList<>(Collections.singletonList(sunday));
        cook.execute("openCookMode");
        net.runAll();
        // The next page that does not come, and the same list read again in vain, leave what is on show, and its next page is still the next.
        int shown = ui.model.recipes.size();
        source.fail = down();
        for (boolean again : new boolean[] {false, true}) {
            if (again) cook.refresh();
            else cook.loadMore();
            net.runAll();
            assert Strings.ENGLISH.problemNetwork.equals(ui.model.banner) && ui.model.recipes.size() == shown && ui.model.recipesMore : again;
        }
        source.fail = null;
        cook.loadMore();
        net.runAll();
        assert last(source.calls).startsWith("recipes") && last(source.calls).endsWith(" 2") : source.calls;

        // Another list does not come while the cook is in a recipe, and nothing is said of it there. Whichever way back to
        // the first page asks for it again, in the kiosk view too, which End cooking leaves open.
        for (int way = 0; way < 3; way++) {
            if (way == 2) {
                cook.close();
                ui.actions.viewShown(Collections.<String>emptyList());
            }
            RecipeSource.Summary first = loseList(sunday);
            if (way == 0) cook.home();
            else if (way == 1) cook.backToPlan();
            else cook.endCooking();
            assert ui.model.page == Model.Page.HOME && ui.model.recipesLoading : way;
            net.runAll();
            assert "recipes  NAME 1 in b1".equals(last(source.calls)) && ui.model.recipes.size() == 1 && ui.model.banner == null : source.calls;
            // One that is there is not read again.
            cook.openRecipe(first);
            net.runAll();
            cook.home();
            assert net.queue.isEmpty();
        }

        // With nobody to see it, it waits until the panel opens, also when End cooking is what closes the panel.
        for (boolean open : new boolean[] {false, true}) {
            fresh(settings());
            source.books = new ArrayList<>(Collections.singletonList(sunday));
            net.runAll();
            if (open) {
                cook.execute("openCookMode");
                net.runAll();
                loseList(sunday);
            }
            cook.execute("endCooking");
            assert net.queue.isEmpty() && ui.model.page == Model.Page.HOME : open;
            cook.execute("openCookMode");
            assert ui.model.recipesLoading;
        }
        // On its way, it is not asked for twice.
        int waiting = net.queue.size();
        cook.home();
        assert net.queue.size() == waiting;
    }

    /** The recipes of a cookbook do not come while the cook is in a recipe out of the list before, which is what this returns. */
    static RecipeSource.Summary loseList(RecipeSource.Cookbook book) {
        cook.showOrder(RecipeSource.Order.RECENT);
        net.runAll();
        RecipeSource.Summary first = ui.model.recipes.get(0);
        cook.showCookbook(book);
        Runnable list = net.queue.remove(0);
        cook.openRecipe(first);
        net.runAll();
        source.fail = down();
        list.run();
        source.fail = null;
        assert ui.model.page == Model.Page.RECIPE && ui.model.banner == null;
        return first;
    }

    /** The app's cookbooks over the list: one chosen at a time, and none that the app no longer has. */
    static void cookbooks() {
        RecipeSource.Cookbook sunday = new RecipeSource.Cookbook("b1", "Sunday");
        RecipeSource.Cookbook quick = new RecipeSource.Cookbook("b2", "Quick");
        fresh(settings());
        source.books = new ArrayList<>(Arrays.asList(sunday, quick));
        net.runAll();
        assert source.bookReads == 0 : "They are for the panel, which has not opened";
        cook.execute("openCookMode");
        assert ui.model.cookbooks.isEmpty();
        net.runAll();
        assert source.bookReads == 1 && ui.model.cookbooks.equals(Arrays.asList(sunday, quick)) && ui.model.cookbook.isEmpty() : ui.model.cookbooks;

        // One of them lists what is in it by name, also after the recent ones, and more of it is more of the same.
        cook.showOrder(RecipeSource.Order.RECENT);
        cook.showCookbook(sunday);
        assert "b1".equals(ui.model.cookbook) && ui.model.order == RecipeSource.Order.NAME && ui.model.recipesLoading;
        net.runAll();
        assert "recipes  NAME 1 in b1".equals(last(source.calls)) && ui.model.recipes.size() == 1 : source.calls;
        // The one that is chosen asks nothing again.
        int calls = source.calls.size();
        cook.showCookbook(sunday);
        assert net.queue.isEmpty() && source.calls.size() == calls;
        // A search looks inside it, and so does the next one, and what was sought is still sought in another.
        cook.search("soup");
        net.runAll();
        assert "recipes soup NAME 1 in b1".equals(last(source.calls)) && "b1".equals(ui.model.cookbook) : source.calls;
        cook.showCookbook(quick);
        net.runAll();
        assert "recipes soup NAME 1 in b2".equals(last(source.calls)) : source.calls;
        // All of them, by name or the recent ones, are the way out.
        cook.showOrder(RecipeSource.Order.NAME);
        net.runAll();
        assert "recipes soup NAME 1".equals(last(source.calls)) && ui.model.cookbook.isEmpty() && ui.model.recipes.size() == 2 : source.calls;
        cook.showCookbook(quick);
        cook.showOrder(RecipeSource.Order.RECENT);
        net.runAll();
        assert "recipes soup RECENT 1".equals(last(source.calls)) && ui.model.cookbook.isEmpty() : source.calls;
        // The answer that comes late, of the cookbook just left, is not shown as what is chosen now.
        cook.showCookbook(sunday);
        cook.showOrder(RecipeSource.Order.NAME);
        net.runAll();
        assert ui.model.recipes.size() == 2 && ui.model.cookbook.isEmpty();
        // A note of the plan is looked for among all recipes, whatever is chosen.
        cook.showCookbook(sunday);
        cook.openPlanned(ui.model.days.get(0).meals.get(1));
        net.runAll();
        assert "recipes Leftovers NAME 1".equals(last(source.calls)) && ui.model.cookbook.isEmpty() : source.calls;
        cook.search("");
        net.runAll();

        // Opened again soon they are not read again. Later they are, and new ones show.
        cook.close();
        clock.seconds(10);
        cook.execute("openCookMode");
        net.runAll();
        assert source.bookReads == 1;
        RecipeSource.Cookbook winter = new RecipeSource.Cookbook("b3", "Winter");
        source.books = new ArrayList<>(Arrays.asList(quick, winter));
        cook.showCookbook(quick);
        net.runAll();
        cook.close();
        clock.minutes(6);
        cook.execute("openCookMode");
        net.runAll();
        assert source.bookReads == 2 && ui.model.cookbooks.equals(Arrays.asList(quick, winter)) && "b2".equals(ui.model.cookbook) : ui.model.cookbooks;
        // The same ones again are the same list, so nothing on the page is made anew.
        List<RecipeSource.Cookbook> shown = ui.model.cookbooks;
        cook.refresh();
        net.runAll();
        assert source.bookReads == 3 && ui.model.cookbooks == shown;

        // The chosen one was deleted: its list is refused, so it is every recipe again, and the others are read.
        source.books = new ArrayList<>(Collections.singletonList(winter));
        cook.search("stew");
        net.runAll();
        assert "recipes stew NAME 1".equals(last(source.calls)) && ui.model.cookbook.isEmpty() && ui.model.banner == null : source.calls;
        assert source.bookReads == 4 && ui.model.cookbooks.equals(Collections.singletonList(winter)) && ui.model.recipes.size() == 2;
        // Or it is missing from those read again, which is the same.
        cook.showCookbook(winter);
        net.runAll();
        source.books = new ArrayList<>(Collections.singletonList(sunday));
        cook.close();
        clock.minutes(6);
        cook.execute("openCookMode");
        net.runAll();
        assert "recipes stew NAME 1".equals(last(source.calls)) && ui.model.cookbook.isEmpty() && ui.model.recipes.size() == 2 : source.calls;

        // The list that does not come says why, and stays the chosen cookbook's. What was on show is no answer to it, and
        // the next page of the one would go under the other. The cookbooks that do not come say nothing.
        assert ui.model.recipesMore;
        source.fail = down();
        cook.showCookbook(sunday);
        net.runAll();
        assert Strings.ENGLISH.problemNetwork.equals(ui.model.banner) && "b1".equals(ui.model.cookbook) && ui.model.recipes.isEmpty() && !ui.model.recipesMore;
        cook.loadMore();
        assert net.queue.isEmpty();
        source.fail = null;
        cook.refresh();
        net.runAll();
        assert ui.model.banner == null && "recipes stew NAME 1 in b1".equals(last(source.calls)) : source.calls;
        source.bug = new IllegalStateException("not JSON");
        cook.refresh();
        net.runAll();
        assert ui.model.banner == null && ui.model.cookbooks.equals(Collections.singletonList(sunday)) && !host.statusError : host.status;
        source.bug = null;

        // On another server they are that one's.
        Map<String, Object> other = settings();
        other.put("serverUrl", "http://other.local:8080/");
        source.books = new ArrayList<>(Collections.singletonList(quick));
        cook.configure(other);
        assert ui.model.cookbooks.isEmpty() && ui.model.cookbook.isEmpty();
        net.runAll();
        assert ui.model.cookbooks.equals(Collections.singletonList(quick)) && "recipes stew NAME 1".equals(last(source.calls)) : source.calls;
        cook.close();
        cook.stop();
    }

    static int planCalls() {
        int count = 0;
        for (String call : source.calls) if (call.startsWith("plan ")) count++;
        return count;
    }

    static void cookingFlow() {
        fresh(settings());
        net.runAll();
        cook.execute("openCookMode");
        net.runAll();
        // A planned meal opens at the planned servings, its name showing while it loads.
        RecipeSource.Planned planned = ui.model.days.get(0).meals.get(0);
        cook.openPlanned(planned);
        assert ui.model.page == Model.Page.RECIPE && ui.model.recipe == null && "Pancakes".equals(ui.model.recipeName) && ui.model.recipeLoading;
        net.runAll();
        assert ui.model.recipe != null && ui.model.servings == 2 && ui.model.factor == 0.5 && !ui.model.recipeLoading;
        assert source.calls.contains("recipe 7") && source.calls.contains("viewed 7");
        assert ui.model.ingredients.size() == 2 && "100 g flour, sifted".equals(ui.model.ingredients.get(0).line(ui.model.factor, Language.ENGLISH));
        assert ui.model.resumeAt == 0 && ui.model.pageCount == 2;

        // The same recipe planned for another meal at other servings takes those while it is only looked at, with no new read.
        int reads = source.calls.size();
        cook.openPlanned(new RecipeSource.Planned("p2", TODAY, "Dinner", 18 * 60, 0, "7", "Pancakes", "", 6, "", 30));
        assert ui.model.servings == 6 && ui.model.recipe != null && source.calls.size() == reads : ui.model.servings;
        cook.openPlanned(planned);
        assert ui.model.servings == 2 && source.calls.size() == reads;
        // One from the list keeps what is chosen.
        cook.openRecipe(new RecipeSource.Summary("7", "Pancakes", "", 30));
        assert ui.model.servings == 2;

        // Servings step by one, by a half below two, and stop at a half.
        cook.changeServings(1);
        assert ui.model.servings == 3 : ui.model.servings;
        cook.changeServings(-1);
        cook.changeServings(-1);
        assert ui.model.servings == 1.5 : ui.model.servings;
        cook.changeServings(-1);
        cook.changeServings(-1);
        assert ui.model.servings == 0.5;
        cook.changeServings(-1);
        assert ui.model.servings == 0.5;
        cook.changeServings(1);
        cook.changeServings(1);
        cook.changeServings(1);
        assert ui.model.servings == 2 : ui.model.servings;

        // Ticks stay until the recipe goes.
        Recipe.Ingredient flour = ui.model.ingredients.get(0);
        cook.toggle(flour);
        assert ui.model.checked.contains(flour);

        // Start cooking: the page, the trigger, the hold, the entities and the projection.
        long version = ui.model.pageVersion;
        cook.startCooking();
        assert ui.model.page == Model.Page.STEP && ui.model.pageVersion > version && cook.cooking();
        assert host.triggers.contains("cookingStarted") && Boolean.TRUE.equals(host.entities.get("cooking")) && "Pancakes".equals(host.entities.get("recipe"));
        assert ui.posted(Awake.BEAT_MS) && ui.posted(90 * 60_000L);
        assert ui.model.pageNumber == 1 && "Dough".equals(ui.model.stepTitle) && ui.model.resumeAt == 1;
        assert ui.model.stepIngredients.size() == 2 && ui.model.checked.contains(flour);
        assert "Ready around 11:30".equals(ui.model.readyAround) : ui.model.readyAround;
        assert ui.model.ownTimer == null && ui.model.runs.size() == 3 && ui.model.runs.get(1).seconds == 300 && "100".equals(ui.model.runs.get(0).text.replaceAll("\\D", ""));
        assert "".equals(ui.model.previousPeek) && "Bake.".equals(ui.model.nextPeek);
        assert ((String) host.entities.get("step")).startsWith("1/2: Mix 100 g flour") : host.entities.get("step");

        // Next: the step's own time shows as a chip because the text does not name it.
        cook.next();
        assert ui.model.pageNumber == 2 && ui.model.ownTimer.seconds == 1500 && ui.model.stepIngredients.isEmpty();
        assert ui.model.previousPeek.startsWith("Mix 100 g flour") && "".equals(ui.model.nextPeek);
        // Leaving for the home page keeps the session, and the same recipe comes back where it was.
        cook.home();
        assert ui.model.page == Model.Page.HOME && ui.model.resumeAt == 2 && ui.model.recipe != null;
        cook.resumeCooking();
        assert ui.model.page == Model.Page.STEP && ui.model.pageNumber == 2;
        cook.home();
        cook.openPlanned(planned);
        assert ui.model.page == Model.Page.STEP && ui.model.pageNumber == 2 && !source.calls.get(source.calls.size() - 1).equals("recipe 7 again");

        // The last Next finishes. Ask offers the log, which goes once and in the servings cooked.
        cook.next();
        assert ui.model.page == Model.Page.FINISH && ui.model.canLogCooked && !ui.model.logged;
        cook.previous();
        assert ui.model.page == Model.Page.STEP;
        cook.next();
        cook.logCooked();
        cook.logCooked();
        net.runAll();
        assert ui.model.logged && !ui.model.canLogCooked && source.calls.contains("cooked 7 2.0");
        int logs = 0;
        for (String call : source.calls) if (call.startsWith("cooked")) logs++;
        assert logs == 1;
        // End cooking closes the view, lets go of the screen and forgets the recipe.
        cook.endCooking();
        assert !cook.cooking() && !host.overlays.containsKey(Cook.MAIN) && !ui.posted(Awake.BEAT_MS);
        assert host.triggers.contains("cookingFinished") && Boolean.FALSE.equals(host.entities.get("cooking")) && "".equals(host.entities.get("recipe"));
        assert ui.model.page == Model.Page.HOME && ui.model.recipe == null && ui.model.resumeAt == 0;

        // Always logs when the last step is done. Never neither logs nor tells the recipe was viewed.
        Map<String, Object> always = settings();
        always.put("markCooked", "Always");
        fresh(always);
        net.runAll();
        cook.execute("openCookMode");
        cook.openRecipe(new RecipeSource.Summary("7", "Pancakes", "", 30));
        net.runAll();
        assert ui.model.servings == 4 : "A recipe from the list opens at its own servings";
        cook.startCooking();
        cook.next();
        cook.next();
        net.runAll();
        assert source.calls.contains("cooked 7 4.0") && !ui.model.canLogCooked;
        Map<String, Object> never = settings();
        never.put("markCooked", "Never");
        fresh(never);
        net.runAll();
        cook.execute("openCookMode");
        cook.openRecipe(new RecipeSource.Summary("7", "Pancakes", "", 30));
        net.runAll();
        assert !source.calls.contains("viewed 7");

        // A long imported step becomes one page per paragraph, and the page count does not move with the servings.
        StringBuilder long1 = new StringBuilder();
        for (int i = 0; i < 3; i++) long1.append("<p>Paragraph ").append(i).append(" with ").append(new String(new char[120]).replace('\0', 'x')).append(" <scalable-number v-bind:number=\"100\"></scalable-number> g.</p>\n");
        Recipe.Step big = new Recipe.Step("", long1.toString(), Recipe.Format.TANDOOR_HTML, Collections.<Recipe.Ingredient>emptyList(), 0);
        Recipe imported = new Recipe("9", "Imported", "", "", 4, "", 0, 0, "", "", Collections.singletonList(big));
        List<Pages.Page> pages = Pages.of(imported, true);
        assert pages.size() == 3 && pages.get(2).part == 2 && pages.get(2).parts == 3;
        assert Pages.of(imported, false).size() == 1;
        assert Pages.text(imported, pages.get(1), 0.5, false).startsWith("Paragraph 1") && Pages.text(imported, pages.get(1), 0.5, false).endsWith("50 g.");
        assert Pages.parts("Short.\n\nSteps stay whole.").size() == 1;
    }

    static void timers() {
        fresh(settings());
        net.runAll();
        cook.execute("openCookMode");
        cook.openRecipe(new RecipeSource.Summary("7", "Pancakes", "", 30));
        net.runAll();
        cook.startCooking();

        // A chip starts a timer named after its step. Its due time is posted, the entities follow.
        int renders = ui.renders;
        long version = ui.model.pageVersion;
        cook.startTimer("5 min", 300);
        assert ui.posted(Cook.DUE_CHECK_MS) && ui.renders > renders && ui.model.pageVersion == version : "A timer must not rebuild the page under a finger";
        // One press that landed twice is one timer: the step's timer starts once, and the view can show how it is doing.
        assert !cook.stepTimer("5 min", 300);
        List<Timers.Timer> list = cook.timers();
        assert list.size() == 1 && "Step 1 · 5 min".equals(list.get(0).label) && "7".equals(list.get(0).recipe) && list.get(0).step == 0;
        assert Double.valueOf(1).equals(host.entities.get("timers"));
        assert "Step 1 · 5 min 11:05".equals(nextTimer(11, 5)) : host.entities.get("next_timer");

        // Pause drops the due time, resume brings it back.
        int id = list.get(0).id;
        cook.pauseTimer(id);
        assert !ui.posted(Cook.DUE_CHECK_MS);
        clock.minutes(1);
        cook.resumeTimer(id);
        assert ui.posted(Cook.DUE_CHECK_MS);
        cook.addToTimer(id, 60);
        // Looking early changes nothing, not even the view.
        clock.minutes(1);
        int looked = ui.renders;
        ui.run(Cook.DUE_CHECK_MS);
        assert !ui.alarm && ui.renders == looked && ui.posted(Cook.DUE_CHECK_MS);
        clock.minutes(5);

        // It rings: sound, the screen, the trigger and the entity. The screensaver goes if it is up.
        int stops = host.count("stopScreensaver");
        ui.run(Cook.DUE_CHECK_MS);
        assert ui.alarm && host.count("stopScreensaver") == stops + 1 && host.triggers.contains("timerDone") && Boolean.TRUE.equals(host.entities.get("timer_ringing"));
        assert cook.timers().get(0).state == Timers.State.RINGING;
        cook.stopAlarm();
        assert !ui.alarm && cook.timers().isEmpty() && Boolean.FALSE.equals(host.entities.get("timer_ringing"));

        // KS's stop word only silences a ringing timer the first time, so a false alarm cannot wipe what ended. The second takes it away.
        cook.startTimer("1 min", 60);
        clock.minutes(1);
        ui.run(Cook.DUE_CHECK_MS);
        assert ui.alarm;
        int silences = ui.silences;
        cook.onEvent("ks.stopword.detected", new HashMap<String, Object>());
        assert !ui.alarm && ui.silences == silences + 1 && cook.timers().get(0).state == Timers.State.RINGING;
        assert Boolean.TRUE.equals(host.entities.get("timer_ringing"));
        cook.onEvent("ks.stopword.detected", new HashMap<String, Object>());
        assert cook.timers().isEmpty() && Boolean.FALSE.equals(host.entities.get("timer_ringing"));

        // With the view closed, the dock shows over everything with the recipe and its timers.
        cook.startTimer("2 min", 120);
        cook.close();
        OverlaySpec dock = host.overlays.get(Cook.DOCK);
        assert dock != null && dock.onTop() && !dock.closeOnBack() && "top-right".equals(dock.anchor());
        assert "Pancakes · 1/2".equals(ui.dock) : ui.dock;
        // A timer ringing with the view closed holds the screen until it stops.
        clock.minutes(2);
        assert !ui.posted(Awake.BEAT_MS);
        ui.run(Cook.DUE_CHECK_MS);
        assert ui.posted(Awake.BEAT_MS);
        cook.stopAlarm();
        assert !ui.posted(Awake.BEAT_MS);
        // The dock stays while cooking goes on. Reopening hides it and keeps the page.
        assert host.overlays.containsKey(Cook.DOCK);
        cook.openFromDock();
        assert !host.overlays.containsKey(Cook.DOCK) && host.overlays.containsKey(Cook.MAIN) && ui.model.page == Model.Page.STEP;

        // At most six timers, and the seventh says so.
        for (int i = 0; i < Timers.MAX; i++) cook.startTimer("t" + i, 1000 + i);
        assert cook.timers().size() == Timers.MAX && ui.model.banner == null;
        cook.startTimer("one too many", 2000);
        assert Strings.ENGLISH.tooManyTimers.equals(ui.model.banner);
        // A timer keeps going after cooking ends, in the dock.
        cook.endCooking();
        assert cook.timers().size() == Timers.MAX && host.overlays.containsKey(Cook.DOCK) && "".equals(ui.dock);
        for (Timers.Timer timer : cook.timers()) cook.cancelTimer(timer.id);
        assert !host.overlays.containsKey(Cook.DOCK);
    }

    /** KS also has the card for while another app is in front, for as long as there is a timer. */
    static void overApps() {
        fresh(settings());
        cooking();
        cook.close();
        assert host.overlays.containsKey(Cook.DOCK) && host.systemOverlays.isEmpty() : "Cooking alone is no reason to cover another app";
        cook.startTimer("Sauce", 600);
        OverlaySpec card = host.systemOverlays.get(Cook.DOCK);
        assert card != null && "top-right".equals(card.anchor()) && card.width() == Cook.DOCK_WIDTH && card.height() == Cook.DOCK_HEIGHT && !card.focusable();
        assert host.systemFactory == ui.overApps : "A tap on this one has to bring the kiosk to the front first";
        // With the panel open it stays, since both can be behind that app, and it goes on naming the step. It is not made anew for that.
        cook.openFromDock();
        int id = cook.timers().get(0).id;
        cook.pauseTimer(id);
        assert !host.overlays.containsKey(Cook.DOCK) && host.systemOverlays.containsKey(Cook.DOCK) && "Pancakes · 1/2".equals(ui.dock) : ui.dock;
        cook.next();
        assert "Pancakes · 2/2".equals(ui.dock) && host.systemChanges == 1 : ui.dock + " " + host.systemChanges;
        cook.cancelTimer(id);
        assert host.systemOverlays.isEmpty() && host.systemChanges == 2;

        // It is there while one rings, and goes with the last.
        cook.startTimer("Tea", 60);
        cook.startTimer("Rice", 600);
        clock.minutes(1);
        ui.run(Cook.DUE_CHECK_MS);
        assert ui.alarm && host.systemOverlays.containsKey(Cook.DOCK);
        cook.stopAlarm();
        assert cook.timers().size() == 1 && host.systemOverlays.containsKey(Cook.DOCK) && host.systemChanges == 3;
        clock.minutes(9);
        ui.run(Cook.DUE_CHECK_MS);
        cook.stopAlarm();
        assert host.systemOverlays.isEmpty() && host.systemChanges == 4;

        // The corner and the setting count at once.
        cook.startTimer("Pasta", 600);
        Map<String, Object> other = settings();
        other.put("textSize", "Small");
        cook.configure(other);
        assert host.systemChanges == 5 : "Another setting changes nothing about it";
        other.put("dockCorner", "Bottom left");
        cook.configure(other);
        assert "bottom-left".equals(host.systemOverlays.get(Cook.DOCK).anchor()) && host.systemChanges == 6;
        other.put("dockOverApps", false);
        cook.configure(other);
        assert host.systemOverlays.isEmpty() && host.systemChanges == 7;
        other.put("dockCorner", "Top left");
        cook.configure(other);
        cook.startTimer("Egg", 300);
        assert host.systemOverlays.isEmpty() && host.systemChanges == 7 : "Off, KS is asked for nothing";
        other.put("dockOverApps", true);
        cook.configure(other);
        assert "top-left".equals(host.systemOverlays.get(Cook.DOCK).anchor()) && host.systemChanges == 8;
        // KS takes it away with the session, and the next one shows it again.
        cook.stop();
        host = new Host();
        cook.start(host, other);
        cook.startTimer("Egg", 300);
        assert host.systemOverlays.containsKey(Cook.DOCK) && host.systemChanges == 1;

        // When KS refuses it, all else goes on: the timer runs, rings and is saved, and the kiosk's own card shows. The next change asks again.
        for (Throwable refusal : Arrays.asList(new IllegalStateException("Too many system overlay changes"), new UnsupportedOperationException("System overlays are unavailable"), new NoSuchMethodError("showSystemOverlay"))) {
            fresh(settings());
            cooking();
            cook.close();
            ui.run(Cook.SAVE_AFTER_MS);
            host.systemRefused = refusal;
            cook.startTimer("Sauce", 60);
            assert host.systemOverlays.isEmpty() && host.overlays.containsKey(Cook.DOCK) && Double.valueOf(1).equals(host.entities.get("timers"));
            assert ui.posted(Cook.DUE_CHECK_MS) && ui.posted(Cook.SAVE_AFTER_MS);
            clock.minutes(1);
            ui.run(Cook.DUE_CHECK_MS);
            assert ui.alarm && Boolean.TRUE.equals(host.entities.get("timer_ringing"));
            host.systemRefused = null;
            cook.startTimer("Rice", 600);
            assert host.systemOverlays.containsKey(Cook.DOCK);
            // And when it refuses to take it away.
            host.systemRefused = refusal;
            for (Timers.Timer timer : cook.timers()) cook.cancelTimer(timer.id);
            assert !ui.alarm && Double.valueOf(0).equals(host.entities.get("timers")) && host.systemOverlays.containsKey(Cook.DOCK);
            host.systemRefused = null;
            cook.execute("openCookMode");
            cook.close();
            assert host.systemOverlays.isEmpty();
        }
        // Without any change the next look at the timers asks again. Once the card is there, a look does nothing.
        fresh(settings());
        host.systemRefused = new IllegalStateException("At most eight overlay changes per second are supported");
        cook.startTimer("Stock", 1800);
        host.systemRefused = null;
        assert host.systemOverlays.isEmpty();
        for (int look = 0; look < 2; look++) {
            ui.run(Cook.DUE_CHECK_MS);
            assert host.systemOverlays.containsKey(Cook.DOCK) && host.systemChanges == 1;
        }

        // A tap on it is a touch, which opening is not by itself when the panel is open already, behind that app.
        fresh(settings());
        cooking();
        cook.startTimer("Stock", 3 * 3600);
        clock.minutes(20);
        cook.openFromDock();
        clock.minutes(70);
        ui.run(90 * 60_000L);
        assert ui.screenOn && ui.posted(20 * 60_000L) : "Twenty more minutes since the tap";
        clock.minutes(20);
        ui.run(20 * 60_000L);
        assert !ui.screenOn;
        cook.openFromDock();
        assert ui.screenOn && ui.posted(90 * 60_000L) && host.overlays.keySet().equals(Collections.singleton(Cook.MAIN));
    }

    static String nextTimer(int hour, int minute) {
        return (String) host.entities.get("next_timer");
    }

    static void screen() {
        fresh(settings());
        net.runAll();
        cook.execute("openCookMode");
        // The home page does not hold the screen. A recipe does.
        assert !ui.posted(Awake.BEAT_MS);
        cook.openRecipe(new RecipeSource.Summary("7", "Pancakes", "", 30));
        assert ui.posted(Awake.BEAT_MS);
        net.runAll();
        cook.startCooking();

        // Each deadline KS names gets a report well before it.
        cook.onEvent("ks.screensaver.countdown", event("due", clock.instant().plusSeconds(60).toString()));
        assert ui.posted(45_000L);
        int postpones = host.count("postponeScreensaver");
        clock.seconds(45);
        ui.run(45_000L);
        assert host.count("postponeScreensaver") == postpones + 1 && ui.posted(Awake.BEAT_MS);

        // A screensaver someone asked for is left alone until it goes, and cooking does not close for it.
        cook.onEvent("ks.screensaver.state", event("active", true));
        assert !ui.posted(Awake.BEAT_MS) && host.overlays.containsKey(Cook.MAIN);
        cook.onEvent("ks.screensaver.countdown", event("due", clock.instant().plusSeconds(60).toString()));
        assert !ui.posted(45_000L);
        cook.onEvent("ks.screensaver.state", event("active", false));
        assert ui.posted(Awake.BEAT_MS);

        // After the idle limit without a touch the hold ends, but the session stays. A touch brings it back.
        clock.minutes(20);
        cook.touched();
        clock.minutes(70);
        ui.run(90 * 60_000L);
        assert ui.posted(20 * 60_000L) : "Twenty more minutes since the touch";
        clock.minutes(20);
        ui.run(20 * 60_000L);
        assert !ui.posted(Awake.BEAT_MS) && cook.cooking() && host.overlays.containsKey(Cook.MAIN);
        cook.touched();
        assert ui.posted(Awake.BEAT_MS);

        // Keep awake off holds nothing.
        Map<String, Object> off = settings();
        off.put("keepAwake", false);
        fresh(off);
        net.runAll();
        cook.execute("openCookMode");
        cook.openRecipe(new RecipeSource.Summary("7", "Pancakes", "", 30));
        net.runAll();
        cook.startCooking();
        assert !ui.posted(Awake.BEAT_MS);

        // A KS page opened from here: the view goes first, the hold stays, and the dock leads back.
        fresh(settings());
        net.runAll();
        cook.execute("openCookMode");
        cook.openRecipe(new RecipeSource.Summary("7", "Pancakes", "", 30));
        net.runAll();
        cook.startCooking();
        cook.openInApp();
        assert !host.overlays.containsKey(Cook.MAIN) && host.commands.contains("showLinkPage") && ui.posted(Awake.BEAT_MS);
        assert "http://tandoor.local:8080/view/recipe/7".equals(host.commandArguments.get(host.commands.indexOf("showLinkPage")).get("url"));
        assert host.overlays.containsKey(Cook.DOCK);
        cook.openFromDock();
        assert host.commands.contains("hideOverlayPage") && host.overlays.containsKey(Cook.MAIN);
    }

    static void voice() {
        // Off: nothing is said and the button is not offered.
        fresh(settings());
        net.runAll();
        cook.execute("openCookMode");
        cook.openRecipe(new RecipeSource.Summary("7", "Pancakes", "", 30));
        net.runAll();
        cook.startCooking();
        assert !ui.model.canRead;
        cook.read();
        assert ui.spoken.isEmpty() && host.haCalls.isEmpty();

        // The tablet's voice reads the step at the chosen servings, and each new step when asked to.
        Map<String, Object> tablet = settings();
        tablet.put("readAloud", "Tablet voice");
        tablet.put("autoRead", true);
        fresh(tablet);
        net.runAll();
        cook.execute("openCookMode");
        cook.openRecipe(new RecipeSource.Summary("7", "Pancakes", "", 30));
        net.runAll();
        cook.read();
        assert ui.spoken.size() == 1 && ui.spoken.get(0).startsWith("200 g flour, sifted. 2 eggs") : ui.spoken;
        cook.startCooking();
        assert ui.spoken.size() == 2 && ui.spoken.get(1).equals("Mix 200 g flour for 5 min.") : ui.spoken;
        cook.execute("nextStep");
        assert ui.spoken.size() == 3 && ui.spoken.get(2).equals("Bake.") : ui.spoken;

        // Home Assistant's voice goes through the kiosk's own announce action, without the card that would cover the step.
        Map<String, Object> assistant = settings();
        assistant.put("readAloud", "Home Assistant");
        fresh(assistant);
        assert host.status.length() > 0;
        net.runAll();
        cook.execute("openCookMode");
        cook.openRecipe(new RecipeSource.Summary("7", "Pancakes", "", 30));
        net.runAll();
        cook.startCooking();
        cook.read();
        Map<String, Object> call = host.haCalls.get(0);
        assert "esphome".equals(call.get("domain")) && "ks_kitchen_announce".equals(call.get("service")) && !call.containsKey("target");
        Map<?, ?> data = (Map<?, ?>) call.get("service_data");
        assert "Mix 200 g flour for 5 min.".equals(data.get("message")) && Boolean.TRUE.equals(data.get("audio_only")) && Boolean.FALSE.equals(data.get("chime"));
        assert data.keySet().equals(new HashSet<>(Arrays.asList("message", "url", "volume", "repeat", "repeat_pause", "chime", "chime_file", "tts_engine", "tts_language", "tts_voice", "audio_only"))) : data.keySet();

        // No such action: an honest status. The bare name kitchen is not tried, as it may be another ESPHome device.
        host.haAnswers.get(0).onResult(false, null, "not_found: Service esphome.ks_kitchen_announce not found.");
        assert host.haCalls.size() == 1 && host.statusError && host.status.contains("ks_kitchen") : host.haCalls;
        // No answer within the limit is no failure: it may still be speaking, and must not be read twice.
        host.status = "";
        cook.read();
        host.haAnswers.get(1).onResult(false, null, "timeout: No answer within 25 seconds");
        assert host.haCalls.size() == 2 && host.status.isEmpty();
        // The node that worked is the one used from then on, and leaving the step stops what is being read.
        host.haAnswers.get(1).onResult(true, null, null);
        cook.read();
        assert "ks_kitchen_announce".equals(host.haCalls.get(2).get("service")) : host.haCalls.get(2);
        cook.next();
        Map<String, Object> stop = host.haCalls.get(3);
        assert "ks_kitchen_announce_stop".equals(stop.get("service")) : stop;
        // Older kiosks have no stop action. That is remembered, and costs nothing.
        host.haAnswers.get(3).onResult(false, null, "not_found: Service esphome.ks_kitchen_announce_stop not found.");
        cook.read();
        cook.previous();
        assert host.haCalls.size() == 5 : host.haCalls.size();

        // A typed node wins, in whichever form it was copied, and the setting can be changed while cooking.
        Map<String, Object> typed = new LinkedHashMap<>(assistant);
        typed.put("kioskNode", "esphome.KS-Letna-Kuhinja_announce");
        cook.configure(typed);
        cook.read();
        assert "ks_letna_kuhinja_announce".equals(host.haCalls.get(host.haCalls.size() - 1).get("service"));
        assert "dedo_babi".equals(Settings.slug("Dedo&babi")) && "otroska_soba".equals(Settings.slug("Otroška soba"));

        // A kiosk named with a letter KS leaves out: KS's own form first, and then the form an older node may have.
        // Never the bare names, which may be other ESPHome devices.
        Host accented = new Host();
        accented.deviceName = "Otroška soba";
        FakeUi accentedUi = new FakeUi();
        Net accentedNet = new Net();
        Cook accentedCook = new Cook(accentedUi, clock, accentedNet, settings -> source);
        accentedCook.start(accented, assistant);
        accentedNet.runAll();
        accentedCook.execute("openCookMode");
        accentedNet.runAll();
        accentedCook.openRecipe(new RecipeSource.Summary("7", "Pancakes", "", 30));
        accentedNet.runAll();
        accentedCook.startCooking();
        accentedCook.read();
        List<String> tried = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            tried.add((String) accented.haCalls.get(i).get("service"));
            accented.haAnswers.get(i).onResult(false, null, "not_found: Service not found.");
        }
        assert accented.haCalls.size() == 2 && tried.equals(Arrays.asList("ks_otro_ka_soba_announce", "ks_otroska_soba_announce")) : tried;
        assert accented.statusError && accented.status.contains("otroska_soba") : accented.status;
        accentedCook.stop();
    }

    static void commands() {
        fresh(settings());
        net.runAll();
        // Today's next meal: lunch at 12, it is 11, and it opens at the planned servings.
        cook.execute("cookToday");
        net.runAll();
        assert ui.model.page == Model.Page.RECIPE && ui.model.recipe != null && ui.model.servings == 2 && host.overlays.containsKey(Cook.MAIN);

        // On the recipe page Next starts cooking. Steps by command are held off briefly, since a clap can fire twice.
        clock.seconds(2);
        cook.execute("nextStep");
        assert ui.model.page == Model.Page.STEP && ui.model.pageNumber == 1;
        cook.execute("nextStep");
        assert ui.model.pageNumber == 1 : "A second command right after the first does nothing";
        clock.seconds(1);
        cook.execute("nextStep");
        assert ui.model.pageNumber == 2;
        clock.seconds(1);
        cook.execute("previousStep");
        assert ui.model.pageNumber == 1;

        // The step's timer by command: the first duration of the page, and it starts once.
        cook.execute("startStepTimer");
        assert cook.timers().size() == 1 && cook.timers().get(0).total == 300;
        clock.seconds(1);
        cook.execute("startStepTimer");
        assert cook.timers().size() == 1;
        // One more minute goes on the timer that rings next.
        int left = cook.timers().get(0).left;
        cook.execute("addMinute");
        assert cook.timers().get(0).left == left + 60;
        cook.execute("addMinute");
        assert cook.timers().get(0).left == left + 60 : "An echo does not count";

        // A ringing timer takes the first command given without touching, instead of what it asks for. The step stays.
        clock.seconds(400);
        ui.run(Cook.DUE_CHECK_MS);
        assert ui.alarm && cook.timers().get(0).state == Timers.State.RINGING;
        int before = ui.model.pageNumber;
        cook.execute("nextStep");
        assert !ui.alarm && ui.model.pageNumber == before && cook.timers().size() == 1 : "Only silenced";
        clock.seconds(1);
        cook.execute("nextStep");
        assert cook.timers().isEmpty() && ui.model.pageNumber == before : "Then cleared";
        clock.seconds(1);
        cook.execute("nextStep");
        assert ui.model.pageNumber == before + 1 : "Then it moves";
        clock.seconds(1);
        cook.execute("previousStep");
        cook.execute("startStepTimer");
        assert cook.timers().get(0).total == 300;
        // A clap's echo must not silence and clear at once, and one more minute starts a ringing timer again.
        clock.seconds(400);
        ui.run(Cook.DUE_CHECK_MS);
        cook.execute("stopAlarm");
        cook.execute("stopAlarm");
        assert !ui.alarm && cook.timers().size() == 1;
        cook.execute("addMinute");
        assert !ui.alarm && cook.timers().get(0).state == Timers.State.RUNNING && cook.timers().get(0).left == 60;
        cook.execute("closeCookMode");
        assert !host.overlays.containsKey(Cook.MAIN);
        // With the view closed the first step command only brings it back.
        clock.seconds(1);
        cook.execute("nextStep");
        assert host.overlays.containsKey(Cook.MAIN) && ui.model.pageNumber == 1;
        cook.execute("endCooking");
        assert !cook.cooking();
        boolean refused = false;
        try {
            cook.execute("dance");
        } catch (IllegalArgumentException expected) {
            refused = true;
        }
        assert refused;

        // A note on the plan has no recipe: its title becomes the search. Nothing planned falls back to the home page.
        fresh(settings());
        net.runAll();
        cook.execute("openCookMode");
        cook.openPlanned(meal("2", "Leftovers", null, 19 * 60, 0));
        net.runAll();
        assert "Leftovers".equals(ui.model.query) && ui.model.page == Model.Page.HOME && source.calls.contains("recipes Leftovers NAME 1");
        fresh(settings());
        source.plan.clear();
        net.runAll();
        cook.execute("cookToday");
        net.runAll();
        assert ui.model.page == Model.Page.HOME;

        // On the first page Next means today's meal, and Previous nothing. With a recipe open both go back to it.
        fresh(settings());
        net.runAll();
        cook.execute("openCookMode");
        clock.seconds(1);
        cook.execute("previousStep");
        assert ui.model.page == Model.Page.HOME;
        clock.seconds(1);
        cook.execute("nextStep");
        net.runAll();
        assert ui.model.page == Model.Page.RECIPE && ui.model.recipe != null;
        cook.home();
        clock.seconds(1);
        cook.execute("previousStep");
        assert ui.model.page == Model.Page.RECIPE;
    }

    /** Questions before losing a place, and each one's way out. */
    static void questions() {
        fresh(settings());
        net.runAll();
        cook.execute("openCookMode");
        cook.openRecipe(new RecipeSource.Summary("7", "Pancakes", "", 30));
        net.runAll();
        cook.startCooking();

        // On the first step there is nothing to lose. Further on another recipe needs a yes.
        cook.next();
        cook.home();
        assert ui.model.resumeAt == 2;
        cook.openRecipe(new RecipeSource.Summary("8", "Soup", "", 45));
        assert String.format(Strings.ENGLISH.replaceRecipe, "Pancakes", 2).equals(ui.model.confirm) && ui.model.page == Model.Page.HOME && net.queue.isEmpty();
        assert Strings.ENGLISH.replace.equals(ui.model.confirmLabel);
        cook.confirm(false);
        assert ui.model.confirm == null && cook.cooking() && ui.model.resumeAt == 2;
        // The same recipe is just going back to it.
        cook.openRecipe(new RecipeSource.Summary("7", "Pancakes", "", 30));
        assert ui.model.confirm == null && ui.model.page == Model.Page.STEP;
        cook.home();
        cook.openRecipe(new RecipeSource.Summary("8", "Soup", "", 45));
        cook.confirm(true);
        assert ui.model.confirm == null && !cook.cooking() && ui.model.page == Model.Page.RECIPE && !net.queue.isEmpty();
        assert !host.triggers.contains("cookingFinished") : "Not before the new recipe is here";
        net.runAll();
        assert host.triggers.contains("cookingFinished");

        // Ending from the first page asks only when there is something to lose.
        cook.startCooking();
        cook.home();
        cook.askEnd();
        assert ui.model.confirm == null && !cook.cooking();
        cook.openRecipe(new RecipeSource.Summary("7", "Pancakes", "", 30));
        net.runAll();
        cook.startCooking();
        cook.next();
        cook.home();
        cook.askEnd();
        assert String.format(Strings.ENGLISH.endAsk, "Pancakes", 2).equals(ui.model.confirm) && cook.cooking();
        cook.confirm(true);
        assert ui.model.confirm == null && !cook.cooking() && ui.model.page == Model.Page.HOME;

        // New servings with typed numbers in the words get a note, since those stay as written.
        cook.openRecipe(new RecipeSource.Summary("7", "Pancakes", "", 30));
        net.runAll();
        cook.startCooking();
        assert ui.model.fixedNote.isEmpty();
        cook.previous();
        cook.changeServings(1);
        cook.startCooking();
        assert ui.model.fixedNote.isEmpty() : "Mix 200 g flour for 5 min. has only a scaled amount and a time: " + ui.model.fixedNote;
        // Silent sets no sound but keeps everything else.
        Map<String, Object> silent = settings();
        silent.put("alarmTone", "Silent");
        fresh(silent);
        assert ui.tone == Settings.Tone.SILENT;
        cook.execute("openCookMode");
        cook.startTimer("t", 60);
        clock.seconds(60);
        ui.run(Cook.DUE_CHECK_MS);
        assert !ui.alarm && cook.timers().get(0).state == Timers.State.RINGING && Boolean.TRUE.equals(host.entities.get("timer_ringing"));
    }

    /** A restart of the app or the plugin loses neither the place nor the timers. */
    static void restart() {
        fresh(settings());
        net.runAll();
        cook.execute("openCookMode");
        cook.openRecipe(new RecipeSource.Summary("7", "Pancakes", "", 30));
        net.runAll();
        cook.changeServings(1);
        cook.startCooking();
        cook.next();
        cook.startTimer("Sauce", 600);
        cook.startTimer("Rest", 120);
        cook.pauseTimer(cook.timers().stream().filter(timer -> timer.label.contains("Rest")).findFirst().get().id);
        cook.startTimer("Long gone", 60);
        ui.run(Cook.SAVE_AFTER_MS);
        String state = (String) host.saved.get("resumeState");
        assert state != null && state.length() <= Snapshot.MAX_LENGTH && !state.contains("tda_secret") : state;
        Snapshot snapshot = Snapshot.decode(state);
        assert "Kitchen".equals(snapshot.device) && "7".equals(snapshot.recipe) && snapshot.page == 1 && snapshot.servings == 5 && snapshot.timers.size() == 3;
        // Saved only when something changed, however often the view renders.
        host.saved.clear();
        cook.touched();
        cook.toggle(ui.model.ingredients.get(0));
        ui.run(Cook.SAVE_AFTER_MS);
        assert host.saved.isEmpty() : "Ticking an ingredient is not worth a write";

        // Five minutes pass and the kiosk starts again.
        Map<String, Object> values = settings();
        values.put("resumeState", state);
        clock.minutes(5);
        Host again = new Host();
        FakeUi newUi = new FakeUi();
        Net newNet = new Net();
        Cook newCook = new Cook(newUi, clock, newNet, settings -> source);
        newCook.start(again, values);
        assert newCook.timers().size() == 3 && !newCook.cooking();
        assert again.overlays.containsKey(Cook.DOCK) && again.systemOverlays.containsKey(Cook.DOCK) : "The timers show at once, before the recipe has loaded";
        newNet.runAll();
        assert newCook.cooking() && newUi.model.page == Model.Page.STEP && newUi.model.pageNumber == 2 && newUi.model.servings == 5;
        assert "Pancakes · 2/2".equals(newUi.dock) : newUi.dock;
        assert Boolean.TRUE.equals(again.entities.get("cooking"));
        assert again.triggers.isEmpty() : "It did not start again";
        // A paused timer stays paused, a running one keeps its end, and the page comes back on opening.
        Map<String, Timers.State> states = new HashMap<>();
        for (Timers.Timer timer : newCook.timers()) states.put(timer.label, timer.state);
        assert states.get("Step 2 · Rest") == Timers.State.PAUSED && states.get("Step 2 · Sauce") == Timers.State.RUNNING;
        for (Timers.Timer timer : newCook.timers()) if (timer.label.contains("Sauce")) assert timer.left == 300 : timer.left;
        newCook.execute("openCookMode");
        assert newUi.model.page == Model.Page.STEP;

        // What ended during the restart rings now.
        assert newUi.tasks.containsValue(1L) : newUi.tasks.values();
        newUi.run(1L);
        assert newUi.alarm && again.triggers.contains("timerDone");
        for (Timers.Timer timer : newCook.timers()) newCook.cancelTimer(timer.id);
        newCook.stop();

        // Ended too long ago: only mentioned. A session gone cold: not picked up.
        clock.minutes(60);
        Host later = new Host();
        FakeUi laterUi = new FakeUi();
        Cook laterCook = new Cook(laterUi, clock, new Net(), settings -> source);
        Net laterNet = new Net();
        laterCook = new Cook(laterUi, clock, laterNet, settings -> source);
        laterCook.start(later, values);
        assert laterCook.timers().size() == 1 && later.status.contains("2 timers ended") : later.status;
        // And that stays said once the plan has answered.
        laterNet.runAll();
        assert later.status.startsWith("Connected.") && later.status.contains("2 timers ended") : later.status;
        laterCook.stop();
        clock.now = clock.now.plusSeconds(13 * 3600);
        Host cold = new Host();
        Net coldNet = new Net();
        Cook coldCook = new Cook(new FakeUi(), clock, coldNet, settings -> source);
        coldCook.start(cold, values);
        coldNet.runAll();
        assert !coldCook.cooking();
        coldCook.stop();

        // Another kiosk's state, copied by fleet sync, is not ours. The first save replaces it.
        Host other = new Host();
        other.deviceName = "Bedroom";
        FakeUi otherUi = new FakeUi();
        Net otherNet = new Net();
        Cook otherCook = new Cook(otherUi, clock, otherNet, settings -> source);
        otherCook.start(other, values);
        otherNet.runAll();
        assert otherCook.timers().isEmpty() && !otherCook.cooking();
        otherUi.run(Cook.SAVE_AFTER_MS);
        assert "".equals(other.saved.get("resumeState"));
        otherCook.stop();
        assert Snapshot.decode("") == null && Snapshot.decode("not json") == null && Snapshot.decode("{\"v\":99}") == null;
    }

    static Map<String, Object> assistant() {
        Map<String, Object> values = settings();
        values.put("readAloud", "Home Assistant");
        return values;
    }

    /** Open the view and start cooking the usual recipe. */
    static void cooking() {
        net.runAll();
        cook.execute("openCookMode");
        net.runAll();
        cook.openRecipe(new RecipeSource.Summary("7", "Pancakes", "", 30));
        net.runAll();
        cook.startCooking();
    }

    static Map<String, Object> onOnePage() {
        Map<String, Object> values = settings();
        values.put("stepLayout", "All on one page");
        return values;
    }

    /** Four steps, of which the first two stand under one title and the third has a time its words do not name. */
    static Recipe fourSteps() {
        Recipe.Ingredient milk = new Recipe.Ingredient(false, 300, "ml", "", "milk", "", "", "");
        List<Recipe.Step> steps = Arrays.asList(
            recipe().steps.get(0),
            new Recipe.Step("Dough", "Knead for 10 minutes.", Recipe.Format.PLAIN, Collections.<Recipe.Ingredient>emptyList(), 0),
            new Recipe.Step("", "Bake.", Recipe.Format.PLAIN, Collections.<Recipe.Ingredient>emptyList(), 25 * 60),
            new Recipe.Step("Sauce", "Boil 300 ml milk for 5 min.", Recipe.Format.PLAIN, Arrays.asList(milk), 0));
        return new Recipe("7", "Pancakes", "", "", 4, "", 20, 10, "http://tandoor.local:8080/view/recipe/7", "", steps);
    }

    /** The rows of the page with every step, as "1 Dough: Mix 200 g flour for 5 min.|" and so on. */
    static String rows() {
        StringBuilder rows = new StringBuilder();
        for (Model.Step step : ui.model.steps) {
            rows.append(step.number).append(' ').append(step.title).append(": ");
            for (StepText.Run run : step.runs) rows.append(run.text);
            rows.append('|');
        }
        return rows.toString();
    }

    static Set<Integer> folds(Integer... steps) {
        return new HashSet<>(Arrays.asList(steps));
    }

    /** Which step is at hand and which are folded, counted from 1 and from 0 as the model has them. */
    static void assertAt(int number, Integer... folded) {
        assert ui.model.page == Model.Page.STEP && ui.model.pageNumber == number && ui.model.folded.equals(folds(folded)) : ui.model.page + " " + ui.model.pageNumber + " " + ui.model.folded;
    }

    /** A step the model does not have, as a row from before the steps were made again would give. */
    private static final Model.Step GONE = new Model.Step(1, "", Collections.<StepText.Run>emptyList(), null, Collections.<Recipe.Ingredient>emptyList(), Collections.<String>emptyList(), "");

    /** A touch on a step's row, counted from 0. */
    static void fold(int step) {
        cook.fold(ui.model.steps.get(step));
    }

    /** Every step on one page: a touch folds a step to its number, and the first one not folded is the one at hand. */
    static void everyStep() {
        // Without the setting, as with its first choice, each step has the screen to itself and nothing folds.
        Map<String, Object> one = settings();
        one.put("stepLayout", "One at a time");
        for (Map<String, Object> values : Arrays.asList(settings(), one)) {
            fresh(values);
            cooking();
            cook.fold(GONE);
            assertAt(1);
            assert ui.model.steps == null && !ui.model.lastStep;
            cook.next();
            assert ui.model.lastStep && ui.model.previousPeek.equals("Mix 200 g flour for 5 min.");
            cook.backToRecipe();
            assert ui.model.page == Model.Page.RECIPE && ui.model.resumeAt == 2;
        }

        fresh(onOnePage());
        source.recipe = fourSteps();
        net.runAll();
        cook.execute("openCookMode");
        net.runAll();
        cook.openRecipe(new RecipeSource.Summary("7", "Pancakes", "", 30));
        net.runAll();
        cook.fold(GONE);
        assert ui.model.page == Model.Page.RECIPE && ui.model.steps == null && ui.model.folded.isEmpty();
        cook.startCooking();
        assertAt(1);
        assert ui.model.pageCount == 4 && "1 Dough: Mix 200 g flour for 5 min.|2 : Knead for 10 minutes.|3 : Bake.|4 Sauce: Boil 300 ml milk for 5 min.|".equals(rows()) : rows();
        List<Model.Step> steps = ui.model.steps;
        assert steps.get(0).ingredients.size() == 2 && steps.get(0).ownTimer == null && steps.get(1).ingredients.isEmpty() && steps.get(2).ownTimer.seconds == 25 * 60;
        // The view builds its rows again only for another list, so nothing but new words may bring one.
        cook.toggle(ui.model.ingredients.get(0));
        assert ui.model.steps == steps && ui.model.checked.size() == 1;

        // Done ahead of its turn, a step folds and the one at hand stays, for Home Assistant and the cards too.
        int silences = ui.silences;
        fold(2);
        assertAt(1, 2);
        assert ui.silences == silences && "1/4: Mix 200 g flour for 5 min.".equals(host.entities.get("step")) && ui.model.steps == steps;
        fold(0);
        assertAt(2, 0, 2);
        cardsOut();
        assert "2/4: Knead for 10 minutes.".equals(host.entities.get("step")) && "Knead for 10 minutes.".equals(text(ui.model)) && card("cooking").toString().contains("2/4") : card("cooking");
        // Next is done with the step at hand, and passes the one that was done before.
        assert !ui.model.lastStep;
        cook.next();
        assertAt(4, 0, 1, 2);
        assert ui.model.lastStep : "Nothing is left after it, so the button says Finish";
        cook.next();
        assert ui.model.page == Model.Page.FINISH && ui.model.steps == null;
        cook.previous();
        assertAt(4, 0, 1, 2);
        cook.previous();
        assertAt(3, 0, 1);
        cook.next();
        // The last one folded too: the page stays, and Next ends the cooking. Back opens it again first.
        fold(3);
        assertAt(4, 0, 1, 2, 3);
        assert ui.model.lastStep;
        cook.previous();
        assertAt(4, 0, 1, 2);
        fold(3);
        cook.next();
        assert ui.model.page == Model.Page.FINISH;
        cook.previous();
        // Opened again, an earlier step is the one at hand until it is folded.
        fold(0);
        assertAt(1, 1, 2, 3);
        assert ui.model.lastStep;
        fold(0);
        assertAt(4, 0, 1, 2, 3);
        cook.fold(GONE);
        assertAt(4, 0, 1, 2, 3);

        // The page's own way back leads to the recipe from any step, and the folds are there on returning.
        fold(1);
        fold(3);
        assertAt(2, 0, 2);
        cook.backToRecipe();
        assert ui.model.page == Model.Page.RECIPE && ui.model.resumeAt == 2;
        cook.backToRecipe();
        cook.fold(steps.get(1));
        assert ui.model.page == Model.Page.RECIPE && ui.model.resumeAt == 2 : "A touch that came too late";
        cook.changeServings(1);
        cook.startCooking();
        assertAt(2, 0, 2);
        cook.fold(steps.get(1));
        assertAt(2, 0, 2);
        assert ui.model.steps != steps && rows().startsWith("1 Dough: Mix 250 g flour for 5 min.|") : rows();
        // Tandoor's own amounts follow the servings and typed ones do not, so the step with those says it for itself.
        assert ui.model.fixedNote.isEmpty() && ui.model.steps.get(0).fixedNote.isEmpty() && "Amounts in the text are for 4 servings.".equals(ui.model.steps.get(3).fixedNote);
        // Another language changes what is written in the steps as well.
        Map<String, Object> slovenian = onOnePage();
        slovenian.put("language", "Slovenščina");
        cook.configure(slovenian);
        assertAt(2, 0, 2);
        assert "Količine v besedilu veljajo za 4 porcije.".equals(ui.model.steps.get(3).fixedNote) : ui.model.steps.get(3).fixedNote;
        cook.configure(onOnePage());
        cook.previous();
        cook.previous();
        assert ui.model.page == Model.Page.RECIPE && cook.cooking() : "Back from the first step, as ever";
        cook.home();
        cook.backToRecipe();
        assert ui.model.page == Model.Page.HOME : "The steps' own way back leads from a step and from nowhere else";
        cook.execute("nextStep");
        assertAt(1, 2);
        // A gesture folds the step at hand as the button does.
        clock.seconds(1);
        cook.execute("nextStep");
        assertAt(2, 0, 2);

        // Where none of the numbers change, one line says so for all the steps.
        cook.endCooking();
        source.recipe = new Recipe("7", "Pancakes", "", "", 4, "", 20, 10, "", "", fourSteps().steps.subList(1, 4));
        cook.execute("openCookMode");
        cook.openRecipe(new RecipeSource.Summary("7", "Pancakes", "", 30));
        net.runAll();
        cook.startCooking();
        assertAt(1);
        assert ui.model.fixedNote.isEmpty() : "For as many servings as the recipe is";
        cook.backToRecipe();
        cook.changeServings(1);
        cook.startCooking();
        assert "Amounts in the text are for 4 servings.".equals(ui.model.fixedNote) : ui.model.fixedNote;
        for (Model.Step step : ui.model.steps) assert step.fixedNote.isEmpty();
    }

    /** With every step on one page a timer is named for the step it was started in, whichever is at hand, and starts once. */
    static void everyStepTimers() {
        fresh(onOnePage());
        source.recipe = fourSteps();
        cooking();
        List<Model.Step> steps = ui.model.steps;
        assert cook.stepTimer(steps.get(3), "5 min", 300) && !cook.stepTimer(steps.get(3), "5 min", 300);
        assert cook.stepTimer(steps.get(0), "5 min", 300) && !cook.stepTimer(steps.get(0), "5 min", 300) : "The same time in another step is another timer";
        List<String> labels = new ArrayList<>();
        for (Timers.Timer timer : cook.timers()) labels.add(timer.label);
        assert labels.equals(Arrays.asList("Step 4 · 5 min", "Step 1 · 5 min")) : labels;
        // One from the sheet could be for any of them, and keeps none from starting its own.
        cook.startTimer("10 min", 600);
        assert "10 min".equals(cook.timers().get(2).label);
        cook.next();
        cook.execute("startStepTimer");
        assert cook.timers().size() == 4 && "Step 2 · 10 minutes".equals(cook.timers().get(3).label) : cook.timers().get(3).label;
        // Touched on a row the steps no longer have, it still starts, and is named for none of them.
        assert cook.stepTimer(GONE, "4 min", 240) && "4 min".equals(cook.timers().get(0).label) : cook.timers().get(0).label;

        // Read by itself: the step that comes to hand, but not one folded ahead of its turn.
        Map<String, Object> aloud = onOnePage();
        aloud.put("readAloud", "Tablet voice");
        aloud.put("autoRead", true);
        fresh(aloud);
        source.recipe = fourSteps();
        cooking();
        assert ui.spoken.equals(Arrays.asList("Mix 200 g flour for 5 min.")) : ui.spoken;
        int silences = ui.silences;
        fold(2);
        assert ui.spoken.size() == 1 && ui.silences == silences : "The reading of the step at hand goes on";
        fold(0);
        assert ui.spoken.size() == 2 && "Knead for 10 minutes.".equals(ui.spoken.get(1)) && ui.silences == silences + 1;
        fold(1);
        assert ui.spoken.size() == 3 && "Boil 300 ml milk for 5 min.".equals(ui.spoken.get(2));
        fold(3);
        assert ui.spoken.size() == 3 && ui.silences == silences + 3 : "Done with it, so nothing more is read";
        fold(3);
        assert ui.spoken.size() == 4 && "Boil 300 ml milk for 5 min.".equals(ui.spoken.get(3));
        cook.read();
        assert ui.spoken.size() == 5;
        fold(0);
        assert ui.spoken.size() == 6 && "Mix 200 g flour for 5 min.".equals(ui.spoken.get(5)) : "Opened again, it is the step at hand";
    }

    /** The folds outlive a restart, another recipe that did not come and a change of the settings. */
    static void everyStepKept() {
        fresh(onOnePage());
        source.recipe = fourSteps();
        cooking();
        cook.next();
        cook.next();
        assertAt(3, 0, 1);
        Model.Step row = ui.model.steps.get(0);
        // Back on one step at a time at the same step, and on one page again with those before it done.
        cook.configure(settings());
        cook.fold(row);
        assertAt(3);
        assert ui.model.steps == null;
        cook.next();
        cook.configure(onOnePage());
        assertAt(4, 0, 1, 2);
        cook.previous();
        assertAt(3, 0, 1);
        assert ui.model.steps.size() == 4;
        ui.run(Cook.SAVE_AFTER_MS);
        String state = (String) host.saved.get("resumeState");
        assert Snapshot.decode(state).page == 2;

        // A restart: every step before the one at hand comes back folded.
        Map<String, Object> values = onOnePage();
        values.put("resumeState", state);
        cook.stop();
        fresh(values);
        source.recipe = fourSteps();
        net.runAll();
        assertAt(3, 0, 1);
        cook.stop();
        values = settings();
        values.put("resumeState", state);
        fresh(values);
        source.recipe = fourSteps();
        net.runAll();
        assertAt(3);

        // With a later step done first, the first is still the one at hand. Another recipe asks before all that is forgotten.
        fresh(onOnePage());
        source.recipe = fourSteps();
        cooking();
        cook.home();
        cook.openRecipe(new RecipeSource.Summary("8", "Soup", "", 45));
        assert ui.model.confirm == null : "Nothing is done yet";
        net.runAll();
        fresh(onOnePage());
        source.recipe = fourSteps();
        cooking();
        fold(2);
        cook.home();
        cook.askEnd();
        assert String.format(Strings.ENGLISH.endAsk, "Pancakes", 1).equals(ui.model.confirm) : ui.model.confirm;
        cook.confirm(false);
        source.fail = down();
        cook.openRecipe(new RecipeSource.Summary("8", "Soup", "", 45));
        assert String.format(Strings.ENGLISH.replaceRecipe, "Pancakes", 1).equals(ui.model.confirm) : ui.model.confirm;
        cook.confirm(true);
        net.runAll();
        assertAt(1, 2);
        fold(0);
        assertAt(2, 0, 2);
        // The layout changed while it was set aside, either way.
        cook.home();
        cook.openRecipe(new RecipeSource.Summary("8", "Soup", "", 45));
        cook.confirm(true);
        cook.configure(settings());
        net.runAll();
        assertAt(2);
        cook.home();
        cook.openRecipe(new RecipeSource.Summary("8", "Soup", "", 45));
        cook.confirm(true);
        cook.configure(onOnePage());
        net.runAll();
        assertAt(2, 0);
        // A recipe that does come starts with nothing folded.
        source.fail = null;
        source.recipe = recipe();
        cook.home();
        cook.openRecipe(new RecipeSource.Summary("8", "Soup", "", 45));
        cook.confirm(true);
        net.runAll();
        cook.startCooking();
        assertAt(1);

        // Split otherwise, a step stays folded when all of it was, and one folded in part is open again.
        StringBuilder longer = new StringBuilder();
        for (int i = 0; i < 3; i++) longer.append("Stir the pot slowly and keep the heat low, so that nothing sticks to the bottom of the pan. Wait for the steam.\n\n");
        Recipe.Step first = recipe().steps.get(1);
        fresh(onOnePage());
        source.recipe = new Recipe("7", "Stew", "", "", 4, "", 0, 0, "", "",
            Arrays.asList(first, new Recipe.Step("Pot", longer.toString(), Recipe.Format.PLAIN, Collections.<Recipe.Ingredient>emptyList(), 0), first));
        cooking();
        assert ui.model.pageCount == 5 && "Pot".equals(ui.model.steps.get(1).title) && ui.model.steps.get(2).title.isEmpty() && ui.model.steps.get(3).title.isEmpty();
        cook.next();
        cook.next();
        assertAt(3, 0, 1);
        Map<String, Object> whole = onOnePage();
        whole.put("splitSteps", false);
        cook.configure(whole);
        net.runAll();
        assertAt(2, 0);
        assert ui.model.pageCount == 3 && ui.model.steps.size() == 3;
        cook.next();
        assertAt(3, 0, 1);
        assert cook.stepTimer(ui.model.steps.get(2), "10 min", 600);
        cook.configure(onOnePage());
        net.runAll();
        assertAt(5, 0, 1, 2, 3);
        assert "Step 3 · 10 min".equals(cook.timers().get(0).label) && cook.stepTimer(ui.model.steps.get(2), "10 min", 600) : "Another step has that number now, and its own timer";
        assert cook.stepTimer(ui.model.steps.get(1), "10 min", 600) : "So has each part of a step";
        assert !cook.stepTimer(ui.model.steps.get(4), "10 min", 600) : "The step that started it is the last one now";
        fold(4);
        cook.configure(whole);
        net.runAll();
        assertAt(3, 0, 1, 2);
        // The same after the recipe was left with its timers running, and the setting changed before it was opened again.
        cook.home();
        cook.askEnd();
        cook.confirm(true);
        cook.configure(onOnePage());
        cooking();
        assert ui.model.pageCount == 5 && !cook.stepTimer(ui.model.steps.get(4), "10 min", 600) && cook.stepTimer(ui.model.steps.get(3), "10 min", 600);
    }

    /** Paging and the search for hints happen on the network thread, never under the lock the main thread waits on. */
    static void paging() {
        StringBuilder longer = new StringBuilder();
        for (int i = 0; i < 3; i++) longer.append("Stir the pot slowly and keep the heat low, so that nothing sticks to the bottom of the pan. Overnight in the fridge. \n\n");
        Recipe recipe = new Recipe("7", "Stew", "", "", 4, "", 0, 0, "", "",
            Arrays.asList(new Recipe.Step("", longer.toString(), Recipe.Format.PLAIN, Collections.<Recipe.Ingredient>emptyList(), 0)));
        Map<String, Object> values = settings();
        fresh(values);
        source.recipe = recipe;
        cooking();
        assert ui.model.pageCount == 3 : ui.model.pageCount;
        assert recipe.hints != null && recipe.hints.overnight : "Searched for hints when the recipe came";

        // A changed setting pages again on the network thread. Until then the old pages stay.
        Map<String, Object> whole = new LinkedHashMap<>(values);
        whole.put("splitSteps", false);
        cook.configure(whole);
        assert ui.model.pageCount == 3 : ui.model.pageCount;
        net.runAll();
        assert ui.model.pageCount == 1 : ui.model.pageCount;
        // Changed twice before the thread came to it: the last setting wins.
        cook.configure(values);
        cook.configure(whole);
        net.runAll();
        assert ui.model.pageCount == 1 : ui.model.pageCount;
        // Changed while the recipe was on its way: the recipe is paged again for the setting now.
        cook.stop();
        fresh(values);
        source.recipe = recipe;
        net.runAll();
        cook.execute("openCookMode");
        net.runAll();
        cook.openRecipe(new RecipeSource.Summary("7", "Stew", "", 30));
        cook.configure(whole);
        net.runAll();
        cook.startCooking();
        assert ui.model.pageCount == 1 : ui.model.pageCount;
        cook.stop();

        // Set aside before its new pages were made: it comes back paged for the setting now.
        fresh(values);
        source.recipe = recipe;
        cooking();
        assert ui.model.pageCount == 3 : ui.model.pageCount;
        cook.configure(whole);
        cook.home();
        source.fail = down();
        cook.openRecipe(new RecipeSource.Summary("8", "Soup", "", 45));
        cook.confirm(true);
        net.runAll();
        assert cook.cooking() && "Stew".equals(ui.model.recipeName) && ui.model.pageCount == 1 : ui.model.pageCount;
        source.fail = null;
        cook.stop();

        // A recipe that cannot be paged did not come, and cooking it cannot start.
        fresh(values);
        source.recipe = new Recipe("9", "Broken", "", "", 4, "", 0, 0, "", "",
            Arrays.asList(new Recipe.Step("", null, Recipe.Format.PLAIN, Collections.<Recipe.Ingredient>emptyList(), 0)));
        net.runAll();
        cook.execute("openCookMode");
        net.runAll();
        cook.openRecipe(new RecipeSource.Summary("9", "Broken", "", 30));
        net.runAll();
        assert ui.model.recipe == null && !ui.model.recipeLoading && !ui.model.banner.isEmpty() : ui.model.banner;
        cook.startCooking();
        assert !cook.cooking();
        cook.stop();
    }

    /** A step's own pictures come with the page whose words they stand among, whether the steps are split or whole. */
    static void stepPictures() {
        String mark = String.valueOf(Recipe.PICTURE);
        String paragraph = "Stir the pot slowly and keep the heat low, so that nothing sticks to the bottom of the pan at all.";
        List<String> photos = Arrays.asList("http://mealie.test/api/media/recipes/a/assets/one.jpg", "http://mealie.test/api/media/recipes/a/assets/two.jpg");
        Recipe recipe = new Recipe("7", "Stew", "", "", 4, "", 0, 0, "", "", Arrays.asList(
            new Recipe.Step("", paragraph + mark + "\n\n" + paragraph + "\n\n" + paragraph + "\n\n" + mark, Recipe.Format.MARKDOWN, Collections.<Recipe.Ingredient>emptyList(), 0, photos),
            new Recipe.Step("", "Serve.", Recipe.Format.PLAIN, Collections.<Recipe.Ingredient>emptyList(), 0)));
        Map<String, Object> values = settings();
        fresh(values);
        source.recipe = recipe;
        cooking();
        assert ui.model.pageCount == 4 && ui.model.stepPictures.equals(photos.subList(0, 1)) : ui.model.stepPictures;
        // The words on the page, the ones read aloud and the timers in them know nothing of a picture.
        assert paragraph.equals(text(ui.model)) : text(ui.model);
        cook.next();
        assert ui.model.pageNumber == 2 && ui.model.stepPictures.isEmpty() : ui.model.stepPictures;
        cook.next();
        assert ui.model.pageNumber == 3 && ui.model.stepPictures.equals(photos.subList(1, 2)) && paragraph.equals(text(ui.model)) : ui.model.stepPictures;
        cook.next();
        assert ui.model.pageNumber == 4 && ui.model.stepPictures.isEmpty() && "Serve.".equals(text(ui.model));
        cook.previous();
        assert ui.model.stepPictures.equals(photos.subList(1, 2));

        // Whole steps: the one page has them all.
        Map<String, Object> whole = new LinkedHashMap<>(values);
        whole.put("splitSteps", false);
        cook.configure(whole);
        net.runAll();
        assert ui.model.pageCount == 2 && ui.model.pageNumber == 2 && ui.model.stepPictures.isEmpty() : ui.model.stepPictures;
        cook.previous();
        assert ui.model.pageNumber == 1 && ui.model.stepPictures.equals(photos) : ui.model.stepPictures;
        cook.stop();
    }

    /** The words a page shows. */
    static String text(Model model) {
        StringBuilder words = new StringBuilder();
        for (StepText.Run run : model.runs) words.append(run.text);
        return words.toString();
    }

    static RecipeSource.SourceException down() {
        return new RecipeSource.SourceException(RecipeSource.SourceException.Kind.NETWORK, "Could not reach Tandoor.");
    }

    /** Each timer gets its own sound, whatever has become of the last one's. */
    static void secondTimer() {
        fresh(settings());
        net.runAll();
        cook.startTimer("Pasta", 60);
        cook.startTimer("Oven", 120);
        clock.seconds(60);
        ui.run(Cook.DUE_CHECK_MS);
        assert ui.alarm && ui.alarmStarts == 1;
        // The first one's sound may have given up by now, which only the sound itself knows, so it is asked to start again.
        clock.seconds(60);
        ui.run(Cook.DUE_CHECK_MS);
        assert ui.alarm && ui.alarmStarts == 2 : ui.alarmStarts;
        // Muted, a new ring sounds again. Nothing else starts the sound a second time.
        cook.execute("stopAlarm");
        assert !ui.alarm;
        cook.startTimer("Sauce", 40);
        assert !ui.alarm && ui.alarmStarts == 2;
        clock.seconds(40);
        ui.run(40_000L);
        assert ui.alarm && ui.alarmStarts == 3;
    }

    /** KS refuses a command with too many pending. Nothing of what a timer must do may depend on it. */
    static void refused() {
        fresh(settings());
        net.runAll();
        cook.startTimer("One", 60);
        cook.startTimer("Two", 120);
        host.refuse = true;
        clock.seconds(60);
        ui.run(Cook.DUE_CHECK_MS);
        assert ui.alarm && host.triggers.contains("timerDone") && Boolean.TRUE.equals(host.entities.get("timer_ringing")) : "The ring must go on";
        assert ui.posted(Cook.DUE_CHECK_MS) : "And the next timer must still ring";
        assert ui.posted(90 * 60_000L) && ui.screenOn : "And the limit on holding the screen must still run";
        ui.run(Awake.BEAT_MS);
        assert ui.posted(Awake.BEAT_MS) : "A beat that was refused does not end the beats";
        host.refuse = false;
        cook.stopAlarm();
        cook.stopAlarm();

        // A view that KS would not show: the card stays, and the next try opens it.
        host.refuseOverlays = true;
        cook.close();
        assert host.overlays.containsKey(Cook.DOCK);
        int recipes = recipeReads();
        cook.execute("openCookMode", Arrays.asList("meal", "1"));
        assert host.overlays.containsKey(Cook.DOCK) && "Closed".equals(host.entities.get("view"));
        assert host.statusError && host.status.contains("Too many overlays") : host.status;
        clock.seconds(1);
        cook.execute("cookToday");
        net.runAll();
        assert recipeReads() == recipes && recipeLists() == 0 : "Nothing opened, so a link and today's meal lead nowhere, and nothing is read for the first page";
        host.refuseOverlays = false;
        cook.execute("openCookMode");
        assert host.overlays.containsKey(Cook.MAIN) && !host.overlays.containsKey(Cook.DOCK);

        // Read aloud and the stop of it, with KS refusing.
        fresh(assistant());
        cooking();
        cook.read();
        host.haAnswers.get(0).onResult(true, null, null);
        host.refuse = true;
        cook.read();
        cook.next();
        assert ui.model.pageNumber == 2 : "The step moves all the same";
        host.refuse = false;

        // Test connection reports what went wrong, in words that cannot hold the token.
        fresh(settings());
        net.runAll();
        source.bug = new IllegalArgumentException("Unexpected char 0x0a in header value: Bearer tda_secret");
        cook.onEvent("settings.button", new HashMap<String, Object>() {{ put("id", "testConnection"); put("run", "r1"); }});
        net.runAll();
        assert host.setup.get(host.setup.size() - 1).startsWith("r1 error") && !host.setup.get(host.setup.size() - 1).contains("tda_secret") : host.setup;
        // And Cancel reaches it.
        int cancels = Collections.frequency(source.calls, "cancel");
        cook.onEvent("settings.cancel", event("run", "r1"));
        assert Collections.frequency(source.calls, "cancel") == cancels + 1;
    }

    /** What a restart has to go through before the session is back. */
    static void restartWaiting() {
        fresh(settings());
        cooking();
        cook.changeServings(1);
        cook.next();
        cook.startTimer("Sauce", 600);
        ui.run(Cook.SAVE_AFTER_MS);
        Map<String, Object> values = settings();
        values.put("resumeState", host.saved.get("resumeState"));
        Snapshot saved = Snapshot.decode((String) host.saved.get("resumeState"));
        assert "Pancakes".equals(saved.name) && saved.page == 1;
        clock.minutes(1);

        // KS cannot say which kiosk this is yet: nothing is restored, and above all nothing saved is touched.
        Host slow = new Host();
        slow.deviceFailures = 2;
        FakeUi slowUi = new FakeUi();
        Net slowNet = new Net();
        Cook slowCook = new Cook(slowUi, clock, slowNet, settings -> source);
        slowCook.start(slow, values);
        slowNet.runAll();
        slowUi.run(Cook.SAVE_AFTER_MS);
        assert slow.saved.isEmpty() && slowCook.timers().isEmpty();
        slowUi.run(Cook.DEVICE_AGAIN_MS);
        assert slowCook.timers().isEmpty();
        slowUi.run(Cook.DEVICE_AGAIN_MS);
        assert slowCook.timers().size() == 1 : "The third try knows";
        slowNet.runAll();
        assert slowCook.cooking();
        slowCook.stop();

        // If it never says, saving stays off rather than writing over what could not be matched.
        Host never = new Host();
        never.deviceFailures = 100;
        FakeUi neverUi = new FakeUi();
        Cook neverCook = new Cook(neverUi, clock, new Net(), settings -> source);
        neverCook.start(never, values);
        for (int i = 1; i < Cook.DEVICE_TRIES; i++) neverUi.run(Cook.DEVICE_AGAIN_MS);
        assert !neverUi.posted(Cook.DEVICE_AGAIN_MS);
        neverUi.run(Cook.SAVE_AFTER_MS);
        assert never.saved.isEmpty();
        neverCook.stop();

        // Saved again while its recipe is still on the way, the session stays in what is saved.
        Host again = new Host();
        FakeUi newUi = new FakeUi();
        Net newNet = new Net();
        Cook newCook = new Cook(newUi, clock, newNet, settings -> source);
        newCook.start(again, values);
        newUi.run(Cook.SAVE_AFTER_MS);
        Snapshot waiting = Snapshot.decode((String) again.saved.get("resumeState"));
        assert "7".equals(waiting.recipe) && waiting.page == 1 && waiting.servings == 5 && waiting.timers.size() == 1 : again.saved;
        // Home Assistant and the card see it already, with its name.
        assert Boolean.TRUE.equals(again.entities.get("cooking")) && "Pancakes".equals(again.entities.get("recipe")) && "Pancakes".equals(newUi.dock);

        // The server is not up yet: asked again every minute, and the place stays.
        source.fail = down();
        newNet.runAll();
        assert !newCook.cooking() && newUi.posted(Cook.RESUME_AGAIN_MS) && newUi.model.resumeAt == 2 && "Pancakes".equals(newUi.model.recipeName);
        newUi.run(Cook.RESUME_AGAIN_MS);
        newNet.runAll();
        assert newUi.posted(Cook.RESUME_AGAIN_MS);
        newUi.run(Cook.SAVE_AFTER_MS);
        assert "7".equals(Snapshot.decode((String) again.saved.get("resumeState")).recipe);
        // A server that answers with an error, which Norish counts against its key, is asked again only now and then.
        source.counts = true;
        source.fail = new RecipeSource.SourceException(RecipeSource.SourceException.Kind.SERVER, "Norish answered HTTP 500: Failed to parse FullRecipeDTO.");
        newUi.run(Cook.RESUME_AGAIN_MS);
        newNet.runAll();
        assert newUi.posted(Cook.RESUME_SLOWLY_MS) && !newUi.posted(Cook.RESUME_AGAIN_MS) && newUi.model.resumeAt == 2;
        // One that answers but is not ready yet, which costs the key nothing, is asked again every minute.
        source.fail = new RecipeSource.SourceException(RecipeSource.SourceException.Kind.SERVER, "Norish is not ready: Database is error. That, and not the key, is why it refused it.", true);
        newUi.run(Cook.RESUME_SLOWLY_MS);
        newNet.runAll();
        assert newUi.posted(Cook.RESUME_AGAIN_MS) && !newUi.posted(Cook.RESUME_SLOWLY_MS);
        // An app that counts nothing, such as Tandoor, is asked again every minute, whatever it answered.
        source.counts = false;
        source.fail = new RecipeSource.SourceException(RecipeSource.SourceException.Kind.SERVER, "Tandoor answered HTTP 500.");
        newUi.run(Cook.RESUME_AGAIN_MS);
        newNet.runAll();
        assert newUi.posted(Cook.RESUME_AGAIN_MS) && !newUi.posted(Cook.RESUME_SLOWLY_MS);
        source.fail = down();

        // Opened meanwhile: a card on the home page, and the same recipe leads back instead of starting over.
        newCook.execute("openCookMode");
        newNet.runAll();
        newCook.home();
        assert newUi.model.page == Model.Page.HOME && newUi.model.resumeAt == 2;
        newCook.openRecipe(new RecipeSource.Summary("7", "Pancakes", "", 30));
        assert newUi.model.resumeAt == 2 && newUi.model.page == Model.Page.RECIPE;
        newNet.runAll();
        // Another recipe needs a yes, and so does ending it.
        newCook.home();
        newCook.openRecipe(new RecipeSource.Summary("8", "Soup", "", 45));
        assert String.format(Strings.ENGLISH.replaceRecipe, "Pancakes", 2).equals(newUi.model.confirm);
        newCook.confirm(false);
        newCook.askEnd();
        assert String.format(Strings.ENGLISH.endAsk, "Pancakes", 2).equals(newUi.model.confirm);
        newCook.confirm(false);
        // The server is back, and the cook is somewhere else: nobody is pulled off the page they are on.
        source.fail = null;
        newCook.refresh();
        newNet.runAll();
        assert newCook.cooking() && newUi.model.page == Model.Page.HOME && newUi.model.resumeAt == 2 && !newUi.posted(Cook.RESUME_AGAIN_MS) : newUi.model.page;
        assert newUi.screenOn == false;
        newCook.resumeCooking();
        assert newUi.model.page == Model.Page.STEP && newUi.model.pageNumber == 2 && newUi.model.servings == 5 && newUi.screenOn;
        newCook.stop();

        // Replacing a session that waits: it comes back if the other recipe cannot be read either, and the place stays saved.
        Map<String, Object> aside = settings();
        aside.put("resumeState", new Snapshot("Kitchen", clock.millis(), "7", "Pancakes", 5, 1, clock.millis(), Collections.<Snapshot.SavedTimer>emptyList()).encode());
        Host asideHost = new Host();
        FakeUi asideUi = new FakeUi();
        Net asideNet = new Net();
        source.fail = down();
        Cook asideCook = new Cook(asideUi, clock, asideNet, settings -> source);
        asideCook.start(asideHost, aside);
        asideCook.execute("openCookMode");
        asideNet.runAll();
        asideCook.home();
        asideCook.openRecipe(new RecipeSource.Summary("8", "Soup", "", 45));
        asideCook.confirm(true);
        assert asideUi.model.page == Model.Page.RECIPE && "Soup".equals(asideUi.model.recipeName) && asideUi.model.resumeAt == 0 && !asideUi.posted(Cook.RESUME_AGAIN_MS);
        assert Boolean.TRUE.equals(asideHost.entities.get("cooking")) && "Pancakes".equals(asideHost.entities.get("recipe")) : "It still counts until the other one comes";
        asideUi.run(Cook.SAVE_AFTER_MS);
        assert "7".equals(Snapshot.decode((String) asideHost.saved.get("resumeState")).recipe);
        asideNet.runAll();
        assert "Pancakes".equals(asideUi.model.recipeName) && asideUi.model.resumeAt == 2 && asideUi.posted(Cook.RESUME_AGAIN_MS) && !asideHost.triggers.contains("cookingFinished");
        assert Strings.ENGLISH.problemNetwork.equals(asideUi.model.banner);
        // Changing one's mind before the other has come: its answer changes nothing.
        asideCook.home();
        asideCook.openRecipe(new RecipeSource.Summary("8", "Soup", "", 45));
        asideCook.confirm(true);
        Runnable lateSoup = asideNet.queue.remove(0);
        asideCook.openRecipe(new RecipeSource.Summary("7", "Pancakes", "", 30));
        assert asideUi.model.resumeAt == 2 && "Pancakes".equals(asideUi.model.recipeName) && asideNet.queue.size() >= 1;
        source.fail = null;
        lateSoup.run();
        assert "Pancakes".equals(asideUi.model.recipeName) && !asideCook.cooking();
        // The server is back: its own recipe comes, at its step.
        asideNet.runAll();
        assert asideCook.cooking() && asideUi.model.page == Model.Page.STEP && asideUi.model.pageNumber == 2 && !asideHost.triggers.contains("cookingFinished");
        asideCook.stop();
        // When the other one does come, the session is over, and that is said.
        Host replacedHost = new Host();
        FakeUi replacedUi = new FakeUi();
        Net replacedNet = new Net();
        source.fail = down();
        Cook replacedCook = new Cook(replacedUi, clock, replacedNet, settings -> source);
        replacedCook.start(replacedHost, aside);
        replacedCook.execute("openCookMode");
        replacedNet.runAll();
        replacedCook.home();
        replacedCook.openRecipe(new RecipeSource.Summary("8", "Soup", "", 45));
        replacedCook.confirm(true);
        source.fail = null;
        replacedNet.runAll();
        assert replacedHost.triggers.contains("cookingFinished") && !replacedCook.cooking() && replacedUi.model.resumeAt == 0 && Boolean.FALSE.equals(replacedHost.entities.get("cooking"));
        replacedCook.stop();

        // Ending one that waits is an end like any other.
        Host endedHost = new Host();
        FakeUi endedUi = new FakeUi();
        Net endedNet = new Net();
        source.fail = down();
        Cook endedCook = new Cook(endedUi, clock, endedNet, settings -> source);
        endedCook.start(endedHost, aside);
        endedNet.runAll();
        assert Boolean.TRUE.equals(endedHost.entities.get("cooking"));
        endedCook.execute("endCooking");
        assert endedHost.triggers.contains("cookingFinished") && Boolean.FALSE.equals(endedHost.entities.get("cooking")) && !endedHost.overlays.containsKey(Cook.DOCK);
        endedCook.stop();
        source.fail = null;

        // The recipe lost its steps during the restart: nothing to go back to, and no card that says otherwise.
        Recipe noSteps = new Recipe("7", "Pancakes", "", "", 4, "", 0, 0, "", "", Collections.<Recipe.Step>emptyList());
        Recipe usual = source.recipe;
        source.recipe = noSteps;
        Host stepsHost = new Host();
        FakeUi stepsUi = new FakeUi();
        Net stepsNet = new Net();
        Cook stepsCook = new Cook(stepsUi, clock, stepsNet, settings -> source);
        stepsCook.start(stepsHost, aside);
        assert stepsHost.overlays.containsKey(Cook.DOCK);
        stepsNet.runAll();
        assert !stepsCook.cooking() && !stepsHost.overlays.containsKey(Cook.DOCK) && stepsHost.triggers.contains("cookingFinished");
        stepsCook.stop();
        source.recipe = usual;

        // A recipe gone from the server: nothing to wait for, and no dock left for it.
        source.fail = new RecipeSource.SourceException(RecipeSource.SourceException.Kind.NOT_FOUND, "Tandoor has nothing at /api/recipe/7/.");
        Map<String, Object> gone = settings();
        gone.put("resumeState", new Snapshot("Kitchen", clock.millis(), "7", "Pancakes", 4, 1, clock.millis(), Collections.<Snapshot.SavedTimer>emptyList()).encode());
        Host goneHost = new Host();
        FakeUi goneUi = new FakeUi();
        Net goneNet = new Net();
        Cook goneCook = new Cook(goneUi, clock, goneNet, settings -> source);
        goneCook.start(goneHost, gone);
        assert goneHost.overlays.containsKey(Cook.DOCK);
        goneNet.runAll();
        assert !goneCook.cooking() && goneUi.model.resumeAt == 0 && !goneHost.overlays.containsKey(Cook.DOCK) && goneUi.model.page == Model.Page.HOME && !goneUi.posted(Cook.RESUME_AGAIN_MS);
        assert Strings.ENGLISH.recipeMissing.equals(goneUi.model.banner) && goneHost.triggers.contains("cookingFinished");
        goneCook.stop();
        source.fail = null;

        // A page that was edited to make no sense, which only a hand can do, does not wedge the panel.
        Map<String, Object> edited = settings();
        edited.put("resumeState", new Snapshot("Kitchen", clock.millis(), "7", "Pancakes", 4, -1, clock.millis(), Collections.<Snapshot.SavedTimer>emptyList()).encode());
        FakeUi editedUi = new FakeUi();
        Net editedNet = new Net();
        Cook editedCook = new Cook(editedUi, clock, editedNet, settings -> source);
        editedCook.start(new Host(), edited);
        editedNet.runAll();
        assert editedCook.cooking() && editedUi.model.pageNumber == 1;
        editedCook.stop();

        // A recipe opened before KS answered is the one that counts.
        Host late = new Host();
        late.deviceFailures = 1;
        FakeUi lateUi = new FakeUi();
        Net lateNet = new Net();
        Cook lateCook = new Cook(lateUi, clock, lateNet, settings -> source);
        lateCook.start(late, values);
        lateCook.execute("openCookMode");
        lateNet.runAll();
        lateCook.openRecipe(new RecipeSource.Summary("8", "Soup", "", 45));
        lateNet.runAll();
        lateCook.startCooking();
        lateUi.run(Cook.DEVICE_AGAIN_MS);
        lateNet.runAll();
        assert lateCook.timers().size() == 1 && lateUi.model.pageNumber == 1 : "Only the timers come back";
        lateCook.stop();
    }

    /** A problem stands over the page only where it matters, and goes when what raised it works again. */
    static void banners() {
        fresh(settings());
        cooking();
        // A blip in the plan's background read is no reason to shout over a step.
        source.fail = down();
        ui.run(Cook.PLAN_REFRESH_MS);
        net.runAll();
        assert ui.model.banner == null && host.statusError : ui.model.banner;
        cook.next();
        assert ui.model.banner == null;
        source.fail = null;
        cook.previous();

        // Raised on the first page, it stays there, whichever way the cook goes on from it.
        cook.home();
        source.fail = down();
        ui.run(Cook.PLAN_REFRESH_MS);
        net.runAll();
        assert Strings.ENGLISH.problemNetwork.equals(ui.model.banner);
        cook.resumeCooking();
        assert ui.model.page == Model.Page.STEP && ui.model.banner == null;
        cook.home();
        cook.search("soup");
        net.runAll();
        cook.resumeCooking();
        assert ui.model.banner == null;
        // A recipe's own trouble does show on its page.
        source.fail = null;
        cook.home();
        net.runAll();

        // On the home page it does say so, and a plan that reads fine says nothing about a search that failed.
        cook.home();
        source.fail = down();
        cook.search("soup");
        net.runAll();
        assert Strings.ENGLISH.problemNetwork.equals(ui.model.banner);
        source.fail = null;
        ui.run(Cook.PLAN_REFRESH_MS);
        net.runAll();
        assert Strings.ENGLISH.problemNetwork.equals(ui.model.banner) : "The search has still not been answered";
        cook.refresh();
        net.runAll();
        assert ui.model.banner == null;

        // All the timers taken: said once, and gone as soon as there is room.
        for (int i = 0; i <= Timers.MAX; i++) cook.startTimer("t" + i, 1000 + i);
        assert Strings.ENGLISH.tooManyTimers.equals(ui.model.banner);
        cook.cancelTimer(cook.timers().get(0).id);
        assert ui.model.banner == null;

        // Retry on the last page tries the record again, also where the setting offers no button.
        Map<String, Object> always = settings();
        always.put("markCooked", "Always");
        fresh(always);
        cooking();
        source.fail = down();
        cook.next();
        cook.next();
        net.runAll();
        assert ui.model.page == Model.Page.FINISH && !ui.model.logged && ui.model.canLogCooked && Strings.ENGLISH.problemNetwork.equals(ui.model.banner);
        source.fail = null;
        source.calls.clear();
        cook.refresh();
        net.runAll();
        assert ui.model.logged && !ui.model.canLogCooked && ui.model.banner == null;
        // The server is back, so the first page is read again too, for when the cook comes to it.
        assert source.calls.contains("cooked 7 4.0") && source.calls.contains("recipes  NAME 1") : source.calls;
    }

    /** With the view up under a screensaver nothing may happen that nobody can see. */
    static void covered() {
        fresh(settings());
        cooking();
        int stops = host.count("stopScreensaver");
        cook.onEvent("ks.screensaver.state", event("active", true));
        clock.seconds(1);
        cook.execute("nextStep");
        assert ui.model.pageNumber == 1 && host.count("stopScreensaver") == stops + 1 : "It only comes back";
        cook.onEvent("ks.screensaver.state", event("active", false));
        clock.seconds(1);
        cook.execute("nextStep");
        assert ui.model.pageNumber == 2;

        // Open wakes it, whatever the hold is doing.
        cook.onEvent("ks.screensaver.state", event("active", true));
        cook.execute("openCookMode");
        assert host.count("stopScreensaver") == stops + 2;
        // Toggle shows what nobody can see, rather than closing it. An echo of it does nothing.
        cook.onEvent("ks.screensaver.state", event("active", true));
        clock.seconds(1);
        cook.execute("toggleCookMode");
        assert host.overlays.containsKey(Cook.MAIN) && host.count("stopScreensaver") == stops + 3;
        cook.onEvent("ks.screensaver.state", event("active", false));
        cook.execute("toggleCookMode");
        assert host.overlays.containsKey(Cook.MAIN) : "The echo of a toggle is no second toggle";
        clock.seconds(1);
        cook.execute("toggleCookMode");
        assert !host.overlays.containsKey(Cook.MAIN);
        clock.seconds(1);
        cook.execute("toggleCookMode");
        assert host.overlays.containsKey(Cook.MAIN);
        // Cook today's meal wakes it too, with the recipe up already.
        cook.onEvent("ks.screensaver.state", event("active", true));
        int now = host.count("stopScreensaver");
        clock.seconds(1);
        cook.execute("cookToday");
        assert host.count("stopScreensaver") == now + 1;

        // The same under a screensaver that came because the hold let go at its limit.
        fresh(settings());
        cooking();
        clock.minutes(90);
        ui.run(90 * 60_000L);
        cook.onEvent("ks.screensaver.state", event("active", true));
        clock.seconds(5);
        stops = host.count("stopScreensaver");
        cook.execute("nextStep");
        assert ui.model.pageNumber == 1 && host.count("stopScreensaver") > stops : "It only comes back";
        cook.onEvent("ks.screensaver.state", event("active", false));
        clock.seconds(1);
        cook.execute("nextStep");
        assert ui.model.pageNumber == 2 && ui.screenOn : "And then it holds again";
        fresh(settings());
        cooking();
        clock.minutes(90);
        ui.run(90 * 60_000L);
        cook.onEvent("ks.screensaver.state", event("active", true));
        clock.seconds(5);
        cook.execute("toggleCookMode");
        assert host.overlays.containsKey(Cook.MAIN) : "Toggle shows what nobody can see";
        // Closing it at night from an automation wakes nothing.
        fresh(settings());
        cooking();
        clock.minutes(90);
        ui.run(90 * 60_000L);
        cook.onEvent("ks.screensaver.state", event("active", true));
        clock.seconds(5);
        stops = host.count("stopScreensaver");
        cook.execute("closeCookMode");
        assert host.count("stopScreensaver") == stops && !host.overlays.containsKey(Cook.MAIN);
    }

    /** Nothing holds the screen for ever, however it came to be held. */
    static void resting() {
        fresh(settings());
        net.runAll();
        cook.startTimer("t", 60);
        clock.seconds(60);
        ui.run(Cook.DUE_CHECK_MS);
        assert ui.posted(Awake.BEAT_MS) && ui.screenOn && ui.posted(90 * 60_000L);

        // Nobody came. The timer stays on show, and the screen may rest.
        clock.minutes(90);
        ui.run(90 * 60_000L);
        assert !ui.posted(Awake.BEAT_MS) && !ui.screenOn && cook.timers().get(0).state == Timers.State.RINGING;
        // A touch holds it again, and the limit is running again too.
        cook.touched();
        assert ui.posted(Awake.BEAT_MS) && ui.screenOn && ui.posted(90 * 60_000L);
        cook.stopAlarm();
        assert !ui.posted(Awake.BEAT_MS) && !ui.posted(90 * 60_000L);

        // The hold from a recipe left past its limit during a ring: the limit still comes after the next touch.
        fresh(settings());
        cooking();
        cook.startTimer("t", 60);
        clock.seconds(60);
        ui.run(Cook.DUE_CHECK_MS);
        clock.minutes(100);
        // Posted for the ring's own start, and nothing touched since.
        ui.run(90 * 60_000L);
        assert !ui.screenOn;
        cook.touched();
        cook.stopAlarm();
        assert ui.screenOn && ui.posted(90 * 60_000L) : "A forgotten recipe must still let go";
        clock.minutes(90);
        ui.run(90 * 60_000L);
        assert !ui.screenOn && !ui.posted(Awake.BEAT_MS);
    }

    /** A timer the words name is the same timer whichever way it was started. */
    static void stepTimers() {
        fresh(settings());
        Recipe.Step tenMinutes = new Recipe.Step("", "Kuhaj 10 minut.", Recipe.Format.PLAIN, Collections.<Recipe.Ingredient>emptyList(), 600);
        StringBuilder words = new StringBuilder();
        for (int i = 0; i < 40; i++) words.append("Mešaj dolgo. ");
        Recipe.Step split = new Recipe.Step("", "<p>" + words + "</p><p>Počakaj 5 minut.</p>", Recipe.Format.TANDOOR_HTML, Collections.<Recipe.Ingredient>emptyList(), 1800);
        source.recipe = new Recipe("7", "Golaž", "", "", 4, "", 0, 0, "", "", Arrays.asList(tenMinutes, split));
        cooking();
        // The chip in the words, then the command. Its own time and the words' are one timer, whichever words they use.
        assert cook.stepTimer("10 minut", 600);
        clock.seconds(1);
        cook.execute("startStepTimer");
        assert cook.timers().size() == 1 : cook.timers().size();
        assert !cook.stepTimer("10 min", 600);
        cook.cancelTimer(cook.timers().get(0).id);
        clock.seconds(1);
        cook.execute("startStepTimer");
        assert cook.timers().size() == 1 && !cook.stepTimer("10 minut", 600);
        cook.cancelTimer(cook.timers().get(0).id);
        // The same length on another step is another timer.
        assert cook.stepTimer("10 minut", 600);
        cook.next();
        assert cook.stepTimer("10 minut", 600) && cook.timers().size() == 2;
        for (Timers.Timer timer : cook.timers()) cook.cancelTimer(timer.id);

        // The later page of a split step has only what it says on it.
        cook.next();
        assert ui.model.pageNumber == 3 && ui.model.ownTimer == null;
        clock.seconds(1);
        cook.execute("startStepTimer");
        assert cook.timers().size() == 1 && cook.timers().get(0).total == 300 : cook.timers().get(0).total;
        // The long step's text does not go to Home Assistant whole.
        cook.previous();
        assert ((String) host.entities.get("step")).length() == Cook.STATE_MOST;
    }

    /** The last page is the end of cooking for anyone who just closes it. */
    static void finishing() {
        fresh(settings());
        cooking();
        cook.next();
        cook.next();
        assert ui.model.page == Model.Page.FINISH && cook.cooking();
        cook.close();
        assert !cook.cooking() && host.triggers.contains("cookingFinished") && Boolean.FALSE.equals(host.entities.get("cooking")) && "".equals(host.entities.get("recipe"));
        assert !host.overlays.containsKey(Cook.DOCK) && ui.model.page == Model.Page.HOME : "No card is left for a meal that is ready";
        cook.execute("openCookMode");
        assert ui.model.page == Model.Page.HOME && ui.model.resumeAt == 0;

        // A timer's card stays, as it does after End cooking.
        fresh(settings());
        cooking();
        cook.startTimer("Coffee", 600);
        cook.next();
        cook.next();
        cook.onEvent("overlay.closed", event("key", Cook.MAIN));
        assert !cook.cooking() && host.overlays.containsKey(Cook.DOCK) && "".equals(ui.dock);

        // An answer about a meal that has gone says nothing about the next.
        fresh(settings());
        cooking();
        cook.next();
        cook.next();
        cook.logCooked();
        Runnable late = net.queue.remove(0);
        cook.backToPlan();
        assert !ui.model.logged;
        source.recipe = recipe();
        cook.openRecipe(new RecipeSource.Summary("8", "Soup", "", 45));
        net.runAll();
        cook.startCooking();
        cook.next();
        cook.next();
        late.run();
        assert !ui.model.logged && ui.model.canLogCooked : "Soup has not been recorded";
        source.fail = down();
        cook.logCooked();
        net.runAll();
        assert Strings.ENGLISH.problemNetwork.equals(ui.model.banner);
        source.fail = null;
        cook.logCooked();
        net.runAll();
        assert ui.model.logged && ui.model.banner == null;
    }

    /** Another recipe replaces the one being cooked only once it is here. */
    static void switching() {
        fresh(settings());
        cooking();
        Recipe.Ingredient flour = ui.model.ingredients.get(0);
        cook.toggle(flour);
        cook.changeServings(1);
        cook.next();
        cook.home();
        source.fail = down();
        cook.openRecipe(new RecipeSource.Summary("8", "Soup", "", 45));
        cook.confirm(true);
        assert ui.model.recipe == null && ui.model.recipeLoading && "Soup".equals(ui.model.recipeName);
        assert Boolean.TRUE.equals(host.entities.get("cooking")) && "Pancakes".equals(host.entities.get("recipe")) : "It may yet come back";
        ui.run(Cook.SAVE_AFTER_MS);
        assert "7".equals(Snapshot.decode((String) host.saved.get("resumeState")).recipe);
        net.runAll();
        assert cook.cooking() && ui.model.page == Model.Page.STEP && ui.model.pageNumber == 2 && "Pancakes".equals(ui.model.recipeName) && ui.model.servings == 5 && ui.model.checked.contains(flour);
        assert !host.triggers.contains("cookingFinished") && Strings.ENGLISH.problemNetwork.equals(ui.model.banner);
        cook.home();
        assert ui.model.resumeAt == 2;

        // Changing one's mind before the other has come: nothing was lost, and its answer changes nothing.
        cook.openRecipe(new RecipeSource.Summary("8", "Soup", "", 45));
        cook.confirm(true);
        Runnable late = net.queue.remove(0);
        cook.home();
        assert ui.model.resumeAt == 0;
        cook.openRecipe(new RecipeSource.Summary("7", "Pancakes", "", 30));
        assert cook.cooking() && ui.model.page == Model.Page.STEP && ui.model.pageNumber == 2 && ui.model.confirm == null;
        source.fail = null;
        late.run();
        assert "Pancakes".equals(ui.model.recipeName) && !host.triggers.contains("cookingFinished");
        cook.home();

        // With the server back it goes through, and only now is the first one finished.
        source.fail = null;
        source.recipe = new Recipe("8", "Soup", "", "", 2, "", 5, 0, "", "", Collections.<Recipe.Step>emptyList());
        cook.openRecipe(new RecipeSource.Summary("8", "Soup", "", 45));
        cook.confirm(true);
        assert !host.triggers.contains("cookingFinished");
        net.runAll();
        assert !cook.cooking() && host.triggers.contains("cookingFinished") && "Soup".equals(ui.model.recipeName) && ui.model.page == Model.Page.RECIPE;
        assert Boolean.FALSE.equals(host.entities.get("cooking")) && "".equals(host.entities.get("recipe")) : "Home Assistant hears at once";
    }

    /** A timer started in one recipe says so while another is open. Its label, which Home Assistant hears, stays as it was. */
    static void otherRecipe() {
        fresh(settings());
        cooking();
        cook.startTimer("5 min", 300);
        assert cook.timers().get(0).from.isEmpty() && "Step 1 · 5 min".equals(cook.timers().get(0).shown());
        Recipe pancakes = source.recipe;
        source.recipe = new Recipe("8", "Soup", "", "", 2, "", 5, 0, "", "", Collections.<Recipe.Step>emptyList());
        cook.home();
        cook.openRecipe(new RecipeSource.Summary("8", "Soup", "", 45));
        net.runAll();
        assert "Soup".equals(ui.model.recipeName) && cook.timers().size() == 1;
        Timers.Timer timer = cook.timers().get(0);
        assert "Pancakes".equals(timer.from) && "Pancakes · Step 1 · 5 min".equals(timer.shown()) : timer.shown();
        assert "Step 1 · 5 min".equals(timer.label) && "7".equals(timer.recipe);
        assert "Step 1 · 5 min 11:05".equals(nextTimer(11, 5)) : host.entities.get("next_timer");
        // A timer started here belongs here, and back in its own recipe the first one names none.
        cook.startTimer("Soup timer", 60);
        for (Timers.Timer each : cook.timers()) assert each.from.equals("7".equals(each.recipe) ? "Pancakes" : "") : each.shown();
        source.recipe = pancakes;
        cook.home();
        cook.openRecipe(new RecipeSource.Summary("7", "Pancakes", "", 30));
        net.runAll();
        for (Timers.Timer each : cook.timers()) assert each.from.equals("8".equals(each.recipe) ? "Soup" : "") : each.shown();
    }

    static void settingsChange() {
        // A new token: the same server, so the recipe stays, and what was on its way is asked for again without a word.
        fresh(settings());
        net.runAll();
        cook.execute("openCookMode");
        net.runAll();
        cook.openRecipe(new RecipeSource.Summary("7", "Pancakes", "", 30));
        Map<String, Object> token = settings();
        token.put("apiToken", "tda_new");
        cook.configure(token);
        assert source.calls.contains("cancel") && ui.model.recipeLoading;
        net.runAll();
        assert ui.model.recipe != null && ui.model.banner == null;
        cook.startCooking();
        cook.configure(settings());
        assert cook.cooking() && ui.model.recipe != null;
        net.runAll();

        // Another server: the recipe means nothing there, and the list reads from the new one at once.
        int lists = 0;
        for (String call : source.calls) if (call.startsWith("recipes")) lists++;
        Map<String, Object> other = settings();
        other.put("serverUrl", "http://other:80");
        cook.configure(other);
        assert !cook.cooking() && ui.model.page == Model.Page.HOME && ui.model.recipe == null && host.triggers.contains("cookingFinished");
        assert ui.dock.isEmpty() && !host.overlays.containsKey(Cook.DOCK) : ui.dock;
        net.runAll();
        int after = 0;
        for (String call : source.calls) if (call.startsWith("recipes")) after++;
        assert after == lists + 1 : after;

        // The card moves as soon as the setting does.
        cook.startTimer("t", 600);
        cook.close();
        assert "top-right".equals(host.overlays.get(Cook.DOCK).anchor()) && host.overlays.get(Cook.DOCK).onTop();
        Map<String, Object> moved = new LinkedHashMap<>(other);
        moved.put("dockCorner", "Bottom left");
        moved.put("dockOnTop", false);
        cook.configure(moved);
        assert "bottom-left".equals(host.overlays.get(Cook.DOCK).anchor()) && !host.overlays.get(Cook.DOCK).onTop();

        // The card follows the session when the server changes with the panel closed, and when its pages do.
        fresh(settings());
        cooking();
        cook.next();
        cook.close();
        assert "Pancakes · 2/2".equals(ui.dock) && host.overlays.containsKey(Cook.DOCK) : ui.dock;
        Map<String, Object> elsewhere = settings();
        elsewhere.put("serverUrl", "http://other:80");
        cook.configure(elsewhere);
        assert !host.overlays.containsKey(Cook.DOCK) && ui.dock.isEmpty();

        // The meal plan can leave the first page, for a household that does not plan. The page is built anew, and the
        // plan in hand stays: Home Assistant still has today's meals, and Cook today's meal still finds one.
        fresh(settings());
        net.runAll();
        cook.execute("openCookMode");
        net.runAll();
        assert ui.model.showsPlan && ui.model.days.get(0).meals.size() == 2;
        Map<String, Object> noPlan = settings();
        noPlan.put("showPlan", false);
        long shown = ui.model.pageVersion;
        int planReads = planCalls();
        cook.configure(noPlan);
        net.runAll();
        assert !ui.model.showsPlan && ui.model.pageVersion > shown && ui.model.page == Model.Page.HOME;
        assert planCalls() == planReads : "Hiding the plan reads nothing again";
        assert "Lunch: Pancakes; Lunch: Leftovers".equals(host.entities.get("today_meals")) && host.status.startsWith("Connected. 2 meals planned today.") : host.status;
        cook.execute("cookToday");
        net.runAll();
        assert ui.model.page == Model.Page.RECIPE && ui.model.recipe != null && !ui.model.showsPlan;
        // The plan goes on being read while it is off the page, so what it is read for stays true.
        ui.run(Cook.PLAN_REFRESH_MS);
        net.runAll();
        assert planCalls() == planReads + 1 : source.calls;
        cook.configure(settings());
        assert ui.model.showsPlan && planCalls() == planReads + 1;
        // A plugin that starts with the plan off has it off from its first page.
        fresh(noPlan);
        net.runAll();
        assert !ui.model.showsPlan && planCalls() == 1 : source.calls;
    }

    /** A tablet with no battery can start with its clock behind, and a timer must still ring once it knows the time. */
    static void clockBehind() {
        fresh(settings());
        net.runAll();
        cook.startTimer("Pasta", 600);
        ui.run(Cook.SAVE_AFTER_MS);
        Map<String, Object> values = settings();
        values.put("resumeState", host.saved.get("resumeState"));
        cook.stop();
        clock.now = clock.now.minusSeconds(2 * 3600);
        Host again = new Host();
        FakeUi againUi = new FakeUi();
        Cook againCook = new Cook(againUi, clock, new Net(), settings -> source);
        againCook.start(again, values);
        assert againCook.timers().get(0).left == 2 * 3600 + 600 : againCook.timers().get(0).left;
        clock.now = clock.now.plusSeconds(2 * 3600 + 601);
        againUi.run(Cook.DUE_CHECK_MS);
        assert againUi.alarm && again.triggers.contains("timerDone") && Boolean.TRUE.equals(again.entities.get("timer_ringing"));
        againCook.stop();

        // The power went at 11:00 and came back at 20:00, with the clock a year behind. It ended at 14:00, so it is only mentioned.
        final long year = 365 * 24 * 3600L;
        fresh(settings());
        net.runAll();
        java.time.Instant cut = clock.now;
        cook.startTimer("Braise", 3 * 3600);
        ui.run(Cook.SAVE_AFTER_MS);
        values = settings();
        values.put("resumeState", host.saved.get("resumeState"));
        cook.stop();
        java.time.Instant back = cut.plusSeconds(9 * 3600);
        clock.now = back.minusSeconds(year);
        again = new Host();
        againUi = new FakeUi();
        againUi.elapsed = 5_000;
        againCook = new Cook(againUi, clock, new Net(), settings -> source);
        againCook.start(again, values);
        assert againCook.timers().size() == 1 && againCook.timers().get(0).state == Timers.State.RUNNING;
        // Still behind, it is saved with the end it has, and a second restart changes nothing about that.
        againUi.run(Cook.SAVE_AFTER_MS);
        values = settings();
        values.put("resumeState", again.saved.get("resumeState"));
        againCook.stop();
        again = new Host();
        againUi = new FakeUi();
        againUi.elapsed = 9_000;
        againCook = new Cook(againUi, clock, new Net(), settings -> source);
        againCook.start(again, values);
        clock.now = back.plusSeconds(60);
        againUi.elapsed += 60_000;
        againUi.run(Cook.DUE_CHECK_MS);
        assert againCook.timers().isEmpty() && !againUi.alarm && !again.triggers.contains("timerDone") : againCook.timers().size();
        assert again.status.contains("1 timer ended long ago") : again.status;
        againCook.stop();

        // It ended five minutes before the clock was right: that still rings.
        fresh(settings());
        net.runAll();
        cut = clock.now;
        cook.startTimer("Braise", 3600);
        ui.run(Cook.SAVE_AFTER_MS);
        values = settings();
        values.put("resumeState", host.saved.get("resumeState"));
        cook.stop();
        clock.now = cut.plusSeconds(3600 + 300).minusSeconds(year);
        again = new Host();
        againUi = new FakeUi();
        againUi.elapsed = 5_000;
        againCook = new Cook(againUi, clock, new Net(), settings -> source);
        againCook.start(again, values);
        clock.now = cut.plusSeconds(3600 + 300);
        againUi.run(Cook.DUE_CHECK_MS);
        assert againUi.alarm && again.triggers.contains("timerDone");
        againCook.stop();

        // It has an hour left when the clock is right: that long, and no longer.
        fresh(settings());
        net.runAll();
        cut = clock.now;
        cook.startTimer("Braise", 2 * 3600);
        ui.run(Cook.SAVE_AFTER_MS);
        values = settings();
        values.put("resumeState", host.saved.get("resumeState"));
        cook.stop();
        clock.now = cut.plusSeconds(3600).minusSeconds(year);
        again = new Host();
        againUi = new FakeUi();
        againUi.elapsed = 5_000;
        againCook = new Cook(againUi, clock, new Net(), settings -> source);
        againCook.start(again, values);
        clock.now = cut.plusSeconds(3600);
        againUi.run(Cook.DUE_CHECK_MS);
        assert !againUi.alarm && againCook.timers().get(0).left == 3600 : againCook.timers().get(0).left;
        againUi.elapsed += 3600_000;
        clock.now = clock.now.plusSeconds(3600);
        againUi.run(Cook.DUE_CHECK_MS);
        assert againUi.alarm;
        againCook.stop();

        // A timer started while the clock is behind counts what it was given when the clock is set.
        fresh(settings());
        net.runAll();
        ui.elapsed = 5_000;
        java.time.Instant right = clock.now;
        clock.now = right.minusSeconds(year);
        cook.startTimer("Pasta", 600);
        clock.now = clock.now.plusSeconds(120);
        ui.elapsed += 120_000;
        clock.now = right.plusSeconds(120);
        assert cook.timers().get(0).left == 480 : cook.timers().get(0).left;
        ui.run(Cook.DUE_CHECK_MS);
        assert !ui.alarm;
        // Whichever way it is touched right after that.
        clock.now = right.minusSeconds(year);
        fresh(settings());
        net.runAll();
        right = clock.now;
        ui.elapsed = 5_000;
        clock.now = right.minusSeconds(year);
        cook.startTimer("Pasta", 600);
        int pasta = cook.timers().get(0).id;
        ui.elapsed += 120_000;
        clock.now = right.plusSeconds(120);
        cook.addToTimer(pasta, 60);
        assert cook.timers().get(0).left == 540 && !ui.alarm : cook.timers().get(0).left;
        ui.elapsed += 1_000;
        clock.now = clock.now.plusSeconds(1);
        // Set once more, and paused at once: what is left stays what was left.
        clock.now = clock.now.plusSeconds(3600);
        cook.pauseTimer(pasta);
        assert cook.timers().get(0).left == 539 && cook.timers().get(0).state == Timers.State.PAUSED : cook.timers().get(0).left;
        cook.resumeTimer(pasta);
        ui.elapsed += 539_000;
        clock.now = clock.now.plusSeconds(539);
        ui.run(Cook.DUE_CHECK_MS);
        assert ui.alarm;

        // Moved by the set, it is saved at once, so a restart right after it finds the right end.
        fresh(settings());
        net.runAll();
        right = clock.now;
        ui.elapsed = 5_000;
        clock.now = right.minusSeconds(year);
        cook.startTimer("Braise", 2 * 3600);
        ui.run(Cook.SAVE_AFTER_MS);
        ui.elapsed += 120_000;
        clock.now = right.plusSeconds(120);
        assert cook.timers().get(0).left == 2 * 3600 - 120;
        ui.run(Cook.SAVE_AFTER_MS);
        values = settings();
        values.put("resumeState", host.saved.get("resumeState"));
        cook.stop();
        again = new Host();
        againUi = new FakeUi();
        againUi.elapsed = 1_000;
        againCook = new Cook(againUi, clock, new Net(), settings -> source);
        againCook.start(again, values);
        assert againCook.timers().size() == 1 && againCook.timers().get(0).left == 2 * 3600 - 120 : againCook.timers();
        againCook.stop();

        // Started on a clock at its floor and restored before the set: it counts what it had, and is not taken for one that ended long ago.
        fresh(settings());
        net.runAll();
        right = clock.now;
        ui.elapsed = 5_000;
        clock.now = right.minusSeconds(year);
        cook.startTimer("Pasta", 600);
        ui.run(Cook.SAVE_AFTER_MS);
        values = settings();
        values.put("resumeState", host.saved.get("resumeState"));
        cook.stop();
        clock.now = clock.now.plusSeconds(60);
        again = new Host();
        againUi = new FakeUi();
        againUi.elapsed = 1_000;
        againCook = new Cook(againUi, clock, new Net(), settings -> source);
        againCook.start(again, values);
        assert againCook.timers().get(0).left == 540;
        againUi.elapsed += 60_000;
        clock.now = right.plusSeconds(120);
        againUi.run(Cook.DUE_CHECK_MS);
        assert againCook.timers().size() == 1 && againCook.timers().get(0).left == 480 && !againUi.alarm : againCook.timers();
        assert !again.status.contains("ended long ago") : again.status;
        againUi.elapsed += 480_000;
        clock.now = clock.now.plusSeconds(480);
        againUi.run(Cook.DUE_CHECK_MS);
        assert againUi.alarm && again.triggers.contains("timerDone");
        againCook.stop();

        // A tablet that was asleep has lost no time on either clock: what ended meanwhile rings when it wakes, however late.
        fresh(settings());
        net.runAll();
        cook.startTimer("Pasta", 600);
        ui.run(Cook.SAVE_AFTER_MS);
        values = settings();
        values.put("resumeState", host.saved.get("resumeState"));
        cook.stop();
        again = new Host();
        againUi = new FakeUi();
        againUi.elapsed = 5_000;
        againCook = new Cook(againUi, clock, new Net(), settings -> source);
        againCook.start(again, values);
        againUi.elapsed += 4 * 3600_000L;
        clock.now = clock.now.plusSeconds(4 * 3600);
        againUi.run(Cook.DUE_CHECK_MS);
        assert againUi.alarm && againCook.timers().size() == 1;
        againCook.stop();
    }

    /** A step that waits for half a day is no kiosk that was off for half a day. */
    static void longRest() {
        fresh(settings());
        cooking();
        cook.next();
        ui.run(Cook.SAVE_AFTER_MS);
        cook.close();
        for (int i = 0; i < 25; i++) {
            clock.minutes(30);
            ui.run(Cook.PLAN_REFRESH_MS);
            net.runAll();
            ui.run(Cook.SAVE_AFTER_MS);
        }
        Map<String, Object> values = settings();
        values.put("resumeState", host.saved.get("resumeState"));
        cook.stop();
        Host again = new Host();
        FakeUi againUi = new FakeUi();
        Net againNet = new Net();
        Cook againCook = new Cook(againUi, clock, againNet, settings -> source);
        againCook.start(again, values);
        againNet.runAll();
        assert againCook.cooking() && "Pancakes · 2/2".equals(againUi.dock) : againUi.dock;
        againCook.stop();
        // Really off for that long, it is another day's meal.
        clock.now = clock.now.plusSeconds(13 * 3600);
        Host cold = new Host();
        Net coldNet = new Net();
        Cook coldCook = new Cook(new FakeUi(), clock, coldNet, settings -> source);
        coldCook.start(cold, values);
        coldNet.runAll();
        assert !coldCook.cooking();
        coldCook.stop();

        // With nothing going on, a tick writes nothing.
        fresh(settings());
        net.runAll();
        ui.run(Cook.SAVE_AFTER_MS);
        host.saved.clear();
        clock.minutes(30);
        ui.run(Cook.PLAN_REFRESH_MS);
        net.runAll();
        ui.run(Cook.SAVE_AFTER_MS);
        assert host.saved.isEmpty() : host.saved;
    }

    /** A kiosk before 2026.11.1 has no way to stop a reading, and refuses the next while it lasts. */
    static void readingBusy() {
        fresh(assistant());
        cooking();
        cook.read();
        host.haAnswers.get(0).onResult(true, null, null);
        cook.next();
        assert "ks_kitchen_announce_stop".equals(host.haCalls.get(1).get("service"));
        host.haAnswers.get(1).onResult(false, null, "not_found: Service esphome.ks_kitchen_announce_stop not found.");

        // The newest text waits for the kiosk, and is not lost.
        cook.read();
        assert host.haCalls.size() == 3;
        host.status = "";
        host.haAnswers.get(2).onResult(false, null, "home_assistant_error: in a call");
        assert ui.posted(Cook.SPEECH_AGAIN_MS) && host.status.isEmpty();
        ui.run(Cook.SPEECH_AGAIN_MS);
        assert host.haCalls.size() == 4 && "ks_kitchen_announce".equals(host.haCalls.get(3).get("service"));
        assert "Bake.".equals(((Map<?, ?>) host.haCalls.get(3).get("service_data")).get("message"));
        host.haAnswers.get(3).onResult(true, null, null);
        assert !ui.posted(Cook.SPEECH_AGAIN_MS);

        // Moving on drops what was waiting, also if its refusal comes only afterwards.
        cook.read();
        cook.previous();
        host.haAnswers.get(4).onResult(false, null, "home_assistant_error: in a call");
        assert !ui.posted(Cook.SPEECH_AGAIN_MS);
        cook.read();
        host.haAnswers.get(5).onResult(false, null, "home_assistant_error: in a call");
        assert ui.posted(Cook.SPEECH_AGAIN_MS);
        cook.home();
        assert !ui.posted(Cook.SPEECH_AGAIN_MS);

        // Going back past the first step leaves its text behind, and so does starting, ending and opening something else.
        cook.resumeCooking();
        assert ui.model.page == Model.Page.STEP && ui.model.pageNumber == 1;
        cook.read();
        host.haAnswers.get(host.haAnswers.size() - 1).onResult(false, null, "home_assistant_error: in a call");
        assert ui.posted(Cook.SPEECH_AGAIN_MS);
        cook.previous();
        assert ui.model.page == Model.Page.RECIPE && !ui.posted(Cook.SPEECH_AGAIN_MS);
        cook.read();
        host.haAnswers.get(host.haAnswers.size() - 1).onResult(false, null, "home_assistant_error: in a call");
        cook.startCooking();
        assert !ui.posted(Cook.SPEECH_AGAIN_MS);
        cook.read();
        host.haAnswers.get(host.haAnswers.size() - 1).onResult(false, null, "home_assistant_error: in a call");
        cook.close();
        assert !ui.posted(Cook.SPEECH_AGAIN_MS);
        cook.execute("openCookMode");
        cook.read();
        host.haAnswers.get(host.haAnswers.size() - 1).onResult(false, null, "home_assistant_error: in a call");
        cook.openRecipe(new RecipeSource.Summary("8", "Soup", "", 45));
        assert ui.model.confirm == null || !ui.model.confirm.isEmpty();
        if (ui.model.confirm != null) cook.confirm(true);
        assert !ui.posted(Cook.SPEECH_AGAIN_MS);
        net.runAll();

        // It does not try for ever, and says so.
        fresh(assistant());
        cooking();
        cook.read();
        int calls = host.haCalls.size();
        for (int i = 0; i <= Cook.SPEECH_TRIES; i++) {
            host.haAnswers.get(host.haAnswers.size() - 1).onResult(false, null, "home_assistant_error: in a call");
            if (i < Cook.SPEECH_TRIES) ui.run(Cook.SPEECH_AGAIN_MS);
        }
        assert host.haCalls.size() == calls + Cook.SPEECH_TRIES && !ui.posted(Cook.SPEECH_AGAIN_MS) : host.haCalls.size() - calls;
        assert host.statusError && host.status.contains("still reading") : host.status;

        // Moving on while the first node is being asked: the next node is not asked for the old text.
        Map<String, Object> noNode = settings();
        noNode.put("readAloud", "Home Assistant");
        fresh(noNode);
        cooking();
        cook.read();
        int asked = host.haCalls.size();
        cook.next();
        host.haAnswers.get(host.haAnswers.size() - 1).onResult(false, null, "not_found: Service esphome.ks_kitchen_announce not found.");
        assert host.haCalls.size() == asked : "Only the first node was asked";

        // A stop action that exists but failed for once is not forgotten.
        fresh(assistant());
        cooking();
        cook.read();
        host.haAnswers.get(0).onResult(true, null, null);
        cook.next();
        host.haAnswers.get(1).onResult(false, null, "timeout: No answer within 25 seconds");
        cook.read();
        host.haAnswers.get(2).onResult(true, null, null);
        cook.previous();
        assert "ks_kitchen_announce_stop".equals(host.haCalls.get(3).get("service"));
    }

    static void acrossMidnight() {
        // With one day of plan, a read asked before midnight brings only that day. Cook today's meal after midnight reads
        // today's plan first, also while that read is still on its way.
        Map<String, Object> values = settings();
        values.put("planDays", 1.0);
        for (boolean answered : new boolean[] {false, true}) {
            fresh(values);
            source.byRange = true;
            source.plan = new ArrayList<>(Arrays.asList(
                new RecipeSource.Planned("y", TODAY, "Dinner", 18 * 60, 0, "3", "Soup", "", 0, "", 0),
                new RecipeSource.Planned("t", TODAY.plusDays(1), "Lunch", 12 * 60, 0, "2", "Jota", "", 0, "", 0)));
            net.runAll();
            clock.now = ZonedDateTime.of(2026, 11, 1, 23, 59, 30, 0, ZONE).toInstant();
            ui.run(Cook.PLAN_REFRESH_MS);
            if (answered) net.runAll();
            clock.now = ZonedDateTime.of(2026, 11, 2, 0, 0, 40, 0, ZONE).toInstant();
            int from = source.calls.size();
            cook.execute("cookToday");
            net.runAll();
            List<String> calls = source.calls.subList(from, source.calls.size());
            assert calls.contains("plan 2026-11-02 2026-11-02") && calls.contains("recipe 2") && ui.model.page == Model.Page.RECIPE : answered + " " + calls;
            cook.close();
        }
        // At midnight a plan that does not reach the new day is read, and one that does is not.
        fresh(values);
        net.runAll();
        clock.now = ZonedDateTime.of(2026, 11, 2, 0, 0, 5, 0, ZONE).toInstant();
        int at = source.calls.size();
        ui.run(13 * 3_600_000L + 5_000L);
        net.runAll();
        assert source.calls.subList(at, source.calls.size()).contains("plan 2026-11-02 2026-11-02") : source.calls;
        cook.close();
    }

    static void problems() {
        // An error that is over leaves the plugin's page: a search that works again puts the usual line back.
        fresh(settings());
        net.runAll();
        cook.execute("openCookMode");
        net.runAll();
        source.fail = down();
        cook.search("soup");
        net.runAll();
        assert host.statusError && "Could not reach Tandoor.".equals(host.status) : host.status;
        source.fail = null;
        cook.search("soup");
        net.runAll();
        assert !host.statusError && host.status.startsWith("Connected. 2 meals planned today.") : host.status;
        cook.close();

        // Not configured: no calls, and the status says what to set.
        Map<String, Object> empty = settings();
        empty.put("apiToken", "");
        fresh(empty);
        assert net.queue.isEmpty() && host.statusError && host.status.contains("API token");
        cook.execute("openCookMode");
        assert !ui.model.configured;
        cook.close();

        // A refused token: the panel says it in its language, the plugin's page says exactly why, and Retry reads again.
        fresh(settings());
        source.fail = new RecipeSource.SourceException(RecipeSource.SourceException.Kind.AUTH, "Tandoor refused the API token.");
        net.runAll();
        cook.execute("openCookMode");
        net.runAll();
        assert Strings.ENGLISH.problemAuth.equals(ui.model.banner) && host.statusError && "Tandoor refused the API token.".equals(host.status);
        source.fail = null;
        cook.refresh();
        net.runAll();
        assert ui.model.banner == null && !host.statusError && ui.model.days.get(0).meals.size() == 2;

        // A recipe that fails to load stays on its page with the reason, and Retry asks for it again.
        source.fail = new RecipeSource.SourceException(RecipeSource.SourceException.Kind.NOT_FOUND, "Tandoor has no recipe 7.");
        cook.openRecipe(new RecipeSource.Summary("7", "Pancakes", "", 30));
        net.runAll();
        assert ui.model.page == Model.Page.RECIPE && ui.model.recipe == null && Strings.ENGLISH.recipeMissing.equals(ui.model.banner) && !ui.model.recipeLoading;
        source.fail = null;
        cook.refresh();
        net.runAll();
        assert ui.model.recipe != null && ui.model.banner == null;

        // A failed log says so and may be tried again.
        cook.startCooking();
        cook.next();
        cook.next();
        source.fail = new RecipeSource.SourceException(RecipeSource.SourceException.Kind.AUTH, "Read only token.");
        cook.logCooked();
        net.runAll();
        assert !ui.model.logged && ui.model.canLogCooked && Strings.ENGLISH.problemAuth.equals(ui.model.banner);
        source.fail = null;
        cook.logCooked();
        net.runAll();
        assert ui.model.logged;

        // An answer for an older question is dropped.
        fresh(settings());
        net.runAll();
        cook.execute("openCookMode");
        net.runAll();
        cook.openRecipe(new RecipeSource.Summary("7", "Pancakes", "", 30));
        Runnable late = net.queue.remove(0);
        cook.home();
        cook.openRecipe(new RecipeSource.Summary("8", "Soup", "", 30));
        Recipe soup = new Recipe("8", "Soup", "", "", 2, "", 5, 0, "", "", Collections.<Recipe.Step>emptyList());
        source.recipe = soup;
        net.runAll();
        source.recipe = recipe();
        late.run();
        assert "Soup".equals(ui.model.recipeName) && ui.model.recipe == soup;
        // A recipe without steps cannot start.
        cook.startCooking();
        assert ui.model.page == Model.Page.RECIPE && !cook.cooking();

        // A new server forgets what the old one said, and asks the new one.
        fresh(settings());
        net.runAll();
        Map<String, Object> other = settings();
        other.put("serverUrl", "http://other:80");
        int plans = planCalls();
        cook.configure(other);
        assert source.calls.contains("cancel");
        net.runAll();
        assert planCalls() == plans + 1;

        // After stop, late answers and commands change nothing, and a posted task does nothing.
        fresh(settings());
        net.runAll();
        cook.execute("openCookMode");
        Runnable answer = net.queue.isEmpty() ? null : net.queue.remove(0);
        Model last = ui.model;
        cook.stop();
        if (answer != null) answer.run();
        assert ui.model == last;
        int commands = host.commands.size();
        cook.execute("openCookMode");
        cook.next();
        cook.startTimer("t", 60);
        assert host.commands.size() == commands;
    }
}

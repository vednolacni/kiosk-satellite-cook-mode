// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import me.jxl.kiosk.plugins.KsViewHeader;
import me.jxl.kiosk.plugins.OverlaySpec;
import me.jxl.kiosk.plugins.PluginHost;

/**
 * The plugin without its Android views: the meal plan, the recipe list, the recipe being cooked, timers, the screen
 * hold, read-aloud, commands and entities. KS callbacks arrive on the plugin's worker, taps and timers on the main
 * thread and answers on the network thread, so every way in holds this object's lock, and nothing holds it across a
 * network call.
 */
final class Cook implements Ui.Actions {
    /** Makes the source for the settings' app. */
    interface Sources {
        RecipeSource create(Settings settings);
    }

    static final String MAIN = "main";
    static final String DOCK = "dock";
    static final String VIEW = "view";
    /** The kiosk view's key in the manifest: ks://view/cook-mode/cook. */
    static final String VIEW_KEY = "cook";
    /** The same view as KS lists it and opens it: the plugin's id and the key. */
    static final String VIEW_ID = "cook-mode/" + VIEW_KEY;
    static final String TAB_TODAY = "today";
    static final String TAB_COOKING = "cooking";
    static final String ACTION_TIMERS = "timers";
    /** The longest text KS takes beside the view's name in its header. It throws at a longer one. */
    static final int TRAIL_MOST = 40;
    static final String CLOSED = "Closed";
    static final String OPEN = "Open";
    /** Keeps today's meals fresh, also for Home Assistant, and moves the plan past midnight. */
    static final long PLAN_REFRESH_MS = 30 * 60_000L;
    /** Opening the panel reads the plan again when what it has is older than this. */
    static final long PLAN_STALE_MS = 5 * 60_000L;
    /** How long KS has to bring the kiosk view when the panel is to open. After that the window opens instead. */
    static final long OPEN_WAIT_MS = 5_000L;
    /** A gesture or a clap can fire twice. The same command counts at most this often. */
    static final long COMMAND_GAP_MS = 700L;
    /** How long after the last change the state is saved for a restart. A held plus must not write with every step. */
    static final long SAVE_AFTER_MS = 1_000L;
    /** How long a timer's end goes unchecked. A tablet with no battery can start with its clock behind, and learn the time later. */
    static final long DUE_CHECK_MS = 50_000L;
    /** A timer that ended this long ago while the app was down still rings. An older one is only mentioned. */
    static final long LATE_RING_MS = 30 * 60_000L;
    /** A recipe left this long ago, by a restart, is not picked up again. */
    static final long SESSION_KEPT_MS = 12 * 60 * 60_000L;
    /** How often to ask KS again which kiosk this is, and how many times. Until it says, nothing saved is touched. */
    static final long DEVICE_AGAIN_MS = 10_000L;
    static final int DEVICE_TRIES = 6;
    /** How often a session from before a restart asks for its recipe again. The server may be starting up too. */
    static final long RESUME_AGAIN_MS = 60_000L;
    /** The same after the server answered with an error, which Norish counts against its key. */
    static final long RESUME_SLOWLY_MS = 15 * 60_000L;
    /** A kiosk before 2026.11.1 refuses to read while it is reading. How often to try the newest text, and how many times. */
    static final long SPEECH_AGAIN_MS = 1_500L;
    static final int SPEECH_TRIES = 80;
    /** No recipe has as many steps, so a step and which part of it a page is fit in one number. */
    private static final int PART_APART = 1_000;
    /** Home Assistant turns a longer state into unknown. */
    static final int STATE_MOST = 255;
    /** The dock keeps one size: a wrapped overlay that resizes shows stale frames on slow tablets. */
    static final int DOCK_WIDTH = 320;
    static final int DOCK_HEIGHT = 68;
    /**
     * What the cards on a native dashboard read goes out at most this often, each time at most its four keys. KS takes
     * ten changes of card data in a second and throws past them.
     */
    static final long CARDS_GAP_MS = 600L;
    /** A change KS refused is tried again when its second has passed, this many times. After that it waits for the next change. */
    static final long CARDS_AGAIN_MS = 1_100L;
    static final int CARDS_TRIES = 3;
    private static final Map<String, Object> NONE = Collections.emptyMap();
    private static final Model.Step NO_STEP = new Model.Step(0, "", Collections.<StepText.Run>emptyList(), null, Collections.<Recipe.Ingredient>emptyList(), Collections.<String>emptyList(), "");

    /**
     * What the panel waits for on its way up: KS to say where the kiosk view is, or the view itself. Closed before it
     * came, the view is unwanted.
     */
    private enum Opening { NONE, ASKING, COMING, UNWANTED }

    /** What raised the banner, which is what may clear it. */
    private enum Trouble { PLAN, LIST, RECIPE, LOG, TIMERS, SHOP }

    /** A session set aside while the recipe replacing it loads. If that recipe does not come, this one comes back. */
    private static final class Stash {
        final Recipe recipe;
        final String id;
        final String image;
        final double servings;
        final List<Pages.Page> pages;
        final boolean pagedSplit;
        final int pageIndex;
        final Set<Integer> folded;
        final long started;
        final Set<Recipe.Ingredient> checked;
        final boolean logged;
        final boolean logFailed;

        Stash(Recipe recipe, String id, String image, double servings, List<Pages.Page> pages, boolean pagedSplit, int pageIndex, Set<Integer> folded, long started, Set<Recipe.Ingredient> checked, boolean logged, boolean logFailed) {
            this.pagedSplit = pagedSplit;
            this.recipe = recipe;
            this.id = id;
            this.image = image;
            this.servings = servings;
            this.pages = pages;
            this.pageIndex = pageIndex;
            this.folded = folded;
            this.started = started;
            this.checked = checked;
            this.logged = logged;
            this.logFailed = logFailed;
        }
    }

    private final Ui ui;
    private final Clock clock;
    private final Executor net;
    private final Sources sources;
    private final Awake awake;
    private final Timers timers = new Timers();
    private final KioskTimers kiosk;
    private final Shopping shopping;
    private final Runnable dueTask = this::due;
    private final Runnable planTask = this::planTick;
    private final Runnable midnightTask = this::midnight;
    private final Runnable idleTask = this::idleCheck;
    private final Runnable saveTask = this::save;
    private final Runnable deviceTask = this::askDevice;
    private final Runnable resumeTask = this::resumeAgain;
    private final Runnable speechTask = this::speechAgain;
    private final Runnable cardsTask = this::cardsDue;
    private final Runnable openTask = this::openLate;

    private PluginHost host;
    private Settings settings;
    private Strings strings = Strings.ENGLISH;
    private RecipeSource source;
    /** The panel's own window, the main overlay, is up. */
    private boolean shown;
    /** KS took the kiosk view, which a release before 2026.12.29 cannot. */
    private boolean viewAvailable;
    /** The kiosk view is on screen, in Compass or over what was there. */
    private boolean viewShown;
    private Opening opening = Opening.NONE;
    /** Counts the openings KS is asked about, so that a late answer to an earlier one is dropped. */
    private int openings;
    /** What the kiosk view's header last showed, so that only a change goes to KS. */
    private String headerShown = "";
    private boolean dockShown;
    /** The corner in which KS has the dock that shows over other apps, or empty when it has none. */
    private String overAppsAt = "";
    private Model.Page page = Model.Page.HOME;
    private long version;
    private String banner;
    private Trouble bannerOwner;

    private List<RecipeSource.Planned> plan = Collections.emptyList();
    private int planGeneration;
    private boolean planLoading;
    private long planReadAt = -1;
    /** When the plan was last asked for, whether it came or not. */
    private long planAskedAt = -1;
    /** Whether the plugin's page now says something is wrong. */
    private boolean statusError;
    /** The call whose failure the plugin's page shows, or null for any other message. */
    private Trouble statusOwner;
    /** Why the last read of the plan failed, until one comes in. */
    private RecipeSource.SourceException planProblem;
    /** The earliest day the server may have been on when the plan in hand was read, which says how far that plan reaches. */
    private LocalDate planFrom;
    /** The last day of the plan in hand, and of the read on its way, which is set while planLoading. */
    private LocalDate planTo;
    private LocalDate planLoadingTo;
    /** Cook today's meal came while the plan was old: the page it came on, until the plan read again is in. */
    private Model.Page chooseOn;
    /** And the recipe open then. */
    private String chooseWith = "";

    private String query = "";
    private RecipeSource.Order order = RecipeSource.Order.NAME;
    private List<RecipeSource.Summary> recipes = new ArrayList<>();
    private int recipesPage;
    private boolean recipesMore;
    private boolean recipesLoading;
    /** What the list on show answers: the words, the order and the cookbook it was asked for with. Null without one. */
    private String recipesOf;
    private int listGeneration;
    /** The app's cookbooks, and the id of the one the list is out of, or an empty string for every recipe. */
    private List<RecipeSource.Cookbook> cookbooks = Collections.emptyList();
    private String cookbook = "";
    /** When they were last read, or below zero. */
    private long cookbooksReadAt = -1;
    private boolean cookbooksLoading;
    private int cookbooksGeneration;

    private Recipe recipe;
    private String recipeName = "";
    private String recipeImage = "";
    private String recipeId = "";
    private boolean recipeLoading;
    private int recipeGeneration;
    private int pageGeneration;
    /** The setting the pages in hand were made for. */
    private boolean pagedSplit;
    private double servings;
    /** The servings to start at when the loading recipe arrives, or 0 for its own. */
    private double plannedServings;
    private final Set<Recipe.Ingredient> checked = Collections.newSetFromMap(new IdentityHashMap<Recipe.Ingredient, Boolean>());
    private List<Pages.Page> pages = Collections.emptyList();
    /** The step at hand. With every step on one page that is the first one not folded, or the last when they all are. */
    private int pageIndex;
    /** With every step on one page, the pages folded to their number, as done. Empty where each step has the screen to itself. */
    private final Set<Integer> folded = new HashSet<>();
    /** Every step as that page shows it, and what it was made from. Made again only when one of those changes. */
    private List<Model.Step> steps;
    private String stepsNote = "";
    private List<Pages.Page> stepsPages;
    private double stepsFactor;
    private Strings stepsStrings;
    private boolean cooking;
    private long sessionStart;
    private boolean logged;
    private boolean logging;
    /** The last try to record the meal failed, so it is offered again whatever the setting. */
    private boolean logFailed;
    /** A KS page was opened from here. KS does not say when it closes, so the hold on it ends with the idle limit. */
    private boolean linkOpen;

    private long lastTouch;
    private boolean idleExpired;
    private boolean idlePosted;
    private long lastCommand;
    private String lastCommandName = "";
    private boolean alarmOn;
    /** A timer has just started ringing. It gets its full time of sound, even if an earlier one's has given up. */
    private boolean restartSound;
    /** What a yes to the question on show would do, or null when nothing is asked. */
    private Runnable confirmed;
    private String confirmText;
    private String confirmLabel;
    /** The page that the question was asked on, which it does not outlast. */
    private Model.Page askedOn;
    /** It is about the shopping, so it goes when the shopping goes another way. */
    private boolean askedToShop;
    /** The shopping lists the question on show is about, and what the choice of one does. */
    private List<RecipeSource.ShoppingList> choices = Collections.emptyList();
    private Consumer<RecipeSource.ShoppingList> chosen;
    /** The kiosk's configured name, from KS. */
    private String deviceName = "";
    /** The ESPHome node that took an announcement, and whether something may still be being read through it. */
    private String assistantNode = "";
    private boolean spoke;
    private boolean noStopAction;
    /** The text that should be read now, and where it was refused because the kiosk still reads the last one. */
    private String speech;
    private List<String> speechNodes = Collections.emptyList();
    private int speechNode;
    private int speechTries;
    /** False until KS has said which kiosk this is. Until then the saved state must stay as it is. */
    private boolean deviceKnown;
    private int deviceTries;
    /** What was saved before this start, until KS has said whether it is this kiosk's. */
    private Snapshot savedAtStart;
    /** The state last saved, without its time, to save only when it changes. */
    private String savedKey = "";
    /** The session to pick up when its recipe has loaded after a restart, or null. */
    private Snapshot resume;
    /** The session a loading recipe is about to replace, or null. */
    private Stash stash;
    /** The same for a session from before a restart, which has no recipe yet to set aside. */
    private Snapshot waitingAside;
    /** How many timers ended too long ago to ring after the restart, which the plugin's page goes on saying. */
    private int missedTimers;
    /** What Test connection is using, so Cancel and stop can reach it. */
    private RecipeSource probe;
    private final Map<String, String> published = new LinkedHashMap<>();
    /** What the cards on a native dashboard have of each key, to send a key only when it changes. */
    private final Map<String, Map<String, Object>> cardsSent = new LinkedHashMap<>();
    /** When card data last went out on the clock of cardsNow, or -1. */
    private long cardsSentAt = -1;
    /** The changes since then go out together, by a task that is waiting. */
    private boolean cardsPosted;
    /** How many times in a row KS has refused a change and it was put off. */
    private int cardsRetries;
    /** This Kiosk Satellite takes no card data, so none is made. */
    private boolean cardsOff;
    /** How many of the plugin's cards are on screen, as KS last said. */
    private int cardsShown;
    /** What the card of the recipe being cooked says while a recipe that may not come is on its way to replace it. */
    private Map<String, Object> cardsKept;

    Cook(Ui ui, Clock clock, Executor net, Sources sources) {
        this.ui = ui;
        this.clock = clock;
        this.net = net;
        this.sources = sources;
        awake = new Awake(this, clock, ui);
        kiosk = new KioskTimers(this, clock, ui, timers, this::followClock, this::timersChanged, this::rang);
        shopping = new Shopping(this, clock, ui, new Shopper());
    }

    // Lifecycle.

    synchronized void start(PluginHost host, Map<String, Object> values) {
        this.host = host;
        awake.start(host);
        kiosk.start(host);
        shopping.start(host);
        lastTouch = clock.millis();
        publishCatalog();
        configure(values);
        try {
            host.registerView(VIEW_KEY, ui.view(this));
            viewAvailable = true;
        } catch (RuntimeException older) {
            // A Kiosk Satellite without plugin views. The panel is its window alone.
        }
        host.subscribe("screensaver.state");
        host.subscribe("screensaver.countdown");
        // The word KS listens for to stop its own timers silences ours too.
        host.subscribe("stopword.detected");
        try {
            // A plan that nobody has read for a while is read again when a card comes on screen.
            host.subscribe("dashboard.cards");
        } catch (RuntimeException unknown) {
            // A Kiosk Satellite that does not tell. The plan is still read every half hour.
        }
        ui.post(planTask, planEvery());
        ui.post(midnightTask, untilMidnight());
        Object saved = values.get("resumeState");
        boolean anySaved = saved instanceof String && !((String) saved).isEmpty();
        // What is stored must be replaced the first time, whatever it holds.
        savedKey = anySaved ? "?" : "";
        savedAtStart = anySaved ? Snapshot.decode((String) saved) : null;
        askDevice();
    }

    /** Which kiosk is this? A busy KS can fail to say while it starts, so it is asked again a few times. */
    private void askDevice() {
        synchronized (this) {
            if (host == null || deviceKnown) return;
            try {
                host.executeCommand("getDeviceInfo", NONE, (ok, data, error) -> deviceInfo(ok, data));
            } catch (RuntimeException refused) {
                deviceInfo(false, null);
            }
        }
    }

    /** KS says which kiosk this is: for Home Assistant's voice, and whether the saved state is this kiosk's. */
    private synchronized void deviceInfo(boolean ok, Object info) {
        if (host == null || deviceKnown) return;
        try {
            if (!ok) {
                // After the last try saving stays off for this session: what is stored may be all there is.
                if (++deviceTries < DEVICE_TRIES) ui.post(deviceTask, DEVICE_AGAIN_MS);
                return;
            }
            deviceKnown = true;
            deviceName = Json.text(Json.object(info).get("name"));
            Snapshot saved = savedAtStart;
            savedAtStart = null;
            if (saved != null && saved.device.equals(deviceName)) restore(saved);
        } catch (RuntimeException sessionEnded) {
            // KS revokes the host before stop, and this may be its last answer.
        }
    }

    /** What was going on before a restart. Timers that ended meanwhile ring now, if that is not too long ago. */
    private void restore(Snapshot saved) {
        long now = clock.millis();
        int missed = 0;
        for (Snapshot.SavedTimer timer : saved.timers) {
            if (!timer.paused && now - timer.value > LATE_RING_MS) {
                missed++;
                continue;
            }
            // Only the recipe being cooked has its name saved, so only its timers get it back.
            int id = timers.restore(timer.label, timer.total, timer.paused, timer.value, timer.recipe, !timer.recipe.isEmpty() && timer.recipe.equals(saved.recipe) ? saved.name : "", timer.step);
            if (id > 0) kiosk.restored(id, timer.bell);
        }
        // KS may have answered late. A recipe opened in the meantime is the one that counts now.
        boolean taken = recipe != null || recipeLoading || !recipeId.isEmpty();
        if (!saved.recipe.isEmpty() && now - saved.savedAt < SESSION_KEPT_MS && source != null && !taken) {
            resume = saved;
            recipeId = saved.recipe;
            recipeName = saved.name;
            plannedServings = saved.servings;
            if (!onScreen()) page = Model.Page.RECIPE;
            loadRecipe();
        }
        missedTimers = missed;
        timersChanged();
        if (missed > 0) report();
    }

    /** The recipe of a session from before a restart has loaded: back to where it was. */
    private void pickUp() {
        Snapshot session = resume;
        resume = null;
        ui.cancel(resumeTask);
        if (pages.isEmpty()) {
            // The recipe has lost its steps meanwhile, so that session is over.
            fire("cookingFinished");
            updateDock();
            return;
        }
        cooking = true;
        sessionStart = session.started;
        pageIndex = Math.max(0, Math.min(session.page, pages.size() - 1));
        settleFolds();
        // Not if the cook has moved on while it loaded: the card on the home page leads back.
        if (page == Model.Page.RECIPE) page = Model.Page.STEP;
        updateAwake();
        updateDock();
        publishState();
    }

    /** A session from before a restart still has no recipe: ask again, unless an answer is on its way. */
    private void retryResume() {
        if (resume != null && !recipeLoading) loadRecipe();
    }

    /** Runs on the main thread while a session from before a restart waits for its recipe. */
    private void resumeAgain() {
        synchronized (this) {
            if (host != null) retryResume();
        }
    }

    private void saveSoon() {
        ui.cancel(saveTask);
        ui.post(saveTask, SAVE_AFTER_MS);
    }

    /** Runs on the main thread a moment after a change: what a restart must not lose. */
    private void save() {
        synchronized (this) {
            if (host == null || !deviceKnown) return;
            try {
                String key = snapshot(0);
                if (key.equals(savedKey)) return;
                savedKey = key;
                host.updateSettings(Collections.<String, Object>singletonMap("resumeState", snapshot(clock.millis())));
            } catch (RuntimeException | LinkageError unavailable) {
                // KS revokes the host just before stop. Only the recovery from a restart is lost.
            }
        }
    }

    private String snapshot(long at) {
        List<Snapshot.SavedTimer> saved = new ArrayList<>();
        for (Timers.Timer timer : timers.list(clock.millis())) {
            // The kiosk has its own after a restart too, and tells them again.
            if (!timer.foreign) saved.add(new Snapshot.SavedTimer(timer.label, timer.total, timer.state == Timers.State.PAUSED, timer.value, timer.recipe, timer.step, kiosk.tail(timer.id)));
        }
        boolean session = cooking && recipe != null;
        // A session waiting for its recipe, or set aside for another, has not ended.
        Snapshot waiting = resume != null ? resume : waitingAside;
        if (saved.isEmpty() && !session && waiting == null && stash == null) return "";
        if (waiting != null) return new Snapshot(deviceName, at, waiting.recipe, waiting.name, waiting.servings, waiting.page, waiting.started, saved).encode();
        if (stash != null) return new Snapshot(deviceName, at, stash.id, stash.recipe.name, stash.servings, stash.pageIndex, stash.started, saved).encode();
        return new Snapshot(deviceName, at, session ? recipeId : "", session ? recipeName : "", servings, pageIndex, sessionStart, saved).encode();
    }

    synchronized void configure(Map<String, Object> values) {
        Settings previous = settings;
        settings = new Settings(values);
        strings = Strings.of(settings.language, settings.app);
        if (host == null) return;
        ui.sound(settings.tone, settings.mediaStream, settings.ringMinutes);
        ui.look(settings.look == Settings.Look.WARM);
        if (previous != null && !settings.kioskNode.equals(previous.kioskNode)) assistantNode = "";
        updateSound();
        boolean changedServer = !settings.sameServer(previous);
        if (changedServer) {
            RecipeSource old = source;
            if (old != null) old.cancel();
            source = settings.configured() ? sources.create(settings) : null;
            plan = Collections.emptyList();
            planReadAt = -1;
            planAskedAt = -1;
            planFrom = null;
            planTo = null;
            planProblem = null;
            chooseOn = null;
            dropRecipes();
            banner = null;
            cookbooks = Collections.emptyList();
            cookbook = "";
            planGeneration++;
            listGeneration++;
            cookbooksGeneration++;
            planLoading = false;
            recipesLoading = false;
            cookbooksReadAt = -1;
            cookbooksLoading = false;
            // What is on its way came through the connection just closed, which is no failure of anything.
            recipeGeneration++;
            recipeLoading = false;
            if (previous != null && settings.otherServer(previous)) {
                // The recipe in hand means nothing on another server.
                endSession();
                page = Model.Page.HOME;
            } else if (recipe == null && !recipeId.isEmpty()) {
                loadRecipe();
            }
            if (source != null) {
                loadPlan();
                if (onScreen()) {
                    loadRecipes(1);
                    loadCookbooks();
                }
            }
        } else if (previous != null && previous.planDays != settings.planDays) {
            loadPlan();
        }
        if (dockShown && previous != null && (!settings.dockCorner.equals(previous.dockCorner) || settings.dockOnTop != previous.dockOnTop)) showDock(OverlaySpec.NONE);
        if (recipe != null && previous != null) {
            if (previous.allSteps != settings.allSteps) settleFolds();
            if (previous.splitSteps != settings.splitSteps) repage();
        }
        if (previous != null && previous.kioskTimers && !settings.kioskTimers) {
            kiosk.use(false, strings);
            timersChanged();
        } else {
            kiosk.use(settings.kioskTimers, strings);
        }
        if (shopping.use(source, settings, strings)) {
            // It was about a list that is not the one set now.
            if (askedToShop) answered();
            if (bannerOwner == Trouble.SHOP) clearBanner();
        }
        report();
        updateAwake();
        updateDock();
        changed();
    }

    /** KS revokes the host and removes the overlays and entities before stop, so nothing is hidden here. */
    synchronized void stop() {
        ui.cancel(dueTask);
        ui.cancel(planTask);
        ui.cancel(midnightTask);
        ui.cancel(idleTask);
        ui.cancel(saveTask);
        ui.cancel(deviceTask);
        ui.cancel(resumeTask);
        ui.cancel(speechTask);
        ui.cancel(cardsTask);
        ui.cancel(openTask);
        awake.stop();
        kiosk.stop();
        shopping.stop();
        if (source != null) source.cancel();
        if (probe != null) probe.cancel();
        ui.shutdown();
        host = null;
        settings = null;
        source = null;
        shown = false;
        viewShown = false;
        opening = Opening.NONE;
        dockShown = false;
        overAppsAt = "";
        timers.clear();
    }

    synchronized void execute(String command) {
        execute(command, Collections.<String>emptyList());
    }

    /**
     * The parts that follow the command in a dashboard link, such as ks://plugin/cook-mode/openCookMode/meal/12, which
     * KS passes as a list under "args". A gesture, Quick Controls and Home Assistant pass none. Anything but a list of text
     * counts as none.
     */
    static List<String> linkArguments(Map<String, Object> arguments) {
        Object args = arguments == null ? null : arguments.get("args");
        if (!(args instanceof List)) return Collections.emptyList();
        List<String> parts = new ArrayList<>();
        for (Object part : (List<?>) args) {
            if (!(part instanceof String)) return Collections.emptyList();
            parts.add((String) part);
        }
        return parts;
    }

    /**
     * A command from a gesture, Quick Controls, Home Assistant or a dashboard link. Only a link carries arguments, the parts
     * that follow the command in it, and they are whatever the dashboard's author typed.
     */
    synchronized void execute(String command, List<String> arguments) {
        if (host == null) return;
        lastTouch = clock.millis();
        switch (command) {
            case "openCookMode": openLink(arguments); break;
            case "closeCookMode": close(); break;
            case "toggleCookMode": if (firstTime(command)) toggleView(); break;
            case "cookToday": if (firstTime(command)) cookToday(); break;
            case "nextStep": if (handsFree(command)) stepCommand(true); break;
            case "previousStep": if (handsFree(command)) stepCommand(false); break;
            case "readStep": if (handsFree(command)) read(); break;
            case "startStepTimer": if (handsFree(command)) startStepTimer(); break;
            case "addMinute": addMinuteFrom(arguments); break;
            case "stopAlarm": stopAlarmFrom(arguments); break;
            case "endCooking": endCooking(); break;
            default: throw new IllegalArgumentException("Unknown command: " + command);
        }
        // Only now: holding again dismisses a screensaver, and the command must see that one was up. Close wakes nothing.
        if (idleExpired) {
            idleExpired = false;
            updateAwake();
        }
    }

    synchronized void onEvent(String event, Map<String, Object> payload) {
        if (host == null) return;
        if (("select." + VIEW).equals(event)) {
            Object option = payload.get("option");
            if (OPEN.equals(option)) open();
            else if (CLOSED.equals(option)) close();
            else throw new IllegalArgumentException("Unknown Cook Mode view option: " + option);
            publishState();
        } else if ("overlay.closed".equals(event)) {
            if (MAIN.equals(payload.get("key"))) closed();
        } else if ("ks.screensaver.state".equals(event)) {
            boolean active = Boolean.TRUE.equals(payload.get("active"));
            awake.screensaver(active);
            if (active && shown && page == Model.Page.HOME && settings.closeOnScreensaver) close();
        } else if ("ks.screensaver.countdown".equals(event)) {
            awake.countdown(payload.get("due"));
        } else if (KioskTimers.STATE_EVENT.equals(event)) {
            kiosk.told(payload);
        } else if (KioskTimers.WATCH_EVENT.equals(event)) {
            kiosk.homeAssistant(payload.get("type"));
        } else if ("ks.stopword.detected".equals(event)) {
            // The ones the kiosk rings it stops by itself, and then says that they are gone.
            hush();
            quiet();
        } else if ("ks.dashboard.cards".equals(event)) {
            Object count = payload.get("shown");
            int now = count instanceof Number ? ((Number) count).intValue() : 0;
            boolean cameUp = now > 0 && cardsShown <= 0;
            cardsShown = now;
            if (cameUp) cardsCameUp();
        } else if ("settings.button".equals(event)) {
            if ("testConnection".equals(payload.get("id"))) testConnection(String.valueOf(payload.get("run")));
            else if ("testAlarm".equals(payload.get("id"))) testAlarm(String.valueOf(payload.get("run")));
        } else if ("settings.cancel".equals(event)) {
            if (probe != null) probe.cancel();
        }
    }

    // Opening and closing.

    /** The panel is on screen, in its own window or in the kiosk view, or on its way there. */
    private boolean onScreen() {
        return shown || viewShown || onItsWay();
    }

    /** The panel is to open, and KS has not brought it yet. */
    private boolean onItsWay() {
        return opening == Opening.ASKING || opening == Opening.COMING;
    }

    /**
     * The panel opens, unless it is on screen already, and then a command acts where it is. With a place in Compass it is
     * the kiosk view that comes, since the window belongs to the dashboard and opens under the kiosk's own screens. Only
     * KS knows whether the view has a place the active user may go to, and it says nothing when that changes, so it is
     * asked each time. Until the panel is there it counts as on screen: what a link or a command does next is done at
     * once, and another command waits for the same panel. False when KS would not open anything.
     */
    private boolean open() {
        if (onScreen()) {
            // It may be up under a screensaver, where nobody can see it.
            awake.reveal();
        } else {
            lastTouch = clock.millis();
            idleExpired = false;
            // Closed a moment ago and wanted again: the view KS was bringing then is the one that comes.
            if (opening == Opening.UNWANTED) opening = Opening.COMING;
            else if (viewAvailable) askWhere();
            else openWindow();
            if (onScreen()) cameUp();
        }
        updateAwake();
        publishState();
        return onScreen();
    }

    private void askWhere() {
        opening = Opening.ASKING;
        int asked = ++openings;
        ui.post(openTask, OPEN_WAIT_MS);
        try {
            host.executeCommand("getPluginViews", NONE, (ok, data, error) -> where(asked, ok && inCompass(data)));
        } catch (RuntimeException refused) {
            // KS takes only so many commands at a time, and the panel does not wait for them.
            openWindow();
        }
    }

    /** Whether KS lists the kiosk view with a place in Compass. A release before 2026.12.30 does not say. */
    private static boolean inCompass(Object views) {
        for (Object each : Json.list(views)) {
            Map<String, Object> view = Json.object(each);
            if (VIEW_ID.equals(view.get("id"))) return Boolean.TRUE.equals(view.get("inCompass"));
        }
        return false;
    }

    /** KS has said where the kiosk view is. An answer that comes after the panel was closed again, or opened, is nothing new. */
    private synchronized void where(int asked, boolean inCompass) {
        if (host == null || asked != openings || opening != Opening.ASKING) return;
        try {
            if (inCompass) bringView();
            else openWindow();
        } catch (RuntimeException sessionEnded) {
            // KS revokes the host before stop, and this may be its last answer.
        }
    }

    /** KS slides Compass to the kiosk view, and ends a screensaver on its own. What a link asks for is done here, so nothing goes along. */
    private void bringView() {
        opening = Opening.COMING;
        int asked = openings;
        try {
            host.executeCommand("openPluginView", Collections.<String, Object>singletonMap("id", VIEW_ID), (ok, data, error) -> comes(asked, ok));
        } catch (RuntimeException refused) {
            openWindow();
        }
    }

    /** KS brings the kiosk view, or it does not, as in Lockdown Mode. It says yes before the view is there. */
    private synchronized void comes(int asked, boolean yes) {
        if (host == null || asked != openings) return;
        try {
            if (opening == Opening.COMING) {
                if (yes) hideDockNow();
                else openWindow();
            } else if (opening == Opening.UNWANTED && !yes) {
                arrived();
            }
        } catch (RuntimeException sessionEnded) {
            // As above.
        }
    }

    /** Runs on the main thread when the kiosk view has had its time. One that comes later still takes the window's place. */
    private void openLate() {
        synchronized (this) {
            if (host == null) return;
            try {
                if (onItsWay()) openWindow();
                else arrived();
            } catch (RuntimeException sessionEnded) {
                // As above.
            }
        }
    }

    /** Nothing is on its way any more. */
    private void arrived() {
        opening = Opening.NONE;
        ui.cancel(openTask);
    }

    private void openWindow() {
        arrived();
        guardCommand("stopScreensaver");
        render();
        try {
            host.showOverlay(MAIN, OverlaySpec.fullScreen().enter(OverlaySpec.FADE).exit(OverlaySpec.FADE).transitionDuration(150), ui.main(this));
        } catch (RuntimeException refused) {
            // KS limits how often overlays show. The dock stays, and the next try can still open.
            left();
            reportFailure(refused);
            return;
        }
        shown = true;
        hideDockNow();
    }

    /** The panel comes on screen, in either place, with what it has, and reads what is missing or old. */
    private void cameUp() {
        // A read already on its way is waited for, not started over.
        if (!planLoading && (planReadAt < 0 || clock.millis() - planReadAt > PLAN_STALE_MS)) loadPlan();
        needRecipes();
        // Someone may have made a cookbook in the app since, and a kiosk runs for weeks.
        if (!cookbooksLoading && (cookbooksReadAt < 0 || clock.millis() - cookbooksReadAt > PLAN_STALE_MS)) loadCookbooks();
        retryResume();
        // The panel shows what it is loading as soon as it opens.
        changed();
    }

    /**
     * Open Cook Mode, and with a card's link more. openCookMode/meal/ID opens the meal it names, where only the id of a
     * meal in the plan in hand counts. openCookMode/cooking goes to the step of what is being cooked. With anything else
     * the panel just opens.
     */
    private void openLink(List<String> arguments) {
        if (open()) follow(arguments);
    }

    /** Where a link leads once the panel is up: the same for openCookMode's link and for the kiosk view's. */
    private void follow(List<String> arguments) {
        if (arguments.size() == 1 && "cooking".equals(arguments.get(0))) {
            // The card shows the step, so that is where its touch leads. The last page stays: there the cook is done with the steps.
            if (page != Model.Page.FINISH && ((cooking && recipe != null) || resume != null)) resumeCooking();
            return;
        }
        RecipeSource.Planned chosen = null;
        if (arguments.size() == 2 && "meal".equals(arguments.get(0))) {
            LocalDate today = LocalDate.now(clock);
            for (RecipeSource.Planned meal : plan) {
                if (meal.id != null && meal.id.equals(arguments.get(1)) && meal.date != null && !meal.date.isBefore(today)) {
                    chosen = meal;
                    break;
                }
            }
        }
        // A second tap on the same meal must not start its recipe loading again.
        if (chosen == null || !firstTime("meal " + chosen.id)) return;
        // A note has no recipe, and the search for one belongs to the first page. It does not pull the cook from a recipe.
        if (chosen.recipeId == null && page != Model.Page.HOME) return;
        openPlanned(chosen);
    }

    /**
     * stopAlarm silences first and takes away on the second, since a gesture, a clap or a key can fire by accident. A
     * touch on what rings takes it away at once, as the panel's Stop does: stopAlarm/dismiss every timer that rings, and
     * stopAlarm/dismiss/3, which the timers' card has on each row, the one with that number.
     */
    private void stopAlarmFrom(List<String> arguments) {
        boolean dismiss = !arguments.isEmpty() && "dismiss".equals(arguments.get(0));
        int id = dismiss && arguments.size() == 2 ? timerNumber(arguments.get(1)) : -1;
        if (id >= 0) {
            // A touch that comes twice finds nothing ringing under that number the second time.
            if (rings(id)) cancelTimer(id);
            return;
        }
        if (!firstTime("stopAlarm")) return;
        if (dismiss && arguments.size() == 1) stopAlarm();
        else silenceAlarm();
    }

    /**
     * addMinute gives one more minute to the timers that ring, or else to the one that rings next. addMinute/3, which
     * the timers' card has on each row that rings, gives it to the timer with that number, and only while it rings: a
     * touch that comes late must not lengthen a timer that runs.
     */
    private void addMinuteFrom(List<String> arguments) {
        int id = arguments.size() == 1 ? timerNumber(arguments.get(0)) : -1;
        if (id < 0) {
            if (firstTime("addMinute")) addMinute();
            return;
        }
        // A touch that comes twice finds the timer running the second time, and leaves it.
        followClock();
        if (rings(id) && addTime(id, 60)) timersChanged();
    }

    /** The number of the timer a link names, 0 for a number no timer has, or -1 for what is no number at all. */
    private static int timerNumber(String part) {
        if (part.isEmpty()) return -1;
        for (int i = 0; i < part.length(); i++) {
            if (part.charAt(i) < '0' || part.charAt(i) > '9') return -1;
        }
        // Timers count up from 1, and digits past what an int holds are nobody's number either.
        return part.length() > 9 ? 0 : Integer.parseInt(part);
    }

    private boolean rings(int id) {
        for (Timers.Timer timer : timers.list(clock.millis())) {
            if (timer.id == id) return timer.state == Timers.State.RINGING;
        }
        return false;
    }

    /** Under a screensaver, or on its way, the panel cannot be seen, so toggling shows it rather than closing what nobody sees. */
    private void toggleView() {
        if (onScreen() && !onItsWay() && !awake.covered()) close();
        else open();
    }

    /** The main view went away, by the close button or by back. The session stays until End cooking, or the meal is ready. */
    private void closed() {
        shown = false;
        left();
    }

    /** The panel may have gone from the screen. The kiosk view can still show it, and then nothing has gone. */
    private void left() {
        if (onScreen()) {
            publishState();
            return;
        }
        chooseOn = null;
        quiet();
        if (page == Model.Page.FINISH) {
            endSession();
            page = Model.Page.HOME;
            clearBanner();
            changed();
        }
        updateAwake();
        updateDock();
        publishState();
    }

    private void hideDockNow() {
        if (dockShown) host.hideOverlay(DOCK);
        dockShown = false;
    }

    /** The dock shows while the main view is closed and something is going on. */
    private void updateDock() {
        boolean want = !onScreen() && (timers.any() || cooking || resume != null);
        ui.renderDock(dockLine(), strings);
        if (want && !dockShown) showDock(OverlaySpec.SLIDE);
        // On its way the panel can still be refused, so the dock stays until something is sure to open.
        else if (!want && dockShown && !onItsWay()) hideDockNow();
        updateOverApps();
    }

    /**
     * Over another app the dock is for the timers alone, and it is there with the panel open too, which is then behind that
     * app. KS has it for as long as there is a timer, and shows it only while another app is in front and may be covered.
     */
    private void updateOverApps() {
        String corner = settings.dockOverApps && timers.any() ? settings.dockCorner : "";
        if (corner.equals(overAppsAt)) return;
        try {
            if (corner.isEmpty()) host.hideSystemOverlay(DOCK);
            else host.showSystemOverlay(DOCK, OverlaySpec.at(corner).size(DOCK_WIDTH, DOCK_HEIGHT).inset(16).enter(OverlaySpec.FADE).exit(OverlaySpec.FADE), ui.dockOverApps(this));
            overAppsAt = corner;
        } catch (RuntimeException | LinkageError refused) {
            // KS limits how often overlays show. The next change or the next look at the timers tries again, and they run on without it.
        }
    }

    /** What the dock says is being cooked, or empty. */
    private String dockLine() {
        return cooking && recipe != null ? recipe.name + cookingProgress() : resume != null ? recipeName : "";
    }

    private void showDock(String enter) {
        try {
            host.showOverlay(DOCK, OverlaySpec.at(settings.dockCorner).size(DOCK_WIDTH, DOCK_HEIGHT).inset(16).closeOnBack(false).onTop(settings.dockOnTop).enter(enter).exit(OverlaySpec.FADE), ui.dock(this));
            dockShown = true;
        } catch (RuntimeException refused) {
            // KS limits how often overlays show. The next change tries again.
        }
    }

    private String cookingProgress() {
        return pages.isEmpty() ? "" : " · " + (pageIndex + 1) + "/" + pages.size();
    }

    // Reading the meal plan and the recipes.

    private void loadPlan() {
        final RecipeSource current = source;
        if (current == null) return;
        final int generation = ++planGeneration;
        planLoading = true;
        planAskedAt = clock.millis();
        final LocalDate serverDay = serverDay();
        final LocalDate first = LocalDate.now(clock);
        final LocalDate last = first.plusDays(settings.planDays - 1);
        planLoadingTo = last;
        background(() -> {
            List<RecipeSource.Planned> read = null;
            RecipeSource.SourceException problem = null;
            try {
                read = current.mealPlan(first, last);
            } catch (RecipeSource.SourceException failed) {
                problem = failed;
            } catch (RuntimeException | Error bug) {
                problem = unexpected(bug);
            }
            synchronized (this) {
                if (host == null || generation != planGeneration) return;
                planLoading = false;
                if (read != null) {
                    plan = read;
                    planReadAt = clock.millis();
                    planFrom = serverDay;
                    planTo = last;
                    planProblem = null;
                    cleared(Trouble.PLAN);
                    report();
                } else {
                    planProblem = problem;
                    failed(problem, Trouble.PLAN);
                }
                publishState();
                if (chooseOn != null) {
                    // Cook today's meal waited for this plan, or for the one in memory when none came, unless the cook has
                    // gone elsewhere meanwhile.
                    boolean still = onScreen() && page == chooseOn && recipeId.equals(chooseWith);
                    chooseOn = null;
                    if (still) chooseToday();
                }
                if (page == Model.Page.HOME) changed();
            }
        });
        if (page == Model.Page.HOME) version++;
    }

    private void loadRecipes(int number) {
        final RecipeSource current = source;
        if (current == null) return;
        final int generation = ++listGeneration;
        final String text = query;
        final RecipeSource.Order sort = order;
        final String book = cookbook;
        final String question = book + "\n" + sort + "\n" + text;
        recipesLoading = true;
        background(() -> {
            RecipeSource.Page read = null;
            RecipeSource.SourceException problem = null;
            try {
                read = current.recipes(text, sort, book, number);
            } catch (RecipeSource.SourceException failed) {
                problem = failed;
            } catch (RuntimeException | Error bug) {
                problem = unexpected(bug);
            }
            synchronized (this) {
                if (host == null || generation != listGeneration) return;
                recipesLoading = false;
                if (read != null) {
                    if (number == 1) recipes = new ArrayList<>();
                    // A list can shift between pages, so a recipe may come twice.
                    for (RecipeSource.Summary item : read.items) {
                        boolean seen = false;
                        for (RecipeSource.Summary have : recipes) seen |= have.id.equals(item.id);
                        if (!seen) recipes.add(item);
                    }
                    recipesPage = number;
                    recipesMore = read.more;
                    recipesOf = question;
                    cleared(Trouble.LIST);
                } else if (problem.kind == RecipeSource.SourceException.Kind.NOT_FOUND && !book.isEmpty()) {
                    // The cookbook was deleted since its chip came, so the list is of every recipe again.
                    cookbook = "";
                    loadRecipes(1);
                    loadCookbooks();
                } else {
                    // What is on show may answer something else, and the next page of this would go under it.
                    if (!question.equals(recipesOf)) dropRecipes();
                    failed(problem, Trouble.LIST);
                }
                if (page == Model.Page.HOME) changed();
            }
        });
        if (page == Model.Page.HOME) version++;
    }

    private void dropRecipes() {
        recipes = new ArrayList<>();
        recipesPage = 0;
        recipesMore = false;
        recipesOf = null;
    }

    /** The list, when none is on show or on its way. What was wrong with the last one is said on the first page only, and may have come on another. */
    private void needRecipes() {
        if (recipesPage == 0 && !recipesLoading) loadRecipes(1);
    }

    /** The app's cookbooks. They only narrow the list, so when they do not come the list's own trouble says enough. */
    private void loadCookbooks() {
        final RecipeSource current = source;
        if (current == null) return;
        final int generation = ++cookbooksGeneration;
        cookbooksLoading = true;
        background(() -> {
            List<RecipeSource.Cookbook> read = null;
            try {
                read = current.cookbooks();
            } catch (RecipeSource.SourceException | RuntimeException | Error failed) {
                // Asked for again with the next refresh, or when the panel next opens.
            }
            synchronized (this) {
                if (host == null || generation != cookbooksGeneration) return;
                cookbooksLoading = false;
                if (read == null) return;
                cookbooksReadAt = clock.millis();
                if (read.equals(cookbooks)) return;
                cookbooks = Collections.unmodifiableList(new ArrayList<>(read));
                boolean there = cookbook.isEmpty();
                for (RecipeSource.Cookbook book : cookbooks) there |= book.id.equals(cookbook);
                if (!there) {
                    cookbook = "";
                    loadRecipes(1);
                }
                if (page == Model.Page.HOME) changed();
            }
        });
    }

    /**
     * A call failed: the panel says it in its language, the plugin's page says exactly why. The plan and the list are read
     * in the background too, and a blip in those has no place over a recipe that is already here.
     */
    private void failed(RecipeSource.SourceException problem, Trouble from) {
        if (problem == null) return;
        status(problem.getMessage(), true);
        statusOwner = from;
        if ((from == Trouble.PLAN || from == Trouble.LIST) && page != Model.Page.HOME) return;
        bannerOwner = from;
        banner = problemWords(problem);
    }

    /** A failed call in the panel's language. */
    private String problemWords(RecipeSource.SourceException problem) {
        switch (problem.kind) {
            case AUTH: return problem.passing ? strings.problemAuthPassing : strings.problemAuth;
            case HOST: return strings.problemHost;
            case NETWORK: return strings.problemNetwork;
            case NOT_FOUND: return strings.recipeMissing;
            case PRIVATE: return strings.problemPrivate;
            case READ_ONLY: return strings.problemReadOnly;
            case NOT_API: return strings.problemNotApi;
            case LOCAL_NAME: return strings.problemLocalName;
            case TLS: return strings.problemTls;
            case LIMIT: return strings.problemLimit;
            default: return strings.problemOther;
        }
    }

    /** What raised the banner works again. */
    private void cleared(Trouble from) {
        if (bannerOwner == from) clearBanner();
        // Nor does the plugin's page go on saying it.
        if (statusError && statusOwner == from) report();
    }

    private void clearBanner() {
        banner = null;
        bannerOwner = null;
    }

    static RecipeSource.SourceException unexpected(Throwable bug) {
        return new RecipeSource.SourceException(RecipeSource.SourceException.Kind.PARSE, "Cook Mode could not read the answer: " + bug, bug);
    }

    private void status(String message, boolean error) {
        statusError = error;
        statusOwner = null;
        if (host != null) host.status(message.length() > 1000 ? message.substring(0, 1000) : message, error);
    }

    /** The plugin page's status line. */
    private void report() {
        String problem = settings.problem();
        String missed = missedTimers == 0 ? "" : " " + missedTimers + (missedTimers == 1 ? " timer" : " timers") + " ended long ago, while the kiosk was restarting.";
        if (problem != null) {
            status(problem, true);
        } else if (planProblem != null) {
            // No page says Connected while the plan cannot be read.
            status(planProblem.getMessage() + missed, true);
        } else if (planReadAt < 0) {
            status("Reading the meal plan." + missed, false);
        } else {
            int count = 0;
            LocalDate today = LocalDate.now(clock);
            for (RecipeSource.Planned meal : plan) if (meal.date.equals(today)) count++;
            LocalTime read = Instant.ofEpochMilli(planReadAt).atZone(clock.getZone()).toLocalTime().withSecond(0).withNano(0);
            status("Connected. " + count + (count == 1 ? " meal" : " meals") + " planned today. Read at " + read + "." + missed, false);
        }
    }

    private void testAlarm(String run) {
        ui.testAlarm((ok, message) -> {
            try {
                host().setupResult(run, ok ? "success" : "error", message);
            } catch (RuntimeException sessionEnded) {
                // The plugin stopped while the sound played.
            }
        });
    }

    private void testConnection(String run) {
        final Settings current = settings;
        background(() -> {
            RecipeSource trying;
            synchronized (this) {
                // A source already reading this server knows what it has learned of the key, which a new one would not.
                RecipeSource twin = source != null && current.sameServer(settings) ? source.twin() : null;
                trying = twin != null ? twin : sources.create(current);
                probe = trying;
            }
            try {
                if (!host().setupResult(run, "running", "Connecting to " + current.serverUrl)) return;
                host().setupResult(run, "success", trying.probe());
            } catch (RecipeSource.SourceException failed) {
                host().setupResult(run, "error", failed.getMessage());
            } catch (RuntimeException bug) {
                host().setupResult(run, "error", "Cook Mode could not test this: " + bug.getClass().getSimpleName());
            }
        });
    }

    private synchronized PluginHost host() {
        if (host == null) throw new IllegalStateException("The plugin stopped");
        return host;
    }

    /** Run network work on the plugin's own thread. An exception there would end the app, so none gets out. */
    private void background(Runnable task) {
        try {
            net.execute(() -> {
                try {
                    task.run();
                } catch (RuntimeException | Error failed) {
                    // Anything leaving this thread would end the app. Usually KS has just revoked the host before stop.
                    reportFailure(failed);
                }
            });
        } catch (RejectedExecutionException stopping) {
            // The plugin is stopping.
        }
    }

    private synchronized void reportFailure(Throwable failed) {
        try {
            if (host != null) status("Cook Mode: " + failed, true);
        } catch (RuntimeException sessionEnded) {
            // Nothing is left to tell.
        }
    }

    // Main view actions.

    @Override public synchronized void close() {
        if (host == null) return;
        if (shown) host.hideOverlay(MAIN);
        // KS says when the view has gone, and in Compass's center it stays.
        if (viewShown) ui.closeView();
        // One that KS is bringing goes when it is here.
        if (opening == Opening.COMING) opening = Opening.UNWANTED;
        else if (opening == Opening.ASKING) arrived();
        closed();
    }

    // The kiosk view.

    /**
     * The kiosk view came on screen: by a swipe in Compass, its Quick Controls tile, a gesture or its link, or because
     * open() asked for it. The window goes, since KS draws its own views over it, and one panel on screen is enough.
     * ks://view/cook-mode/cook/cooking and .../meal/ID lead where openCookMode's links do.
     */
    @Override public synchronized void viewShown(List<String> args) {
        if (host == null) return;
        boolean was = onScreen();
        // A link to a page is the cook's own, and not the view that was taken back a moment ago.
        boolean unwanted = opening == Opening.UNWANTED && (args == null || args.isEmpty());
        arrived();
        viewShown = true;
        lastTouch = clock.millis();
        idleExpired = false;
        if (shown) {
            host.hideOverlay(MAIN);
            shown = false;
        }
        hideDockNow();
        if (!was) cameUp();
        follow(args == null ? Collections.<String>emptyList() : args);
        updateAwake();
        publishState();
        if (unwanted) close();
    }

    @Override public synchronized void viewHidden() {
        if (host == null || !viewShown) return;
        viewShown = false;
        left();
    }

    /** Back in the header goes where the page's own back button goes. On the first page KS closes the view. */
    @Override public synchronized boolean viewBack() {
        if (host == null) return false;
        switch (page) {
            case RECIPE: home(); return true;
            case STEP: backToRecipe(); return true;
            case FINISH: previous(); return true;
            default: return false;
        }
    }

    @Override public synchronized void viewTab(String tab) {
        if (host == null) return;
        if (TAB_TODAY.equals(tab)) home();
        else if (TAB_COOKING.equals(tab)) resumeCooking();
    }

    /** Back on the first page. */
    private void firstPage() {
        page = Model.Page.HOME;
        clearBanner();
        if (onScreen()) needRecipes();
    }

    @Override public synchronized void home() {
        if (host == null) return;
        firstPage();
        quiet();
        updateAwake();
        changed();
    }

    @Override public synchronized void search(String text) {
        if (host == null) return;
        query = text == null ? "" : text.trim();
        clearBanner();
        loadRecipes(1);
        changed();
    }

    @Override public synchronized void showOrder(RecipeSource.Order next) {
        if (host == null || (next == order && cookbook.isEmpty())) return;
        order = next;
        cookbook = "";
        loadRecipes(1);
        changed();
    }

    @Override public synchronized void showCookbook(RecipeSource.Cookbook book) {
        if (host == null || book.id.equals(cookbook)) return;
        order = RecipeSource.Order.NAME;
        cookbook = book.id;
        loadRecipes(1);
        changed();
    }

    @Override public synchronized void loadMore() {
        if (host != null && recipesMore && !recipesLoading) {
            loadRecipes(recipesPage + 1);
            changed();
        }
    }

    @Override public synchronized void refresh() {
        if (host == null) return;
        // Whatever page it is said on, the shopping is what did not work. The first page has a button of its own to read
        // everything again, which means the plan and the recipes too. What another page still lacks may have said so before
        // the shopping's banner came over that, so it is asked for as well.
        boolean shop = bannerOwner == Trouble.SHOP;
        clearBanner();
        if (shop) shopping.retry();
        if (page == Model.Page.RECIPE && recipe == null && !recipeId.isEmpty()) {
            if (!recipeLoading) loadRecipe();
        } else if (!shop || page == Model.Page.HOME) {
            loadPlan();
            loadRecipes(1);
            loadCookbooks();
            retryResume();
        }
        if (page == Model.Page.FINISH && logFailed) logCooked();
        changed();
    }

    @Override public synchronized void openPlanned(RecipeSource.Planned meal) {
        if (host == null) return;
        if (meal.recipeId == null) {
            // A note such as "leftovers" has no recipe. Its title is the best guess at one, in whatever cookbook that is.
            cookbook = "";
            search(meal.title);
            return;
        }
        openById(meal.recipeId, meal.title, meal.image, meal.servings);
    }

    @Override public synchronized void openRecipe(RecipeSource.Summary summary) {
        if (host != null) openById(summary.id, summary.name, summary.image, 0);
    }

    @Override public synchronized void resumeCooking() {
        if (host == null) return;
        if (resume != null) {
            // It comes back at its step as soon as its recipe is here.
            page = Model.Page.RECIPE;
            retryResume();
        } else if (recipe != null) {
            page = cooking ? Model.Page.STEP : Model.Page.RECIPE;
        } else {
            return;
        }
        updateAwake();
        changed();
    }

    private void openById(String id, String name, String image, double planned) {
        // Cooking another recipe forgets this one's place, so it must be meant.
        boolean other = !id.equals(recipeId);
        if (other && cooking && recipe != null && underWay()) {
            ask(String.format(strings.replaceRecipe, recipe.name, pageIndex + 1), strings.replace, () -> openNow(id, name, image, planned));
        } else if (other && resume != null && resume.page > 0) {
            ask(String.format(strings.replaceRecipe, recipeName, resume.page + 1), strings.replace, () -> openNow(id, name, image, planned));
        } else {
            openNow(id, name, image, planned);
        }
    }

    private void openNow(String id, String name, String image, double planned) {
        clearBanner();
        page = Model.Page.RECIPE;
        // The recipe being cooked comes back as it was left. One only looked at takes the servings of the meal now chosen,
        // which may be another of the plan's meals with the same recipe.
        if (id.equals(recipeId) && recipe != null) {
            if (cooking) page = Model.Page.STEP;
            else if (planned > 0) {
                plannedServings = planned;
                servings = planned;
            }
            updateAwake();
            changed();
            return;
        }
        // So does one from before a restart, as soon as its recipe is here.
        if (id.equals(recipeId) && resume != null) {
            retryResume();
            updateAwake();
            changed();
            return;
        }
        // The one set aside, before what was to replace it has even come.
        if (stash != null && id.equals(stash.id)) {
            forget();
            comeBack();
            changed();
            return;
        }
        if (waitingAside != null && id.equals(waitingAside.recipe)) {
            forget();
            waitBack();
            retryResume();
            updateAwake();
            changed();
            return;
        }
        if ((cooking && recipe != null) || resume != null) keepCookingCard();
        // Set aside, not ended: this recipe may not come, and the recipe in hand cannot be read again while the server is away.
        if (cooking && recipe != null) stash = new Stash(recipe, recipeId, recipeImage, servings, pages, pagedSplit, pageIndex, new HashSet<>(folded), sessionStart, copyChecked(), logged, logFailed);
        if (resume != null) waitingAside = resume;
        forget();
        recipeId = id;
        recipeName = name;
        recipeImage = image;
        plannedServings = planned;
        loadRecipe();
        updateAwake();
        changed();
    }

    private void loadRecipe() {
        final RecipeSource current = source;
        if (current == null) return;
        final String id = recipeId;
        final int generation = ++recipeGeneration;
        final boolean tell = settings.markCooked != Settings.MarkCooked.NEVER;
        final boolean split = settings.splitSteps;
        recipeLoading = true;
        background(() -> {
            Recipe read = null;
            List<Pages.Page> paged = null;
            RecipeSource.SourceException problem = null;
            try {
                read = current.recipe(id);
                // A long recipe takes a while to page and to search for hints, which must not keep the main thread waiting.
                paged = Pages.of(read, split);
                Hints.prepare(read);
            } catch (RecipeSource.SourceException failed) {
                problem = failed;
            } catch (RuntimeException | Error bug) {
                // A recipe that cannot be paged is no recipe to cook. Hints that cannot be found are none.
                if (paged == null) read = null;
                else read.hints = Hints.NONE;
                if (read == null) problem = unexpected(bug);
            }
            synchronized (this) {
                if (host == null || generation != recipeGeneration) return;
                recipeLoading = false;
                if (read != null) {
                    boolean replaced = stash != null || waitingAside != null;
                    stash = null;
                    waitingAside = null;
                    recipe = read;
                    recipeName = read.name;
                    if (!read.image.isEmpty()) recipeImage = read.image;
                    servings = plannedServings > 0 ? plannedServings : read.servings;
                    // Changed while it came: paged again for the setting now, before a saved session picks up its page. Seldom.
                    pages = split == settings.splitSteps ? paged : Pages.of(read, settings.splitSteps);
                    pagedSplit = settings.splitSteps;
                    pageIndex = 0;
                    folded.clear();
                    pageGeneration++;
                    checked.clear();
                    cleared(Trouble.RECIPE);
                    if (replaced) fire("cookingFinished");
                    if (resume != null) pickUp();
                } else {
                    recipeFailed(problem);
                }
                changed();
            }
            // The app's recently viewed list, where it keeps one. A read-only token cannot, which costs nothing here.
            if (read != null && tell) {
                try {
                    current.viewed(id);
                } catch (RecipeSource.SourceException ignored) {
                    // Only the app's own list misses it.
                }
            }
        });
    }

    /** The steps paged again for a changed setting, on the network thread. Until then the old pages stay. */
    private void repage() {
        final Recipe paging = recipe;
        final boolean split = settings.splitSteps;
        final int generation = ++pageGeneration;
        background(() -> {
            List<Pages.Page> paged = Pages.of(paging, split);
            synchronized (this) {
                if (host == null || generation != pageGeneration || recipe != paging || split != settings.splitSteps) return;
                refold(paged);
                pages = paged;
                pagedSplit = split;
                pageIndex = settings.allSteps ? firstOpen() : Math.min(pageIndex, Math.max(0, pages.size() - 1));
                changed();
            }
        });
    }

    /** The recipe did not come. A session from before a restart tries again later, and one set aside comes back. */
    private void recipeFailed(RecipeSource.SourceException problem) {
        if (resume != null && problem != null && problem.kind == RecipeSource.SourceException.Kind.NOT_FOUND) {
            // Gone from the server, so there is nothing to come back to.
            endSession();
            if (page == Model.Page.RECIPE) page = Model.Page.HOME;
            updateAwake();
            updateDock();
        } else if (resume != null) {
            ui.cancel(resumeTask);
            // A server that is not up or not ready yet costs nothing to ask again soon. One that answers with an error may well count it.
            boolean answered = problem != null && (problem.kind == RecipeSource.SourceException.Kind.SERVER || problem.kind == RecipeSource.SourceException.Kind.PARSE)
                && !problem.passing && source != null && source.countsRequests();
            ui.post(resumeTask, answered ? RESUME_SLOWLY_MS : RESUME_AGAIN_MS);
        } else if (stash != null) {
            comeBack();
        } else if (waitingAside != null) {
            waitBack();
        }
        failed(problem, Trouble.RECIPE);
    }

    /** The session from before a restart goes back to waiting for its own recipe. */
    private void waitBack() {
        resume = waitingAside;
        waitingAside = null;
        recipeId = resume.recipe;
        recipeName = resume.name;
        recipeImage = "";
        plannedServings = resume.servings;
        ui.cancel(resumeTask);
        ui.post(resumeTask, RESUME_AGAIN_MS);
        updateDock();
    }

    private void comeBack() {
        Stash left = stash;
        stash = null;
        recipe = left.recipe;
        recipeId = left.id;
        recipeName = left.recipe.name;
        recipeImage = left.image;
        servings = left.servings;
        pages = left.pages;
        pagedSplit = left.pagedSplit;
        pageIndex = left.pageIndex;
        folded.clear();
        folded.addAll(left.folded);
        // The settings may have changed while it was set aside, before its pages were made again.
        settleFolds();
        if (pagedSplit != settings.splitSteps) repage();
        sessionStart = left.started;
        checked.clear();
        checked.addAll(left.checked);
        logged = left.logged;
        logFailed = left.logFailed;
        cooking = true;
        if (page == Model.Page.RECIPE) page = Model.Page.STEP;
        updateAwake();
        updateDock();
    }

    /** Forget the recipe being cooked. Timers keep running, and while another recipe is open they show the name of their own. */
    private void endSession() {
        boolean was = cooking || resume != null || stash != null || waitingAside != null;
        forget();
        stash = null;
        waitingAside = null;
        if (was) fire("cookingFinished");
    }

    private void forget() {
        quiet();
        cooking = false;
        recipe = null;
        recipeId = "";
        recipeName = "";
        recipeImage = "";
        recipeLoading = false;
        recipeGeneration++;
        pages = Collections.emptyList();
        pageIndex = 0;
        folded.clear();
        steps = null;
        stepsPages = null;
        servings = 0;
        checked.clear();
        logged = false;
        logging = false;
        logFailed = false;
        linkOpen = false;
        resume = null;
        ui.cancel(resumeTask);
        answered();
    }

    @Override public synchronized void changeServings(int direction) {
        if (host == null || recipe == null || recipe.servings <= 0) return;
        double step = servings > 2 || (servings == 2 && direction > 0) ? 1 : 0.5;
        double next = servings + direction * step;
        if (next < 0.5 || next > 99) return;
        servings = next;
        changed();
    }

    @Override public synchronized void toggle(Recipe.Ingredient ingredient) {
        if (host == null) return;
        if (!checked.remove(ingredient)) checked.add(ingredient);
        changed();
    }

    @Override public synchronized void shop() {
        if (host == null || recipe == null) return;
        final Recipe meal = recipe;
        if (shopping.state(meal, checked) == Shopping.State.DONE) {
            ask(strings.shopAgainAsk, strings.shopAgain, () -> shopping.addAgain(meal, servings, checked));
            askedToShop = true;
            return;
        }
        shopping.add(meal, servings, checked);
        changed();
    }

    /** What the shopping needs of the panel. Called under its lock, except from the network thread's own work. */
    private final class Shopper implements Shopping.Owner {
        @Override public void background(Runnable task) {
            Cook.this.background(task);
        }

        @Override public void changed() {
            Cook.this.changed();
        }

        /** On whichever page the cook is by now, so the question names the recipe. */
        @Override public boolean choose(Recipe of, List<RecipeSource.ShoppingList> lists, Consumer<RecipeSource.ShoppingList> chosen) {
            if (!onScreen() || confirmText != null) return false;
            // All at once, since the view may draw at any moment.
            choices = Collections.unmodifiableList(new ArrayList<>(lists));
            Cook.this.chosen = chosen;
            confirmText = String.format(strings.shopWhich, CardData.clip(of.name, TRAIL_MOST));
            askedOn = page;
            askedToShop = true;
            return true;
        }

        @Override public void failed(Recipe of, RecipeSource.SourceException problem) {
            Cook.this.failed(problem, Trouble.SHOP);
            banner = String.format(strings.shopFailed, CardData.clip(of.name, TRAIL_MOST));
        }

        /** What another recipe could not put there is still so, and the banner that says it has the way to try again. */
        @Override public void done() {
            if (bannerOwner != Trouble.SHOP || !shopping.failed()) cleared(Trouble.SHOP);
        }
    }

    @Override public synchronized void startCooking() {
        if (host == null || recipe == null || pages.isEmpty()) return;
        if (!cooking) {
            cooking = true;
            sessionStart = clock.millis();
            fire("cookingStarted");
        }
        page = Model.Page.STEP;
        lastTouch = clock.millis();
        quiet();
        updateAwake();
        changed();
        autoRead();
    }

    @Override public synchronized void openInApp() {
        if (host == null || recipe == null || recipe.webUrl.isEmpty()) return;
        final String address = recipe.webUrl;
        // Plugin overlays cover KS pages, so the view goes first.
        close();
        linkOpen = true;
        updateAwake();
        updateDock();
        host.executeCommand("showLinkPage", Collections.<String, Object>singletonMap("url", address), (ok, data, error) -> {
            if (!ok) status("Could not open " + address + ": " + error, true);
        });
    }

    @Override public synchronized void next() {
        if (host == null) return;
        if (page == Model.Page.RECIPE) {
            startCooking();
        } else if (page == Model.Page.STEP) {
            int onward = onward();
            if (onward >= 0) {
                if (settings.allSteps) folded.add(pageIndex);
                pageIndex = onward;
                quiet();
                changed();
                autoRead();
            } else {
                page = Model.Page.FINISH;
                quiet();
                if (settings.markCooked == Settings.MarkCooked.ALWAYS) logCooked();
                changed();
            }
        }
    }

    @Override public synchronized void previous() {
        if (host == null) return;
        if (page == Model.Page.FINISH) {
            page = Model.Page.STEP;
            changed();
        } else if (page == Model.Page.STEP) {
            // With every step folded, the last one opens again before any other.
            int back = folded.contains(pageIndex) ? pageIndex : pageIndex - 1;
            if (back >= 0) {
                folded.remove(back);
                pageIndex = back;
                quiet();
                changed();
                autoRead();
            } else {
                backToRecipe();
            }
        } else if (page == Model.Page.RECIPE) {
            home();
        }
    }

    @Override public synchronized void backToRecipe() {
        if (host == null || page != Model.Page.STEP) return;
        page = Model.Page.RECIPE;
        quiet();
        updateAwake();
        changed();
    }

    @Override public synchronized void fold(Model.Step step) {
        int at = place(step);
        if (host == null || !settings.allSteps || page != Model.Page.STEP || at < 0) return;
        int before = pageIndex;
        if (!folded.remove(at)) folded.add(at);
        pageIndex = firstOpen();
        // Another step than the one at hand, done ahead of its turn or looked at again, changes nothing for what is read aloud.
        boolean atHand = at == before || pageIndex != before;
        if (atHand) quiet();
        changed();
        if (atHand && !folded.contains(pageIndex)) autoRead();
    }

    /**
     * Which page this step is, or below zero when the steps were made again since the view showed it, as when they are split
     * otherwise. A touch that was already on its way must not land on whichever step has that number now.
     */
    private int place(Model.Step step) {
        return steps == null ? -1 : steps.indexOf(step);
    }

    /** Where Next leads: to the page after this one or, with every step on one page, the next step not folded. Below zero at the end. */
    private int onward() {
        for (int i = pageIndex + 1; i < pages.size(); i++) if (!folded.contains(i)) return i;
        return -1;
    }

    private int firstOpen() {
        for (int i = 0; i < pages.size(); i++) if (!folded.contains(i)) return i;
        return Math.max(0, pages.size() - 1);
    }

    /** Whether the recipe being cooked has a place worth asking about before it is forgotten. */
    private boolean underWay() {
        return pageIndex > 0 || !folded.isEmpty();
    }

    /**
     * The folds for the page at hand, after it came from a restart, from a recipe set aside or from the other layout: every
     * step before it is done. Where each step has the screen to itself, nothing is folded.
     */
    private void settleFolds() {
        if (!settings.allSteps) {
            folded.clear();
            return;
        }
        for (int i = 0; i < pageIndex; i++) folded.add(i);
        pageIndex = firstOpen();
    }

    /** The recipe's steps are about to be split otherwise. A step stays folded when all of it was. */
    private void refold(List<Pages.Page> paged) {
        Set<Integer> open = new HashSet<>();
        for (int i = 0; i < pages.size(); i++) if (!folded.contains(i)) open.add(pages.get(i).step);
        folded.clear();
        for (int i = 0; i < paged.size(); i++) if (!open.contains(paged.get(i).step)) folded.add(i);
    }

    /** False for the echo of a command that just ran: a gesture or a clap can fire twice. */
    private boolean firstTime(String command) {
        long now = clock.millis();
        if (command.equals(lastCommandName) && now - lastCommand < COMMAND_GAP_MS) return false;
        lastCommandName = command;
        lastCommand = now;
        return true;
    }

    /** A command given without touching the screen. A ringing timer takes it first, instead of what it asks for. */
    private boolean handsFree(String command) {
        if (!firstTime(command)) return false;
        if (!timers.ringing()) return true;
        silenceAlarm();
        return false;
    }

    /** nextStep and previousStep. With the panel closed, on its way or under a screensaver they only bring it back, so nothing moves unseen. */
    private void stepCommand(boolean forward) {
        if (!onScreen() || onItsWay() || awake.covered()) {
            open();
            return;
        }
        if (page == Model.Page.HOME) {
            if (recipe != null || resume != null) resumeCooking();
            else if (forward) cookToday();
            return;
        }
        if (forward) next();
        else previous();
    }

    /**
     * Today's next meal: the first planned from two hours ago on, or the day's last. From a plan read just now, since the
     * household may have changed tonight's dinner since the last read, which can be an hour ago.
     */
    private void cookToday() {
        LocalDate today = LocalDate.now(clock);
        // Also a plan read just before midnight that ends before today, as with one day of plan.
        boolean old = planReadAt < 0 || clock.millis() - planReadAt > PLAN_STALE_MS || planTo == null || planTo.isBefore(today);
        if (!open()) return;
        if (old && source != null) {
            // Opening the panel reads the plan when it was closed. When it was up already, this does. A read on its way is
            // waited for, unless it was asked before midnight for days that end before today.
            if (!planLoading || planLoadingTo.isBefore(today)) loadPlan();
            chooseOn = page;
            chooseWith = recipeId;
            return;
        }
        chooseToday();
    }

    private void chooseToday() {
        LocalDate today = LocalDate.now(clock);
        LocalTime time = LocalTime.now(clock);
        int minutes = time.getHour() * 60 + time.getMinute() - 120;
        RecipeSource.Planned chosen = null;
        // A meal planned for several days, such as Mealie's for a whole week, has no hour of its own on any of them. It
        // is today's meal only when nothing else is planned.
        RecipeSource.Planned spread = null;
        for (RecipeSource.Planned meal : plan) {
            if (!meal.date.equals(today) || meal.recipeId == null) continue;
            if (meal.spread) {
                if (spread == null) spread = meal;
                continue;
            }
            if (chosen == null || chosen.slotOrder < minutes) chosen = meal;
            if (meal.slotOrder >= minutes) {
                chosen = meal;
                break;
            }
        }
        if (chosen == null) chosen = spread;
        if (chosen != null) openPlanned(chosen);
        else home();
    }

    // Reading aloud.

    @Override public synchronized void read() {
        if (host == null) return;
        String text;
        if (page == Model.Page.STEP) text = PlainText.forSpeech(currentText());
        else if (page == Model.Page.RECIPE && recipe != null) text = ingredientsForSpeech();
        else return;
        speak(text);
    }

    private void autoRead() {
        if (settings.autoRead && page == Model.Page.STEP) speak(PlainText.forSpeech(currentText()));
    }

    private String ingredientsForSpeech() {
        StringBuilder text = new StringBuilder();
        double factor = recipe.factor(servings);
        for (Recipe.Ingredient ingredient : recipe.ingredients()) {
            if (text.length() > 0) text.append(". ");
            text.append(ingredient.line(factor, strings.language));
        }
        return text.toString();
    }

    private void speak(String text) {
        if (text.isEmpty()) return;
        switch (settings.voice) {
            case TABLET:
                ui.speak(text, strings.locale);
                break;
            case HOME_ASSISTANT:
                announce(text);
                break;
            default:
                break;
        }
    }

    /**
     * Home Assistant's voice, which is how a kiosk gets a Slovenian one, through the kiosk's own announce action. A plain
     * assist_satellite.announce would lay KS's announcement card over the step being read.
     */
    private void announce(String text) {
        List<String> nodes = announceNodes();
        if (nodes.isEmpty()) {
            status("Set the kiosk's ESPHome node under Read aloud, such as ks_kitchen.", true);
            return;
        }
        spoke = true;
        speech = text;
        speechTries = 0;
        ui.cancel(speechTask);
        announce(text, nodes, 0);
    }

    private void announce(String text, List<String> nodes, int index) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("message", text);
        data.put("url", "");
        data.put("volume", 0);
        data.put("repeat", 0);
        data.put("repeat_pause", 0);
        data.put("chime", false);
        data.put("chime_file", "");
        data.put("tts_engine", "");
        data.put("tts_language", "");
        data.put("tts_voice", "");
        data.put("audio_only", true);
        try {
            host.haCall(espHomeCall(nodes.get(index) + "_announce", data), (ok, result, error) -> announced(ok, error, text, nodes, index));
        } catch (RuntimeException refused) {
            // KS limits calls to Home Assistant. The step is still on the screen.
        }
    }

    private synchronized void announced(boolean ok, String error, String text, List<String> nodes, int index) {
        if (host == null) return;
        try {
            String answer = error == null ? "" : error;
            if (ok) assistantNode = nodes.get(index);
            // Not if the cook has moved on while that was asked: only the next text is wanted now.
            else if (noSuchAction(answer) && index + 1 < nodes.size()) {
                if (text == speech) announce(text, nodes, index + 1);
            } else if (answer.contains("in a call")) readLater(text, nodes, index);
            // The answer can come later than the limit while it still speaks, so it must not be read twice.
            else if (!answer.startsWith("timeout")) status("Home Assistant could not read it aloud through " + nodes.get(index) + ": " + answer, true);
        } catch (RuntimeException sessionEnded) {
            // KS revokes the host before stop.
        }
    }

    /** Home Assistant's answer when an action does not exist, as code: message. */
    private static boolean noSuchAction(String answer) {
        return answer.startsWith("not_found") || answer.startsWith("service_not_found");
    }

    /** A kiosk before 2026.11.1 refuses while it still reads the last text. The newest text waits for it to finish. */
    private void readLater(String text, List<String> nodes, int index) {
        if (text != speech) return;
        if (++speechTries > SPEECH_TRIES) {
            status("The kiosk was still reading, so the newest text was not read.", true);
            return;
        }
        speechNodes = nodes;
        speechNode = index;
        ui.cancel(speechTask);
        ui.post(speechTask, SPEECH_AGAIN_MS);
    }

    /** Runs on the main thread: the kiosk may have finished reading by now. */
    private void speechAgain() {
        synchronized (this) {
            if (host != null && speech != null) announce(speech, speechNodes, speechNode);
        }
    }

    /** The node that worked, the one typed, or what KS calls a node for a device of this name. */
    private List<String> announceNodes() {
        if (!assistantNode.isEmpty()) return Collections.singletonList(assistantNode);
        if (!settings.kioskNode.isEmpty()) return Collections.singletonList(settings.kioskNode);
        // KS leaves out letters such as š from a new node. The bare name is not tried: it may be another ESPHome device's.
        Set<String> nodes = new LinkedHashSet<>();
        for (String slug : new String[] {Settings.ksSlug(deviceName), Settings.slug(deviceName)}) {
            if (!slug.isEmpty()) nodes.add("ks_" + slug);
        }
        return new ArrayList<>(nodes);
    }

    private static Map<String, Object> espHomeCall(String service, Map<String, Object> data) {
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("type", "call_service");
        message.put("domain", "esphome");
        message.put("service", service);
        message.put("service_data", data);
        return message;
    }

    /** Stop anything being read, by the tablet or by Home Assistant. */
    private void quiet() {
        ui.silence();
        speech = null;
        ui.cancel(speechTask);
        if (!spoke || noStopAction || assistantNode.isEmpty() || host == null) return;
        spoke = false;
        try {
            host.haCall(espHomeCall(assistantNode + "_announce_stop", Collections.<String, Object>emptyMap()), (ok, result, error) -> {
                // Kiosks before 2026.11.1 have no such action. Then the reading goes on to its end, and the next one waits for it.
                if (!ok && error != null && noSuchAction(error)) stopActionMissing();
            });
        } catch (RuntimeException refused) {
            // KS limits calls to Home Assistant. The reading goes on to its end.
        }
    }

    private synchronized void stopActionMissing() {
        noStopAction = true;
    }

    // Timers.

    @Override public synchronized void startTimer(String label, int seconds) {
        // With every step on one page a new timer from the sheet can be for any of them, so it is named for none.
        if (host != null) startTimer(page == Model.Page.STEP && !settings.allSteps ? pageIndex : -1, label, seconds);
    }

    /** A timer of the page with this number, or of none below zero. */
    private void startTimer(int at, String label, int seconds) {
        String name = recipeId.isEmpty() ? "" : recipe != null ? recipe.name : recipeName;
        String named = at < 0 ? label : strings.stepWord + " " + (at + 1) + " · " + label;
        int id = timers.start(named, seconds, recipeId, name, origin(at), clock.millis());
        if (id == 0) {
            banner = strings.tooManyTimers;
            bannerOwner = Trouble.TIMERS;
        } else {
            kiosk.started(id, named, seconds);
        }
        timersChanged();
    }

    @Override public synchronized boolean stepTimer(String label, int seconds) {
        return stepTimer(pageIndex, label, seconds);
    }

    @Override public synchronized boolean stepTimer(Model.Step step, String label, int seconds) {
        return stepTimer(place(step), label, seconds);
    }

    /** The timer named by the words of the page with this number, or of none below zero. */
    private boolean stepTimer(int step, String label, int seconds) {
        if (host == null) return true;
        int at = page == Model.Page.STEP ? step : -1;
        for (Timers.Timer timer : timers.list(clock.millis())) {
            if (timer.total == seconds && timer.step == origin(at) && timer.recipe.equals(recipeId)) return false;
        }
        startTimer(at, label, seconds);
        return true;
    }

    /**
     * What a timer keeps of the page with this number: the recipe's own step and which part of it the page is, or -1 for no
     * page. Unlike the number it stays the same when the steps are split otherwise, so no timer is taken for one of another step.
     */
    private int origin(int at) {
        if (at < 0 || at >= pages.size()) return -1;
        Pages.Page from = pages.get(at);
        return from.part * PART_APART + from.step;
    }

    /** The first of the step's timers that does not run yet. */
    private void startStepTimer() {
        if (recipe == null || page != Model.Page.STEP || pages.isEmpty()) return;
        Pages.Page current = pages.get(pageIndex);
        // The step's own time belongs to its first page. A later page has only the words on it.
        List<StepText.Run> runs = current.part == 0 ? StepText.timers(recipe.steps.get(current.step), currentText(), "min") : StepText.runs(currentText());
        for (StepText.Run run : runs) {
            if (run.timer() && stepTimer(run.text, run.seconds)) return;
        }
    }

    /**
     * A gesture, a clap, a key or the stop word, any of which can fire by accident: the first only silences, so it cannot
     * remove the only trace of what ended. A second one, or a touch, takes it away.
     */
    private void silenceAlarm() {
        // The kiosk's ring ends with its timer. Here that one stays on show, silenced like the others.
        stopKiosk();
        hush();
    }

    /** Silence what rings here, or take it away when that is silent already. */
    private void hush() {
        if (!timers.ringsHere()) return;
        if (timers.hush()) timersChanged();
        else stopAlarm();
    }

    /** Stop what the kiosk rings. */
    private void stopKiosk() {
        for (Timers.Timer timer : timers.list(clock.millis())) if (timer.state == Timers.State.RINGING) kiosk.release(timer.id);
    }

    /** One more minute: for the timers that ring, or else on the one that rings next. */
    private void addMinute() {
        followClock();
        long now = clock.millis();
        boolean ringing = timers.ringing();
        for (Timers.Timer timer : timers.list(now)) {
            if (ringing && timer.state == Timers.State.RINGING) {
                addTime(timer.id, 60);
            } else if (!ringing && timer.state == Timers.State.RUNNING) {
                addTime(timer.id, 60);
                break;
            }
        }
        timersChanged();
    }

    /** More or less time for this timer, also at the kiosk. */
    private boolean addTime(int id, int seconds) {
        boolean rang = rings(id);
        if (!timers.add(id, seconds, clock.millis())) return false;
        if (rang) kiosk.again(id);
        else kiosk.changed(id);
        return true;
    }

    @Override public synchronized void pauseTimer(int id) {
        if (host == null) return;
        followClock();
        if (!timers.pause(id, clock.millis())) return;
        kiosk.changed(id);
        timersChanged();
    }

    @Override public synchronized void resumeTimer(int id) {
        if (host == null || !timers.resume(id, clock.millis())) return;
        kiosk.changed(id);
        timersChanged();
    }

    @Override public synchronized void addToTimer(int id, int seconds) {
        if (host == null) return;
        followClock();
        if (addTime(id, seconds)) timersChanged();
    }

    @Override public synchronized void cancelTimer(int id) {
        if (host == null || !timers.cancel(id)) return;
        kiosk.release(id);
        timersChanged();
    }

    @Override public synchronized void stopAlarm() {
        if (host == null) return;
        stopKiosk();
        timers.dismissRinging();
        timersChanged();
    }

    @Override public synchronized List<Timers.Timer> timers() {
        if (host != null) followClock();
        return timers.list(clock.millis(), recipeId);
    }

    /** Setting the tablet's clock moves no timer, and shows that one from before a restart ended long ago. */
    private void followClock() {
        int late = timers.steady(clock.millis(), ui.elapsed(), LATE_RING_MS);
        // A moved end must be saved now: a restart before the next save would read the end from before the clock was set.
        boolean moved = timers.takeMoved();
        if (late == 0 && !moved) return;
        if (late > 0) {
            missedTimers += late;
            report();
        }
        timersChanged();
    }

    /** A timer started, moved, stopped or rang. */
    private void timersChanged() {
        postDue();
        if (bannerOwner == Trouble.TIMERS && timers.room()) clearBanner();
        updateSound();
        updateAwake();
        updateDock();
        render();
        publishState();
        saveSoon();
    }

    private void updateSound() {
        boolean sound = timers.sounds() && settings.tone != Settings.Tone.SILENT;
        if (sound != alarmOn || (sound && restartSound)) {
            alarmOn = sound;
            ui.alarm(sound);
        }
        restartSound = false;
    }

    private void postDue() {
        followClock();
        ui.cancel(dueTask);
        long next = timers.nextDue();
        if (next >= 0) ui.post(dueTask, Math.min(DUE_CHECK_MS, Math.max(1, next - clock.millis())));
    }

    /** Runs on the main thread when the next timer is due, and in any case every so often. */
    private void due() {
        synchronized (this) {
            if (host == null) return;
            try {
                followClock();
                if (timers.due(clock.millis()).isEmpty()) {
                    postDue();
                    // Shows the card over other apps now if KS refused it, and does nothing otherwise.
                    updateOverApps();
                } else {
                    rang();
                }
            } catch (RuntimeException sessionEnded) {
                // KS revokes the host just before stop, and an exception here would end the app.
            }
        }
    }

    /** A timer has begun to ring, here or at the kiosk. */
    private void rang() {
        restartSound = true;
        // A new reason to look, so the wait before the screen may sleep starts over.
        lastTouch = clock.millis();
        idleExpired = false;
        // The screen must show it. Holding also wakes a sleeping screen.
        guardCommand("stopScreensaver");
        fire("timerDone");
        timersChanged();
    }

    // The screen hold.

    @Override public synchronized void touched() {
        if (host == null) return;
        lastTouch = clock.millis();
        // The cook is doing something else now, so Cook today's meal does not open over it once the plan is in.
        chooseOn = null;
        if (idleExpired) {
            idleExpired = false;
            updateAwake();
        }
        // A first page in use shows a plan read half-hourly, though an app such as Norish 0.25 is read less often while nobody looks.
        if (onScreen() && page == Model.Page.HOME && !planLoading && planAskedAt >= 0 && clock.millis() - planAskedAt > PLAN_REFRESH_MS) loadPlan();
    }

    /** Held while a recipe is up, a timer rings or a KS page opened from here may be up, until the idle limit. */
    private void updateAwake() {
        if (settings == null) return;
        boolean onRecipe = onScreen() && page != Model.Page.HOME;
        boolean want = !idleExpired && ((settings.keepAwake && (onRecipe || linkOpen)) || timers.ringing());
        awake.hold(want);
        ui.keepScreenOn(want);
        if (want && !idlePosted) {
            idlePosted = true;
            ui.post(idleTask, Math.max(1, lastTouch + settings.awakeMinutes * 60_000L - clock.millis()));
        } else if (!want && idlePosted) {
            idlePosted = false;
            ui.cancel(idleTask);
        }
    }

    /** Runs on the main thread: a forgotten recipe must not keep the screen on all night. */
    private void idleCheck() {
        synchronized (this) {
            idlePosted = false;
            if (host == null || settings == null) return;
            try {
                long limit = settings.awakeMinutes * 60_000L;
                long left = lastTouch + limit - clock.millis();
                if (left > 0) {
                    idlePosted = true;
                    ui.post(idleTask, left);
                } else {
                    idleExpired = true;
                    linkOpen = false;
                    updateAwake();
                }
            } catch (RuntimeException sessionEnded) {
                // As above.
            }
        }
    }

    /** How often the plan is read while nobody asks: half-hourly, unless the app needs pauses, as Norish 0.25 does. The save rides along. */
    private long planEvery() {
        RecipeSource current = source;
        return current == null ? PLAN_REFRESH_MS : current.planRefresh(PLAN_REFRESH_MS);
    }

    /** Runs on the main thread: keeps the meal plan and Home Assistant's view of it current. */
    private void planTick() {
        synchronized (this) {
            if (host == null) return;
            try {
                if (!planLoading) loadPlan();
                retryResume();
                // What is saved says when this kiosk was last up, so a long wait on one step does not look like a kiosk that was off.
                if ((cooking && recipe != null) || resume != null || stash != null || waitingAside != null) {
                    savedKey = "?";
                    saveSoon();
                }
                ui.post(planTask, planEvery());
            } catch (RuntimeException sessionEnded) {
                // As above.
            }
        }
    }

    /**
     * Runs on the main thread just after midnight. Today's meals are then the ones the plan in hand has for the new day,
     * also for Home Assistant and the plugin's page, with no read, so the day turns on time however seldom the plan is read.
     */
    private void midnight() {
        synchronized (this) {
            if (host == null) return;
            try {
                // A plan that does not reach the new day, as with one day of plan, is read now.
                if (!planLoading && planTo != null && planTo.isBefore(LocalDate.now(clock))) loadPlan();
                // A trouble on the plugin's page stays until it is over.
                if (!statusError) report();
                publishState();
                if (onScreen()) changed();
                ui.post(midnightTask, untilMidnight());
            } catch (RuntimeException sessionEnded) {
                // As in planTick.
            }
        }
    }

    /**
     * The earliest day the recipe app's server may be on now: the tablet's, or UTC's when that is earlier. A server runs on
     * UTC by default, or on the tablet's zone when it is set so.
     */
    private LocalDate serverDay() {
        LocalDate today = LocalDate.now(clock);
        LocalDate utc = clock.instant().atZone(ZoneOffset.UTC).toLocalDate();
        return utc.isBefore(today) ? utc : today;
    }

    /** From now until a few seconds after the next midnight on the tablet's clock. */
    private long untilMidnight() {
        ZonedDateTime now = ZonedDateTime.now(clock);
        ZonedDateTime next = now.toLocalDate().plusDays(1).atStartOfDay(now.getZone()).plusSeconds(5);
        return Math.max(1_000L, Duration.between(now, next).toMillis());
    }

    @Override public synchronized void openFromDock() {
        if (host == null) return;
        // A touch like any other, which opening alone does not count when the panel is open already, behind another app.
        lastTouch = clock.millis();
        idleExpired = false;
        if (linkOpen) {
            linkOpen = false;
            guardCommand("hideOverlayPage");
        }
        open();
    }

    @Override public synchronized void problem(String message) {
        status(message, true);
    }

    @Override public Map<String, String> imageHeaders(String url) {
        RecipeSource current;
        synchronized (this) {
            current = source;
        }
        return current == null ? Collections.<String, String>emptyMap() : current.imageHeaders(url);
    }

    // Finishing.

    @Override public synchronized void logCooked() {
        final RecipeSource current = source;
        if (host == null || current == null || recipe == null || logged || logging) return;
        final Recipe meal = recipe;
        final String id = recipe.id;
        final double amount = servings;
        logging = true;
        logFailed = false;
        background(() -> {
            RecipeSource.SourceException problem = null;
            try {
                current.cooked(id, amount);
            } catch (RecipeSource.SourceException failed) {
                problem = failed;
            } catch (RuntimeException | Error bug) {
                problem = unexpected(bug);
            }
            synchronized (this) {
                if (host == null) return;
                // The meal may have gone by now, and this answer says nothing about the next one.
                if (recipe != meal) {
                    if (problem != null) status(problem.getMessage(), true);
                    return;
                }
                logging = false;
                if (problem == null) {
                    logged = true;
                    cleared(Trouble.LOG);
                } else {
                    logFailed = true;
                    failed(problem, Trouble.LOG);
                }
                if (page == Model.Page.FINISH) changed();
            }
        });
    }

    @Override public synchronized void endCooking() {
        if (host == null) return;
        boolean wasLink = linkOpen;
        endSession();
        page = Model.Page.HOME;
        clearBanner();
        if (wasLink) guardCommand("hideOverlayPage");
        // The window closes, and what is still on its way is not wanted any more. The kiosk view stays where the cook put it,
        // on its first page.
        if (shown || onItsWay()) close();
        else updateDock();
        if (onScreen()) needRecipes();
        updateAwake();
        changed();
    }

    @Override public synchronized void backToPlan() {
        if (host == null) return;
        endSession();
        firstPage();
        updateDock();
        updateAwake();
        changed();
    }

    @Override public synchronized void askEnd() {
        if (host == null) return;
        if (recipe != null && (underWay() || timers.any())) ask(String.format(strings.endAsk, recipe.name, pageIndex + 1), strings.endCooking, this::backToPlan);
        else if (resume != null) ask(String.format(strings.endAsk, recipeName, resume.page + 1), strings.endCooking, this::backToPlan);
        else backToPlan();
    }

    /** Put a question in the view. A yes runs the action. */
    private void ask(String question, String yes, Runnable action) {
        answered();
        confirmText = question;
        confirmLabel = yes;
        confirmed = action;
        askedOn = page;
        changed();
    }

    /** No question is up any more. */
    private void answered() {
        confirmed = null;
        confirmText = null;
        confirmLabel = null;
        askedToShop = false;
        choices = Collections.emptyList();
        chosen = null;
    }

    @Override public synchronized void confirm(boolean yes) {
        if (host == null) return;
        Runnable action = confirmed;
        answered();
        if (yes && action != null) action.run();
        changed();
    }

    @Override public synchronized void choose(RecipeSource.ShoppingList list) {
        if (host == null || !choices.contains(list)) return;
        Consumer<RecipeSource.ShoppingList> action = chosen;
        answered();
        action.accept(list);
        changed();
    }

    // Commands and triggers.

    /** A command nothing waits for. KS refuses one when too many are pending, which must not stop what comes after it. */
    private void guardCommand(String command) {
        try {
            host.executeCommand(command, NONE, (ok, data, error) -> {});
        } catch (RuntimeException refused) {
            // The sound and the page do not depend on it.
        }
    }

    private void fire(String trigger) {
        try {
            host.fireTrigger(trigger);
        } catch (IllegalStateException | UnsupportedOperationException | IllegalArgumentException unavailable) {
            // A gesture mapped to it simply does not run.
        }
    }

    // What the view shows.

    private void changed() {
        // A gesture, a command or the header can turn the page behind a question, which is then about nothing on show.
        if (confirmText != null && page != askedOn) answered();
        version++;
        render();
        saveSoon();
        publishState();
    }

    private void render() {
        if (settings == null) return;
        ui.render(model());
        // Over another app the dock shows with the panel open too, and names the step the panel is at.
        ui.renderDock(dockLine(), strings);
        header();
    }

    /**
     * The kiosk view's header: the recipe after the view's name, Back on every page but the first, and while a recipe is
     * being cooked two tabs, for the first page and for its step. Timers opens the sheet. The words are the panel's, in
     * its language, which the manifest's cannot be.
     */
    private void header() {
        if (!viewAvailable) return;
        boolean session = (cooking && recipe != null) || resume != null;
        String trail = page == Model.Page.HOME ? "" : CardData.clip(recipe != null ? recipe.name : recipeName, TRAIL_MOST);
        String today = settings.showPlan ? strings.today : strings.recipes;
        String active = page == Model.Page.HOME ? TAB_TODAY : TAB_COOKING;
        String key = trail + '\n' + (page != Model.Page.HOME) + '\n' + (session ? today + '\n' + strings.cooking + '\n' + active : "") + '\n' + strings.timers;
        if (key.equals(headerShown)) return;
        headerShown = key;
        KsViewHeader header = KsViewHeader.create().trail(trail).canGoBack(page != Model.Page.HOME);
        if (session) {
            header.addTab(TAB_TODAY, today, "mdi:calendar-today").addTab(TAB_COOKING, strings.cooking, "mdi:chef-hat").activeTab(active);
        } else {
            header.clearTabs();
        }
        header.addAction(ACTION_TIMERS, strings.timers, "mdi:timer-outline", false);
        ui.viewHeader(header);
    }

    private String currentText() {
        if (recipe == null || pages.isEmpty()) return "";
        return Pages.text(recipe, pages.get(Math.min(pageIndex, pages.size() - 1)), recipe.factor(servings), strings.decimalComma);
    }

    private String peek(int index) {
        if (recipe == null || index < 0 || index >= pages.size()) return "";
        return Pages.text(recipe, pages.get(index), recipe.factor(servings), strings.decimalComma);
    }

    /** What its page shows of one step, under this title, with these words and this note on its numbers. */
    private Model.Step step(int index, String title, String text, String note) {
        Pages.Page at = pages.get(index);
        Recipe.Step step = recipe.steps.get(at.step);
        List<StepText.Run> runs = StepText.runs(text);
        StepText.Run ownTimer = null;
        List<Recipe.Ingredient> ingredients = Collections.emptyList();
        // A step's own ingredients and time belong to its first page. A later one has only the words on it.
        if (at.part == 0) {
            ingredients = step.ingredients;
            if (step.seconds > 0) {
                boolean named = false;
                for (StepText.Run run : runs) named |= run.seconds == step.seconds;
                if (!named) ownTimer = StepText.timers(step, "", "min").get(0);
            }
        }
        return new Model.Step(index + 1, title, runs, ownTimer, ingredients, at.pictures, note);
    }

    /** What is said of a step whose numbers stay as written though the servings changed, or an empty string. */
    private String fixedNote(Recipe.Step step, double factor) {
        if (Math.abs(factor - 1) <= 0.001 || !Instructions.hasFixedNumbers(step)) return "";
        return String.format(strings.fixedNumbers, strings.servingsFor(recipe.servings, recipe.servingsText));
    }

    /** Every step for the page that shows them all. */
    private List<Model.Step> everyStep(double factor) {
        if (stepsPages == pages && stepsFactor == factor && stepsStrings == strings) return steps;
        // One line says of all the steps that their numbers stay as written. Where some do change, each step speaks for itself.
        boolean each = false;
        for (Recipe.Step step : recipe.steps) each |= Instructions.scales(step);
        List<Model.Step> all = new ArrayList<>();
        List<String> texts = Pages.texts(recipe, pages, factor, strings.decimalComma);
        stepsNote = "";
        String before = "";
        String note = "";
        for (int i = 0; i < pages.size(); i++) {
            Recipe.Step step = recipe.steps.get(pages.get(i).step);
            if (pages.get(i).part == 0) note = fixedNote(step, factor);
            if (!each && !note.isEmpty()) stepsNote = note;
            all.add(step(i, step.title.equals(before) ? "" : step.title, texts.get(i), each ? note : ""));
            before = step.title;
        }
        steps = Collections.unmodifiableList(all);
        stepsPages = pages;
        stepsFactor = factor;
        stepsStrings = strings;
        return steps;
    }

    private Model model() {
        LocalDate today = LocalDate.now(clock);
        double factor = recipe == null ? 1 : recipe.factor(servings);
        List<Model.Day> days = new ArrayList<>();
        List<RecipeSource.Planned> day = new ArrayList<>();
        days.add(new Model.Day(strings.today, day));
        LocalDate at = today;
        for (RecipeSource.Planned meal : plan) {
            if (meal.date.isBefore(today)) continue;
            if (!meal.date.equals(at)) {
                at = meal.date;
                day = new ArrayList<>();
                days.add(new Model.Day(strings.day(at, today), day));
            }
            day.add(meal);
        }
        Model.Step atHand = NO_STEP;
        List<Model.Step> all = null;
        String readyAround = "";
        if (recipe != null && !pages.isEmpty()) {
            int index = Math.min(pageIndex, pages.size() - 1);
            Recipe.Step step = recipe.steps.get(pages.get(index).step);
            atHand = step(index, step.title, currentText(), fixedNote(step, factor));
            if (settings.allSteps && page == Model.Page.STEP) all = everyStep(factor);
            long ready = cooking ? StepText.readyAt(sessionStart, recipe) : -1;
            if (ready > 0) {
                LocalTime time = java.time.Instant.ofEpochMilli(ready).atZone(clock.getZone()).toLocalTime();
                readyAround = String.format(strings.readyAround, strings.time(time));
            }
        }
        boolean canLog = (settings.markCooked == Settings.MarkCooked.ASK || logFailed) && recipe != null && !logged;
        // Norish tells only this week and this month, so the days after them are not known to be free. The plan in hand
        // reaches as far as the server's day allowed when it was read.
        boolean cut = source != null && source.planReach(planFrom != null ? planFrom : serverDay()).isBefore(today.plusDays(settings.planDays - 1));
        int resumeAt = cooking ? pageIndex + 1 : resume != null ? Math.max(0, resume.page) + 1 : 0;
        // The plan and the list are for the first page. Trouble with them has no place over a recipe that is here.
        boolean homeOnly = bannerOwner == Trouble.PLAN || bannerOwner == Trouble.LIST;
        return new Model(page, version, strings, settings.textSize, settings.textMost, homeOnly && page != Model.Page.HOME ? null : banner, confirmText, confirmLabel, strings.date(today), settings.configured(), days, planLoading,
            query, order, Collections.unmodifiableList(new ArrayList<>(recipes)), recipesLoading, recipesMore, cookbooks, cookbook,
            recipe, recipeName, recipeImage, recipeLoading, servings, factor, copyChecked(),
            recipe == null ? Collections.<Recipe.Ingredient>emptyList() : recipe.ingredients(), resumeAt, atHand.number, pages.size(), atHand.title, atHand.runs, atHand.ownTimer,
            atHand.ingredients, all != null ? "" : peek(pageIndex - 1), all != null ? "" : peek(pageIndex + 1), readyAround, settings.voice != Settings.Voice.OFF, settings.swipeSteps, all != null ? stepsNote : atHand.fixedNote, canLog, logged,
            cut ? strings.planCut : "", atHand.pictures, settings.showPlan, onward() < 0, all, all == null ? Collections.<Integer>emptySet() : new HashSet<>(folded),
            shopping.state(recipe, checked), choices);
    }

    private Set<Recipe.Ingredient> copyChecked() {
        Set<Recipe.Ingredient> copy = Collections.newSetFromMap(new IdentityHashMap<Recipe.Ingredient, Boolean>());
        copy.addAll(checked);
        return copy;
    }

    // Entities.

    private void publishCatalog() {
        published.clear();
        // A new session's cards have nothing yet.
        cardsSent.clear();
        cardsSentAt = -1;
        cardsPosted = false;
        cardsRetries = 0;
        cardsOff = false;
        cardsShown = 0;
        cardsKept = null;
        // What these calls publish need not go out again.
        published.put("view", CLOSED);
        published.put("cooking", "false");
        published.put("timer_ringing", "false");
        published.put("timers", "0");
        for (String empty : new String[] {"recipe", "step", "next_timer", "next_timer_ends", "today_meals"}) published.put(empty, "");
        host.publishSelect(VIEW, "Cook Mode view", new String[] {CLOSED, OPEN}, CLOSED);
        host.publishBinarySensor("cooking", "Cooking", "running", false);
        host.publishBinarySensor("timer_ringing", "Timer ringing", "sound", false);
        Map<String, Object> count = new LinkedHashMap<>();
        count.put("stateClass", "measurement");
        count.put("accuracyDecimals", 0);
        host.publishSensor("timers", "Timers", count, 0.0);
        host.publishTextSensor("recipe", "Recipe", "");
        host.publishTextSensor("step", "Step", "");
        host.publishTextSensor("next_timer", "Next timer", "");
        host.publishTextSensor("next_timer_ends", "Next timer ends", "");
        host.publishTextSensor("today_meals", "Today's meals", "");
    }

    /** Entities change only when their value does. Timers tick in the view, never here. */
    private void publishState() {
        if (host == null) return;
        String view = onScreen() ? OPEN : CLOSED;
        if (differs("view", view)) host.publishSelect(VIEW, "Cook Mode view", new String[] {CLOSED, OPEN}, view);
        // A recipe on its way to replace the one being cooked may not come, so that one still counts until it does.
        if (stash == null && waitingAside == null) publishSession();
        boolean ringing = timers.ringing();
        if (differs("timer_ringing", String.valueOf(ringing))) host.publishBinarySensor("timer_ringing", "Timer ringing", "sound", ringing);
        List<Timers.Timer> list = timers.list(clock.millis());
        if (differs("timers", String.valueOf(list.size()))) {
            Map<String, Object> count = new LinkedHashMap<>();
            count.put("stateClass", "measurement");
            count.put("accuracyDecimals", 0);
            host.publishSensor("timers", "Timers", count, (double) list.size());
        }
        String next = "";
        String ends = "";
        for (Timers.Timer timer : list) {
            if (timer.state != Timers.State.RUNNING) continue;
            ZonedDateTime at = java.time.Instant.ofEpochMilli(timer.value).atZone(clock.getZone()).withNano(0);
            next = timer.label + " " + strings.time(at.toLocalTime());
            ends = at.toOffsetDateTime().toString();
            break;
        }
        if (differs("next_timer", next)) host.publishTextSensor("next_timer", "Next timer", clip(next));
        if (differs("next_timer_ends", ends)) host.publishTextSensor("next_timer_ends", "Next timer ends", ends);
        StringBuilder meals = new StringBuilder();
        LocalDate today = LocalDate.now(clock);
        for (RecipeSource.Planned meal : plan) {
            if (!meal.date.equals(today)) continue;
            if (meals.length() > 0) meals.append("; ");
            if (!meal.slot.isEmpty()) meals.append(strings.slot(meal.slot)).append(": ");
            meals.append(meal.title);
        }
        if (differs("today_meals", meals.toString())) host.publishTextSensor("today_meals", "Today's meals", clip(meals.toString()));
        publishCards();
    }

    // Cards on a native dashboard.

    /**
     * What the cards read goes out when it changes, each key by itself. Several changes at once, such as taps through the
     * steps, go out together a little later, so KS's ten changes a second are never reached.
     */
    private void publishCards() {
        if (host == null || settings == null || cardsOff || cardsPosted) return;
        // Never longer than the gap, whatever the clock says.
        long wait = cardsSentAt < 0 ? 0 : Math.min(CARDS_GAP_MS, cardsSentAt + CARDS_GAP_MS - cardsNow());
        if (wait <= 0) {
            sendCards();
        } else {
            cardsPosted = true;
            ui.post(cardsTask, wait);
        }
    }

    /** Runs on the main thread: what changed since the cards were last told. */
    private void cardsDue() {
        synchronized (this) {
            cardsPosted = false;
            if (host == null || settings == null) return;
            try {
                sendCards();
            } catch (RuntimeException sessionEnded) {
                // KS revokes the host just before stop, and an exception here would end the app.
            }
        }
    }

    private void sendCards() {
        Map<String, Map<String, Object>> data;
        try {
            data = cardData();
        } catch (RuntimeException bug) {
            // The cards are an extra. Whatever is wrong with their data must not get in the way of the cooking.
            cardsOff = true;
            try {
                host.log("Cook Mode could not make its card data: " + bug);
            } catch (RuntimeException sessionEnded) {
                // Nothing is left to tell.
            }
            return;
        }
        boolean sent = false;
        boolean refused = false;
        for (Map.Entry<String, Map<String, Object>> entry : data.entrySet()) {
            if (entry.getValue().equals(cardsSent.get(entry.getKey()))) continue;
            try {
                host.publishCardData(entry.getKey(), entry.getValue());
                cardsSent.put(entry.getKey(), entry.getValue());
                sent = true;
            } catch (UnsupportedOperationException | LinkageError older) {
                // A Kiosk Satellite without cards for native dashboards. Nothing reads this there.
                cardsOff = true;
                return;
            } catch (IllegalArgumentException tooMuch) {
                // Past one of KS's limits, which the limits in CardData keep well under. KS keeps what it had, and the
                // same data is not offered again.
                cardsSent.put(entry.getKey(), entry.getValue());
            } catch (IllegalStateException notNow) {
                // Too many changes in KS's second, or the session has ended.
                refused = true;
                break;
            } catch (RuntimeException other) {
                // Whatever else KS has against the cards, the cooking goes on without them.
                cardsOff = true;
                return;
            }
        }
        if (sent) cardsSentAt = cardsNow();
        if (!refused) {
            cardsRetries = 0;
        } else if (cardsRetries < CARDS_TRIES) {
            cardsRetries++;
            cardsPosted = true;
            ui.post(cardsTask, CARDS_AGAIN_MS);
        }
    }

    /** KS counts its second on a clock nobody can set, so the gap is kept on one too, where the tablet has it. */
    private long cardsNow() {
        long steady = ui.elapsed();
        return steady >= 0 ? steady : clock.millis();
    }

    private Map<String, Map<String, Object>> cardData() {
        Map<String, Map<String, Object>> data = new LinkedHashMap<>();
        data.put(CardData.WORDS, CardData.words(strings));
        data.put(CardData.PLAN, CardData.plan(plan, LocalDate.now(clock), strings, planNote(), this::pictureIsOpen));
        // As for Home Assistant: a recipe on its way to replace the one being cooked may not come, so that one still counts.
        boolean aside = stash != null || waitingAside != null;
        if (!aside) cardsKept = null;
        data.put(CardData.COOKING, aside && cardsKept != null ? cardsKept : cookingCard());
        // As in the panel: a timer of another recipe than the one in hand says whose it is.
        data.put(CardData.TIMERS, CardData.timers(timers.list(clock.millis(), recipeId)));
        return data;
    }

    /** Called as a session is set aside, with its recipe and step still in hand. */
    private void keepCookingCard() {
        cardsKept = null;
        if (cardsOff) return;
        try {
            cardsKept = cookingCard();
        } catch (RuntimeException bug) {
            // The cards are an extra, and opening a recipe is not.
        }
    }

    private Map<String, Object> cookingCard() {
        if (cooking && recipe != null) return CardData.cooking(recipe.name, pages.isEmpty() ? 0 : pageIndex + 1, pages.size(), PlainText.forSpeech(currentText()), strings);
        if (resume != null) return CardData.cooking(recipeName, Math.max(0, resume.page) + 1, 0, "", strings);
        return CardData.cooking("", 0, 0, "", strings);
    }

    /** What the plan's card says under Today when the day has no meals: that, or what is in the way of knowing. */
    private String planNote() {
        if (!settings.configured()) return strings.notConfigured;
        // A plan read before midnight for days that end before today, as with one day of plan, says nothing of today.
        if (planReadAt >= 0 && planTo != null && !planTo.isBefore(LocalDate.now(clock))) return strings.nothingToday;
        return planProblem != null ? problemWords(planProblem) : strings.loading;
    }

    /** A card's picture is loaded by KS with nothing sent along, so only an address that needs no key is given to it. */
    private boolean pictureIsOpen(String url) {
        RecipeSource current = source;
        if (current == null) return false;
        Map<String, String> headers = current.imageHeaders(url);
        return headers != null && headers.isEmpty();
    }

    /**
     * A card came on screen. Its meals should be as fresh as the panel's are on opening, but an app that needs pauses
     * between reads, as Norish 0.25 does, keeps to its own pace, and a read that failed is not asked again at once.
     */
    private void cardsCameUp() {
        boolean stale = planAskedAt < 0 || clock.millis() - planAskedAt > PLAN_STALE_MS;
        if (source != null && !planLoading && stale && planEvery() <= PLAN_REFRESH_MS) loadPlan();
    }

    private void publishSession() {
        boolean on = cooking || resume != null;
        if (differs("cooking", String.valueOf(on))) host.publishBinarySensor("cooking", "Cooking", "running", on);
        String name = cooking && recipe != null ? recipe.name : resume != null ? recipeName : "";
        if (differs("recipe", name)) host.publishTextSensor("recipe", "Recipe", clip(name));
        String step = cooking && !pages.isEmpty() ? (pageIndex + 1) + "/" + pages.size() + ": " + PlainText.forSpeech(currentText()) : "";
        if (differs("step", step)) host.publishTextSensor("step", "Step", clip(step));
    }

    private boolean differs(String key, String value) {
        if (value.equals(published.get(key))) return false;
        published.put(key, value);
        return true;
    }

    private static String clip(String text) {
        return text.length() > STATE_MOST ? text.substring(0, STATE_MOST) : text;
    }

    boolean cooking() {
        return cooking;
    }
}

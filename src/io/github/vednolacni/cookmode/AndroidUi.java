// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import java.io.File;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import me.jxl.kiosk.plugins.KsTheme;
import me.jxl.kiosk.plugins.KsViewContext;
import me.jxl.kiosk.plugins.KsViewHeader;
import me.jxl.kiosk.plugins.OverlayFactory;
import me.jxl.kiosk.plugins.PluginViewFactory;

/**
 * The plugin's Android side: its overlays, the kiosk view, sound, voice and the main thread. The controller calls in from any thread,
 * and everything here happens in a posted task on the main thread. Exceptions in posted tasks would end the app, so
 * each one is guarded.
 */
class AndroidUi implements Ui {
    private static final long TICK_MS = 1_000L;
    private static final long TEST_MS = 5_000L;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Images images = new Images();
    private final AlarmSound sound = new AlarmSound();
    private final AtomicBoolean queued = new AtomicBoolean();
    private final Runnable apply = () -> {
        queued.set(false);
        Parts.guard(this::apply);
    };
    private final Runnable tick = this::tick;
    /** Cook's tasks, each in a guard of its own, so that the same task can be taken back off the queue. */
    private final Map<Runnable, Runnable> guarded = new ConcurrentHashMap<>();
    private final Runnable endTest = () -> Parts.guard(this::endTest);

    // Written on any thread, read on the main thread.
    private volatile Model model;
    private volatile String dockText = "";
    private volatile Strings dockStrings = Strings.ENGLISH;
    private volatile boolean keepOn;
    private volatile Settings.Tone tone = Settings.Tone.ALARM;
    private volatile boolean mediaStream;
    private volatile int ringMinutes = 3;
    private volatile boolean warm;
    private volatile KsViewHeader header;

    // Main thread only.
    private Context context;
    private Actions actions;
    private CookView view;
    /** The same pages in the kiosk view, with a model of their own to show but the same one. */
    private CookView inView;
    private KsViewContext viewContext;
    /** The header that viewContext last had. */
    private KsViewHeader headerSet;
    private DockView dock;
    /** The dock in a window over other apps, which KS keeps beside the one on its own screen. */
    private DockView overApps;
    private TabletVoice voice;
    private Locale voiceLocale;
    private boolean ticking;
    /** The sound is the settings page's test, which ends by itself. */
    private boolean demo;
    private boolean closed;

    @Override public OverlayFactory main(Actions actions) {
        return new OverlayFactory() {
            @Override public View create(Context from, KsTheme theme) {
                context = from.getApplicationContext();
                AndroidUi.this.actions = actions;
                pictures(from);
                view = new CookView(from, theme, actions, images, null);
                apply();
                return view;
            }

            @Override public void onThemeChanged(View shown, KsTheme theme) {
                ((CookView) shown).theme(theme);
            }

            @Override public void onDestroy(View shown) {
                ((CookView) shown).leave();
                if (view == shown) view = null;
                released();
            }
        };
    }

    private void pictures(Context from) {
        try {
            File cache = from.getCacheDir();
            if (cache != null) images.keepIn(new File(cache, "cook-mode-pictures"));
        } catch (RuntimeException noCache) {
            // Pictures come from the server each time the plugin starts.
        }
    }

    /** Nothing shows a picture while the panel is in neither place, and on a small tablet the memory is wanted. The tablet keeps them. */
    private void released() {
        if (view == null && inView == null) Parts.guard(images::release);
    }

    /**
     * KS calls these on the main thread, and an exception there would end the app, so each one is guarded. Showing and
     * hiding go to the controller, which keeps the one state both places show.
     */
    @Override public PluginViewFactory view(Actions actions) {
        return new PluginViewFactory() {
            @Override public View create(Context from, KsTheme theme, KsViewContext kiosk) {
                context = from.getApplicationContext();
                AndroidUi.this.actions = actions;
                pictures(from);
                inView = new CookView(from, theme, actions, images, kiosk);
                viewContext = kiosk;
                headerSet = null;
                apply();
                return inView;
            }

            @Override public void onThemeChanged(View shown, KsTheme theme) {
                Parts.guard(() -> ((CookView) shown).theme(theme));
            }

            /** A turned tablet may be narrow now, or no longer, and the header is another then. */
            @Override public void onLayoutChanged(View shown, KsViewContext kiosk) {
                headerAgain();
            }

            @Override public void onShow(View shown, List<String> args) {
                // KS empties its header each time it shows the view, also when the view is on screen already.
                headerAgain();
                Parts.guard(() -> actions.viewShown(args));
            }

            /** Only the view at hand counts: KS may take an old one away after the new one has come. */
            @Override public void onHide(View shown) {
                if (inView == shown) Parts.guard(actions::viewHidden);
            }

            @Override public boolean onBack(View shown) {
                boolean[] handled = {false};
                Parts.guard(() -> handled[0] = actions.viewBack());
                return handled[0];
            }

            @Override public void onTabSelected(View shown, String tabId) {
                Parts.guard(() -> actions.viewTab(tabId));
            }

            @Override public void onAction(View shown, String actionId) {
                if (Cook.ACTION_TIMERS.equals(actionId)) Parts.guard(((CookView) shown)::openTimers);
            }

            @Override public void onDestroy(View shown) {
                Parts.guard(() -> {
                    ((CookView) shown).leave();
                    boolean atHand = inView == shown;
                    if (atHand) {
                        inView = null;
                        viewContext = null;
                    }
                    released();
                    // Gone without a word of hiding counts as hidden.
                    if (atHand) actions.viewHidden();
                });
            }
        };
    }

    @Override public void viewHeader(KsViewHeader next) {
        header = next;
        queue();
    }

    @Override public void closeView() {
        main.post(() -> Parts.guard(() -> {
            if (viewContext != null) viewContext.close();
        }));
    }

    @Override public OverlayFactory dock(Actions actions) {
        return card(actions, false);
    }

    @Override public OverlayFactory dockOverApps(Actions actions) {
        return card(actions, true);
    }

    private OverlayFactory card(Actions actions, boolean over) {
        return new OverlayFactory() {
            @Override public View create(Context from, KsTheme theme) {
                context = from.getApplicationContext();
                AndroidUi.this.actions = actions;
                DockView card = new DockView(from, theme, actions, () -> {
                    // A panel that opens while the other app stays in front would only surprise someone later.
                    if (!over || comeForward(from)) actions.openFromDock();
                });
                if (over) overApps = card;
                else dock = card;
                apply();
                return card;
            }

            @Override public void onThemeChanged(View shown, KsTheme theme) {
                ((DockView) shown).theme(theme);
            }

            @Override public void onDestroy(View shown) {
                if (dock == shown) dock = null;
                if (overApps == shown) overApps = null;
            }
        };
    }

    /**
     * Brings the kiosk in front of the app that covers it, by the task it already runs in. Starting it anew would give one that
     * is the tablet's home screen a second task, and two of its screens at once. False when it has no task, as after it was
     * swiped away from the recent apps.
     */
    private static boolean comeForward(Context from) {
        ActivityManager manager = (ActivityManager) from.getSystemService(Context.ACTIVITY_SERVICE);
        for (ActivityManager.AppTask task : manager.getAppTasks()) {
            try {
                // The kiosk's screen starts as an app's main one, also as the home screen. What else it opens can leave a task behind.
                if (!Intent.ACTION_MAIN.equals(task.getTaskInfo().baseIntent.getAction())) continue;
                task.moveToFront();
                return true;
            } catch (RuntimeException gone) {
                // Android throws for a task that has ended meanwhile, and the kiosk's may come after it.
            }
        }
        return false;
    }

    @Override public long elapsed() {
        return android.os.SystemClock.elapsedRealtime();
    }

    @Override public void render(Model next) {
        model = next;
        queue();
    }

    @Override public void renderDock(String cooking, Strings strings) {
        dockText = cooking;
        dockStrings = strings;
        queue();
    }

    @Override public void keepScreenOn(boolean on) {
        keepOn = on;
        queue();
    }

    /** Several changes in a row show once. */
    private void queue() {
        if (queued.compareAndSet(false, true)) main.post(apply);
    }

    private void apply() {
        if (closed) return;
        Model current = model;
        for (CookView each : new CookView[] {view, inView}) {
            if (each == null) continue;
            each.setKeepScreenOn(keepOn);
            each.look(warm);
            if (current != null) each.show(current);
        }
        showHeader();
        if (dock != null) dock.setKeepScreenOn(keepOn);
        if (overApps != null) overApps.setKeepScreenOn(keepOn);
        showTimers();
    }

    /**
     * KS throws at a header it does not take, and turns the plugin off when that happens while the view is made, timers
     * and all. The pages can do without a header of their own, so whatever is wrong with it stays here.
     */
    private void showHeader() {
        KsViewHeader next = header;
        if (viewContext == null || next == null || next == headerSet) return;
        headerSet = next;
        Parts.guard(() -> viewContext.setHeader(KsViewContext.LAYOUT_NARROW.equals(viewContext.layoutClass()) ? bare(next) : next));
    }

    private void headerAgain() {
        headerSet = null;
        queue();
    }

    /**
     * The header without its button. On a narrow screen KS draws a header's only button over the page, at the bottom right,
     * which is where Next step and Start cooking are. The page with the steps has a button of its own for the timers.
     */
    private static KsViewHeader bare(KsViewHeader header) {
        KsViewHeader copy = KsViewHeader.create().trail(header.trail()).canGoBack(header.canGoBack()).activeTab(header.activeTab()).clearTabs().clearActions();
        for (Map<String, Object> tab : header.tabs()) copy.addTab((String) tab.get("id"), (String) tab.get("label"), (String) tab.get("icon"));
        return copy;
    }

    private void tick() {
        ticking = false;
        if (!closed) Parts.guard(this::showTimers);
    }

    /** The numbers in the views, again each second for as long as a timer exists and a view is up to show it. */
    private void showTimers() {
        if (actions == null || (view == null && inView == null && dock == null && overApps == null)) return;
        List<Timers.Timer> timers = actions.timers();
        if (view != null) view.timers(timers);
        if (inView != null) inView.timers(timers);
        if (dock != null) dock.show(dockText, dockStrings, timers);
        if (overApps != null) overApps.show(dockText, dockStrings, timers);
        if (!timers.isEmpty() && !ticking) {
            ticking = true;
            main.postDelayed(tick, TICK_MS);
        }
    }

    @Override public void look(boolean warm) {
        this.warm = warm;
        queue();
    }

    @Override public void sound(Settings.Tone tone, boolean mediaStream, int minutes) {
        this.tone = tone;
        this.mediaStream = mediaStream;
        ringMinutes = minutes;
    }

    @Override public void alarm(boolean on) {
        main.post(() -> Parts.guard(() -> {
            if (closed) return;
            if (demo) {
                demo = false;
                main.removeCallbacks(endTest);
                sound.stop();
            }
            if (!on) {
                sound.stop();
                return;
            }
            sound.start(context, tone == Settings.Tone.BEEPS, mediaStream, ringMinutes);
            if (context != null && AlarmSound.volume(context, mediaStream) == 0 && actions != null) {
                actions.problem("A timer rang, but the tablet's " + (mediaStream ? "media" : "alarm") + " volume is at zero.");
            }
        }));
    }

    @Override public void testAlarm(Report report) {
        main.post(() -> Parts.guard(() -> {
            if (closed) return;
            // A timer ringing right now keeps its sound, which shows just as well how loud it is.
            if (demo || !sound.playing()) {
                sound.stop();
                demo = true;
                main.removeCallbacks(endTest);
                sound.start(context, tone != Settings.Tone.ALARM, mediaStream, ringMinutes);
                main.postDelayed(endTest, TEST_MS);
            }
            String stream = mediaStream ? "media" : "alarm";
            if (context == null) {
                report.result(true, "Beeping for a few seconds. Open Cook Mode once to try the alarm tone and read the volume.");
                return;
            }
            float volume = AlarmSound.volume(context, mediaStream);
            if (volume == 0) report.result(false, "The tablet's " + stream + " volume is at zero, so timers will be silent. Turn it up, or choose the other sound stream.");
            else report.result(true, "Ringing for a few seconds at " + Math.round(volume * 100) + "% of the tablet's " + stream + " volume.");
        }));
    }

    private void endTest() {
        if (!demo) return;
        demo = false;
        sound.stop();
    }

    @Override public void speak(String text, Locale locale) {
        main.post(() -> Parts.guard(() -> {
            if (closed || context == null) return;
            if (voice == null || !locale.equals(voiceLocale)) {
                if (voice != null) voice.close();
                voiceLocale = locale;
                Actions report = actions;
                voice = new TabletVoice(context, locale, message -> {
                    if (report != null) Parts.guard(() -> report.problem(message));
                });
            }
            voice.speak(text);
        }));
    }

    @Override public void silence() {
        main.post(() -> Parts.guard(() -> {
            if (voice != null) voice.silence();
        }));
    }

    @Override public void shutdown() {
        main.post(() -> Parts.guard(() -> {
            closed = true;
            main.removeCallbacks(tick);
            main.removeCallbacks(endTest);
            sound.stop();
            if (voice != null) voice.close();
            voice = null;
            images.close();
            view = null;
            inView = null;
            viewContext = null;
            dock = null;
            overApps = null;
        }));
    }

    @Override public void post(Runnable task, long delayMs) {
        main.postDelayed(guarded(task), delayMs);
    }

    @Override public void cancel(Runnable task) {
        main.removeCallbacks(guarded(task));
    }

    private Runnable guarded(Runnable task) {
        return guarded.computeIfAbsent(task, own -> () -> Parts.guard(own));
    }
}

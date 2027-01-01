// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import me.jxl.kiosk.plugins.KsViewHeader;
import me.jxl.kiosk.plugins.OverlayFactory;
import me.jxl.kiosk.plugins.PluginViewFactory;

/** The Android side of the plugin: its views, sounds and the main thread. Tests stand in their own. */
interface Ui extends Awake.Scheduler {
    /** What the views can ask for. Called on the main thread. */
    interface Actions {
        void close();
        void home();
        void search(String query);
        /** Every recipe in this order, out of a cookbook when one was chosen. */
        void showOrder(RecipeSource.Order order);
        /** The recipes of one of the app's cookbooks. A search looks inside it too, until another is chosen or all of them. */
        void showCookbook(RecipeSource.Cookbook book);
        void loadMore();
        void refresh();
        void openPlanned(RecipeSource.Planned meal);
        void openRecipe(RecipeSource.Summary recipe);
        /** Back to the recipe being cooked, at its page. */
        void resumeCooking();
        void changeServings(int direction);
        void toggle(Recipe.Ingredient ingredient);
        /** The ingredients that are not ticked go on the shopping list, or once more after asking when they are there. */
        void shop();
        void startCooking();
        void openInApp();
        void next();
        void previous();
        /** With every step on one page: fold this one to its number, as done, or open it again. One the model no longer has stays as it is. */
        void fold(Model.Step step);
        /** From the steps back to the recipe's own page, whichever step is at hand. */
        void backToRecipe();
        void read();
        /** A new timer, however many of its kind already run. */
        void startTimer(String label, int seconds);
        /** The timer a step's words name. False when it already runs, so one press does not make two. */
        boolean stepTimer(String label, int seconds);
        /** The same for any step of the page that shows them all. */
        boolean stepTimer(Model.Step step, String label, int seconds);
        void pauseTimer(int id);
        void resumeTimer(int id);
        void addToTimer(int id, int seconds);
        void cancelTimer(int id);
        void stopAlarm();
        void logCooked();
        void endCooking();
        /** Forget the recipe being cooked but stay in the view, on the home page. */
        void backToPlan();
        /** The same, after asking if there is anything to lose. */
        void askEnd();
        /** The answer to the question the view shows. */
        void confirm(boolean yes);
        /** The answer when it asks which shopping list. */
        void choose(RecipeSource.ShoppingList list);
        /** Someone touched a view, which restarts the wait before the screen may sleep. */
        void touched();
        /** The dock was tapped: back to the main view. */
        void openFromDock();
        /** Every timer as it stands now, for the views' once-a-second tick. Those of another recipe than the open one name it in from. */
        List<Timers.Timer> timers();
        /** Something on the tablet does not work, such as its voice. Goes to the plugin page. */
        void problem(String message);
        /** Headers a picture at this address needs, or null when it is not to be asked for now. Asked on a picture thread just before each request. Never blocks. */
        Map<String, String> imageHeaders(String url);
        /** The kiosk view came on screen, with what follows its ks://view link, which is whatever someone typed. */
        void viewShown(List<String> args);
        /** The kiosk view left the screen, or went away. Also when it was not known to be on screen. */
        void viewHidden();
        /** Back in the kiosk view's header. False lets KS close the view. */
        boolean viewBack();
        /** A tab of the kiosk view's header. */
        void viewTab(String tab);
    }

    /** A clock nobody can set, in milliseconds, or below zero when there is none. */
    long elapsed();

    /** How a test of the sound went, for the plugin page. */
    interface Report {
        void result(boolean ok, String message);
    }

    /** The long-lived main view. KS builds it later on the main thread, with the latest model. */
    OverlayFactory main(Actions actions);

    /** The same pages in a full-screen view of the kiosk, for Compass, Quick Controls and ks://view links. */
    PluginViewFactory view(Actions actions);

    /** What the kiosk view's header shows. Safe on any thread. */
    default void viewHeader(KsViewHeader header) {}

    /** Close the kiosk view. KS takes it back to Compass's center, or away when it opened over something else. Safe on any thread. */
    default void closeView() {}

    /** The small pill of timers and cooking state shown while the main view is closed. */
    OverlayFactory dock(Actions actions);

    /** The same pill over another app, where a tap first brings the kiosk back to the front. */
    OverlayFactory dockOverApps(Actions actions);

    /** Show this model in the main view: at once while it is up, else when KS builds it. Safe on any thread. */
    void render(Model model);

    /** What the dock shows besides the timers, such as the recipe and page being cooked, or empty. Safe on any thread. */
    void renderDock(String cooking, Strings strings);

    /** How the alarm sounds from now on. Safe on any thread. */
    void sound(Settings.Tone tone, boolean mediaStream, int minutes);

    /** Warm kitchen's colors for the panel, or KS's own. Safe on any thread. */
    default void look(boolean warm) {}

    /** Start or stop the alarm sound. Safe on any thread. */
    void alarm(boolean on);

    /** Sound the alarm for a few seconds and tell how loud it can be. Safe on any thread. */
    void testAlarm(Report report);

    /** Keep the tablet's display on while a view is up. Safe on any thread. */
    void keepScreenOn(boolean on);

    /** Say text with the tablet's voice in this language. Safe on any thread. */
    void speak(String text, Locale locale);

    /** Stop anything being said. Safe on any thread. */
    void silence();

    /** Release sounds, voices and picture threads. The session is over. */
    void shutdown();
}

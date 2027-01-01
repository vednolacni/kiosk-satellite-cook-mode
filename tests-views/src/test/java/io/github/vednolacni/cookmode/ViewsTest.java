// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Layout;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.Executor;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import me.jxl.kiosk.plugins.KsTheme;
import me.jxl.kiosk.plugins.KsViewContext;
import me.jxl.kiosk.plugins.KsViewHeader;
import me.jxl.kiosk.plugins.OverlayFactory;
import me.jxl.kiosk.plugins.OverlaySpec;
import me.jxl.kiosk.plugins.PluginHost;
import me.jxl.kiosk.plugins.PluginViewFactory;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowAppTask;

/**
 * The real views under Robolectric: built, laid out, drawn, and touched the way a finger touches them, through the
 * whole of cooking a recipe. An exception in any listener or posted task fails the test, as it would end the app on a
 * tablet. Screenshots of each page land in build/screenshots.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(manifest = Config.NONE, sdk = 34)
public final class ViewsTest {
    private static final ZoneId ZONE = ZoneId.of("Europe/Ljubljana");
    private static final Map<Integer, byte[]> PICTURES = new HashMap<>();
    /** No headers for any picture, as for a server that needs none. */
    private static final java.util.function.Function<String, Map<String, String>> NO_HEADERS = url -> Collections.<String, String>emptyMap();
    private static final Map<Integer, Typeface> FONTS = new HashMap<>();

    private final class TestClock extends Clock {
        Instant now = ZonedDateTime.of(2026, 11, 2, 11, 0, 0, 0, ZONE).toInstant();
        @Override public ZoneId getZone() { return ZONE; }
        @Override public Clock withZone(ZoneId zone) { throw new UnsupportedOperationException(); }
        @Override public Instant instant() { return now; }
    }

    private static final class Net implements Executor {
        final List<Runnable> tasks = new ArrayList<>();
        @Override public void execute(Runnable task) { tasks.add(task); }
        void runAll() {
            while (!tasks.isEmpty()) tasks.remove(0).run();
        }
    }

    private static final class Shown {
        final OverlaySpec spec;
        final OverlayFactory factory;
        View view;

        Shown(OverlaySpec spec, OverlayFactory factory) {
            this.spec = spec;
            this.factory = factory;
        }
    }

    /** What KS does: builds an overlay's view a little later on the main thread, and takes it away again. */
    private final class Host implements PluginHost {
        final List<String> commands = new ArrayList<>();
        final List<String> triggers = new ArrayList<>();
        final Map<String, Object> entities = new HashMap<>();
        final Map<String, Shown> overlays = new LinkedHashMap<>();
        final Map<String, Object> saved = new HashMap<>();
        String status = "";
        boolean statusError;
        PluginViewFactory viewFactory;
        /** The kiosk view has a place in Compass, so KS brings it there when it is asked to. */
        boolean inCompass;
        /** What went to Home Assistant, why it does not take it, or null when it does, and its answers while a test holds them back. */
        final List<Map<String, Object>> haCalls = new ArrayList<>();
        String haRefuses;
        List<Runnable> haHeld;

        @Override public void registerView(String key, PluginViewFactory factory) {
            assertEquals(Cook.VIEW_KEY, key);
            viewFactory = factory;
        }
        @Override public void executeCommand(String command, Map<String, Object> arguments, CommandCallback callback) {
            commands.add(command);
            Handler main = new Handler(Looper.getMainLooper());
            if ("getPluginViews".equals(command)) {
                // The answers that decide where the panel opens come a little later, as KS's do.
                Map<String, Object> own = new HashMap<>();
                own.put("id", Cook.VIEW_ID);
                own.put("inCompass", inCompass);
                main.post(() -> callback.onResult(true, Collections.singletonList(own), null));
            } else if ("openPluginView".equals(command)) {
                assertEquals(Collections.singletonMap("id", Cook.VIEW_ID), arguments);
                main.post(() -> {
                    // KS says yes first and makes the view after that.
                    callback.onResult(true, null, null);
                    main.post(() -> makeView(HEADER_DP));
                });
            } else if ("getHaEntityState".equals(command)) {
                Map<String, Object> list = new HashMap<>();
                list.put("entityId", arguments.get("entityId"));
                list.put("status", "available");
                list.put("attributes", Collections.singletonMap("supported_features", 127));
                callback.onResult(true, list, null);
            } else {
                callback.onResult(true, "getDeviceInfo".equals(command) ? Collections.singletonMap("name", "Letna Kuhinja") : null, null);
            }
        }
        @Override public void updateSettings(Map<String, Object> values) { saved.putAll(values); }
        @Override public void subscribe(String event) {}
        @Override public void haCall(Map<String, Object> message, CommandCallback callback) {
            haCalls.add(message);
            String refusal = haRefuses;
            Runnable answer = () -> callback.onResult(refusal == null, null, refusal);
            if (haHeld != null) haHeld.add(answer);
            else answer.run();
        }
        @Override public void showOverlay(String key, OverlaySpec spec, OverlayFactory factory) {
            hideOverlay(key);
            Shown shown = new Shown(spec, factory);
            overlays.put(key, shown);
            new Handler(Looper.getMainLooper()).post(() -> {
                if (noScreen || overlays.get(key) != shown) return;
                shown.view = factory.create(activity, theme);
                content.addView(shown.view, params(spec));
            });
        }
        @Override public void hideOverlay(String key) {
            gone(content, overlays.remove(key));
        }
        private void gone(FrameLayout window, Shown shown) {
            if (shown != null && shown.view != null) {
                window.removeView(shown.view);
                shown.factory.onDestroy(shown.view);
            }
        }
        /** KS runs without its screen, as after Android closed it for its memory: only what is over other apps is built. */
        boolean noScreen;
        final Map<String, Shown> systemOverlays = new LinkedHashMap<>();
        @Override public void showSystemOverlay(String key, OverlaySpec spec, OverlayFactory factory) {
            Shown before = systemOverlays.get(key);
            Shown shown = new Shown(spec, factory);
            systemOverlays.put(key, shown);
            new Handler(Looper.getMainLooper()).post(() -> {
                if (systemOverlays.get(key) == shown) {
                    shown.view = factory.create(activity, theme);
                    otherApp.addView(shown.view, params(spec));
                }
                // KS says nothing of the order. Here the old one goes after the new one is there, and above the other way round.
                gone(otherApp, before);
            });
        }
        @Override public void hideSystemOverlay(String key) {
            gone(otherApp, systemOverlays.remove(key));
        }
        @Override public void status(String message, boolean error) { status = message; statusError = error; }
        @Override public void publishSelect(String key, String name, String[] options, String state) { entities.put(key, state); }
        @Override public void publishBinarySensor(String key, String name, String deviceClass, Boolean state) { entities.put(key, state); }
        @Override public void publishSensor(String key, String name, Map<String, Object> metadata, Double state) { entities.put(key, state); }
        @Override public void publishTextSensor(String key, String name, String state) { entities.put(key, state); }
        @Override public void fireTrigger(String id) { triggers.add(id); }
        @Override public boolean setupResult(String run, String state, String message) { return true; }
        @Override public void showWindow(String title, String message, String buttonLabel) {}
        @Override public void hideWindow() {}
        @Override public void log(String message) {}
    }

    private Activity activity;
    private FrameLayout content;
    /** Another app in front of the kiosk, and what KS shows over it. */
    private FrameLayout otherApp;
    private KsTheme theme;
    private Host host;
    private TestClock clock;
    private Net net;
    private Kitchen kitchen;
    private Cook cook;
    private Strings s;
    private HttpServer server;
    private volatile boolean picturesFail;
    /** Serve the food photos in the test resources for the pictures they stand for, as for the README's screenshots. */
    private volatile boolean foodPhotos;
    /** Cook from the kitchen in English. */
    private boolean english;
    private volatile java.util.concurrent.CountDownLatch picturesHeld;
    private final List<String> picturesAsked = Collections.synchronizedList(new ArrayList<String>());
    private String prefix = "";

    @Before public void setUp() throws IOException {
        activity = Robolectric.buildActivity(Activity.class).setup().visible().get();
        content = new FrameLayout(activity);
        content.setBackgroundColor(0xFF3A5A40);
        activity.setContentView(content);
        otherApp = new FrameLayout(activity);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String name = exchange.getRequestURI().getPath().replaceAll("\\D", "");
            // Read before the request is counted: a test that waits to see it counted may then change them for the next.
            boolean fail = picturesFail;
            java.util.concurrent.CountDownLatch held = picturesHeld;
            picturesAsked.add(name);
            if ("404".equals(name)) {
                // As Norish says it: no such picture, in JSON.
                byte[] missing = "{\"error\":\"Not found\"}".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(404, missing.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(missing);
                }
                return;
            }
            boolean first;
            synchronized (picturesAsked) {
                first = Collections.frequency(picturesAsked, name) == 1;
            }
            if ("406".equals(name) && first) {
                // As Norish answers a key over its limit: not found, and not to be kept.
                byte[] refused = "{\"error\":\"Not found\"}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Cache-Control", "no-store");
                exchange.sendResponseHeaders(404, refused.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(refused);
                }
                return;
            }
            if ("407".equals(name) && first) {
                // A sign-in page where the picture should be.
                byte[] page = "<html>Sign in</html>".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "text/html");
                exchange.sendResponseHeaders(200, page.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(page);
                }
                return;
            }
            if ("408".equals(name)) {
                // A picture this tablet cannot read, as AVIF is before Android 12.
                byte[] unreadable = "not a picture Android reads".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "image/avif");
                exchange.sendResponseHeaders(200, unreadable.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(unreadable);
                }
                return;
            }
            if ("405".equals(name)) {
                // A proxy's page while the server starts, which says nothing of the picture.
                byte[] page = "<html>Starting</html>".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(404, page.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(page);
                }
                return;
            }
            if (held != null) {
                try {
                    held.await(30, java.util.concurrent.TimeUnit.SECONDS);
                } catch (InterruptedException stopping) {
                    Thread.currentThread().interrupt();
                }
            }
            if (fail) {
                exchange.sendResponseHeaders(500, -1);
                exchange.close();
                return;
            }
            byte[] photo = "906".equals(name) ? sideways() : foodPhotos ? food(name) : null;
            byte[] body = photo != null ? photo : picture(name.isEmpty() ? 0 : Integer.parseInt(name));
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
    }

    @After public void tearDown() {
        if (cook != null) cook.stop();
        idle();
        server.stop(0);
        // Only now, so that one run names every one of them and not just the first.
        assertTrue("words cut short: " + cutWords, cutWords.isEmpty());
    }

    // The whole of cooking, on the screens the kiosks have.

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void cookingOnALandscapeTablet() {
        walk("land-dark", true, "Slovenščina");
    }

    @Test @Config(qualifiers = "w600dp-h960dp-port-tvdpi")
    public void cookingOnAPortraitTablet() {
        walk("port-light", false, "Slovenščina");
    }

    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi")
    public void cookingOnASmallTablet() {
        walk("small-dark", true, "English");
    }

    @Test @Config(sdk = 27, qualifiers = "w960dp-h600dp-land-tvdpi")
    public void cookingOnAndroid8() {
        walk("android8", true, "English");
    }

    // The languages with the longest words, on the screen with the least room for them. Every page is checked for words cut short.

    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi")
    public void cookingInGermanOnASmallTablet() {
        walk("small-de", true, "Deutsch");
    }

    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi")
    public void cookingInFrenchOnASmallTablet() {
        walk("small-fr", true, "Français");
    }

    @Test @Config(qualifiers = "w600dp-h960dp-port-tvdpi")
    public void cookingInGermanOnAPortraitTablet() {
        walk("port-de", false, "Deutsch");
    }

    private View mainView() {
        return kioskView != null ? kioskView : host.overlays.get(Cook.MAIN).view;
    }

    /** A text's size in sp. */
    private int sizeOf(TextView view) {
        return Math.round(view.getTextSize() / view.getResources().getDisplayMetrics().scaledDensity);
    }

    /** The step counter on show, for a clearer failure. */
    private String counter() {
        TextView shown = findText(content, text -> text.matches("\\d+ / \\d+"));
        return shown == null ? "nothing" : shown.getText().toString();
    }

    private void walk(String shots, boolean dark, String language) {
        begin(shots, dark, settings(language));
        open();
        assertNotNull(host.overlays.get(Cook.MAIN).view);
        assertNotNull(find(s.today));
        assertNotNull(find("Ostanki"));
        assertNotNull(find(s.loadMore));
        shot("1-home");
        assertReadable("1-home");
        // A recipe's photo runs to its cell's edges, and the cell's rounded corners cut it.
        ImageView cellPhoto = pictureBeside(find("Ričet"));
        View cell = (View) cellPhoto.getParent();
        assertEquals(0, cellPhoto.getLeft());
        assertEquals(0, cellPhoto.getTop());
        assertEquals(cell.getWidth(), cellPhoto.getWidth());
        assertTrue(cell.getClipToOutline());

        // The list: the next page, the other order, and a search that keeps its field and focus.
        tap(find(s.loadMore));
        assertNotNull(find("Kremšnita"));
        assertNull(find(s.loadMore));
        tap(find(s.recent));
        assertNotNull(find("Kremšnita"));
        // The chosen order is more than a shade: a check mark, and selected for TalkBack, at the same width.
        TextView recent = find(s.recent);
        int recentWidth = recent.getWidth();
        assertTrue(recent.isSelected());
        assertNotNull(recent.getCompoundDrawablesRelative()[0]);
        assertFalse(find(s.all).isSelected());
        tap(find(s.all));
        assertFalse(find(s.recent).isSelected());
        assertNull(find(s.recent).getCompoundDrawablesRelative()[0]);
        assertEquals("the chips do not move", recentWidth, find(s.recent).getWidth());
        assertTrue(find(s.all).isSelected());
        // Searching with the plugin's own keys, whatever keyboard the kiosk has or lacks.
        TextView search = searchField();
        // KS's own text field: white with a hairline in the light theme, its tonal fill in the dark one.
        assertEquals(theme.color(dark ? "surfaceContainerHigh" : "surfaceContainerLowest"), (int) fill(search.getBackground()));
        assertNull(find(s.space));
        tap(search);
        assertNotNull(find(s.space));
        assertOnScreen(find(s.search));
        shot("1-keypad");
        assertReadable("1-keypad");
        tap(find("J"));
        tap(find("U"));
        tap(find("H"));
        assertEquals("juh", search.getText().toString());
        later(600);
        assertNotNull(find("Bučna juha"));
        assertNull(find("Ričet"));
        assertSame(search, searchField());
        assertNotNull("the keys stay while the answer comes", find(s.space));
        shot("1-search");
        assertReadable("1-search");
        if (prefix.startsWith("small")) {
            // The keys leave little height on a small tablet, so the date and the plan make way and the names show.
            assertNull("the plan makes way for the results", find(s.today));
            assertInView(find("Bučna juha"));
        }
        View erase = described(s.erase);
        tap(erase);
        assertEquals("ju", search.getText().toString());
        press(erase);
        later(1200);
        release(erase);
        assertEquals("a held key goes on", "", search.getText().toString());
        later(600);
        assertNotNull(find("Ričet"));
        tap(find(s.close));
        assertNull(find(s.space));
        assertNotNull(find(s.all));
        assertNotNull("the plan is back with the keys gone", find(s.today));
        if (prefix.startsWith("small") && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // On a small tablet the date makes way as the keys come up and the results move under the finger, so a press
            // that lands twice on the search field brings the keys up and opens no recipe.
            later(400);
            View field = searchField();
            doubleTap(field);
            assertNotNull("the keys came up", find(s.space));
            assertSame("no recipe opened under the finger", field, searchField());
            tap(find(s.close));
            assertNull(find(s.space));
        }

        // A note in the plan has no recipe: it looks for one by name.
        tap(find("Ostanki"));
        assertEquals("Ostanki", searchField().getText().toString());
        assertNotNull(find(s.noRecipes));
        tap(described(s.cancel));
        assertEquals("", searchField().getText().toString());
        settle();

        // A recipe with no steps says so and offers its app.
        tap(find("Zelenjavna juha"));
        assertNotNull(find(s.noSteps));
        assertNull(find(s.startCooking));
        assertNotNull(find(s.openInApp));
        tap(described(s.back));
        assertNotNull(find(s.today));

        // Today's meal, from the plan: the recipe with its photo.
        tap(find("Goveji golaž"));
        assertNotNull(find(s.startCooking));
        assertNotNull(find("800 g"));
        assertNotNull(find("goveje meso, za golaž"));
        assertOnScreen(described(s.moreServings));
        assertOnScreen(find(s.startCooking));
        assertTrue(kitchen.viewed.contains("1"));

        // What is worth knowing before starting.
        assertNotNull(find(s.overnight));
        assertNotNull(find("1 h 30 min"));
        assertNotNull(find("180 °C"));
        // The overnight warning is in view on every screen, not only by scrolling.
        assertInView(find(s.overnight));
        // The photo is rounded like KS's cards. Beside the ingredients on a screen of usual height it is taller, and a
        // short or narrow screen keeps it smaller.
        ImageView photo = pictureBeside(find("Goveji golaž"));
        Drawable photoShape = photo.getBackground() instanceof LayerDrawable ? ((LayerDrawable) photo.getBackground()).getDrawable(0) : photo.getBackground();
        assertEquals(theme.px(theme.radiusCard()), ((GradientDrawable) photoShape).getCornerRadius(), 0.5f);
        if (prefix.startsWith("land") || prefix.startsWith("android8")) assertTrue("a taller photo", photo.getHeight() >= content.getHeight() * 30 / 100);
        else assertTrue("a smaller photo", photo.getHeight() < content.getHeight() * 27 / 100);
        // The unit stands out from the amount in the secondary teal, which reads on the page.
        assertEquals(theme.color("secondary"), unitColor(find("800 g")));
        shot("2-recipe");
        assertReadable("2-recipe");

        // Servings rescale in place, so a held plus keeps working.
        View plus = described(s.moreServings);
        tap(plus);
        assertSame(plus, described(s.moreServings));
        assertNotNull(find("1000 g"));
        assertNotNull(find(s.servings(5, "")));
        press(plus);
        later(1200);
        release(plus);
        assertNull("a held plus should have gone on", find(s.servings(5, "")));
        for (int i = 0; i < 40 && find(s.servings(4, "")) == null; i++) tap(described(s.fewerServings));
        assertNotNull(find(s.servings(4, "")));
        assertNotNull(find("800 g"));

        // Ticking off an ingredient strikes it through in place.
        TextView fat = find("mast");
        assertNotNull(fat);
        tap(fat);
        assertSame(fat, find("mast"));
        assertTrue((fat.getPaintFlags() & Paint.STRIKE_THRU_TEXT_FLAG) != 0);
        // TalkBack hears it as a ticked check box, and the lines still to do as not ticked.
        assertTicked("a ticked line", (View) fat.getParent(), true);
        assertTicked("a line still to do", (View) find("goveje meso, za golaž").getParent(), false);
        shot("2-recipe-ticked");
        assertReadable("2-recipe-ticked");

        // Cooking starts.
        tap(find(s.startCooking));
        assertNotNull(find(s.nextStep));
        assertNotNull(find("1 / 7"));
        assertEquals("the step's number in its circle", "1", stepNumber().getText().toString());
        assertEquals(Boolean.TRUE, host.entities.get("cooking"));
        assertTrue(host.triggers.contains("cookingStarted"));
        assertTrue(mainView().getKeepScreenOn());
        TextView step = containing("Čebulo drobno");
        assertNotNull(step);
        assertFalse("the template tags must be gone", step.getText().toString().contains("scalable"));
        assertTrue(step.getText().toString().contains("30 g"));
        assertNextTogether();
        shot("3-step");
        assertReadable("3-step");

        // The timer in the sentence: its chip starts it, a second tap shows how it is doing, and the space next to it does nothing.
        tapChip(step);
        assertEquals(1, cook.timers().size());
        assertNotNull(find(s.stepWord + " 1 · 10–15 minut"));
        assertNull(find(s.newTimer));
        settle();
        tapChip(step);
        assertEquals(1, cook.timers().size());
        assertNotNull("the second tap opens the timers", find(s.newTimer));
        tapAt(4, 4);
        assertNull(find(s.newTimer));
        advance(3);
        tapBesideText(step);
        assertEquals(1, cook.timers().size());
        assertNull(find(s.newTimer));
        shot("3-step-timer");
        assertReadable("3-step-timer");

        // The step's ingredients are chips to tick, and share their state with the list.
        assertNotNull(find("500 g čebula"));
        assertNotNull(find(s.forThisStep));
        // A touch just under a step's ingredient still ticks it: the chips reach past their edges into the room around them.
        TextView onion = find("500 g čebula");
        reveal(onion);
        float[] under = center(onion);
        under[1] += onion.getHeight() / 2f + theme.px(3);
        tapAt(under[0], under[1]);
        assertTrue("a touch just under a chip is on it", (onion.getPaintFlags() & Paint.STRIKE_THRU_TEXT_FLAG) != 0);
        assertTicked("a ticked chip", onion, true);
        tapAt(under[0], under[1]);
        assertFalse((onion.getPaintFlags() & Paint.STRIKE_THRU_TEXT_FLAG) != 0);
        assertTicked("an unticked chip", onion, false);

        // The big button stays put, and one press that lands twice moves one step.
        View next = find(s.nextStep);
        tap(next);
        assertNotNull(containing("Dodaj meso"));
        assertNotNull(find("2 / 7"));
        assertEquals("2", stepNumber().getText().toString());
        assertSame(next, find(s.nextStep));
        // With a timer's strip above the page, the step before takes one line and leaves the rest to this one.
        TextView peek = containing("Čebulo drobno");
        if (peek != null) assertEquals(1, peek.getMaxLines());
        later(400);
        // On Android 8 Robolectric's clock runs on through the button's ripple, so two presses are never that close there.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) doubleTap(next);
        else tap(next);
        assertNotNull("one press that landed twice is at " + counter(), find("3 / 7"));
        assertNotNull(containing("Dolij vodo"));

        // Swipes every way. A text that does not fit keeps its vertical drags.
        later(400);
        swipe(0.2f, 0.5f, 0.8f, 0.5f);
        assertNotNull(find("2 / 7"));
        later(400);
        swipe(0.8f, 0.5f, 0.2f, 0.5f);
        assertNotNull(find("3 / 7"));
        later(400);
        swipe(0.2f, 0.5f, 0.8f, 0.5f);
        assertNotNull(find("2 / 7"));
        ScrollView stepScroll = enclosingScroll(containing("Dodaj meso"));
        boolean fits = !stepScroll.canScrollVertically(1) && !stepScroll.canScrollVertically(-1);
        later(400);
        swipe(0.5f, 0.7f, 0.5f, 0.3f);
        assertNotNull("a swipe up moves on when the text fits", find(fits ? "3 / 7" : "2 / 7"));
        if (fits) {
            later(400);
            swipe(0.5f, 0.3f, 0.5f, 0.7f);
            assertNotNull(find("2 / 7"));
        }
        later(400);
        swipe(0.5f, 0.5f, 0.52f, 0.52f);
        assertNotNull("a small movement is no swipe", find("2 / 7"));

        // The step's own time, named in its words, is one chip and not a second one.
        later(400);
        tap(find(s.nextStep));
        assertNotNull(containing("1 uro 30 minut"));
        assertNull(find("90 min"));
        shot("3-step-long-timer");

        // All the ingredients beside the step, and back.
        View list = described(s.ingredients);
        assertFalse(list.isSelected());
        tap(list);
        assertNotNull(find("goveje meso, za golaž"));
        assertNotNull(find("Za konec"));
        assertNull("the list beside the step has the step's own ingredients", find(s.forThisStep));
        assertTrue("the open list's button says so", described(s.ingredients).isSelected());
        shot("4-step-ingredients");
        assertReadable("4-step-ingredients");
        // Beside the steps the unit stays quiet where the teal reads under 4.5:1 on the card, as in KS's dark colors.
        assertEquals(theme.color(dark ? "onSurfaceVariant" : "secondary"), unitColor(find("800 g")));
        tap(described(s.ingredients));
        assertFalse(described(s.ingredients).isSelected());
        assertNull(find("goveje meso, za golaž"));
        assertNotNull(find(s.forThisStep));

        // The timers sheet: a preset, pause, more time, cancel.
        tap(described(s.timers));
        assertNotNull(find(s.newTimer));
        shot("5-timers");
        assertReadable("5-timers");
        tap(find(s.duration(5)));
        assertNull(find(s.newTimer));
        assertEquals(2, cook.timers().size());
        tap(described(s.timers));
        tap(described(s.pause));
        assertEquals(Timers.State.PAUSED, firstStarted().state);
        shot("5-timers-paused");
        assertReadable("5-timers-paused");
        tap(described(s.resume));
        int left = firstStarted().left;
        tap(find("+1"));
        assertEquals(left + 60, firstStarted().left);
        for (Timers.Timer timer : cook.timers()) cook.cancelTimer(timer.id);
        settle();
        assertNull(described(s.pause));
        tapAt(4, 4);
        assertNull("a touch beside the sheet closes it", find(s.newTimer));

        // The alarm wakes the screen, a minute more starts it again, and a touch anywhere stops it.
        cook.startTimer("Test", 60);
        settle();
        int wakes = count("stopScreensaver");
        advance(61);
        assertNotNull(find(s.timeIsUp));
        assertTrue(host.triggers.contains("timerDone"));
        assertEquals(wakes + 1, count("stopScreensaver"));
        assertEquals(Boolean.TRUE, host.entities.get("timer_ringing"));
        shot("6-alarm");
        assertReadable("6-alarm");
        tap(find("+1 min"));
        assertNull(find(s.timeIsUp));
        assertEquals(60, cook.timers().get(0).left);
        advance(61);
        assertNotNull(find(s.timeIsUp));
        tapAt(4, 4);
        assertNull(find(s.timeIsUp));
        assertTrue(cook.timers().isEmpty());

        // The first page while cooking offers the way back, to the same step.
        tap(described(s.plan));
        assertNotNull(find(s.today));
        assertNotNull(find(String.format(s.continueAt, 3)));
        shot("7-home-cooking");
        assertReadable("7-home-cooking");

        // Another recipe would forget this one's place, and ending it too, so both ask.
        String switching = String.format(s.replaceRecipe, "Goveji golaž", 3);
        tap(find("Ričet"));
        assertNotNull(find(switching));
        assertNotNull(find(s.replace));
        shot("7-question");
        assertReadable("7-question");
        tap(find(s.cancel));
        assertNull(find(switching));
        tap(described(s.endCooking));
        assertNotNull(find(String.format(s.endAsk, "Goveji golaž", 3)));
        tapAt(4, 4);
        assertNull("a touch beside the question is a no", find(String.format(s.endAsk, "Goveji golaž", 3)));
        assertTrue(cook.cooking());
        tap(find(String.format(s.continueAt, 3)));
        assertNotNull(find("3 / 7"));

        // Closing keeps the place and leaves the small card, also with a timer.
        cook.startTimer("Test", 600);
        settle();
        tap(described(s.close));
        assertNull(host.overlays.get(Cook.MAIN));
        assertNotNull(host.overlays.get(Cook.DOCK));
        settle();
        assertNotNull(host.overlays.get(Cook.DOCK).view);
        assertNotNull(containing("Goveji golaž · 3/7"));
        assertNotNull(find(Durations.clock(600)));
        shot("8-dock");
        advance(5);
        assertNotNull("the card counts down", find(Durations.clock(595)));
        tap(host.overlays.get(Cook.DOCK).view);
        settle();
        assertNotNull(find("3 / 7"));
        assertNull(host.overlays.get(Cook.DOCK));
        for (Timers.Timer timer : cook.timers()) cook.cancelTimer(timer.id);

        // A long step became paragraphs, and the last page ends in a kind word.
        for (int i = 0; i < 8 && find(s.finish) == null; i++) {
            later(400);
            tap(find(s.nextStep));
        }
        assertNotNull(find("7 / 7"));
        assertNotNull("the step's own time, not in its words, is a chip below them", find("5 min"));
        later(400);
        tap(find(s.finish));
        assertNotNull(find(s.enjoy));
        shot("9-finish");
        assertReadable("9-finish");
        // Both ways out are on the screen without scrolling, on a small tablet too.
        assertInView(find(s.backToPlan));
        assertInView(find(s.endCooking));
        assertWholeLabel(find(s.logCooked));
        tap(find(s.logCooked));
        assertEquals(1, kitchen.cooked.size());
        assertEquals("1 4.0", kitchen.cooked.get(0));
        assertNotNull(find(s.logged));
        assertNotNull("the green is in a mark beside the words", find(s.logged).getCompoundDrawablesRelative()[0]);
        assertReadable("9-finish-logged");
        // Room past its measured width for the last letter, which KS's typeface can draw beyond it.
        TextView back = find(s.backToPlan);
        assertTrue(back.getShadowRadius() >= back.getTextSize() / 2 && android.graphics.Color.alpha(back.getShadowColor()) == 0);
        tap(back);
        assertNotNull(find(s.today));
        assertNull(find(String.format(s.continueAt, 7)));
        assertFalse(mainView().getKeepScreenOn());
        assertEquals(Boolean.FALSE, host.entities.get("cooking"));
    }

    // What else can happen to a view.

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void withoutASeverTheViewSaysWhatToDo() {
        Map<String, Object> values = settings("English");
        values.put("serverUrl", "");
        begin("empty", true, values);
        open();
        assertNotNull(find(s.notConfigured));
        shot("not-configured");
    }

    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi")
    public void everyProblemIsSaidInFullOnASmallTablet() {
        everyProblemInFull("problems-small");
    }

    @Test @Config(qualifiers = "w600dp-h960dp-port-tvdpi")
    public void everyProblemIsSaidInFullOnAPortraitTablet() {
        everyProblemInFull("problems-port");
    }

    /** What to do about a problem is said last, so none of the words may be cut, in any language and for any recipe app. */
    private void everyProblemInFull(String shots) {
        begin(shots, true, settings("Deutsch"));
        net.runAll();
        kitchen.failNext = new RecipeSource.SourceException(RecipeSource.SourceException.Kind.NETWORK, "Could not reach it");
        open();
        TextView problem = find(s.problemNetwork);
        TextView retry = find(s.retry);
        assertNotNull(problem);
        assertNotNull(retry);
        String longest = "";
        for (String language : new String[] {"English", "Slovenščina", "Français", "Deutsch"}) {
            for (Settings.App app : Settings.App.values()) {
                Strings words = Strings.of(language, app);
                retry.setText(words.retry);
                for (String text : new String[] {words.problemAuth, words.problemHost, words.problemNetwork, words.problemOther, words.recipeMissing,
                        words.problemReadOnly, words.problemNotApi, words.problemLocalName, words.problemTls, words.problemPrivate, words.problemLimit,
                        words.problemAuthPassing, words.tooManyTimers, String.format(words.shopFailed, "Pečen piščanec z limono in rožmarinom, n…")}) {
                    problem.setText(text);
                    layout();
                    cutShort(problem, Collections.singletonList(Pattern.compile(Pattern.quote(text))), language + ", " + app.title);
                    if (text.length() > longest.length()) longest = text;
                }
            }
        }
        problem.setText(longest);
        layout();
        shot("longest");
    }

    /** What rings is named in full. A name can be wider than the buttons below it, and the card grows with it. */
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi")
    public void theAlarmNamesWhatRingsInFull() {
        begin("alarm-long", true, settings("Deutsch"));
        open();
        tap(find("Goveji golaž"));
        tap(find(s.startCooking));
        cook.startTimer("1 Stunde 30 Minuten", 60);
        settle();
        advance(61);
        ringsInFull("1 Stunde 30 Minuten");
        shot("one");
        cook.startTimer("Kartoffeln aus dem Ofen nehmen und die Soße abschmecken", 60);
        settle();
        advance(61);
        ringsInFull("1 Stunde 30 Minuten");
        ringsInFull("abschmecken");
        shot("two");
    }

    /** The names on the alarm's card, under "Time is up", with this one among them. */
    private void ringsInFull(String name) {
        TextView title = find(s.timeIsUp);
        assertNotNull(title);
        ViewGroup card = (ViewGroup) title.getParent();
        TextView names = (TextView) card.getChildAt(card.indexOfChild(title) + 1);
        String said = names.getText().toString();
        assertTrue(said, said.contains(name));
        cutShort(names, Collections.singletonList(Pattern.compile(Pattern.quote(said))), "the alarm");
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aFailureShowsABannerAndRetrying() {
        begin("failure", false, settings("English"));
        net.runAll();
        kitchen.failNext = new RecipeSource.SourceException(RecipeSource.SourceException.Kind.NETWORK, "Could not reach it");
        open();
        assertNotNull(find(s.problemNetwork));
        assertTrue(host.statusError);
        shot("banner");
        assertReadable("banner");
        TextView problem = find(s.problemNetwork);
        assertEquals(theme.color("onErrorContainer"), problem.getCurrentTextColor());
        assertNotNull("a failure has its alert mark", problem.getCompoundDrawablesRelative()[0]);
        tap(find(s.retry));
        assertNull(find(s.problemNetwork));
        assertNotNull(find("Goveji golaž"));
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void theSwipesCanBeTurnedOff() {
        Map<String, Object> values = settings("English");
        values.put("swipeSteps", false);
        begin("no-swipes", true, values);
        open();
        tap(find("Goveji golaž"));
        tap(find(s.startCooking));
        later(400);
        swipe(0.8f, 0.5f, 0.2f, 0.5f);
        assertNotNull(find("1 / 7"));
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aRecreatedViewComesBackAtTheSameStepAndAThemeChangeRestyles() {
        begin("recreate", true, settings("English"));
        open();
        tap(find("Palačinke"));
        assertNotNull("the servings planned, in the recipe's own word", find("2 kosov"));
        assertNull("this recipe has no page in its app", find(s.openInApp));
        tap(find(s.startCooking));
        later(400);
        tap(find(s.nextStep));
        assertNotNull(find("2 / 2"));

        Shown shown = host.overlays.get(Cook.MAIN);
        View old = shown.view;
        KsTheme light = theme(false);
        shown.factory.onThemeChanged(old, light);
        settle();
        assertNotNull(find("2 / 2"));
        shot("theme-changed");

        // KS builds the view again after its Activity restarts.
        content.removeView(old);
        shown.view = shown.factory.create(activity, theme);
        content.addView(shown.view, params(shown.spec));
        shown.factory.onDestroy(old);
        settle();
        assertNotSame(old, shown.view);
        assertNotNull(find("2 / 2"));
        later(400);
        tap(find(s.finish));
        assertNotNull(find(s.enjoy));
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void turningTheTabletRebuildsAndABarDoesNot() {
        begin("turn", true, settings("English"));
        open();
        TextView search = searchField();
        int width = content.getWidth();
        int height = content.getHeight();

        // A bar coming or going takes height only: the page stays.
        layout(width, height - 100);
        idle();
        assertSame(search, searchField());
        layout(width, height);
        idle();

        // Turning changes the width: a new layout, the same place.
        tap(find("Goveji golaž"));
        tap(find(s.startCooking));
        View before = find(s.nextStep);
        turn();
        assertEquals("the window stays turned", height, content.getWidth());
        View after = find(s.nextStep);
        assertNotNull(after);
        assertNotSame(before, after);
        assertNotNull(find("1 / 7"));
    }

    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi")
    public void aLongStepScrollsInsteadOfMoving() {
        Map<String, Object> values = settings("English");
        values.put("textSize", "Extra large");
        values.put("splitSteps", false);
        begin("scroll", true, values);
        open();
        tap(find("Goveji golaž"));
        tap(find(s.startCooking));
        for (int i = 0; i < 3; i++) {
            later(400);
            tap(find(s.nextStep));
        }
        assertNotNull(find("4 / 5"));
        TextView words = containing("Medtem pripravi");
        ScrollView scroll = enclosingScroll(words);
        assertNotNull(scroll);
        assertTrue("this step is meant to overflow", scroll.canScrollVertically(1));
        assertEquals("the longest steps get the smallest size", 34, sizeOf(words));
        shot("long-step");
        later(400);
        swipe(0.5f, 0.6f, 0.5f, 0.2f);
        settle();
        assertNotNull("a vertical drag scrolls a long step", find("4 / 5"));
        swipe(0.8f, 0.5f, 0.2f, 0.5f);
        assertNotNull("a sideways swipe still moves on", find("5 / 5"));
        settle();
        assertEquals("a short step fills the screen", 56, sizeOf(containing("Postrezi s polento")));
        shot("short-step");
    }

    /**
     * A chip does not wrap. A long time in German at the largest text, beside the open list, is wider than the line at the
     * smallest size, so the words go smaller until it fits, and no further than 20 sp.
     */
    @Test @Config(qualifiers = "w840dp-h600dp-land-tvdpi")
    public void aLongTimeChipIsWholeBesideTheList() {
        Map<String, Object> values = settings("English");
        values.put("textSize", "Extra large");
        begin("long-chip", true, values);
        kitchen.put(new Recipe("1", "Goveji golaž", "", "", 4, "", 0, 0, "", "", Collections.singletonList(
            new Recipe.Step("", "Den Deckel auflegen und 1 Stunde und 30 Minuten leise köcheln lassen.", Recipe.Format.PLAIN, Collections.<Recipe.Ingredient>emptyList(), 0))));
        open();
        tap(find("Goveji golaž"));
        tap(find(s.startCooking));
        tap(described(s.ingredients));
        assertTrue(described(s.ingredients).isSelected());
        TextView step = containing("Stunde");
        assertNotNull(step);
        Spanned words = (Spanned) step.getText();
        assertEquals("one chip for the whole time", 1, words.getSpans(0, words.length(), ChipSpan.class).length);
        float line = step.getWidth() - step.getTotalPaddingLeft() - step.getTotalPaddingRight();
        assertTrue("the chip is cut off", ChipSpan.widest(words, step.getPaint()) <= line);
        assertTrue("the chip did not fit at the smallest size", sizeOf(step) < 34);
        assertTrue(sizeOf(step) >= 20);
        shot("step");
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void numbersThatDoNotScaleArePointedOut() {
        begin("note", true, settings("Slovenščina"));
        open();
        tap(find("Goveji golaž"));
        tap(described(s.moreServings));
        tap(find(s.startCooking));
        String note = String.format(s.fixedNumbers, s.servings(4, ""));
        assertNull("only scaled amounts and a time in this step", find(note));
        assertTrue(containing("Čebulo").getText().toString().contains("37,5 g"));
        later(400);
        tap(find(s.nextStep));
        assertNotNull(containing("2 lovorjeva lista"));
        assertNotNull(find(note));
        shot("note");
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aRestartBringsBackTheStepAndTheTimers() {
        begin("restart", true, settings("English"));
        open();
        tap(find("Goveji golaž"));
        tap(find(s.startCooking));
        later(400);
        tap(find(s.nextStep));
        cook.startTimer("Sauce", 600);
        later(Cook.SAVE_AFTER_MS + 100);
        String saved = (String) host.saved.get("resumeState");
        assertNotNull(saved);

        // Everything goes, and a new session starts from the setting.
        host.overlays.clear();
        content.removeAllViews();
        cook.stop();
        idle();
        Map<String, Object> values = settings("English");
        values.put("resumeState", saved);
        Host again = new Host();
        host = again;
        net = new Net();
        cook = new Cook(new StillUi(), clock, net, settings -> kitchen);
        cook.start(again, values);
        settle();
        assertNotNull("the card shows what is going on", again.overlays.get(Cook.DOCK));
        assertNotNull(containing("Goveji golaž · 2/7"));
        assertEquals(1, cook.timers().size());
        cook.execute("openCookMode");
        settle();
        assertNotNull(find("2 / 7"));
        assertNotNull(find(s.stepWord + " 2 · Sauce"));
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void readingAloudAndTheStopWord() {
        Map<String, Object> values = settings("English");
        values.put("readAloud", "Tablet voice");
        begin("voice", true, values);
        open();
        tap(find("Goveji golaž"));
        tap(described(s.read));
        tap(find(s.startCooking));
        tap(described(s.read));
        cook.startTimer("Test", 60);
        advance(61);
        assertNotNull(find(s.timeIsUp));
        // The first word only silences, so what ended stays on show.
        cook.onEvent("ks.stopword.detected", new HashMap<String, Object>());
        settle();
        assertNotNull(find(s.timeIsUp));
        cook.onEvent("ks.stopword.detected", new HashMap<String, Object>());
        settle();
        assertNull(find(s.timeIsUp));
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void stoppingWithEverythingRunningLeavesNothingBehind() {
        begin("stop", true, settings("English"));
        open();
        tap(find("Goveji golaž"));
        tap(find(s.startCooking));
        cook.startTimer("Test", 60);
        settle();
        // KS revokes the host and removes the views first, and what is queued on the main thread still runs.
        host.overlays.clear();
        content.removeAllViews();
        cook.stop();
        cook = null;
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofHours(2));
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void theEntryClassRunsWithARealServerThatIsNotThere() throws Exception {
        activity.setTitle("entry");
        theme = theme(true);
        s = Strings.ENGLISH;
        host = new Host();
        Map<String, Object> values = settings("English");
        values.put("serverUrl", "http://127.0.0.1:9/");
        CookModePlugin plugin = new CookModePlugin();
        plugin.start(host, values);
        plugin.execute("openCookMode", new HashMap<String, Object>());
        idle();
        layout(content.getResources().getDisplayMetrics().widthPixels, content.getResources().getDisplayMetrics().heightPixels);
        for (int i = 0; i < 100 && find(s.problemNetwork) == null; i++) {
            Thread.sleep(50);
            idle();
            layout(content.getWidth(), content.getHeight());
        }
        assertNotNull("the network thread reports an unreachable server to the view", find(s.problemNetwork));
        plugin.stop();
        idle();
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void cookingFromNorish() throws Exception {
        // Norish's own answers through the real source: its slots and units in Slovenian, its own list of ingredients
        // with the steps' shares of it, the key on its pictures, and nothing to record at the end.
        String key = "aBcDeFgHiJkLmNoPaBcDeFgHiJkLmNoPaBcDeFgHiJkLmNoPaBcDeFgHiJkLmNoP";
        String jota = "5c0f3a2e-8b1d-4e6a-9f7c-2d4b6a8e1f03";
        String picture = "/recipes/" + jota + "/1.png";
        String plan = ("[{'id':'e1','date':'2026-11-27','slot':'Lunch','sortOrder':0,'itemType':'recipe','recipeId':'" + jota + "','title':null,'recipeName':'Jota',"
            + "'recipeImage':'" + picture + "','servings':4,'calories':null},{'id':'e2','date':'2026-11-27','slot':'Dinner','sortOrder':0,'itemType':'note','recipeId':null,"
            + "'title':'Solata z vrta','recipeName':null,'recipeImage':null,'servings':null,'calories':null}]").replace('\'', '"');
        String list = ("{'recipes':[{'id':'" + jota + "','name':'Jota','totalMinutes':80,'image':'" + picture + "'}],'total':1,'nextCursor':null}").replace('\'', '"');
        String recipe = ("{'id':'" + jota + "','name':'Jota','description':'Kraška enolončnica.','url':null,'servings':4,'prepMinutes':20,'cookMinutes':60,'totalMinutes':null,"
            + "'systemUsed':'metric','recipeIngredients':["
            + "{'amount':null,'unit':null,'order':0,'systemUsed':'metric','ingredientName':'# Enolončnica'},"
            + "{'amount':500,'unit':'gram','order':1,'systemUsed':'metric','ingredientName':'kislo zelje, oprano'},"
            + "{'amount':2,'unit':'tablespoon','order':2,'systemUsed':'metric','ingredientName':'mast ali olje'},"
            + "{'amount':0.333,'unit':'teaspoon','order':3,'systemUsed':'metric','ingredientName':'mleta kumina'},"
            + "{'amount':null,'unit':'to_taste','order':4,'systemUsed':'metric','ingredientName':'sol'}],'steps':["
            + "{'step':'# Priprava','systemUsed':'metric','order':0,'stepIngredients':[]},"
            + "{'step':'Zelje skuhaj, približno **60 minut**.','systemUsed':'metric','order':1,'stepIngredients':[{'ingredientOrder':1,'share':1,'order':0}]},"
            + "{'step':'Na polovici masti prepraži kumino in vse združi.','systemUsed':'metric','order':2,"
            + "'stepIngredients':[{'ingredientOrder':2,'share':0.5,'order':0},{'ingredientOrder':3,'share':1,'order':1}]}],"
            + "'images':[{'image':'" + picture + "','order':0}]}").replace('\'', '"');
        List<String> pictureKeys = Collections.synchronizedList(new ArrayList<String>());
        HttpServer norish = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        norish.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String sent = exchange.getRequestHeaders().getFirst("x-api-key");
            byte[] body;
            int status = 200;
            if (path.equals("/norish" + picture)) {
                pictureKeys.add(String.valueOf(sent));
                body = picture(1);
            } else {
                String answer;
                if (path.equals("/norish/api/v1/health/ready")) answer = "{\"status\":\"ok\"}";
                else if (!key.equals(sent)) answer = null;
                else if (path.startsWith("/norish/api/v1/planned-recipes/")) answer = plan;
                else if (path.equals("/norish/api/v1/recipes/search")) answer = list;
                else if (path.equals("/norish/api/v1/recipes/" + jota)) answer = recipe;
                else answer = "{\"message\":\"Not found\",\"code\":\"NOT_FOUND\",\"data\":{\"httpStatus\":404}}";
                if (answer == null) {
                    status = 401;
                    answer = "{\"message\":\"You must be logged in to access this resource\",\"code\":\"UNAUTHORIZED\"}";
                } else if (answer.contains("NOT_FOUND")) {
                    status = 404;
                }
                body = answer.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            }
            exchange.sendResponseHeaders(status, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        norish.start();
        try {
            Map<String, Object> values = settings("Slovenščina");
            values.put("recipeApp", "Norish");
            values.put("serverUrl", "http://127.0.0.1:" + norish.getAddress().getPort() + "/norish/");
            values.put("apiToken", key);
            prefix = "norish";
            theme = theme(false);
            clock = new TestClock();
            // A Friday at the end of a month, when Norish's plan ends before the week asked for.
            clock.now = ZonedDateTime.of(2026, 11, 27, 11, 0, 0, 0, ZONE).toInstant();
            net = new Net();
            host = new Host();
            cook = new Cook(new StillUi(), clock, net, chosen -> RecipeSource.of(chosen, SystemClock::elapsedRealtime));
            cook.start(host, values);
            s = Strings.of("Slovenščina", Settings.App.NORISH);
            open();
            assertNotNull(find("Kosilo"));
            assertNotNull(find("Večerja"));
            assertNotNull(find("Solata z vrta"));
            assertNotNull(find("Najnovejši"));
            assertNotNull("where Norish's plan ends", find(s.planCut));
            shot("1-home");

            tap(find("Jota"));
            assertNotNull(find(s.startCooking));
            assertNotNull(find("Enolončnica"));
            assertNotNull(find("2 žlici"));
            assertNotNull(find("mast ali olje"));
            assertNotNull(find("⅓ žličke"));
            assertNotNull(find("po okusu"));
            assertNotNull(find("Odpri v Norishu"));
            shot("2-recipe");

            tap(find(s.startCooking));
            assertNotNull(find(s.stepWord + " 1 · Priprava"));
            TextView cabbage = find("500 g kislo zelje, oprano");
            assertNotNull(cabbage);
            tap(cabbage);
            assertTrue((find("500 g kislo zelje, oprano").getPaintFlags() & Paint.STRIKE_THRU_TEXT_FLAG) != 0);
            shot("3-step");
            tap(find(s.nextStep));
            assertNotNull(find(s.stepWord + " 2 · Priprava"));
            assertNotNull(find("1 žlica mast ali olje"));
            assertNotNull(find("⅓ žličke mleta kumina"));
            tap(find(s.finish));
            assertNotNull(find(s.enjoy));
            assertNull("Norish keeps no cook log", find(s.logCooked));
            shot("4-finish");

            assertFalse(pictureKeys.isEmpty());
            // The pictures are kept in KS's cache, where the next start of the plugin finds them.
            File kept = new File(activity.getCacheDir(), "cook-mode-pictures");
            assertTrue(kept.isDirectory() && kept.list().length > 0);
            for (String sent : new ArrayList<>(pictureKeys)) assertEquals(key, sent);
        } finally {
            norish.stop(0);
        }
    }

    @Test @Config(qualifiers = "w600dp-h960dp-port-tvdpi")
    public void aPressThatLandsTwiceOnStartCookingStaysOnTheFirstStep() {
        begin("double-start", true, settings("English"));
        open();
        tap(find("Goveji golaž"));
        later(400);
        doubleTap(find(s.startCooking));
        assertNotNull("whatever is under the finger on the new page, at " + counter(), find("1 / 7"));
        assertNull(find(s.newTimer));
        // A moment later that same button is pressed on purpose.
        tap(find(s.nextStep));
        assertNotNull(find("2 / 7"));
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aSwipeCanStartBesideTheWords() {
        begin("gutter", true, settings("English"));
        open();
        tap(find("Goveji golaž"));
        tap(find(s.startCooking));
        // The first fingers' width of the column has nothing in it to touch.
        swipe(0.97f, 0.5f, 0.5f, 0.5f);
        assertNotNull(find("2 / 7"));
        swipe(0.03f, 0.5f, 0.5f, 0.5f);
        assertNotNull(find("1 / 7"));
        // Nothing else there takes the touch for itself, and a tap beside the words does nothing.
        tapAt(0.03f * content.getWidth(), 0.5f * content.getHeight());
        assertNotNull(find("1 / 7"));
        assertTrue(cook.timers().isEmpty());
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aDragFromAPlusOrMinusChangesNothing() {
        begin("drag", true, settings("English"));
        open();
        tap(find("Goveji golaž"));
        tap(find(s.startCooking));
        cook.startTimer("Test", 600);
        settle();
        tap(described(s.timers));
        View plus = find("+1");
        int left = cook.timers().get(0).left;
        // A list took the touch over: a scroll, not a press.
        press(plus);
        float[] at = center(plus);
        long time = SystemClock.uptimeMillis();
        send(MotionEvent.ACTION_CANCEL, at[0], at[1], time, time);
        settle();
        assertEquals(left, cook.timers().get(0).left);
        // A finger that slid away has changed its mind, and it does not go on while it stays down.
        press(plus);
        time = SystemClock.uptimeMillis();
        send(MotionEvent.ACTION_MOVE, at[0] + theme.px(120), at[1], time, time);
        later(1200);
        send(MotionEvent.ACTION_UP, at[0] + theme.px(120), at[1], time, SystemClock.uptimeMillis());
        settle();
        assertEquals(left, cook.timers().get(0).left);
        // A press is a press.
        tap(plus);
        assertEquals(left + 60, cook.timers().get(0).left);
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void theListsStayPutUnlessAskedSomethingNew() {
        begin("lists", true, settings("English"));
        open();
        TextView card = find("Ričet");
        View meal = find("Goveji golaž");
        ScrollView scroll = enclosingScroll(card);
        reveal(card);
        scroll.scrollTo(0, theme.px(120));
        layout();
        int at = scroll.getScrollY();
        assertTrue("this list is meant to scroll", at > 0);

        // The same answer again changes nothing under a finger, also while it is on its way.
        cook.refresh();
        idle();
        settle();
        assertSame(card, find("Ričet"));
        assertSame(meal, find("Goveji golaž"));
        assertEquals(at, scroll.getScrollY());

        // More of the same only adds to it.
        cook.loadMore();
        settle();
        assertSame(card, find("Ričet"));
        assertNotNull(find("Kremšnita"));
        assertEquals(at, scroll.getScrollY());

        // A recipe and back: the same page, at the same place.
        tap(card);
        tap(described(s.back));
        assertSame(card, find("Ričet"));
        assertTrue(scroll.getScrollY() > 0);

        // A new question starts at the top of its answer.
        cook.showOrder(RecipeSource.Order.RECENT);
        settle();
        assertEquals(0, scroll.getScrollY());
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aRestartWithTheServerAwayHoldsThePlace() {
        begin("waiting", true, settings("English"));
        open();
        tap(find("Goveji golaž"));
        tap(find(s.startCooking));
        tap(find(s.nextStep));
        later(Cook.SAVE_AFTER_MS + 100);
        String saved = (String) host.saved.get("resumeState");
        host.overlays.clear();
        content.removeAllViews();
        cook.stop();
        idle();
        Map<String, Object> values = settings("English");
        values.put("resumeState", saved);
        Host again = new Host();
        host = again;
        net = new Net();
        cook = new Cook(new StillUi(), clock, net, settings -> kitchen);
        cook.start(again, values);
        RecipeSource.SourceException away = new RecipeSource.SourceException(RecipeSource.SourceException.Kind.NETWORK, "Could not reach it");

        // The plan is read, and then the server goes. Its recipe does not come, and the card says what is waiting.
        net.tasks.remove(0).run();
        kitchen.failNext = away;
        settle();
        assertNotNull(again.overlays.get(Cook.DOCK));
        assertNotNull(containing("Goveji golaž"));
        assertEquals(Boolean.TRUE, again.entities.get("cooking"));
        shot("dock");

        // Opened, it says why. On the first page it can be found again.
        cook.execute("openCookMode");
        net.tasks.remove(0).run();
        kitchen.failNext = away;
        settle();
        assertNotNull(find(s.problemNetwork));
        tap(described(s.back));
        View card = find(String.format(s.continueAt, 2));
        assertNotNull(card);
        shot("home");

        // With the server back, one tap and it is where it was.
        tap(card);
        assertNotNull(find("2 / 7"));
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aNewRingGetsItsFullTimeOfSound() {
        AlarmSound sound = new AlarmSound();
        sound.start(null, true, false, 1);
        assertTrue(sound.playing());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(50));
        // Another timer ends while it sounds.
        sound.start(null, true, false, 1);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(50));
        assertTrue("it goes on for the second one", sound.playing());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(15));
        assertFalse("and gives up in the end", sound.playing());
        // One that ends long after that starts it all over.
        sound.start(null, true, false, 1);
        assertTrue(sound.playing());
        sound.stop();
        assertFalse(sound.playing());
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aPressThatLandsTwiceDoesNotAnswerWhatItJustAsked() {
        begin("double-question", true, settings("English"));
        open();
        tap(find("Goveji golaž"));
        tap(find(s.startCooking));
        tap(find(s.nextStep));
        cook.home();
        settle();
        // The first touch raises the question.
        View card = find("Ričet");
        reveal(card);
        pause();
        touch(center(card));
        View yes = find(s.replace);
        assertNotNull(yes);
        // The second lands at once, on the answer. It still stands, and nothing was given up.
        touch(center(yes));
        assertNotNull(find(s.replace));
        assertTrue(cook.cooking());
        // A moment later it is a real answer.
        tap(find(s.cancel));
        assertNull(find(s.replace));
        assertTrue(cook.cooking());
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void whatGoesAwayUnderAFingerDoesNotPassItsTouchOn() {
        begin("double-stop", true, settings("English"));
        open();
        tap(find("Goveji golaž"));
        tap(find(s.startCooking));
        float[] next = center(find(s.nextStep));
        cook.startTimer("Test", 60);
        settle();
        advance(61);
        assertNotNull(find(s.timeIsUp));
        pause();
        // An alarm takes the very first touch. What lies under it is not pressed by the same finger landing again.
        touch(next);
        assertTrue(cook.timers().isEmpty());
        touch(next);
        assertNotNull(find("1 / 7"));
        // Two timers: the next one's X has come up under the finger.
        cook.startTimer("One", 600);
        cook.startTimer("Two", 900);
        settle();
        tap(described(s.timers));
        pause();
        float[] cancel = center(described(s.cancel));
        touch(cancel);
        assertEquals(1, cook.timers().size());
        touch(center(described(s.cancel)));
        assertEquals("the second press was the same finger", 1, cook.timers().size());
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aRowInTheTimerSheetStaysThatTimersRow() {
        begin("sheet-order", true, settings("English"));
        open();
        tap(find("Goveji golaž"));
        tap(find(s.startCooking));
        cook.startTimer("Roast", 270);
        cook.startTimer("Pasta", 300);
        settle();
        tap(described(s.timers));
        View plus = find("+1");
        // Past the other one's time, and the row and its button stay where they were.
        tap(plus);
        assertSame(plus, find("+1"));
        tap(plus);
        assertEquals(270 + 120, timerNamed("Roast").left);
        assertEquals(300, timerNamed("Pasta").left);
        // A hold goes on past it too.
        press(plus);
        later(1500);
        release(plus);
        assertTrue(timerNamed("Roast").left > 270 + 120);
        assertEquals(300, timerNamed("Pasta").left);
    }

    /** A slow press with wet hands still acts, once, and the icon is named while it is held. */
    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aHeldIconButtonActsOnce() {
        begin("held", true, settings("English"));
        open();
        tap(find("Goveji golaž"));
        tap(find(s.startCooking));
        View list = described(s.ingredients);
        assertEquals(s.ingredients, list.getTooltipText().toString());
        assertFalse(list.isSelected());
        press(list);
        later(ViewConfiguration.getLongPressTimeout() + 300);
        release(list);
        assertTrue("a held press opens the list, and does not close it again on release", described(s.ingredients).isSelected());
        assertNotNull(find("goveje meso, za golaž"));
        later(2000);
        tap(described(s.ingredients));
        assertFalse("a tap still closes it", described(s.ingredients).isSelected());
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aClickOnAPlusOrMinusTakesOneStep() {
        begin("click", true, settings("English"));
        open();
        // The keypad's erase key, from a screen reader's click and from a finger.
        TextView search = searchField();
        tap(search);
        tap(find("J"));
        tap(find("U"));
        tap(find("H"));
        View erase = described(s.erase);
        assertTrue(erase.isClickable());
        assertTrue(erase.performClick());
        settle();
        assertEquals("ju", search.getText().toString());
        tap(erase);
        assertEquals("a finger takes one step too, not two", "j", search.getText().toString());
        tap(erase);
        later(600);
        tap(find(s.close));

        // Servings.
        tap(find("Goveji golaž"));
        View plus = described(s.moreServings);
        assertNotNull(find(s.servings(4, "")));
        assertTrue(plus.performClick());
        settle();
        assertNotNull(find(s.servings(5, "")));
        tap(plus);
        assertNotNull(find(s.servings(6, "")));

        // A minute more on a timer. Its button was not clickable at all before.
        tap(find(s.startCooking));
        TextView step = containing("Čebulo drobno");
        assertNotNull(step);
        // Five minutes, not the step's own ten, which the words below must still be able to start.
        cook.startTimer("Test", 300);
        settle();
        tap(described(s.timers));
        View minute = find("+1");
        assertTrue(minute.isClickable());
        assertEquals("+" + s.duration(1), minute.getContentDescription().toString());
        assertEquals("−" + s.duration(1), find("−1").getContentDescription().toString());
        int left = cook.timers().get(0).left;
        assertTrue(minute.performClick());
        settle();
        assertEquals(left + 60, cook.timers().get(0).left);
        tap(minute);
        assertEquals(left + 120, cook.timers().get(0).left);

        // TalkBack cannot touch a timer drawn in the step's words, so the words offer to start it.
        AccessibilityNodeInfo node = step.createAccessibilityNodeInfo();
        AccessibilityNodeInfo.AccessibilityAction start = null;
        for (AccessibilityNodeInfo.AccessibilityAction action : node.getActionList()) {
            CharSequence label = action.getLabel();
            if (label != null && label.toString().startsWith(String.format(s.startTimer, "")) && label.toString().contains("10")) start = action;
        }
        assertNotNull("the step's timer as an action, among " + node.getActionList(), start);
        assertTrue(step.performAccessibilityAction(start.getId(), null));
        settle();
        assertEquals(2, cook.timers().size());
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aPausedTimerSaysSo() {
        begin("paused", true, settings("English"));
        open();
        tap(find("Goveji golaž"));
        tap(find(s.startCooking));
        cook.startTimer("Test", 600);
        settle();
        tap(described(s.timers));
        assertNull(find(s.paused));
        tap(described(s.pause));
        assertEquals(Timers.State.PAUSED, cook.timers().get(0).state);

        // In the sheet: a dimmer time, and the word under it.
        TextView word = find(s.paused);
        assertNotNull(word);
        TextView sheetTime = (TextView) ((ViewGroup) word.getParent()).getChildAt(1);
        assertEquals(Durations.clock(cook.timers().get(0).left), sheetTime.getText().toString());
        assertEquals(theme.color("onSurfaceVariant"), sheetTime.getCurrentTextColor());
        assertEquals(theme.color("onSurfaceVariant"), word.getCurrentTextColor());

        // In the strip: the pause mark before the time.
        TextView stripTime = null;
        for (TextView time : allText(mainView(), sheetTime.getText().toString())) {
            if (time.getCompoundDrawablesRelative()[0] == null) continue;
            assertNull("only one time has the mark", stripTime);
            stripTime = time;
        }
        assertNotNull("a paused time in the strip has the pause mark", stripTime);
        assertNotSame(sheetTime, stripTime);
        assertEquals(28, sizeOf(stripTime));
        assertEquals(theme.color("onSurfaceVariant"), stripTime.getCurrentTextColor());

        // Running again, both look as they did.
        tap(described(s.resume));
        assertNull(find(s.paused));
        advance(1);
        String running = Durations.clock(cook.timers().get(0).left);
        List<TextView> times = allText(mainView(), running);
        assertTrue("the strip and the sheet", times.size() >= 2);
        for (TextView time : times) {
            assertNull(time.getCompoundDrawablesRelative()[0]);
            assertEquals(theme.color("onSurface"), time.getCurrentTextColor());
        }

        // Delete is its own glyph, further off than the rest.
        View delete = described(s.cancel);
        View pause = described(s.pause);
        assertEquals(theme.px(16), ((ViewGroup.MarginLayoutParams) delete.getLayoutParams()).getMarginStart());
        assertEquals(theme.px(8), ((ViewGroup.MarginLayoutParams) pause.getLayoutParams()).getMarginStart());
    }

    /** Every visible text that reads exactly this. */
    private static List<TextView> allText(View view, String exact) {
        List<TextView> found = new ArrayList<>();
        if (view.getVisibility() != View.VISIBLE) return found;
        if (view instanceof TextView && exact.equals(((TextView) view).getText().toString())) found.add((TextView) view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) found.addAll(allText(group.getChildAt(i), exact));
        }
        return found;
    }

    @Test @Config(qualifiers = "w600dp-h960dp-port-tvdpi")
    public void anAnswerTypedOnTheKeysStartsAtItsTop() {
        begin("port-search", false, settings("English"));
        open();
        TextView card = find("Ričet");
        ScrollView scroll = enclosingScroll(card);
        reveal(card);
        scroll.scrollTo(0, scroll.getScrollY() + theme.px(200));
        layout();
        tap(searchField());
        assertTrue("the list is where it was when the keys came", scroll.getScrollY() > 0);
        tap(find("A"));
        later(600);
        assertNotNull(find("Lazanja"));
        assertEquals(0, scroll.getScrollY());
    }

    /** A plain view takes all the height it is offered, so what fills a short last row must not push the line under it off the screen. */
    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void whatStandsUnderAShortLastRowIsInView() {
        begin("short-row", true, settings("Slovenščina"));
        open();
        cook.search("ričet");
        settle();
        assertNotNull(find("Ričet"));
        assertNull(find("Lazanja"));
        // One recipe where three have room, and the answer to the next question is on its way.
        cook.search("lazanja");
        idle();
        layout();
        assertNotNull("the last answer stays until the next one comes", find("Ričet"));
        TextView loading = find(s.loading);
        assertInView(loading);
        assertTrue("the line has its height", loading.getHeight() >= loading.getLineHeight());
        settle();
        assertNotNull(find("Lazanja"));
        assertNull(find(s.loading));
    }

    // The app's cookbooks.

    /** The row of chips over the recipes, which scrolls sideways. */
    private HorizontalScrollView chips() {
        TextView all = find(s.all);
        assertNotNull("no chips over the recipes", all);
        return (HorizontalScrollView) all.getParent().getParent();
    }

    /** The chip of this cookbook, with the row moved to where a finger finds it. */
    private TextView chip(String cookbook) {
        TextView chip = find(cookbook);
        assertNotNull("no chip for " + cookbook, chip);
        chips().scrollTo(Math.max(0, chip.getLeft() - theme.px(60)), 0);
        layout();
        return chip;
    }

    /** The whole chip is where the row shows it. */
    private void assertInRow(TextView chip) {
        HorizontalScrollView row = chips();
        int left = chip.getLeft() - row.getScrollX();
        assertTrue(chip.getText() + " is at " + left + " px in a row of " + row.getWidth(), left >= 0 && left + chip.getWidth() <= row.getWidth());
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aCookbookIsAChipOverItsRecipes() {
        begin("cookbooks", true, settings("Slovenščina"));
        kitchen.shelve();
        open();
        HorizontalScrollView row = chips();
        TextView all = find(s.all);
        TextView soups = find("Juhe");
        assertNotNull(soups);
        assertTrue("every recipe at first", all.isSelected() && !soups.isSelected());
        assertTrue("a chip is as high as a finger needs", soups.getHeight() >= theme.px(48));
        shot("1-home");
        assertReadable("1-home");

        // One at a time is chosen, by name, and its check mark moves nothing in the row.
        int before = soups.getWidth();
        tap(chip("Juhe"));
        assertSame("the chips stay as they are", soups, find("Juhe"));
        assertTrue(soups.isSelected() && !all.isSelected() && !find(s.recent).isSelected());
        assertTrue("TalkBack hears which one", soups.createAccessibilityNodeInfo().isSelected());
        assertEquals(before, soups.getWidth());
        assertNotNull(find("Bučna juha"));
        assertNotNull(find("Gobova kremna juha"));
        assertNull(find("Lazanja"));
        assertNull("all of them are here", find(s.loadMore));
        shot("2-soups");
        assertReadable("2-soups");

        // A finger along the row moves it, chooses nothing, and leaves the page where it is.
        row.scrollTo(0, 0);
        layout();
        float[] at = center(find(s.recent));
        float across = at[1] / content.getHeight();
        swipe(at[0] / content.getWidth(), across, at[0] / content.getWidth() - 0.15f, across);
        rest();
        assertTrue("the row scrolls", row.getScrollX() > 0);
        assertTrue(soups.isSelected());
        assertEquals(0, enclosingScroll(find("Bučna juha")).getScrollY());

        // The last of them has a name no chip has room for. It is cut short, and chosen like any other.
        row.scrollTo(row.getChildAt(0).getWidth(), 0);
        layout();
        TextView last = find("Kar je babica zapisala v svoj modri zvezek");
        assertInRow(last);
        assertTrue("wide, and no wider", last.getWidth() <= theme.px(260));
        assertTrue(last.getLayout().getEllipsisCount(0) > 0);
        tap(last);
        assertTrue(last.isSelected() && !soups.isSelected());
        assertNotNull(find("Ričet"));
        assertNull(find("Bučna juha"));
        assertInRow(last);
        shot("3-last");
        assertReadable("3-last");

        // A page made anew, here for a tablet turned, has the chosen one in view.
        turn();
        TextView again = find("Kar je babica zapisala v svoj modri zvezek");
        assertNotSame(last, again);
        assertTrue(again.isSelected());
        assertInRow(again);
        shot("4-turned");

        // All of them again, by the first chip.
        chips().scrollTo(0, 0);
        layout();
        tap(find(s.all));
        assertTrue(find(s.all).isSelected() && !again.isSelected());
        assertNotNull(find("Gobova kremna juha"));
        assertNotNull(find("Lazanja"));
    }

    /** The chips make way for the keys, so a search that finds nothing in the chosen cookbook says how to look in all of them. */
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi")
    public void aSearchThatFindsNothingInACookbookOffersThemAll() {
        begin("cookbooks-small", true, settings("Slovenščina"));
        kitchen.shelve();
        open();
        tap(chip("Juhe"));
        shot("1-soups");
        assertReadable("1-soups");
        tap(searchField());
        tap(find("L"));
        tap(find("A"));
        tap(find("Z"));
        later(600);
        assertNull(find("Lazanja"));
        assertNotNull(find(s.noRecipes));
        TextView everywhere = find(s.searchAll);
        assertInView(everywhere);
        shot("2-nothing");
        assertReadable("2-nothing");
        tap(everywhere);
        assertNotNull(find("Lazanja"));
        assertNull(find(s.searchAll));
        assertEquals("laz", searchField().getText().toString());
        tap(find(s.close));
        assertTrue(find(s.all).isSelected());
        // With every recipe looked through there is no more to offer.
        cook.search("xyz");
        settle();
        assertNotNull(find(s.noRecipes));
        assertNull(find(s.searchAll));
    }

    /** In every language the offer is whole on a narrow screen, and the chips are there in the light. */
    @Test @Config(qualifiers = "w400dp-h800dp-port-xhdpi")
    public void theCookbooksOnANarrowScreen() {
        for (String language : new String[] {"English", "Slovenščina", "Français", "Deutsch"}) {
            if (cook != null) cook.stop();
            content.removeAllViews();
            begin("cookbooks-narrow-" + Strings.of(language, Settings.App.MEALIE).locale.getLanguage(), false, settings(language));
            kitchen.shelve();
            open();
            tap(chip("Juhe"));
            cook.search("lazanja");
            settle();
            TextView everywhere = find(s.searchAll);
            reveal(everywhere);
            assertInView(everywhere);
            shot("nothing");
            assertReadable("nothing");
        }
    }

    /** Compass leaves the row its drags once there is something to scroll to, and a row made anew too. */
    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void theCookbooksKeepTheirDragsInCompass() {
        begin("cookbooks-view", true, settings("Slovenščina"));
        openView(HEADER_DP);
        assertFalse("a swipe over two chips is Compass's", viewContext.claimedSideways.contains(chips()));
        kitchen.shelve();
        cook.refresh();
        settle();
        assertNotNull(find("Juhe"));
        assertTrue(viewContext.claimedSideways.contains(chips()));
        int claims = viewContext.claimedSideways.size();
        cook.refresh();
        settle();
        assertEquals("once for each row", claims, viewContext.claimedSideways.size());
        shot("home");
        assertReadable("home");
        assertNamed(kioskView);
        // Another theme makes the page anew.
        host.viewFactory.onThemeChanged(kioskView, theme(false));
        settle();
        assertTrue(viewContext.claimedSideways.contains(chips()));
        assertTrue(viewContext.claimedOther.isEmpty());
        leaveView();
    }

    // The shopping list.

    /** Settings with a to-do list in Home Assistant for the ingredients. */
    private static Map<String, Object> shopping(String language) {
        Map<String, Object> values = settings(language);
        values.put("todoList", "todo.shopping_list");
        return values;
    }

    /** Home Assistant takes all that is still to go. */
    private void listTakesAll() {
        for (int i = 0; i < 40 && !host.haHeld.isEmpty(); i++) {
            host.haHeld.remove(0).run();
            later(Shopping.NEXT_MS);
        }
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void theIngredientsGoOnAListInHomeAssistant() {
        begin("shopping", true, shopping("Slovenščina"));
        open();
        tap(find("Goveji golaž"));
        TextView button = find(s.shop);
        assertInView(button);
        assertTrue("as high as a finger needs", button.getHeight() >= theme.px(48));
        // At the other end of the title's row.
        View heading = (View) button.getParent();
        assertEquals(center(find(s.ingredients))[1], center(button)[1], 1.5f);
        assertEquals(heading.getWidth(), button.getRight());
        assertInView(find(s.overnight));
        assertNamed(mainView());
        shot("1-add");
        assertReadable("1-add");

        // With one of them ticked it is the rest that goes, and the same button says so.
        int height = heading.getHeight();
        tap(find("mast"));
        assertSame(button, find(s.shopRest));
        assertEquals(height, heading.getHeight());
        assertEquals(heading.getWidth(), button.getRight());
        shot("2-rest");
        assertReadable("2-rest");

        // It takes a moment, in which another tap does nothing.
        host.haHeld = new ArrayList<>();
        tap(button);
        assertSame(button, find(s.shopping));
        assertFalse(button.isEnabled());
        tap(button);
        assertEquals(1, host.haCalls.size());
        shot("3-busy");
        assertReadable("3-busy");
        listTakesAll();
        assertSame(button, find(s.shopped));
        assertTrue(button.isEnabled());
        assertEquals("all but the lard and the title", 7, host.haCalls.size());
        Map<String, Object> meat = Json.object(host.haCalls.get(0).get("service_data"));
        assertEquals("goveje meso", meat.get("item"));
        assertEquals("800 g, za golaž", meat.get("description"));
        shot("4-done");
        assertReadable("4-done");

        // Another tap asks first, and a no leaves it at that.
        tap(button);
        assertNotNull(find(s.shopAgainAsk));
        assertInView(find(s.shopAgain));
        shot("5-again");
        assertReadable("5-again");
        tap(find(s.cancel));
        assertNull(find(s.shopAgainAsk));
        assertEquals(7, host.haCalls.size());

        // Home Assistant refuses the second. It says so over the page, and Try again goes on from there.
        tap(button);
        tap(find(s.shopAgain));
        host.haRefuses = "timeout: No answer";
        listTakesAll();
        // The first was asked for before that.
        assertEquals(9, host.haCalls.size());
        TextView problem = find(String.format(s.shopFailed, "Goveji golaž"));
        assertInView(problem);
        assertEquals(theme.color("onErrorContainer"), problem.getCurrentTextColor());
        assertSame(button, find(s.shopRest));
        shot("6-failed");
        assertReadable("6-failed");
        host.haRefuses = null;
        host.haHeld = null;
        tap(find(s.retry));
        later(1000);
        assertNull(find(String.format(s.shopFailed, "Goveji golaž")));
        assertSame(button, find(s.shopped));
        assertEquals("six more, from the second on", 15, host.haCalls.size());

        // With none chosen in Home Assistant they go on the recipe app's own list, where nothing of it is yet. With only one
        // there is nothing to choose.
        kitchen.lists.add(RecipeSource.ShoppingList.ONLY);
        cook.configure(settings("Slovenščina"));
        settle();
        assertSame(button, find(s.shopRest));
        tap(button);
        assertSame(button, find(s.shopped));
        assertEquals(Collections.singletonList("1 for 4.0 on  without 1"), kitchen.shopped);
        assertEquals(15, host.haCalls.size());

        // With that turned off there is no button, and the title stands alone.
        Map<String, Object> none = settings("Slovenščina");
        none.put("appShopping", false);
        cook.configure(none);
        settle();
        assertNull(find(s.shopped));
        assertNotNull(find(s.ingredients));
        assertEquals(View.GONE, button.getVisibility());
    }

    /** Whatever it says, in every language, none of it is cut and the lines under it stay where they are. */
    @Test @Config(qualifiers = "w400dp-h800dp-port-xhdpi")
    public void theShoppingButtonOnANarrowScreen() throws RecipeSource.SourceException {
        shoppingButton("shopping-narrow", false);
    }

    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi")
    public void theShoppingButtonOnASmallTablet() throws RecipeSource.SourceException {
        shoppingButton("shopping-small", true);
    }

    @Test @Config(qualifiers = "w600dp-h960dp-port-tvdpi")
    public void theShoppingButtonOnAStandingTablet() throws RecipeSource.SourceException {
        shoppingButton("shopping-port", false);
    }

    /** Large text on a phone gives one label a second line and not the next, which must not move the lines under it. */
    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi", fontScale = 1.3f)
    public void theShoppingButtonInLargeTextOnAPhone() throws RecipeSource.SourceException {
        assertTrue("a label that makes the button taller", shoppingButton("shopping-phone-large", false));
    }

    /** @return whether the button was taller with one label than with another, in any language */
    private boolean shoppingButton(String shots, boolean dark) throws RecipeSource.SourceException {
        boolean uneven = false;
        for (String language : new String[] {"English", "Slovenščina", "Français", "Deutsch"}) {
            if (cook != null) cook.stop();
            content.removeAllViews();
            begin(shots + "-" + Strings.of(language, Settings.App.TANDOOR).locale.getLanguage(), dark, shopping(language));
            open();
            tap(find("Goveji golaž"));
            TextView button = find(s.shop);
            View heading = (View) button.getParent();
            int height = heading.getHeight();
            boolean under = button.getTop() > 0 && button.getTop() >= find(s.ingredients).getBottom();
            reveal(button);
            shot("1-add");
            shopping(button, s.shop, height, under);
            int tall = button.getHeight();

            List<Recipe.Ingredient> lines = new ArrayList<>();
            for (Recipe.Ingredient line : kitchen.recipe("1").ingredients()) if (!line.header) lines.add(line);
            cook.toggle(lines.get(0));
            settle();
            shot("2-rest");
            shopping(button, s.shopRest, height, under);
            uneven |= button.getHeight() != tall;
            for (int i = 1; i < lines.size(); i++) cook.toggle(lines.get(i));
            settle();
            assertFalse("nothing to do", button.isEnabled());
            shot("3-on-hand");
            shopping(button, s.shopOnHand, height, under);

            for (Recipe.Ingredient line : lines) cook.toggle(line);
            host.haHeld = new ArrayList<>();
            tap(button);
            shot("4-busy");
            shopping(button, s.shopping, height, under);
            listTakesAll();
            shot("5-done");
            shopping(button, s.shopped, height, under);
        }
        return uneven;
    }

    /** The button says this, is a whole one in the place it had, and what stands under it has not moved. */
    private void shopping(TextView button, String label, int height, boolean under) {
        assertSame(button, find(label));
        View heading = (View) button.getParent();
        assertReadable(label);
        assertTrue(label, button.getHeight() >= theme.px(48) && button.getLeft() >= 0 && button.getRight() <= heading.getWidth());
        View title = find(s.ingredients);
        assertEquals(label + " in a row of its own", under, button.getTop() >= title.getBottom());
        assertTrue(label + " leaves the title whole", under || button.getLeft() >= title.getRight() + theme.px(8));
        assertEquals("the lines under " + label, height, heading.getHeight());
    }

    /** Which of the app's lists, on a screen too low for all of them. */
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi")
    public void aShoppingListIsChosenOnALowScreen() {
        Map<String, Object> values = settings("Deutsch");
        values.put("recipeApp", "Mealie");
        begin("shopping-lists", true, values);
        s = Strings.of("Deutsch", Settings.App.MEALIE);
        String[] names = {"Wocheneinkauf", "Drogerie", "", "Markt am Samstag", "Für das große Sommerfest mit der ganzen Familie und allen Nachbarn aus unserer Straße im Garten hinter dem Haus", "Bäcker", "Getränke", "Baumarkt"};
        for (int i = 0; i < names.length; i++) kitchen.lists.add(new RecipeSource.ShoppingList("list-" + i, names[i]));
        open();
        tap(find("Goveji golaž"));
        tap(find(s.shop));
        String which = String.format(s.shopWhich, "Goveji golaž");
        TextView question = find(which);
        assertInView(question);
        TextView no = find(s.cancel);
        assertInView(no);
        TextView first = find("Wocheneinkauf");
        assertInView(first);
        ScrollView lists = enclosingScroll(first);
        assertNotNull("too many for this screen", lists);
        assertTrue(lists.canScrollVertically(1));
        View card = (View) lists.getParent();
        assertTrue("the card is on the screen", center(card)[1] - card.getHeight() / 2f >= theme.px(8) && center(card)[1] + card.getHeight() / 2f <= content.getHeight() - theme.px(8));
        assertTrue("room for more than one", lists.getHeight() >= theme.px(120));
        assertNotNull("the one without a name", find(s.shoppingList));
        assertNamed(card);
        shot("1-lists");
        assertReadable("1-lists");
        // The longest name there is room for, in the panel's other languages too, leaves the lists enough of the screen.
        for (String language : new String[] {"English", "Slovenščina", "Français", "Deutsch"}) {
            String longest = String.format(Strings.of(language, Settings.App.MEALIE).shopWhich, "Pečen piščanec z limono in rožmarinom, n…");
            question.setText(longest);
            layout();
            cutShort(question, Collections.singletonList(Pattern.compile(Pattern.quote(longest))), language);
            assertInView(question);
            assertInView(no);
            assertTrue(language, lists.getHeight() >= theme.px(120));
        }
        shot("1-longest");
        question.setText(which);
        layout();

        // A finger moves them, and a touch beside the card or the no puts nothing on any list.
        float[] at = center(lists);
        swipe(at[0] / content.getWidth(), at[1] / content.getHeight(), at[0] / content.getWidth(), 0.1f);
        rest();
        assertTrue(lists.getScrollY() > 0);
        tap(no);
        assertNull(find(which));
        tap(find(s.shop));
        assertEquals("from the first again", 0, lists.getScrollY());
        tapAt(4, 4);
        assertNull(find(which));
        assertTrue(kitchen.shopped.isEmpty());

        tap(find(s.shop));
        TextView last = find("Baumarkt");
        reveal(last);
        assertInView(last);
        assertTrue(last.getHeight() >= theme.px(48));
        shot("2-last");
        assertReadable("2-last");
        tap(last);
        assertNull(find(which));
        assertEquals(Collections.singletonList("1 for 4.0 on list-7 without 0"), kitchen.shopped);
        assertNotNull(find(s.shopped));

        // The next question is one with a yes, and has no lists in it.
        tap(find(s.shopped));
        assertNotNull(find(s.shopAgain));
        assertNull(find("Wocheneinkauf"));
        shot("3-again");
        assertReadable("3-again");
    }

    /** Two lists stand under the question with room to spare. */
    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void oneOfTwoShoppingLists() {
        Map<String, Object> values = settings("English");
        values.put("recipeApp", "Mealie");
        values.put("look", "Warm kitchen");
        begin("shopping-two", false, values);
        kitchen.lists.add(new RecipeSource.ShoppingList("a", "Groceries"));
        kitchen.lists.add(new RecipeSource.ShoppingList("b", "Farmers' market"));
        open();
        tap(find("Goveji golaž"));
        tap(find(s.shop));
        assertNotNull(find("Which shopping list for Goveji golaž?"));
        ScrollView lists = enclosingScroll(find("Groceries"));
        assertFalse(lists.canScrollVertically(1));
        assertInView(find("Farmers' market"));
        shot("lists");
        assertReadable("lists");
        tap(find("Farmers' market"));
        assertEquals(Collections.singletonList("1 for 4.0 on b without 0"), kitchen.shopped);
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aPictureThatFailedComesWhenTheServerAnswersAgain() {
        begin("pictures", true, settings("English"));
        picturesFail = true;
        open();
        ImageView meal = pictureBeside(find("Goveji golaž"));
        ImageView cell = pictureBeside(find("Ričet"));
        assertNull(meal.getDrawable());
        assertNull(cell.getDrawable());
        // Nothing comes while nothing has been answered. The same list changes nothing, except that it asks again.
        picturesFail = false;
        View row = find("Goveji golaž");
        cook.refresh();
        idle();
        settle();
        assertSame(row, find("Goveji golaž"));
        assertNotNull(meal.getDrawable());
        assertNotNull(cell.getDrawable());
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aPictureOnItsWayWhenTheServerComesBackIsAskedForOnceMore() {
        begin("pictures-way", true, settings("English"));
        picturesFail = true;
        picturesHeld = new java.util.concurrent.CountDownLatch(1);
        open();
        // The server is back. What was already on its way still fails.
        picturesFail = false;
        cook.refresh();
        idle();
        settle();
        picturesHeld.countDown();
        picturesHeld = null;
        settle();
        assertFalse("a picture stayed away", picturesPending(content));
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aPictureAskedForAgainGoesWithWhatIsNew() {
        begin("pictures-order", true, settings("English"));
        Images images = new Images();
        String base = "http://127.0.0.1:" + server.getAddress().getPort() + "/picture/";
        picturesHeld = new java.util.concurrent.CountDownLatch(1);
        // These two take both threads, and the rest wait in the queue.
        for (int number : new int[] {101, 102}) images.load(new ImageView(activity), base + number + ".png", NO_HEADERS, 100);
        long until = System.currentTimeMillis() + 10_000;
        while (picturesAsked.isEmpty() && System.currentTimeMillis() < until) Thread.yield();
        for (int number : new int[] {1, 2, 3}) images.load(new ImageView(activity), base + number + ".png", NO_HEADERS, 100);
        images.newest();
        images.load(new ImageView(activity), base + "4.png", NO_HEADERS, 100);
        images.newest();
        images.load(new ImageView(activity), base + "3.png", NO_HEADERS, 100);
        picturesHeld.countDown();
        picturesHeld = null;
        until = System.currentTimeMillis() + 10_000;
        while (picturesAsked.size() < 6 && System.currentTimeMillis() < until) Thread.yield();
        List<String> asked = new ArrayList<>(picturesAsked);
        // Two threads can swap neighbours on the way to the server, so only what lies further apart is certain.
        assertTrue(asked.toString(), asked.indexOf("3") < asked.indexOf("2"));
        assertTrue(asked.toString(), asked.indexOf("4") < Math.max(asked.indexOf("1"), asked.indexOf("2")));
        images.close();
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aPictureThatComesAfterThePanelClosedStaysOutOfMemory() {
        begin("pictures-released", true, settings("English"));
        Images images = new Images();
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/picture/9.png";
        picturesHeld = new java.util.concurrent.CountDownLatch(1);
        // Two sizes of one picture: the second waits for the first's bytes.
        images.load(new ImageView(activity), url, NO_HEADERS, 100);
        images.load(new ImageView(activity), url, NO_HEADERS, 400);
        long until = System.currentTimeMillis() + 10_000;
        while (picturesAsked.isEmpty() && System.currentTimeMillis() < until) Thread.yield();
        // The panel closes while the picture is on its way.
        images.release();
        picturesHeld.countDown();
        picturesHeld = null;
        waitUntil(images::idle);
        later(500);
        assertTrue("a picture came back into memory", images.holdsNone());
        images.close();
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aPictureIsFetchedOnceForEverySizeAndOneThatDoesNotExistIsLeftBe() {
        begin("pictures-once", true, settings("English"));
        Images images = new Images();
        String base = "http://127.0.0.1:" + server.getAddress().getPort() + "/picture/";
        ImageView small = new ImageView(activity);
        images.load(small, base + "7.png", NO_HEADERS, 100);
        waitUntil(() -> small.getDrawable() != null);
        // Another size, as on another page or after the panel opens again, comes from the bytes already here.
        ImageView large = new ImageView(activity);
        images.load(large, base + "7.png", NO_HEADERS, 400);
        waitUntil(() -> large.getDrawable() != null);
        assertNotNull(large.getDrawable());
        assertEquals(picturesAsked.toString(), 1, Collections.frequency(picturesAsked, "7"));
        // A picture the server says does not exist is asked for once, also when asked again while on its way.
        ImageView gone = new ImageView(activity);
        images.load(gone, base + "404.png", NO_HEADERS, 100);
        images.load(gone, base + "404.png", NO_HEADERS, 100);
        waitUntil(() -> picturesAsked.contains("404"));
        later(500);
        images.load(new ImageView(activity), base + "404.png", NO_HEADERS, 100);
        later(500);
        assertEquals(picturesAsked.toString(), 1, Collections.frequency(picturesAsked, "404"));
        assertNull(gone.getDrawable());
        // A proxy's own page says nothing of the picture, so it is asked for again.
        images.load(new ImageView(activity), base + "405.png", NO_HEADERS, 100);
        waitUntil(() -> picturesAsked.contains("405"));
        later(500);
        images.load(new ImageView(activity), base + "405.png", NO_HEADERS, 100);
        waitUntil(() -> Collections.frequency(picturesAsked, "405") == 2);
        assertEquals(picturesAsked.toString(), 2, Collections.frequency(picturesAsked, "405"));
        images.close();
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aPictureKeptOnTheTabletIsNotFetchedAgainAfterARestart() throws IOException {
        begin("pictures-kept", true, settings("English"));
        File folder = Files.createTempDirectory("kept").toFile();
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/picture/8.png";
        Images first = new Images();
        first.keepIn(folder);
        ImageView one = new ImageView(activity);
        first.load(one, url, NO_HEADERS, 100);
        waitUntil(() -> one.getDrawable() != null);
        assertNotNull(one.getDrawable());
        first.close();
        // The next start of the plugin finds it on the tablet, at any size.
        Images second = new Images();
        second.keepIn(folder);
        ImageView two = new ImageView(activity);
        second.load(two, url, NO_HEADERS, 300);
        waitUntil(() -> two.getDrawable() != null);
        assertNotNull(two.getDrawable());
        assertEquals(picturesAsked.toString(), 1, Collections.frequency(picturesAsked, "8"));
        assertTrue(new File(folder, Images.name(url)).isFile());
        second.close();
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aPictureAskedForAtTwoSizesAtOnceIsFetchedOnce() {
        begin("pictures-sizes", true, settings("English"));
        Images images = new Images();
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/picture/9.png";
        picturesHeld = new java.util.concurrent.CountDownLatch(1);
        ImageView small = new ImageView(activity);
        ImageView large = new ImageView(activity);
        images.load(small, url, NO_HEADERS, 100);
        long until = System.currentTimeMillis() + 10_000;
        while (!picturesAsked.contains("9") && System.currentTimeMillis() < until) Thread.yield();
        // Another size while the first is on its way, as the plan and the list show the same recipe.
        images.load(large, url, NO_HEADERS, 400);
        picturesHeld.countDown();
        picturesHeld = null;
        waitUntil(() -> small.getDrawable() != null && large.getDrawable() != null);
        assertNotNull(small.getDrawable());
        assertNotNull(large.getDrawable());
        assertEquals(picturesAsked.toString(), 1, Collections.frequency(picturesAsked, "9"));
        images.close();
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aSizeWaitingOnAnotherIsAskedForOnceMoreWhenThatTryFails() {
        begin("pictures-parked", true, settings("English"));
        Images images = new Images();
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/picture/14.png";
        picturesFail = true;
        picturesHeld = new java.util.concurrent.CountDownLatch(1);
        ImageView small = new ImageView(activity);
        ImageView large = new ImageView(activity);
        images.load(small, url, NO_HEADERS, 100);
        long until = System.currentTimeMillis() + 10_000;
        while (!picturesAsked.contains("14") && System.currentTimeMillis() < until) Thread.yield();
        // The recipe opens while the list's picture is on its way, and that try fails though the server is back.
        images.newest();
        images.load(large, url, NO_HEADERS, 400);
        picturesFail = false;
        picturesHeld.countDown();
        picturesHeld = null;
        waitUntil(() -> large.getDrawable() != null && small.getDrawable() != null);
        assertNotNull(large.getDrawable());
        assertNotNull(small.getDrawable());
        assertEquals(picturesAsked.toString(), 2, Collections.frequency(picturesAsked, "14"));
        images.close();
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aPictureNoOtherSizeWaitsOnIsNotHeldOnceFetched() {
        begin("pictures-held", true, settings("English"));
        Images images = new Images(Images.KEPT_MOST, 64 * 1024);
        String base = "http://127.0.0.1:" + server.getAddress().getPort() + "/picture/";
        List<ImageView> views = new ArrayList<>();
        for (int number = 31; number <= 34; number++) {
            ImageView view = new ImageView(activity);
            views.add(view);
            images.load(view, base + number + ".png?X-Amz-Signature=abc", NO_HEADERS, 100);
        }
        // The answers are in and the main thread has not taken them yet. Nothing waits on their bytes, so none are held.
        long until = System.currentTimeMillis() + 10_000;
        while (images.fetched() < 4 && System.currentTimeMillis() < until) Thread.yield();
        assertEquals(4, images.fetched());
        assertEquals(0, images.heldBytes());
        waitUntil(() -> views.stream().allMatch(view -> view.getDrawable() != null));
        for (ImageView view : views) assertNotNull(view.getDrawable());
        images.close();
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aSignedPictureTooLargeForMemoryIsFetchedOnceForTwoSizes() {
        begin("pictures-signed", true, settings("English"));
        // Memory too small to hold the picture, and a signed link, which is not kept on the tablet.
        Images images = new Images(Images.KEPT_MOST, 64 * 1024);
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/picture/15.png?X-Amz-Signature=abc";
        picturesHeld = new java.util.concurrent.CountDownLatch(1);
        ImageView small = new ImageView(activity);
        ImageView large = new ImageView(activity);
        images.load(small, url, NO_HEADERS, 100);
        long until = System.currentTimeMillis() + 10_000;
        while (!picturesAsked.contains("15") && System.currentTimeMillis() < until) Thread.yield();
        images.load(large, url, NO_HEADERS, 400);
        picturesHeld.countDown();
        picturesHeld = null;
        waitUntil(() -> small.getDrawable() != null && large.getDrawable() != null);
        assertNotNull(small.getDrawable());
        assertNotNull(large.getDrawable());
        assertEquals(picturesAsked.toString(), 1, Collections.frequency(picturesAsked, "15"));
        images.close();
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aPictureRefusedForTheKeyOrMetWithASignInPageIsAskedForAgain() {
        begin("pictures-again", true, settings("English"));
        Images images = new Images();
        String base = "http://127.0.0.1:" + server.getAddress().getPort() + "/picture/";
        for (String name : new String[] {"406", "407"}) {
            ImageView first = new ImageView(activity);
            images.load(first, base + name + ".png", NO_HEADERS, 100);
            waitUntil(() -> picturesAsked.contains(name));
            later(500);
            assertNull(name, first.getDrawable());
            // Once the key is served again, as after Norish's wait, the next answer to the list brings it.
            ImageView again = new ImageView(activity);
            images.load(again, base + name + ".png", NO_HEADERS, 100);
            waitUntil(() -> again.getDrawable() != null);
            assertNotNull(name, again.getDrawable());
            assertEquals(picturesAsked.toString(), 2, Collections.frequency(picturesAsked, name));
        }
        images.close();
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aPictureThisTabletCannotReadIsAskedForOnceWhileThePluginRuns() {
        begin("pictures-unreadable", true, settings("English"));
        Images images = new Images();
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/picture/408.png";
        images.load(new ImageView(activity), url, NO_HEADERS, 100);
        waitUntil(() -> picturesAsked.contains("408") && images.idle());
        assertTrue(images.idle());
        // Long after a picture that does not exist would be asked for again.
        later(Images.MISSING_MS + 60_000);
        images.load(new ImageView(activity), url, NO_HEADERS, 100);
        later(500);
        assertEquals(picturesAsked.toString(), 1, Collections.frequency(picturesAsked, "408"));
        images.close();
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void anEmptyPictureLeftOnTheTabletIsFetchedOnceAndKeptWhole() throws IOException {
        begin("pictures-empty", true, settings("English"));
        File folder = Files.createTempDirectory("kept").toFile();
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/picture/12.png";
        // As a power cut soon after it was named can leave it.
        assertTrue(new File(folder, Images.name(url)).createNewFile());
        Images first = new Images();
        first.keepIn(folder);
        ImageView one = new ImageView(activity);
        first.load(one, url, NO_HEADERS, 100);
        waitUntil(() -> one.getDrawable() != null);
        assertNotNull(one.getDrawable());
        first.close();
        assertTrue(new File(folder, Images.name(url)).length() > 0);
        Images second = new Images();
        second.keepIn(folder);
        ImageView two = new ImageView(activity);
        second.load(two, url, NO_HEADERS, 100);
        waitUntil(() -> two.getDrawable() != null);
        assertNotNull(two.getDrawable());
        second.close();
        assertEquals(picturesAsked.toString(), 1, Collections.frequency(picturesAsked, "12"));
        assertEquals(java.util.Arrays.toString(folder.list()), 1, folder.list().length);
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void thePicturesThePanelAsksForStayAndOnlyOlderOnesMakeRoom() throws IOException {
        begin("pictures-room", true, settings("English"));
        File folder = Files.createTempDirectory("kept").toFile();
        String base = "http://127.0.0.1:" + server.getAddress().getPort() + "/picture/";
        // Room for less than one: the pictures asked for now all stay, past the size, so the next opening fetches none.
        Images first = new Images(1);
        first.keepIn(folder);
        List<ImageView> views = new ArrayList<>();
        for (int number = 21; number <= 26; number++) {
            ImageView view = new ImageView(activity);
            views.add(view);
            first.load(view, base + number + ".png", NO_HEADERS, 100);
        }
        waitUntil(() -> views.stream().allMatch(view -> view.getDrawable() != null));
        first.close();
        assertEquals(java.util.Arrays.toString(folder.list()), 6, folder.list().length);
        // After a start, with room for about three, the pictures used longest ago make room for a new one.
        long size = new File(folder, Images.name(base + "21.png")).length();
        for (int number = 21; number <= 26; number++) assertTrue(new File(folder, Images.name(base + number + ".png")).setLastModified(1_000_000_000L * number));
        Images second = new Images(size * 3);
        second.keepIn(folder);
        ImageView fresh = new ImageView(activity);
        second.load(fresh, base + "27.png", NO_HEADERS, 100);
        waitUntil(() -> fresh.getDrawable() != null);
        second.close();
        assertTrue(new File(folder, Images.name(base + "27.png")).isFile());
        assertFalse(new File(folder, Images.name(base + "21.png")).isFile());
        long total = 0;
        for (File file : folder.listFiles()) total += file.length();
        assertTrue(total + " of " + size * 3, total <= size * 3);
        // The next start counts what is kept, and removes nothing while that is within its size.
        int before = folder.list().length;
        Images third = new Images(total + size * 6 / 5);
        third.keepIn(folder);
        ImageView another = new ImageView(activity);
        third.load(another, base + "28.png", NO_HEADERS, 100);
        waitUntil(() -> another.getDrawable() != null);
        third.close();
        assertEquals(java.util.Arrays.toString(folder.list()), before + 1, folder.list().length);
    }

    /** Wait for the picture threads, letting the main thread run what they post. */
    private void waitUntil(java.util.function.BooleanSupplier done) {
        long until = System.currentTimeMillis() + 10_000;
        while (!done.getAsBoolean() && System.currentTimeMillis() < until) {
            idle();
            try {
                Thread.sleep(20);
            } catch (InterruptedException interrupted) {
                throw new AssertionError(interrupted);
            }
        }
        idle();
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void thePlanMovesOnAtMidnight() {
        begin("midnight", true, settings("English"));
        kitchen.nothingToday = true;
        open();
        assertNotNull(find(s.nothingToday));
        assertNotNull(find("Zelenjavna juha"));
        // The same meals are read again on the next day, when the first of them has become today's.
        clock.now = clock.now.plusSeconds(14 * 3600);
        later(Cook.PLAN_REFRESH_MS);
        assertNull(find(s.nothingToday));
        assertNotNull(find("Zelenjavna juha"));
    }

    // The first page without the meal plan, for a household that does not plan.

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void withoutThePlanTheRecipesTakeTheWholePage() {
        Map<String, Object> values = settings("Slovenščina");
        values.put("showPlan", false);
        begin("no-plan", true, values);
        open();
        assertNull("no day of the plan", find(s.today));
        assertNull("no meal of the plan", find("Ostanki"));
        assertNotNull(find(s.all));
        // Five recipes to a row across the page, where three stand beside the plan.
        assertEquals(5, inRow("Ričet"));
        assertTrue("the search field runs the width of the page", searchField().getWidth() > content.getWidth() * 9 / 10);
        // The plan is still read, for Home Assistant.
        assertTrue(String.valueOf(host.entities.get("today_meals")).contains("Ostanki"));
        shot("1-home");
        assertReadable("1-home");

        // A new question starts at the top of its answer, and with nothing above the recipes that is the top of the page.
        ScrollView scroll = enclosingScroll(find("Ričet"));
        scroll.scrollTo(0, theme.px(120));
        layout();
        assertTrue("this list is meant to scroll", scroll.getScrollY() > 0);
        cook.showOrder(RecipeSource.Order.RECENT);
        settle();
        assertEquals("the answer starts at its top", 0, scroll.getScrollY());
        cook.showOrder(RecipeSource.Order.NAME);
        settle();

        // The way home from a step is named for what is there. The cook left the list a little way down, and comes home
        // to the card of what is being cooked in full view at the top of it.
        tap(find("Goveji golaž"));
        assertTrue("the list was left a little way down", scroll.getScrollY() > 0);
        tap(find(s.startCooking));
        later(400);
        tap(find(s.nextStep));
        assertNotNull(find("2 / 7"));
        assertNull("the first page is no meal plan here", described(s.plan));
        tap(described(s.recipes));
        TextView resume = find(String.format(s.continueAt, 2));
        assertNotNull("the card of what is being cooked", resume);
        assertNull(find(s.today));
        assertEquals("the page is at its top", 0, scroll.getScrollY());
        assertInView(cardOf(resume));
        assertInView(described(s.endCooking));
        assertTrue("the card is above the recipes", center(resume)[1] < center(find(s.all))[1]);
        shot("2-home-cooking");
        assertReadable("2-home-cooking");

        // The card makes way for the keys and for nothing else: a search left in the field does not hide the way back.
        tap(searchField());
        assertNotNull(find(s.space));
        assertNull("the card makes way for the keys", find(String.format(s.continueAt, 2)));
        tap(find("G"));
        tap(find("O"));
        tap(find("L"));
        later(600);
        assertNotNull(find("Goveji golaž"));
        assertNull(find("Ričet"));
        tap(find(s.close));
        assertNull(find(s.space));
        assertEquals("gol", searchField().getText().toString());
        resume = find(String.format(s.continueAt, 2));
        assertNotNull("the card is back with the keys gone, the search still in its field", resume);
        assertInView(cardOf(resume));
        shot("3-home-cooking-search");
        tap(resume);
        assertNotNull(find("2 / 7"));
        later(400);
        tap(find(s.nextStep));
        assertNotNull(find("3 / 7"));
        // Home again with the search still there: the card has the new step, in full view.
        tap(described(s.recipes));
        assertEquals("gol", searchField().getText().toString());
        resume = find(String.format(s.continueAt, 3));
        assertNotNull(resume);
        assertInView(cardOf(resume));
        assertNull(find("Ričet"));
        tap(described(s.cancel));
        assertEquals("", searchField().getText().toString());
        settle();
        assertNotNull(find("Ričet"));
        assertInView(cardOf(find(String.format(s.continueAt, 3))));

        // The plan is back on the first page as soon as the setting says so, and gone again with it.
        values.put("showPlan", true);
        cook.configure(values);
        settle();
        assertNotNull(find(s.today));
        assertNotNull(find("Ostanki"));
        assertNotNull("what is being cooked stays", find(String.format(s.continueAt, 3)));
        assertEquals(3, inRow("Ričet"));
        values.put("showPlan", false);
        cook.configure(values);
        settle();
        assertNull(find(s.today));
        assertInView(cardOf(find(String.format(s.continueAt, 3))));
        assertEquals(5, inRow("Ričet"));
        assertTrue(cook.cooking());
    }

    @Test @Config(qualifiers = "w600dp-h960dp-port-tvdpi")
    public void withoutThePlanAStandingTabletStartsWithTheRecipes() {
        foodPhotos = true;
        english = true;
        Map<String, Object> values = settings("English");
        values.put("showPlan", false);
        begin("no-plan-port", false, values);
        open();
        assertNull(find(s.today));
        assertNull(find("Leftovers"));
        assertNull("the recipes need no title with nothing above them", find(s.recipes));
        assertFalse("the photos are in", picturesPending(content));
        // The order chips come right under the search field, where the plan was.
        TextView all = find(s.all);
        TextView search = searchField();
        float gap = center(all)[1] - all.getHeight() / 2f - (center(search)[1] + search.getHeight() / 2f);
        assertTrue("the chips are " + gap + " px under the search field", gap >= 0 && gap <= theme.px(16));
        assertEquals("as many to a row as with the plan", 3, inRow("Lasagne"));
        shot("1-home");
        assertReadable("1-home");
        // The keys coming and going bring no title back.
        tap(search);
        assertNotNull(find(s.space));
        tap(find(s.close));
        assertNull(find(s.space));
        assertNull(find(s.recipes));
        assertNotNull(find(s.all));
        // With the plan on the page again it has its days, and the recipes their title under them.
        values.put("showPlan", true);
        cook.configure(values);
        settle();
        assertNotNull(find(s.today));
        assertNotNull(find("Leftovers"));
        assertNotNull(find(s.recipes));
        assertEquals(3, inRow("Lasagne"));
    }

    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi")
    public void withoutThePlanASmallTabletCooksToTheLastPageAndBack() {
        Map<String, Object> values = settings("Slovenščina");
        values.put("showPlan", false);
        begin("no-plan-small", true, values);
        open();
        assertNull(find(s.today));
        assertEquals("four to a row, where two stand beside the plan", 4, inRow("Ričet"));
        assertNotNull("the date and its buttons", described(s.retry));
        shot("1-home");
        assertReadable("1-home");
        // The keys leave little height: the date makes way, and what is found shows above them, four to a row as before.
        TextView search = searchField();
        tap(search);
        assertNotNull(find(s.space));
        assertNull("the date makes way for the keys", described(s.retry));
        tap(find("J"));
        tap(find("U"));
        tap(find("H"));
        later(600);
        assertNull(find("Ričet"));
        assertInView(find("Bučna juha"));
        assertEquals(4, inRow("Bučna juha"));
        assertSame(search, searchField());
        shot("1-search");
        tap(find(s.close));
        assertNotNull("the date is back with the keys gone", described(s.retry));
        tap(described(s.cancel));
        assertEquals("", searchField().getText().toString());
        settle();
        assertNotNull(find("Ričet"));

        // The last page leads back to the recipes, by that name.
        tap(find("Goveji golaž"));
        tap(find(s.startCooking));
        for (int i = 0; i < 8 && find(s.finish) == null; i++) {
            later(400);
            tap(find(s.nextStep));
        }
        later(400);
        tap(find(s.finish));
        assertNotNull(find(s.enjoy));
        assertNull("no meal plan to go back to", find(s.backToPlan));
        TextView back = find(s.backToRecipes);
        assertWholeLabel(back);
        assertInView(back);
        assertInView(find(s.endCooking));
        shot("9-finish");
        assertReadable("9-finish");
        tap(back);
        assertNotNull(find(s.all));
        assertNull(find(String.format(s.continueAt, 7)));
        assertFalse(cook.cooking());
    }

    // Setting up.

    /** These tests move the wall clock and the main thread's time apart, which on a tablet only setting the clock does. */
    private static final class StillUi extends AndroidUi {
        @Override public long elapsed() {
            return -1;
        }
    }

    private void begin(String shots, boolean dark, Map<String, Object> values) {
        prefix = shots;
        theme = theme(dark);
        clock = new TestClock();
        net = new Net();
        host = new Host();
        String pictures = "http://127.0.0.1:" + server.getAddress().getPort() + "/picture";
        kitchen = english ? Kitchen.english(pictures) : new Kitchen(pictures);
        cook = new Cook(new StillUi(), clock, net, settings -> kitchen);
        cook.start(host, values);
        s = Strings.of((String) values.get("language"), Settings.App.TANDOOR);
    }

    private void open() {
        cook.execute("openCookMode");
        settle();
    }

    private static Map<String, Object> settings(String language) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("serverUrl", "http://tandoor.test:8080/");
        values.put("apiToken", "tda_test");
        values.put("planDays", 7.0);
        values.put("textSize", "Large");
        values.put("language", language);
        values.put("look", "Kiosk Satellite");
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

    private FrameLayout.LayoutParams params(OverlaySpec spec) {
        if (spec.width() == OverlaySpec.FILL) return new FrameLayout.LayoutParams(-1, -1);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(theme.px(spec.width()), theme.px(spec.height()), Gravity.TOP | Gravity.END);
        int inset = theme.px(spec.inset());
        params.setMargins(inset, inset, inset, inset);
        return params;
    }

    private KsTheme theme(boolean dark) {
        float density = activity.getResources().getDisplayMetrics().density;
        return new KsTheme(dark, density, colors(dark), ViewsTest::font, ViewsTest::icon);
    }

    /**
     * Kiosk Satellite's own colors, from its lib/ui/theme.dart: teal on charcoal, or on warm paper in the light theme.
     * Only the roles the SDK documents: any other throws, as it may on a real kiosk.
     */
    private static Map<String, Integer> colors(boolean dark) {
        Map<String, Integer> colors = new HashMap<>();
        colors.put("surface", dark ? 0xFF202124 : 0xFFF5F4F2);
        colors.put("onSurface", dark ? 0xFFE8EAED : 0xFF444444);
        colors.put("onSurfaceVariant", dark ? 0xFFB6BABF : 0xFF5D6066);
        colors.put("surfaceContainerLowest", dark ? 0xFF1A1B1E : 0xFFFFFFFF);
        colors.put("surfaceContainerHigh", dark ? 0xFF303136 : 0xFFEFEDE9);
        colors.put("surfaceContainerHighest", dark ? 0xFF37383D : 0xFFE8E6E1);
        colors.put("primary", 0xFF488284);
        colors.put("onPrimary", 0xFFFFFFFF);
        colors.put("primaryContainer", dark ? 0xFF2F4649 : 0xFFD4E3E4);
        colors.put("onPrimaryContainer", dark ? 0xFFD0E3E5 : 0xFF1B3437);
        colors.put("secondary", dark ? 0xFF6C9B9F : 0xFF44686C);
        colors.put("tertiary", dark ? 0xFFCE9C3E : 0xFF9C742A);
        colors.put("error", dark ? 0xFFD97E4C : 0xFFA9501F);
        colors.put("onError", dark ? 0xFF2E1204 : 0xFFFFFFFF);
        colors.put("errorContainer", dark ? 0xFF5A2A0E : 0xFFF6DBCB);
        colors.put("onErrorContainer", dark ? 0xFFF4D7C5 : 0xFF54250A);
        colors.put("outline", dark ? 0xFF5F6368 : 0xFFB4B1AB);
        colors.put("outlineVariant", dark ? 0xFF3C3E43 : 0xFFE3E0DA);
        colors.put("success", dark ? 0xFF749C6F : 0xFF56814F);
        return colors;
    }

    private static Typeface font(int weight) {
        return FONTS.computeIfAbsent(weight, chosen -> {
            File file = new File(System.getProperty("fixtures"), "Rubik.ttf");
            if (!file.exists()) return Typeface.DEFAULT;
            try {
                Typeface typeface = new Typeface.Builder(file).setFontVariationSettings("'wght' " + chosen).build();
                return typeface != null ? typeface : Typeface.DEFAULT;
            } catch (RuntimeException unsupported) {
                return Typeface.DEFAULT;
            }
        });
    }

    /** KS's icon set, from the same Material Design Icons. A name that does not exist fails the test. */
    private static Path icon(String name) {
        assertTrue(name, name.startsWith("mdi:"));
        File file = new File(System.getProperty("fixtures"), "package/svg/" + name.substring(4) + ".svg");
        if (!new File(System.getProperty("fixtures"), "package/svg").exists()) return new Path();
        assertTrue("No such icon: " + name, file.exists());
        try {
            String svg = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
            Matcher path = Pattern.compile(" d=\"([^\"]+)\"").matcher(svg);
            assertTrue(path.find());
            return SvgPath.parse(path.group(1));
        } catch (IOException unreadable) {
            throw new AssertionError(unreadable);
        }
    }

    private static byte[] picture(int number) {
        synchronized (PICTURES) {
            byte[] known = PICTURES.get(number);
            if (known != null) return known;
            Bitmap bitmap = Bitmap.createBitmap(640, 400, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            canvas.drawColor(Color.HSVToColor(new float[] {(number * 47) % 360, 0.55f, 0.75f}));
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setColor(Color.HSVToColor(new float[] {(number * 47 + 40) % 360, 0.7f, 0.5f}));
            canvas.drawCircle(320, 200, 150, paint);
            paint.setColor(Color.HSVToColor(new float[] {(number * 47 + 80) % 360, 0.35f, 0.92f}));
            canvas.drawCircle(320, 200, 105, paint);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes);
            PICTURES.put(number, bytes.toByteArray());
            return bytes.toByteArray();
        }
    }

    // Time.

    private void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    /** Answers arrive, posted work runs, and the pictures come in. */
    private void settle() {
        for (int round = 0; round < 3; round++) {
            if (net != null) net.runAll();
            idle();
            layout();
            idle();
        }
        for (int wait = 0; wait < 100 && picturesPending(content); wait++) {
            try {
                Thread.sleep(30);
            } catch (InterruptedException interrupted) {
                throw new AssertionError(interrupted);
            }
            idle();
        }
        layout();
    }

    private void later(long millis) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis));
        settle();
    }

    /** The clock and the main thread's delayed work move together, a second at a time so the views can tick. */
    private void advance(int seconds) {
        for (int i = 0; i < seconds; i++) {
            clock.now = clock.now.plusSeconds(1);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        }
        settle();
    }

    private void layout() {
        int width = content.getWidth() > 0 ? content.getWidth() : activity.getResources().getDisplayMetrics().widthPixels;
        int height = content.getHeight() > 0 ? content.getHeight() : activity.getResources().getDisplayMetrics().heightPixels;
        layout(width, height);
    }

    private void layout(int width, int height) {
        for (View window : Arrays.asList(content, otherApp)) {
            window.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            window.layout(0, 0, width, height);
        }
    }

    /** The tablet is turned. The window lays its view out by itself too, so it has to know the new size. */
    private void turn() {
        int width = content.getWidth();
        int height = content.getHeight();
        content.setLayoutParams(new FrameLayout.LayoutParams(height, width));
        layout(height, width);
        settle();
    }

    private static boolean picturesPending(View view) {
        if (view instanceof ImageView) {
            Object tag = view.getTag();
            if (tag instanceof String && !((String) tag).isEmpty() && ((ImageView) view).getDrawable() == null) return true;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) if (picturesPending(group.getChildAt(i))) return true;
        }
        return false;
    }

    // Touch.

    private void reveal(View view) {
        ScrollView scroll = enclosingScroll(view);
        if (scroll != null) {
            int y = 0;
            for (View at = view; at != scroll; at = (View) at.getParent()) y += at.getTop();
            scroll.scrollTo(0, Math.max(0, y - scroll.getHeight() / 3));
            layout();
        }
    }

    private static ScrollView enclosingScroll(View view) {
        for (Object at = view; at instanceof View; at = ((View) at).getParent()) if (at instanceof ScrollView) return (ScrollView) at;
        return null;
    }

    private float[] center(View view) {
        float x = view.getWidth() / 2f;
        float y = view.getHeight() / 2f;
        View at = view;
        while (at != content) {
            x += at.getLeft() - ((View) at.getParent()).getScrollX();
            y += at.getTop() - ((View) at.getParent()).getScrollY();
            at = (View) at.getParent();
        }
        return new float[] {x, y};
    }

    private void tap(View view) {
        assertNotNull("nothing to tap", view);
        reveal(view);
        float[] at = center(view);
        tapAt(at[0], at[1]);
    }

    /** A page takes no touch in its first moment, against a finger landing twice. A real finger is not that fast. */
    private void pause() {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
        layout();
    }

    private void tapAt(float x, float y) {
        pause();
        long down = SystemClock.uptimeMillis();
        send(MotionEvent.ACTION_DOWN, x, y, down, down);
        send(MotionEvent.ACTION_UP, x, y, down, down + 40);
        settle();
    }

    /** Two presses with no time between them, the way a wet finger can land twice. */
    private void doubleTap(View view) {
        float[] at = center(view);
        for (int i = 0; i < 2; i++) touch(at);
        settle();
    }

    /** One press with no time before it, and what it brought up laid out and ready for the next. */
    private void touch(float[] at) {
        long down = SystemClock.uptimeMillis();
        send(MotionEvent.ACTION_DOWN, at[0], at[1], down, down);
        send(MotionEvent.ACTION_UP, at[0], at[1], down, down);
        idle();
        layout();
    }

    private Timers.Timer firstStarted() {
        Timers.Timer first = null;
        for (Timers.Timer timer : cook.timers()) if (first == null || timer.id < first.id) first = timer;
        return first;
    }

    private Timers.Timer timerNamed(String part) {
        for (Timers.Timer timer : cook.timers()) if (timer.label.contains(part)) return timer;
        throw new AssertionError("No timer named " + part);
    }

    /** The picture of the row or card these words are in. */
    private static ImageView pictureBeside(View view) {
        for (View at = view; at.getParent() instanceof ViewGroup; at = (View) at.getParent()) {
            ViewGroup group = (ViewGroup) at.getParent();
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (child instanceof ImageView && child.getTag() instanceof String) return (ImageView) child;
            }
        }
        throw new AssertionError("No picture beside " + view);
    }

    /** The whole card of the recipe being cooked, from a line of its words. */
    private static View cardOf(TextView line) {
        assertNotNull("no card of what is being cooked", line);
        return (View) pictureBeside(line).getParent();
    }

    /** How many places the row of the grid with this recipe has, the empty ones at its end included. */
    private int inRow(String recipe) {
        TextView name = find(recipe);
        assertNotNull("no recipe " + recipe, name);
        return ((ViewGroup) ((View) pictureBeside(name).getParent()).getParent()).getChildCount();
    }

    private void press(View view) {
        reveal(view);
        pause();
        float[] at = center(view);
        long down = SystemClock.uptimeMillis();
        send(MotionEvent.ACTION_DOWN, at[0], at[1], down, down);
    }

    private void release(View view) {
        float[] at = center(view);
        long time = SystemClock.uptimeMillis();
        send(MotionEvent.ACTION_UP, at[0], at[1], time - 100, time);
        settle();
    }

    /** A finger across the screen, in fractions of its size. */
    private void swipe(float fromX, float fromY, float toX, float toY) {
        pause();
        float width = content.getWidth();
        float height = content.getHeight();
        long down = SystemClock.uptimeMillis();
        send(MotionEvent.ACTION_DOWN, fromX * width, fromY * height, down, down);
        for (int i = 1; i <= 10; i++) {
            float part = i / 10f;
            send(MotionEvent.ACTION_MOVE, (fromX + (toX - fromX) * part) * width, (fromY + (toY - fromY) * part) * height, down, down + i * 10);
        }
        send(MotionEvent.ACTION_UP, toX * width, toY * height, down, down + 120);
        settle();
    }

    private void send(int action, float x, float y, long down, long time) {
        MotionEvent event = MotionEvent.obtain(down, time, action, x, y, 0);
        content.dispatchTouchEvent(event);
        event.recycle();
    }

    private float[] chipCenter(TextView view) {
        Spanned text = (Spanned) view.getText();
        ChipSpan[] chips = text.getSpans(0, text.length(), ChipSpan.class);
        assertTrue("the step has no timer chip", chips.length > 0);
        Layout layout = view.getLayout();
        int start = text.getSpanStart(chips[0]);
        int line = layout.getLineForOffset(start);
        float x = layout.getPrimaryHorizontal(start) + theme.px(12);
        float y = layout.getLineBaseline(line) - theme.px(6);
        float[] at = center(view);
        return new float[] {at[0] - view.getWidth() / 2f + view.getTotalPaddingLeft() + x, at[1] - view.getHeight() / 2f + view.getTotalPaddingTop() + y};
    }

    private void tapChip(TextView view) {
        float[] at = chipCenter(view);
        tapAt(at[0], at[1]);
    }

    /** Far right of the last line, where a span would answer but a chip must not. */
    private void tapBesideText(TextView view) {
        Layout layout = view.getLayout();
        int line = layout.getLineCount() - 1;
        float[] at = center(view);
        float x = at[0] + view.getWidth() / 2f - 4;
        float y = at[1] - view.getHeight() / 2f + view.getTotalPaddingTop() + layout.getLineBaseline(line) - theme.px(6);
        tapAt(x, y);
    }

    // Finding things on screen. Only what a person could see counts.

    private TextView find(String exact) {
        return findText(content, text -> text.equals(exact));
    }

    private TextView containing(String part) {
        return findText(content, text -> text.contains(part));
    }

    private interface Words {
        boolean match(String text);
    }

    private static TextView findText(View view, Words words) {
        if (view.getVisibility() != View.VISIBLE) return null;
        if (view instanceof TextView && words.match(((TextView) view).getText().toString())) return (TextView) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = findText(group.getChildAt(i), words);
                if (found != null) return found;
            }
        }
        return null;
    }

    /** What TalkBack is told about a line or chip to tick off. */
    private static void assertTicked(String what, View view, boolean ticked) {
        AccessibilityNodeInfo node = view.createAccessibilityNodeInfo();
        assertTrue(what + " is checkable", node.isCheckable());
        assertEquals(what, ticked, node.isChecked());
    }

    /** Next's label and its arrow sit 8 dp apart, however much wider than them the button is. */
    private void assertNextTogether() {
        settle();
        TextView next = find(s.nextStep);
        Layout words = next.getLayout();
        assertNotNull(words);
        assertEquals("Next keeps its label on one line", 1, words.getLineCount());
        float labelEnd = next.getCompoundPaddingLeft() + words.getLineRight(0);
        Drawable arrow = next.getCompoundDrawablesRelative()[2];
        assertNotNull(arrow);
        float arrowStart = next.getWidth() - next.getPaddingRight() - arrow.getBounds().width();
        float gap = (arrowStart - labelEnd) / next.getResources().getDisplayMetrics().density;
        assertTrue("the label is " + gap + " dp from its arrow", gap >= 6 && gap <= 10);
    }

    private View described(String description) {
        return findDescribed(content, description);
    }

    private static View findDescribed(View view, String description) {
        if (view.getVisibility() != View.VISIBLE) return null;
        if (description.contentEquals(view.getContentDescription() == null ? "" : view.getContentDescription())) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findDescribed(group.getChildAt(i), description);
                if (found != null) return found;
            }
        }
        return null;
    }

    private TextView searchField() {
        TextView field = findHint(content, s.searchHint);
        if (field == null) fail("no search field");
        return field;
    }

    private static TextView findHint(View view, String hint) {
        if (view.getVisibility() != View.VISIBLE) return null;
        if (view instanceof TextView && hint.contentEquals(((TextView) view).getHint() == null ? "" : ((TextView) view).getHint())) return (TextView) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = findHint(group.getChildAt(i), hint);
                if (found != null) return found;
            }
        }
        return null;
    }

    /** In full view as the page stands: inside the screen, and inside what its scrolling list shows. */
    private void assertInView(View view) {
        assertNotNull(view);
        float[] at = center(view);
        float top = at[1] - view.getHeight() / 2f;
        float bottom = at[1] + view.getHeight() / 2f;
        ScrollView scroll = enclosingScroll(view);
        if (scroll != null) {
            float[] frame = center(scroll);
            assertTrue("this is scrolled out of view", top >= frame[1] - scroll.getHeight() / 2f && bottom <= frame[1] + scroll.getHeight() / 2f);
        }
        assertTrue("this is off the screen", top >= 0 && bottom <= content.getHeight());
    }

    /** In full view without scrolling: inside the screen and in no scrolling list. */
    private void assertOnScreen(View view) {
        assertNotNull(view);
        assertNull("this must not need scrolling", enclosingScroll(view));
        float[] at = center(view);
        assertTrue(at[1] - view.getHeight() / 2f >= 0 && at[1] + view.getHeight() / 2f <= content.getHeight());
        assertTrue(at[0] - view.getWidth() / 2f >= 0 && at[0] + view.getWidth() / 2f <= content.getWidth());
    }

    /**
     * Every text on the main view reads on what is under it: 4.5:1, or 3:1 for large text, which is 24 sp, or 18.66 sp at
     * weight 700. A guard against a color that passes in one look or theme and fails in another. And none of the panel's
     * own words is cut short, which one language's words can be where another's fit.
     */
    private void assertReadable(String where) {
        List<String> failed = new ArrayList<>();
        readable(mainView(), failed);
        assertTrue(prefix + "-" + where + " has text too faint to read: " + failed, failed.isEmpty());
        cutShort(mainView(), ownWords(s), where);
    }

    /** The panel's own words that were cut short anywhere in this test. */
    private final List<String> cutWords = new ArrayList<>();

    /** What the panel says itself. A name or a number stands where a text leaves a place for one. */
    private static List<Pattern> ownWords(Strings strings) {
        List<Pattern> own = new ArrayList<>();
        for (java.lang.reflect.Field field : Strings.class.getDeclaredFields()) {
            int modifiers = field.getModifiers();
            if (field.getType() != String.class || java.lang.reflect.Modifier.isStatic(modifiers) || java.lang.reflect.Modifier.isPrivate(modifiers)) continue;
            try {
                String words = (String) field.get(strings);
                own.add(Pattern.compile("\\Q" + words.replaceAll("%[sd]", "\\\\E.*\\\\Q") + "\\E", Pattern.DOTALL));
            } catch (IllegalAccessException impossible) {
                throw new AssertionError(impossible);
            }
        }
        assertTrue("the panel's words were found", own.size() > 60);
        return own;
    }

    /**
     * The panel's own words that end early, break inside a word or run on below what shows of them. A recipe's may be cut,
     * since they can be any length.
     */
    private void cutShort(View view, List<Pattern> own, String where) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (view instanceof TextView && view.getWidth() > 0 && ((TextView) view).getLayout() != null) {
            TextView label = (TextView) view;
            CharSequence words = label.getText();
            boolean ours = false;
            for (Pattern each : own) ours |= each.matcher(words).matches();
            if (ours) {
                Layout layout = label.getLayout();
                int lines = layout.getLineCount();
                boolean early = label.getMaxLines() > 0 && lines > label.getMaxLines();
                boolean broken = false;
                for (int line = 0; line < lines; line++) {
                    early |= layout.getEllipsisCount(line) > 0;
                    int end = layout.getLineEnd(line);
                    broken |= line < lines - 1 && Character.isLetterOrDigit(words.charAt(end - 1)) && Character.isLetterOrDigit(words.charAt(end));
                }
                boolean hidden = layout.getHeight() > label.getHeight() - label.getCompoundPaddingTop() - label.getCompoundPaddingBottom();
                if (early || broken || hidden) {
                    cutWords.add(where + ": \"" + words + "\"" + (early ? " ends early" : broken ? " breaks inside a word" : " runs on below") + " at " + label.getWidth() + " px");
                }
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) cutShort(group.getChildAt(i), own, where);
        }
    }

    private static void readable(View view, List<String> failed) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (view instanceof TextView && view.getWidth() > 0 && ((TextView) view).getText().length() > 0) {
            TextView text = (TextView) view;
            Integer ground = groundOf(text);
            if (ground == null) {
                failed.add("\"" + text.getText() + "\" has nothing solid under it");
            } else {
                // As large as it is on the screen, whatever part of that the tablet's own text size has.
                float size = text.getTextSize() / text.getResources().getDisplayMetrics().density;
                boolean large = size >= 24 || size >= 18.66f && weightOf(text.getTypeface()) >= 700;
                List<Integer> colors = new ArrayList<>();
                colors.add(text.getCurrentTextColor());
                // A part in a color of its own, such as an ingredient's unit, has to read as well.
                if (text.getText() instanceof Spanned) {
                    Spanned spanned = (Spanned) text.getText();
                    for (ForegroundColorSpan span : spanned.getSpans(0, spanned.length(), ForegroundColorSpan.class)) colors.add(span.getForegroundColor());
                }
                for (int color : colors) {
                    double ratio = contrast(over(color, ground), ground);
                    if (ratio < (large ? 3 : 4.5)) failed.add(String.format(Locale.ROOT, "\"%s\" %.2f:1 at %.1f dp", text.getText(), ratio, size));
                }
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) readable(group.getChildAt(i), failed);
        }
    }

    /** The color a measure's unit is drawn in: its span's, or the text's own without one. */
    private static int unitColor(TextView text) {
        assertNotNull(text);
        if (text.getText() instanceof Spanned) {
            Spanned spanned = (Spanned) text.getText();
            ForegroundColorSpan[] spans = spanned.getSpans(0, spanned.length(), ForegroundColorSpan.class);
            if (spans.length > 0) return spans[0].getForegroundColor();
        }
        return text.getCurrentTextColor();
    }

    /** The step's number in its teal circle in the header, the only one. */
    private TextView stepNumber() {
        List<TextView> found = new ArrayList<>();
        stepNumbers(content, found);
        assertEquals("one step number in a circle", 1, found.size());
        return found.get(0);
    }

    private void stepNumbers(View view, List<TextView> found) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (view instanceof TextView && ((TextView) view).getText().toString().matches("\\d+")) {
            Integer under = fill(view.getBackground());
            if (under != null && under == theme.color("primary")) found.add((TextView) view);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) stepNumbers(group.getChildAt(i), found);
        }
    }

    /** The first solid color under a view, its own background first. A scrim lets what is under it decide. */
    private static Integer groundOf(View view) {
        View at = view;
        while (at != null) {
            Integer fill = fill(at.getBackground());
            if (fill != null && Color.alpha(fill) == 255) return fill;
            at = at.getParent() instanceof View ? (View) at.getParent() : null;
        }
        return null;
    }

    private static Integer fill(Drawable background) {
        if (background instanceof ColorDrawable) return ((ColorDrawable) background).getColor();
        if (background instanceof GradientDrawable) {
            ColorStateList color = ((GradientDrawable) background).getColor();
            return color == null ? null : color.getDefaultColor();
        }
        if (background instanceof RippleDrawable) {
            // The ripple's content, if it has any. A quiet one has only its mask, which is never drawn.
            RippleDrawable ripple = (RippleDrawable) background;
            for (int i = 0; i < ripple.getNumberOfLayers(); i++) {
                if (ripple.getId(i) != android.R.id.mask) return fill(ripple.getDrawable(i));
            }
        }
        return null;
    }

    /** A color as it shows over a solid ground. */
    private static int over(int color, int ground) {
        int alpha = Color.alpha(color);
        return Color.rgb(mix(Color.red(color), Color.red(ground), alpha), mix(Color.green(color), Color.green(ground), alpha), mix(Color.blue(color), Color.blue(ground), alpha));
    }

    private static int mix(int top, int under, int alpha) {
        return Math.round((top * alpha + under * (255 - alpha)) / 255f);
    }

    /** The WCAG 2 contrast ratio of two solid colors. */
    private static double contrast(int one, int other) {
        double a = luminance(one);
        double b = luminance(other);
        return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
    }

    private static double luminance(int color) {
        return 0.2126 * channel(Color.red(color)) + 0.7152 * channel(Color.green(color)) + 0.0722 * channel(Color.blue(color));
    }

    private static double channel(int value) {
        double c = value / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    /** The weight a text was set in, from the typeface this test gave KS for it. */
    private static int weightOf(Typeface typeface) {
        int weight = 400;
        int found = 0;
        for (Map.Entry<Integer, Typeface> font : FONTS.entrySet()) {
            if (font.getValue() == typeface) {
                weight = font.getKey();
                found++;
            }
        }
        if (found == 1) return weight;
        // Without the font every weight is the platform's default, so only the typeface itself can tell.
        if (typeface == null) return 400;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) return typeface.getWeight();
        return typeface.isBold() ? 700 : 400;
    }

    /** A label is whole: two lines at most, and nothing cut off at its end. */
    private static void assertWholeLabel(TextView label) {
        assertNotNull(label);
        Layout layout = label.getLayout();
        assertNotNull(layout);
        assertTrue("two lines at most for \"" + label.getText() + "\": " + layout.getLineCount(), layout.getLineCount() <= 2);
        for (int line = 0; line < layout.getLineCount(); line++) assertEquals("nothing cut off", 0, layout.getEllipsisCount(line));
    }

    private int count(String command) {
        int count = 0;
        for (String name : host.commands) if (name.equals(command)) count++;
        return count;
    }

    // Pictures of it.

    /** A food photo from the test resources for a picture's number, or null. */
    private static byte[] food(String number) {
        try (InputStream in = ViewsTest.class.getResourceAsStream("/food/" + number + ".jpg")) {
            if (in == null) return null;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int read = in.read(buffer); read > 0; read = in.read(buffer)) out.write(buffer, 0, read);
            return out.toByteArray();
        } catch (IOException unreadable) {
            return null;
        }
    }

    // Every step on one page beside the ingredients.

    private static Map<String, Object> onOnePage(String language) {
        Map<String, Object> values = settings(language);
        values.put("stepLayout", "All on one page");
        return values;
    }

    /** The scrolling list with every step, or null where each step has the screen to itself. */
    private ScrollView steps() {
        return steps(content);
    }

    private static ScrollView steps(View view) {
        if (view.getVisibility() != View.VISIBLE) return null;
        if (view instanceof ScrollView && view.getClass().getName().startsWith(MethodScreen.class.getName())) return (ScrollView) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                ScrollView found = steps(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    /** A step's row on that page, by its number. The note for them all stands before the first. */
    private View row(int number) {
        ScrollView steps = steps();
        assertNotNull("no page with every step", steps);
        return ((ViewGroup) steps.getChildAt(0)).getChildAt(number);
    }

    /** The circle with a step's number, or with a check mark once it is folded. Its words and their timers are well away from it. */
    private View circle(int number) {
        return ((ViewGroup) row(number)).getChildAt(0);
    }

    /** The numbers of the folded steps, as TalkBack hears of them. */
    private String folds() {
        StringBuilder numbers = new StringBuilder();
        int count = ((ViewGroup) steps().getChildAt(0)).getChildCount();
        for (int i = 1; i < count; i++) {
            AccessibilityNodeInfo node = row(i).createAccessibilityNodeInfo();
            assertTrue("a step is ticked off like an ingredient", node.isCheckable());
            if (node.isChecked()) numbers.append(numbers.length() == 0 ? "" : " ").append(i);
        }
        return numbers.toString();
    }

    /** What TalkBack reads of a step. */
    private String spoken(int number) {
        return row(number).createAccessibilityNodeInfo().getContentDescription().toString();
    }

    private List<String> timerLabels() {
        List<String> labels = new ArrayList<>();
        for (Timers.Timer timer : cook.timers()) labels.add(timer.label);
        return labels;
    }

    /** What moves by itself comes to rest: a scroll goes on only as the page is drawn. */
    private void rest() {
        Bitmap bitmap = Bitmap.createBitmap(content.getWidth(), content.getHeight(), Bitmap.Config.ARGB_8888);
        for (int i = 0; i < 4; i++) {
            later(150);
            content.draw(new Canvas(bitmap));
        }
        layout();
    }

    private void startGoulash() {
        open();
        tap(find("Goveji golaž"));
        tap(find(s.startCooking));
        later(400);
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void everyStepStandsBesideTheIngredients() {
        everyStep("all-land", true, "Slovenščina");
    }

    @Test @Config(sdk = 27, qualifiers = "w960dp-h600dp-land-tvdpi")
    public void everyStepStandsBesideTheIngredientsOnAndroid8() {
        everyStep("all-android8", false, "English");
    }

    private void everyStep(String shots, boolean dark, String language) {
        begin(shots, dark, onOnePage(language));
        startGoulash();
        assertNotNull(find("1 / 7"));
        TextView onions = containing("Čebulo drobno");
        TextView beef = find("goveje meso, za golaž");
        assertNotNull("the ingredients are there from the start", beef);
        assertNotNull(find(s.ingredients));
        assertTrue("to the left of the steps", frame(enclosingScroll(beef))[2] <= frame(steps())[0]);
        assertNull("so no button opens them", described(s.ingredients));
        for (String words : new String[] {"Dodaj meso", "Dolij vodo", "Medtem pripravi", "Golažu dodaj", "Poskusi in po potrebi", "Postrezi s polento"}) assertNotNull(words, containing(words));
        assertEquals("a title that goes for three parts of a step is said once", 1, count(content, text -> text.equals("Priloga in zaključek")));
        assertNotNull("a time the words do not name is a chip under them", find("5 min"));
        assertNotNull("how many it is for", find(s.servings(4, "")));
        assertSame("the step at hand has the teal number", circle(1), stepNumber().getParent());
        assertEquals("smaller than a step that has the screen to itself", 21, sizeOf(onions));
        assertNextTogether();
        shot("1-steps");
        assertReadable("1-steps");

        // An ingredient ticked off leaves the steps as they are.
        ScrollView steps = steps();
        steps.scrollTo(0, theme.px(30));
        layout();
        tap(beef);
        assertTrue((beef.getPaintFlags() & Paint.STRIKE_THRU_TEXT_FLAG) != 0);
        assertEquals(theme.px(30), steps.getScrollY());
        assertSame(onions, containing("Čebulo drobno"));
        steps.scrollTo(0, 0);
        layout();

        // A timer starts for the step it stands in, whichever is at hand, and folds nothing.
        tapChip(onions);
        assertTrue(timerLabels().toString(), timerLabels().contains(s.stepWord + " 1 · 10–15 minut"));
        TextView stew = containing("Dolij vodo");
        reveal(stew);
        tapChip(stew);
        assertTrue(timerLabels().toString(), timerLabels().contains(s.stepWord + " 3 · 1 uro 30 minut"));
        assertEquals("", folds());
        assertNotNull(find("1 / 7"));
        tapChip(stew);
        assertEquals("a second touch starts no second one", 2, cook.timers().size());
        assertNotNull("and shows how it is doing", find(s.newTimer));
        tapAt(4, 4);
        assertNull(find(s.newTimer));
        tap(find("5 min"));
        assertTrue(timerLabels().toString(), timerLabels().contains(s.stepWord + " 7 · 5 min"));
        assertEquals("", folds());
        for (Timers.Timer timer : cook.timers()) cook.cancelTimer(timer.id);
        settle();

        // A touch folds a step to its number and its name, as done, and the first one not folded is at hand.
        tap(circle(1));
        assertEquals("1", folds());
        assertNull(containing("Čebulo drobno"));
        assertNotNull(find(s.stepWord + " 1 · Čebula"));
        assertNotNull(find("2 / 7"));
        assertSame(circle(2), stepNumber().getParent());
        tap(circle(4));
        assertEquals("done ahead of its turn", "1 4", folds());
        assertNotNull(find(s.stepWord + " 4 · Priloga in zaključek"));
        assertNotNull("the step at hand stays", find("2 / 7"));
        steps().scrollTo(0, 0);
        shot("2-folded");
        assertReadable("2-folded");
        // Another opens it again, on its words too.
        tap(find(s.stepWord + " 1 · Čebula"));
        assertEquals("4", folds());
        assertNotNull(containing("Čebulo drobno"));
        assertSame(circle(1), stepNumber().getParent());

        // Next is done with the step at hand and passes the one done before.
        View next = find(s.nextStep);
        for (String[] then : new String[][] {{"1 4", "2 / 7"}, {"1 2 4", "3 / 7"}, {"1 2 3 4", "5 / 7"}}) {
            later(400);
            tap(next);
            assertEquals(then[0], folds());
            assertNotNull(then[1] + " but " + counter(), find(then[1]));
        }
        assertSame(next, find(s.nextStep));

        // The arrow leads to the recipe from any step, and the page is as it was on the way back.
        tap(described(s.back));
        assertNull(steps());
        tap(find(String.format(s.continueAt, 5)));
        assertEquals("1 2 3 4", folds());
        assertInView(row(5));
        later(400);
        tap(find(s.nextStep));
        later(400);
        tap(find(s.nextStep));
        assertNull("the last one", find(s.nextStep));
        later(400);
        tap(find(s.finish));
        assertNotNull(find(s.enjoy));
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aPressThatLandsTwiceFoldsOneStep() {
        begin("all-twice", true, onOnePage("English"));
        startGoulash();
        // On the number, where the check mark of the folded step comes up.
        doubleTap(circle(1));
        assertEquals("1", folds());
        // Low on a step, where the next one comes up.
        later(400);
        float[] at = frame(row(2));
        float[] low = {at[0] + theme.px(30), at[3] - theme.px(4)};
        touch(low);
        touch(low);
        settle();
        assertEquals("1 2", folds());
    }

    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi")
    public void theStepAtHandIsWholeInViewOnASmallTablet() {
        begin("all-small", false, onOnePage("English"));
        startGoulash();
        shot("1-steps");
        assertReadable("1-steps");
        for (int done = 1; done < 7; done++) {
            later(400);
            tap(find(s.nextStep));
            rest();
            assertSame(circle(done + 1), stepNumber().getParent());
            assertInView(row(done + 1));
            if (done == 4) {
                assertTrue("the step before it is in view too", frame(row(done))[3] > frame(steps())[1]);
                shot("2-onward");
                assertReadable("2-onward");
            }
        }

        // Opened again at the lower edge, a step comes whole into view.
        steps().scrollTo(0, 0);
        layout();
        float[] at = frame(row(4));
        assertTrue("it is in view while folded", at[3] <= frame(steps())[3]);
        tapAt(at[0] + theme.px(30), at[1] + theme.px(26));
        assertEquals("1 2 3 5 6", folds());
        rest();
        assertTrue("opened, it did not fit where it was", steps().getScrollY() > 0);
        assertInView(row(4));
        assertTrue("and no further than that", steps().getScrollY() < row(3).getTop());

        // The first timer takes a row above the page, and the step at hand stays whole in view.
        steps().scrollTo(0, row(4).getBottom() - steps().getHeight());
        layout();
        int room = steps().getHeight();
        cook.startTimer("Sauce", 600);
        rest();
        assertTrue("the timer has its row", steps().getHeight() < room);
        assertInView(row(4));

        // A step someone scrolled to is left where it is.
        steps().scrollTo(0, 0);
        layout();
        for (Timers.Timer timer : cook.timers()) cook.cancelTimer(timer.id);
        rest();
        assertEquals(0, steps().getScrollY());
    }

    @Test @Config(qualifiers = "w600dp-h960dp-port-tvdpi")
    public void onAStandingTabletTheIngredientsAreAButtonAway() {
        begin("all-port", true, onOnePage("Slovenščina"));
        startGoulash();
        assertNull(find("goveje meso, za golaž"));
        assertNotNull("so a step says what it takes", containing("500 g čebula · 30 g mast"));
        assertTrue("to TalkBack as well", spoken(1).endsWith("\n800 g goveje meso, za golaž, 500 g čebula, 30 g mast"));
        assertNotNull(containing("Postrezi s polento"));
        shot("1-steps");
        assertReadable("1-steps");
        assertFalse(described(s.ingredients).isSelected());
        tap(described(s.ingredients));
        assertTrue(described(s.ingredients).isSelected());
        assertNotNull(find("goveje meso, za golaž"));
        assertNull("they take the steps' place", steps());
        shot("2-ingredients");
        assertReadable("2-ingredients");
        // Next goes on meanwhile, and the open list stays open on the way to the recipe and back.
        tap(find(s.nextStep));
        assertNotNull(find("2 / 7"));
        tap(described(s.back));
        tap(find(String.format(s.continueAt, 2)));
        assertTrue(described(s.ingredients).isSelected());
        assertNull(steps());
        tap(described(s.ingredients));
        assertEquals("1", folds());
        assertInView(row(2));
    }

    /** The layout changes as soon as its setting does, at the same step. */
    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void theOtherWayToShowTheStepsComesAtOnce() {
        begin("all-switch", true, settings("English"));
        startGoulash();
        tap(find(s.nextStep));
        tap(described(s.ingredients));
        assertNull(steps());
        cook.configure(onOnePage("English"));
        settle();
        assertEquals("1", folds());
        assertSame(circle(2), stepNumber().getParent());
        cook.configure(settings("English"));
        settle();
        assertNull(steps());
        assertNotNull(find("2 / 7"));
        assertEquals("2", stepNumber().getText().toString());
        assertTrue("the list beside the step is as it was left", described(s.ingredients).isSelected());
        // A turned tablet keeps the folds, and the two columns go with the width.
        cook.configure(onOnePage("English"));
        settle();
        assertNotNull(find("goveje meso, za golaž"));
        tap(circle(3));
        turn();
        assertTrue("there is room for one of them, and the list was open", described(s.ingredients).isSelected());
        assertNull(steps());
        tap(described(s.ingredients));
        assertNull(find("goveje meso, za golaž"));
        assertEquals("1 3", folds());
        shot("turned");
        turn();
        assertNotNull("both again", find("goveje meso, za golaž"));
        assertEquals("1 3", folds());
    }

    /** Long steps split or put together while one is on the page: its words change, though its number does not. */
    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void theStepOnThePageIsSplitAtOnce() {
        begin("split", true, settings("Slovenščina"));
        startGoulash();
        for (int i = 0; i < 3; i++) {
            tap(find(s.nextStep));
            later(400);
        }
        assertNotNull(find("4 / 7"));
        assertFalse(containing("Medtem pripravi").getText().toString().contains("Golažu dodaj"));
        Map<String, Object> whole = settings("Slovenščina");
        whole.put("splitSteps", false);
        cook.configure(whole);
        settle();
        assertNotNull(find("4 / 5"));
        assertTrue("all of the step", containing("Medtem pripravi").getText().toString().contains("Golažu dodaj"));
        cook.configure(settings("Slovenščina"));
        settle();
        assertNotNull(find("4 / 7"));
        assertFalse("its first part", containing("Medtem pripravi").getText().toString().contains("Golažu dodaj"));
    }

    /** Steps split otherwise are new rows, and a finger that was on its way to an old one must not fold whichever came there. */
    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void rowsMadeAgainUnderAFingerTakeNoTouch() {
        begin("all-again", true, onOnePage("Slovenščina"));
        startGoulash();
        assertNotNull(find("1 / 7"));
        Map<String, Object> whole = onOnePage("Slovenščina");
        whole.put("splitSteps", false);
        cook.configure(whole);
        settle();
        assertNotNull("the three parts of a step are one", find("1 / 5"));
        touch(center(circle(1)));
        settle();
        assertEquals("", folds());
        tap(circle(1));
        assertEquals("1", folds());
    }

    /** On a screen as narrow as a phone's the tools do not fit beside Next, which then stands under them. */
    @Test @Config(qualifiers = "w360dp-h720dp-port-xhdpi")
    public void aNarrowScreenHasRoomForEveryTool() {
        everyToolOnANarrowScreen("", "Slovenščina");
    }

    @Test @Config(qualifiers = "w360dp-h720dp-port-xhdpi")
    public void aNarrowScreenHasRoomForEveryToolInGerman() {
        everyToolOnANarrowScreen("-de", "Deutsch");
    }

    private void everyToolOnANarrowScreen(String shots, String language) {
        for (boolean all : new boolean[] {true, false}) {
            if (cook != null) {
                host.overlays.clear();
                content.removeAllViews();
                cook.stop();
                idle();
            }
            Map<String, Object> values = all ? onOnePage(language) : settings(language);
            values.put("readAloud", "Tablet voice");
            begin((all ? "narrow-all" : "narrow-one") + shots, true, values);
            startGoulash();
            shot("step");
            assertReadable("step");
            View next = find(s.nextStep);
            assertOnScreen(next);
            for (String tool : new String[] {s.back, s.timers, s.read, s.ingredients}) {
                View button = described(tool);
                assertOnScreen(button);
                assertTrue(tool + " is clear of Next", frame(button)[3] <= frame(next)[1]);
            }
            assertNextTogether();
            tap(described(s.ingredients));
            assertNotNull(find("goveje meso, za golaž"));
            tap(described(s.ingredients));
            assertNull(find("goveje meso, za golaž"));
        }
    }

    /** A screen as small that lies down has no height for a second row, and its width is just enough for one. */
    @Test @Config(qualifiers = "w480dp-h320dp-land-mdpi")
    public void aSmallScreenLyingDownKeepsItsHeightForTheWords() {
        for (boolean all : new boolean[] {true, false}) {
            if (cook != null) {
                host.overlays.clear();
                content.removeAllViews();
                cook.stop();
                idle();
            }
            begin(all ? "low-all" : "low-one", true, all ? onOnePage("English") : settings("English"));
            startGoulash();
            shot("step");
            View next = find(s.nextStep);
            assertOnScreen(next);
            for (String tool : new String[] {s.back, s.timers, s.ingredients}) {
                View button = described(tool);
                assertOnScreen(button);
                assertTrue(tool + " is beside Next", frame(button)[2] <= frame(next)[0] && frame(button)[3] > frame(next)[1]);
            }
        }
    }

    /** A window made narrower by less than counts as another width, time after time, is laid out again once that adds up. */
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi")
    public void aWindowNarrowedLittleByLittleIsLaidOutAgain() {
        begin("little", true, onOnePage("Slovenščina"));
        startGoulash();
        assertNotNull("beside the steps", find("goveje meso, za golaž"));
        int height = content.getHeight();
        for (int width = content.getWidth() - 40; width >= 640; width -= 40) {
            content.setLayoutParams(new FrameLayout.LayoutParams(width, height));
            layout(width, height);
            settle();
        }
        assertNull("a button away", find("goveje meso, za golaž"));
        assertNotNull(described(s.ingredients));
    }

    @Test @Config(qualifiers = "w720dp-h480dp-land-mdpi")
    public void aLongTimeChipIsWholeAmongEveryStep() {
        Map<String, Object> values = onOnePage("English");
        values.put("textSize", "Extra large");
        begin("all-long-chip", true, values);
        List<Recipe.Ingredient> meat = Collections.singletonList(new Recipe.Ingredient(false, 800, "g", "", "goveje meso", "", "", ""));
        kitchen.put(new Recipe("1", "Goveji golaž", "", "", 4, "", 0, 0, "", "", Arrays.asList(
            new Recipe.Step("", "Den Deckel auflegen und 1 Stunde und 30 Minuten leise köcheln lassen.", Recipe.Format.PLAIN, meat, 0),
            new Recipe.Step("", "Ruhen lassen, 5 Minuten", Recipe.Format.PLAIN, Collections.<Recipe.Ingredient>emptyList(), 0))));
        startGoulash();
        TextView words = containing("Stunde");
        Spanned text = (Spanned) words.getText();
        assertEquals("one chip for the whole time", 1, text.getSpans(0, text.length(), ChipSpan.class).length);
        float line = words.getWidth() - words.getTotalPaddingLeft() - words.getTotalPaddingRight();
        assertTrue("the chip is cut off", ChipSpan.widest(text, words.getPaint()) <= line);
        assertTrue("it did not fit at the chosen size", sizeOf(words) < 26);
        assertTrue(sizeOf(words) >= 14);
        TextView rest = containing("Ruhen");
        assertEquals("the other steps keep theirs", 26, sizeOf(rest));
        shot("steps");

        // A thick finger just under a chip, in the last line too, starts its timer rather than folding the step.
        reveal(rest);
        float[] at = chipCenter(rest);
        float[] frame = frame(rest);
        tapAt(at[0], frame[3] - theme.px(1));
        assertEquals(1, cook.timers().size());
        assertEquals("", folds());
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void everyStepShowsItsPhotosUnderItsWords() {
        begin("all-photos", true, onOnePage("Slovenščina"));
        String mark = String.valueOf(Recipe.PICTURE);
        List<Recipe.Ingredient> onion = Collections.singletonList(new Recipe.Ingredient(false, 500, "g", "", "čebula", "", "", ""));
        List<Recipe.Ingredient> none = Collections.emptyList();
        // The second photo is one of a phone held upright, so its row has a narrow one and a wide one.
        kitchen.put(new Recipe("1", "Goveji golaž", "", "", 4, "", 0, 0, "", "", Arrays.asList(
            new Recipe.Step("", "Čebulo drobno nasekljaj in jo praži 10 minut, da lepo porumeni." + mark, Recipe.Format.MARKDOWN, onion, 0, Collections.singletonList(kitchen.pictures + "/31.png")),
            new Recipe.Step("", "Dodaj meso in papriko." + mark + "\n\n" + mark, Recipe.Format.MARKDOWN, none, 0, Arrays.asList(kitchen.pictures + "/906.jpg", kitchen.pictures + "/33.png")),
            new Recipe.Step("", mark, Recipe.Format.MARKDOWN, none, 0, Collections.singletonList(kitchen.pictures + "/34.png")))));
        startGoulash();
        settle();
        List<ImageView> photos = stepPhotos();
        assertEquals(4, photos.size());
        for (ImageView photo : photos) {
            reveal(photo);
            if (photo == photos.get(1)) assertWholePhoto(photo, 400, 640);
            else assertWholePhoto(photo, 640, 400);
        }
        steps().scrollTo(0, 0);
        layout();
        float[] words = frame(containing("Čebulo drobno"));
        float[] first = frame(photos.get(0));
        assertEquals("right under the words", words[3], first[1], 1);
        assertEquals("from where they begin", words[0], first[0], 1);
        float[] upright = frame(photos.get(1));
        float[] beside = frame(photos.get(2));
        assertEquals("a narrow one starts there too", words[0], upright[0], 1);
        assertEquals("and the next stands beside it", upright[2] + theme.px(8), beside[0], 1);
        assertEquals(upright[1], beside[1], 1);
        assertEquals("equally high", upright[3], beside[3], 1);
        assertTrue("inside the list", beside[2] <= frame(steps())[2]);
        assertTrue("the top ones come first", picturesAsked.indexOf("31") < picturesAsked.indexOf("34"));
        for (String number : new String[] {"31", "906", "33", "34"}) assertEquals("each is fetched once", 1, Collections.frequency(picturesAsked, number));
        shot("steps");
        steps().scrollTo(0, row(2).getTop());
        shot("two");
        steps().scrollTo(0, 0);
        layout();
        tap(photos.get(0));
        assertEquals("a photo is part of its step", "1", folds());
        assertEquals(3, stepPhotos().size());
    }

    /** A long recipe with a photo in every step has only those on the screen and around it in memory. */
    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void photosFarFromTheScreenAreLetGo() {
        begin("all-far", true, onOnePage("English"));
        String mark = String.valueOf(Recipe.PICTURE);
        List<Recipe.Step> many = new ArrayList<>();
        for (int i = 0; i < 12; i++) many.add(new Recipe.Step("", "Dodaj in premešaj." + mark, Recipe.Format.MARKDOWN, Collections.<Recipe.Ingredient>emptyList(), 0, Collections.singletonList(kitchen.pictures + "/" + (31 + i) + ".png")));
        kitchen.put(new Recipe("1", "Goveji golaž", "", "", 4, "", 0, 0, "", "", many));
        startGoulash();
        settle();
        List<ImageView> photos = stepPhotos();
        assertEquals(12, photos.size());
        assertNotNull(photos.get(0).getDrawable());
        assertNotNull("the next one is there before anyone scrolls to it", photos.get(2).getDrawable());
        assertNull(photos.get(11).getDrawable());
        assertFalse("nor is it asked for", picturesAsked.contains("42"));
        int end = steps().getChildAt(0).getHeight();
        steps().scrollTo(0, end);
        settle();
        assertNotNull(photos.get(11).getDrawable());
        assertNull("out of memory", photos.get(0).getDrawable());
        assertEquals("the rows stay as high as they were", end, steps().getChildAt(0).getHeight());
        steps().scrollTo(0, 0);
        settle();
        assertNotNull(photos.get(0).getDrawable());
        assertNull(photos.get(11).getDrawable());
        // A folded step shows none, however near it is.
        tap(circle(1));
        assertEquals("1", folds());
        assertNull(photos.get(0).getDrawable());
        tap(circle(1));
        settle();
        assertNotNull(photos.get(0).getDrawable());
        assertEquals("from the tablet's own copy", 1, Collections.frequency(picturesAsked, "31"));
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void talkBackTicksAStepOffAndStartsItsTimers() {
        begin("all-talkback", true, onOnePage("Slovenščina"));
        startGoulash();
        AccessibilityNodeInfo node = row(1).createAccessibilityNodeInfo();
        assertEquals(android.widget.CheckBox.class.getName(), node.getClassName().toString());
        assertTrue(node.getContentDescription().toString(), node.getContentDescription().toString().startsWith(s.stepWord + " 1, Čebula. Čebulo drobno"));
        AccessibilityNodeInfo.AccessibilityAction start = timerAction(node);
        assertNotNull("the step's timer as an action, among " + node.getActionList(), start);
        assertEquals(String.format(s.startTimer, "10–15 minut"), start.getLabel().toString());
        assertTrue(row(1).performAccessibilityAction(start.getId(), null));
        settle();
        assertEquals(1, cook.timers().size());
        assertEquals("", folds());
        assertTrue(row(1).performClick());
        settle();
        assertEquals("1", folds());
        node = row(1).createAccessibilityNodeInfo();
        assertEquals("folded, it is only what it is called", s.stepWord + " 1, Čebula", node.getContentDescription().toString());
        assertNull(timerAction(node));
        assertFalse("and a timer that is not offered does not start", row(1).performAccessibilityAction(start.getId(), null));
        assertEquals(1, cook.timers().size());
    }

    private AccessibilityNodeInfo.AccessibilityAction timerAction(AccessibilityNodeInfo node) {
        for (AccessibilityNodeInfo.AccessibilityAction action : node.getActionList()) {
            if (action.getLabel() != null && action.getLabel().toString().startsWith(String.format(s.startTimer, ""))) return action;
        }
        return null;
    }

    /** Which numbers stay as written is said by each step where some of them do change, and once for all of them where none do. */
    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void numbersThatDoNotScaleArePointedOutAmongEveryStep() {
        begin("all-note", false, onOnePage("Slovenščina"));
        open();
        tap(find("Goveji golaž"));
        tap(described(s.moreServings));
        tap(find(s.startCooking));
        String note = String.format(s.fixedNumbers, s.servings(4, ""));
        assertTrue(containing("Čebulo").getText().toString().contains("37,5 g"));
        assertNull("only scaled amounts and a time in this step", findText(row(1), text -> text.equals(note)));
        assertNotNull(findText(row(2), text -> text.equals(note)));
        assertTrue("TalkBack says so too", spoken(2).endsWith("\n" + note));
        assertNull(findText(row(7), text -> text.equals(note)));
        shot("each");
        assertReadable("each");
        tap(described(s.plan));
        tap(described(s.endCooking));

        // Typed amounts only, and a recipe that lists no ingredients: the steps have the page, in lines an eye can follow.
        List<Recipe.Ingredient> none = Collections.emptyList();
        kitchen.put(new Recipe("1", "Goveji golaž", "", "", 4, "", 0, 0, "", "", Arrays.asList(
            new Recipe.Step("", "Zmešaj 200 g moke in 3 jajca, potem pa testo pusti počivati na toplem, dokler se ne začne dvigovati in se na vrhu pokažejo mehurčki.", Recipe.Format.PLAIN, none, 0),
            new Recipe.Step("", "Dodaj 2 žlici sladkorja.", Recipe.Format.PLAIN, none, 0))));
        tap(find("Goveji golaž"));
        tap(described(s.moreServings));
        tap(find(s.startCooking));
        assertEquals(1, count(content, text -> text.equals(note)));
        assertTrue("above the steps", frame(find(note))[3] <= frame(row(1))[1]);
        assertNull(find(s.ingredients));
        float[] at = frame(row(1));
        assertEquals("in the middle", at[0], content.getWidth() - at[2], 2);
        assertTrue(at[2] - at[0] <= theme.px(840) + 1);
        shot("once");
        assertReadable("once");
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void everyStepReadsInEveryLook() {
        for (String look : new String[] {"Kiosk Satellite", "Warm kitchen"}) {
            for (boolean dark : new boolean[] {true, false}) {
                if (cook != null) {
                    host.overlays.clear();
                    content.removeAllViews();
                    cook.stop();
                    idle();
                }
                Map<String, Object> values = onOnePage("English");
                values.put("look", look);
                begin("all-" + (look.startsWith("Warm") ? "warm" : "ks") + (dark ? "-dark" : "-light"), dark, values);
                open();
                tap(find("Goveji golaž"));
                tap(described(s.moreServings));
                tap(find(s.startCooking));
                later(400);
                tap(circle(1));
                steps().scrollTo(0, 0);
                shot("steps");
                assertReadable("steps");
                steps().scrollTo(0, row(7).getBottom());
                layout();
                assertReadable("last-steps");
            }
        }
    }

    /** Every step on one page as the README shows it, with the first one done and what went into it ticked off. */
    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void everyStepForTheReadme() {
        foodPhotos = true;
        english = true;
        begin("readme", true, onOnePage("English"));
        open();
        tap(find("Beef goulash"));
        tap(find(s.startCooking));
        later(400);
        tap(find("onions"));
        tap(find("lard"));
        enclosingScroll(find("lard")).scrollTo(0, 0);
        layout();
        tap(circle(1));
        steps().scrollTo(0, 0);
        layout();
        assertNotNull(containing("Pour in the water"));
        assertFalse("the photo is in", picturesPending(content));
        shot("all-steps");
    }

    // The README's screenshots, in English and with food photos.

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void screenshotsForTheReadme() {
        foodPhotos = true;
        english = true;
        begin("readme", true, settings("English"));
        open();
        assertNotNull(find("Leftovers"));
        assertFalse("the photos are in", picturesPending(content));
        shot("home");
        tap(find("Beef goulash"));
        assertNotNull(find(s.startCooking));
        assertNotNull(find("800 g"));
        assertNotNull(find(s.overnight));
        shot("recipe");
        tap(find(s.startCooking));
        TextView step = containing("Finely chop");
        assertNotNull(step);
        settle();
        tapChip(step);
        assertEquals(1, cook.timers().size());
        advance(3);
        shot("step");
        tap(described(s.timers));
        assertNotNull(find(s.newTimer));
        tap(find(s.duration(5)));
        assertEquals(2, cook.timers().size());
        tap(described(s.timers));
        assertNotNull(find(s.newTimer));
        shot("timers");
        tapAt(4, 4);
        assertNull(find(s.newTimer));
        for (Timers.Timer timer : cook.timers()) cook.cancelTimer(timer.id);
        settle();
        cook.startTimer("Onions", 60);
        settle();
        advance(61);
        assertNotNull(find(s.timeIsUp));
        shot("alarm");
    }

    @Test @Config(qualifiers = "w600dp-h960dp-port-tvdpi")
    public void aPortraitScreenshotForTheReadme() {
        foodPhotos = true;
        english = true;
        begin("readme-portrait", false, settings("English"));
        open();
        tap(find("Beef goulash"));
        tap(find(s.startCooking));
        TextView step = containing("Finely chop");
        assertNotNull(step);
        settle();
        tapChip(step);
        advance(3);
        shot("step");
    }

    /** Two of the options as the README shows them: a first page without the meal plan, and all the ingredients beside a step. */
    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void theOptionsForTheReadme() {
        foodPhotos = true;
        english = true;
        Map<String, Object> values = settings("English");
        values.put("showPlan", false);
        begin("readme", true, values);
        open();
        assertNull("no day of the plan", find(s.today));
        assertNotNull(find("Beef goulash"));
        assertFalse("the photos are in", picturesPending(content));
        shot("home-no-plan");
        tap(find("Beef goulash"));
        tap(find(s.startCooking));
        later(400);
        assertNotNull(containing("Finely chop"));
        tap(described(s.ingredients));
        // The whole recipe's, not only this step's, with two of them in the pot already.
        assertNotNull(find("garlic"));
        tap(find("onions"));
        tap(find("lard"));
        enclosingScroll(find("lard")).scrollTo(0, 0);
        layout();
        shot("step-list");
        // It stays beside the next step, with what was ticked.
        tap(find(s.nextStep));
        later(400);
        assertNotNull(find("2 / 7"));
        assertTrue("the list is still open", described(s.ingredients).isSelected());
        assertNotNull(find("garlic"));
    }

    /** The ingredients on their way to the shopping list, and Mealie's cookbooks over the recipes, as the README shows them. */
    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void theShoppingListAndTheCookbooksForTheReadme() {
        foodPhotos = true;
        english = true;
        Map<String, Object> values = shopping("English");
        values.put("recipeApp", "Mealie");
        begin("readme", true, values);
        kitchen.shelve();
        open();
        tap(find("Sunday lunch"));
        assertTrue(find("Sunday lunch").isSelected());
        assertNotNull(find("Lasagne"));
        assertNull(find("Sourdough bread"));
        assertFalse("the photos are in", picturesPending(content));
        assertReadable("cookbooks");
        shot("cookbooks");
        tap(find("Beef goulash"));
        tap(find("lard"));
        tap(find("salt, to taste"));
        enclosingScroll(find("lard")).scrollTo(0, 0);
        layout();
        assertInView(find(s.shopRest));
        assertReadable("shopping");
        shot("shopping");
    }

    /** With the kiosk's timers in the list: the step's own, one set by voice and one that another kiosk shares. */
    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void theKiosksTimersForTheReadme() {
        foodPhotos = true;
        english = true;
        Map<String, Object> values = settings("English");
        values.put("kioskTimers", true);
        begin("readme", true, values);
        open();
        tap(find("Beef goulash"));
        tap(find(s.startCooking));
        TextView step = containing("Finely chop");
        assertNotNull(step);
        settle();
        tapChip(step);
        theKioskHas(kioskTimer("01KD0000AB1111111111111111", "Rice", 715, false, ""), kioskTimer("shared:utility/01KD0000AB2222222222222222", "Laundry", 1685, false, "Utility room"));
        advance(3);
        assertEquals(3, cook.timers().size());
        tap(described(s.timers));
        assertNotNull(find(s.newTimer));
        shot("timers-by-voice");
    }

    /** A step with a photo of its own, as Mealie keeps them. */
    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aStepsPhotoForTheReadme() {
        foodPhotos = true;
        english = true;
        begin("readme", true, settings("English"));
        List<Recipe.Ingredient> none = Collections.emptyList();
        kitchen.put(new Recipe("2", "Pancakes", "", kitchen.pictures + "/2.png", 4, "pieces", 20, 0, "", "", Arrays.asList(
            new Recipe.Step("", "Whisk the flour, eggs and milk, then let the batter rest for 30 min.", Recipe.Format.MARKDOWN, none, 0),
            new Recipe.Step("", "Fry them for 2 minutes on each side. Stack them up with berries and syrup." + Recipe.PICTURE, Recipe.Format.MARKDOWN, none, 0,
                Collections.singletonList(kitchen.pictures + "/2.png")),
            new Recipe.Step("", "Serve them warm.", Recipe.Format.MARKDOWN, none, 0))));
        open();
        tap(find("Pancakes"));
        tap(find(s.startCooking));
        later(400);
        tap(find(s.nextStep));
        later(400);
        assertNotNull(find("2 / 3"));
        assertEquals(1, stepPhotos().size());
        assertWholePhoto(stepPhotos().get(0), 800, 533);
        assertFalse("the photo is in", picturesPending(content));
        shot("step-photo");
    }

    // A step's own photos, as Mealie keeps them.

    /**
     * A recipe with photos in its steps: one beside the words, two, a step that is only its photo, and a step with none.
     * first is the address of the first step's photo.
     */
    private Recipe photographed(String first) {
        String mark = String.valueOf(Recipe.PICTURE);
        List<Recipe.Ingredient> none = Collections.emptyList();
        return new Recipe("1", "Goveji golaž", "", kitchen.pictures + "/1.png", 4, "", 30, 120, "", "", Arrays.asList(
            new Recipe.Step("", "Čebulo drobno nasekljaj in jo praži 10 minut, da lepo porumeni." + mark, Recipe.Format.MARKDOWN, none, 0, Collections.singletonList(first)),
            new Recipe.Step("", "Dodaj meso in papriko." + mark + "\n\n" + mark, Recipe.Format.MARKDOWN, none, 0, Arrays.asList(kitchen.pictures + "/32.png", kitchen.pictures + "/33.png")),
            new Recipe.Step("", mark, Recipe.Format.MARKDOWN, none, 0, Collections.singletonList(kitchen.pictures + "/34.png")),
            new Recipe.Step("", "Postrezi s polento.", Recipe.Format.MARKDOWN, none, 0)));
    }

    /** The photos the step on the screen shows, in their order. */
    private List<ImageView> stepPhotos() {
        List<ImageView> found = new ArrayList<>();
        stepPhotos(content, found);
        return found;
    }

    private static void stepPhotos(View view, List<ImageView> found) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (view instanceof ImageView && view.getParent() instanceof StepPhotos) found.add((ImageView) view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) stepPhotos(group.getChildAt(i), found);
        }
    }

    /** Where a view is on the screen: its left, top, right and bottom. */
    private float[] frame(View view) {
        float[] at = center(view);
        return new float[] {at[0] - view.getWidth() / 2f, at[1] - view.getHeight() / 2f, at[0] + view.getWidth() / 2f, at[1] + view.getHeight() / 2f};
    }

    /** Here, whole on the screen, large enough to tell something from, and in the picture's own shape, so none of it is cut away. */
    private void assertWholePhoto(ImageView photo, int pictureWidth, int pictureHeight) {
        assertNotNull("the photo has come", photo.getDrawable());
        float[] at = frame(photo);
        assertTrue("the photo is on the screen", at[0] >= 0 && at[1] >= 0 && at[2] <= content.getWidth() && at[3] <= content.getHeight());
        assertTrue("the photo is large enough to tell something from: " + photo.getWidth() + " x " + photo.getHeight(),
            photo.getWidth() >= theme.px(120) && photo.getHeight() >= theme.px(90));
        assertEquals("the photo keeps its shape", (double) pictureWidth / pictureHeight, (double) photo.getWidth() / photo.getHeight(), 0.02);
        assertEquals("TalkBack has nothing to say of it", View.IMPORTANT_FOR_ACCESSIBILITY_NO, photo.getImportantForAccessibility());
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aStepShowsItsPhotosBesideItsWords() {
        begin("photos", true, settings("Slovenščina"));
        kitchen.put(photographed(kitchen.pictures + "/31.png"));
        open();
        tap(find("Goveji golaž"));
        tap(find(s.startCooking));
        TextView words = containing("Čebulo drobno");
        assertNotNull(words);
        assertEquals("the words hold no trace of the photo", -1, words.getText().toString().indexOf(Recipe.PICTURE));
        List<ImageView> photos = stepPhotos();
        assertEquals(1, photos.size());
        assertWholePhoto(photos.get(0), 640, 400);
        assertTrue("the photo stands beside the words", frame(photos.get(0))[0] >= frame(enclosingScroll(words))[2]);
        assertEquals("the words keep their room", View.VISIBLE, enclosingScroll(words).getVisibility());
        int beside = photos.get(0).getWidth();
        shot("beside");

        // With the ingredients open the step has less room, and its photo goes where it shows larger.
        tap(described(s.ingredients));
        photos = stepPhotos();
        assertEquals(1, photos.size());
        assertWholePhoto(photos.get(0), 640, 400);
        assertTrue("less room, a smaller photo", photos.get(0).getWidth() < beside);
        shot("beside-list");
        tap(described(s.ingredients));
        photos = stepPhotos();
        assertWholePhoto(photos.get(0), 640, 400);
        assertEquals("the room it had, the size it had", beside, photos.get(0).getWidth());
        assertEquals("fetched once, whatever its room", 1, Collections.frequency(picturesAsked, "31"));
        // The time in the words is still a timer to tap, with a photo beside them.
        words = containing("Čebulo drobno");
        tapChip(words);
        assertEquals(1, cook.timers().size());

        // Two photos share the room, each whole.
        later(400);
        tap(find(s.nextStep));
        assertNotNull(find("2 / 4"));
        photos = stepPhotos();
        assertEquals(2, photos.size());
        for (ImageView photo : photos) assertWholePhoto(photo, 640, 400);
        float[] one = frame(photos.get(0));
        float[] two = frame(photos.get(1));
        assertTrue("the photos stand apart", one[3] <= two[1] || one[2] <= two[0]);
        shot("two");

        // A step that is only its photo gives it the words' room too.
        later(400);
        tap(find(s.nextStep));
        assertNotNull(find("3 / 4"));
        photos = stepPhotos();
        assertEquals(1, photos.size());
        assertWholePhoto(photos.get(0), 640, 400);
        ViewGroup room = (ViewGroup) photos.get(0).getParent();
        assertEquals("the words give up their room", View.GONE, room.getChildAt(0).getVisibility());
        float[] alone = frame(photos.get(0));
        float[] whole = frame(room);
        assertEquals("the photo stands in the middle of the whole room", (whole[0] + whole[2]) / 2, (alone[0] + alone[2]) / 2, 1.5f);
        // A running timer's strip takes some of the height, so the photo is measured by its room and not by the first page's.
        assertTrue("the photo is as large as the room lets it be: " + photos.get(0).getWidth() + " x " + photos.get(0).getHeight() + " in " + room.getWidth() + " x " + room.getHeight(),
            photos.get(0).getWidth() >= room.getWidth() - 2 || photos.get(0).getHeight() >= room.getHeight() - 2);
        shot("only");

        // A swipe over a photo moves on, as one over the words does, and a step with no photo is as it always was.
        later(400);
        swipe(0.5f, 0.6f, 0.5f, 0.2f);
        assertNotNull(find("4 / 4"));
        assertTrue(stepPhotos().isEmpty());
        TextView last = containing("Postrezi s polento");
        assertNotNull(last);
        assertTrue("the words have the width to themselves", enclosingScroll(last).getWidth() > content.getWidth() * 3 / 4);
        later(400);
        swipe(0.2f, 0.5f, 0.8f, 0.5f);
        assertNotNull(find("3 / 4"));
        assertEquals(1, stepPhotos().size());
    }

    @Test @Config(qualifiers = "w600dp-h960dp-port-tvdpi")
    public void aStepShowsItsPhotoUnderItsWordsOnAStandingTablet() {
        begin("photos-port", false, settings("Slovenščina"));
        kitchen.put(photographed(kitchen.pictures + "/31.png"));
        open();
        tap(find("Goveji golaž"));
        tap(find(s.startCooking));
        TextView words = containing("Čebulo drobno");
        assertNotNull(words);
        List<ImageView> photos = stepPhotos();
        assertEquals(1, photos.size());
        assertWholePhoto(photos.get(0), 640, 400);
        assertTrue("the photo stands under the words", frame(photos.get(0))[1] >= frame(enclosingScroll(words))[3]);
        shot("under");
        later(400);
        tap(find(s.nextStep));
        photos = stepPhotos();
        assertEquals(2, photos.size());
        for (ImageView photo : photos) assertWholePhoto(photo, 640, 400);
        shot("two");
    }

    /**
     * A phone held upright keeps its photo lying down and says in the Exif data how to turn it. Mealie keeps a step's photo
     * as it was uploaded, so the plugin turns it, as a browser does.
     */
    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aPhotoTakenWithAPhoneHeldUprightStandsUpright() {
        begin("upright", true, settings("Slovenščina"));
        kitchen.put(photographed(kitchen.pictures + "/906.jpg"));
        open();
        tap(find("Goveji golaž"));
        tap(find(s.startCooking));
        List<ImageView> photos = stepPhotos();
        assertEquals(1, photos.size());
        ImageView photo = photos.get(0);
        assertWholePhoto(photo, 400, 640);
        Bitmap drawn = Bitmap.createBitmap(photo.getWidth(), photo.getHeight(), Bitmap.Config.ARGB_8888);
        photo.draw(new Canvas(drawn));
        int top = drawn.getPixel(drawn.getWidth() / 2, drawn.getHeight() / 12);
        int bottom = drawn.getPixel(drawn.getWidth() / 2, drawn.getHeight() * 11 / 12);
        assertTrue("what the phone saw at the top is at the top", Color.red(top) > Color.blue(top) && Color.blue(bottom) > Color.red(bottom));
        shot("upright");
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aPhotoIsNotAskedForOnceItsPageHasGone() {
        begin("photos-gone", true, settings("English"));
        Images images = new Images();
        StepPhotos page = new StepPhotos(new Parts(activity, theme), images, NO_HEADERS, new TextView(activity));
        page.show(Collections.singletonList("http://127.0.0.1:" + server.getAddress().getPort() + "/picture/41.png"));
        // Laid out, the page means to ask for its photo once the layout is over. Before that, the panel closes.
        content.addView(page);
        layout();
        content.removeView(page);
        images.release();
        idle();
        assertTrue("a photo was asked for after its page had gone", images.idle());
        later(300);
        assertFalse("a photo was fetched after its page had gone", picturesAsked.contains("41"));
        assertTrue("a photo came into memory after the panel closed", images.holdsNone());
        // Shown again, the page asks for it.
        content.addView(page);
        settle();
        assertNotNull("the photo comes once its page is shown again", ((ImageView) page.getChildAt(1)).getDrawable());
        content.removeView(page);
        images.close();
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aPictureThatComesLateAtASmallerSizeLeavesTheLargerOneShown() {
        begin("pictures-late", true, settings("English"));
        Images images = new Images();
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/picture/42.png";
        ImageView view = new ImageView(activity);
        // The larger size is in memory, from when the photo's room was wide.
        images.load(view, url, NO_HEADERS, 600);
        waitUntil(() -> view.getDrawable() != null);
        assertNotNull(view.getDrawable());
        Bitmap large = ((android.graphics.drawable.BitmapDrawable) view.getDrawable()).getBitmap();
        // Asked for smaller as the room narrows, and for the larger again before the smaller one has been handed over.
        images.load(view, url, NO_HEADERS, 100);
        assertNull(view.getDrawable());
        images.load(view, url, NO_HEADERS, 600);
        assertSame("the larger one is back at once", large, ((android.graphics.drawable.BitmapDrawable) view.getDrawable()).getBitmap());
        waitUntil(images::idle);
        later(300);
        assertTrue(images.idle());
        assertSame("the smaller one, come late, took the larger one's place", large, ((android.graphics.drawable.BitmapDrawable) view.getDrawable()).getBitmap());
        images.close();
    }

    /** A photo 640 by 400 as a phone held upright keeps it: lying on its side, its top at the left, with Exif data that says so. */
    private static byte[] sideways() {
        Bitmap bitmap = Bitmap.createBitmap(640, 400, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(0xFF2E6F95);
        Paint paint = new Paint();
        paint.setColor(0xFFE0A030);
        canvas.drawRect(0, 0, 120, 400, paint);
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.JPEG, 90, jpeg);
        byte[] plain = jpeg.toByteArray();
        // One entry in the first directory: orientation 6, a picture to turn a quarter clockwise.
        byte[] exif = {(byte) 0xFF, (byte) 0xE1, 0, 34, 'E', 'x', 'i', 'f', 0, 0, 'M', 'M', 0, 42, 0, 0, 0, 8, 0, 1, 0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, 6, 0, 0, 0, 0, 0, 0};
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(plain, 0, 2);
        out.write(exif, 0, exif.length);
        out.write(plain, 2, plain.length - 2);
        return out.toByteArray();
    }

    // The dock, read from across the kitchen.

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void theDockShowsTheSoonestOfSixTimers() {
        begin("dock-six", true, settings("English"));
        open();
        cook.startTimer("Stock", 1800);
        cook.startTimer("Beans", 1500);
        cook.startTimer("Pasta", 600);
        cook.startTimer("Roast", 1200);
        cook.startTimer("Rice", 900);
        cook.startTimer("Tea", 1000);
        settle();
        View dock = closeToDock();
        // Only the soonest clock fits at the size it is read from, and the rest are counted, every one of them.
        String soonest = Durations.clock(600) + "  +5";
        assertNotNull(find(soonest));
        assertNull("no other clock in the dock", findText(dock, text -> text.matches(".*\\d:\\d\\d.*") && !text.equals(soonest)));
        assertNotNull("with nothing cooking, the soonest timer's name", find("Pasta"));
        shot("dock");
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aRingingDockTurnsRedInTheDark() {
        ringingDock("dock-ringing-dark", true);
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aRingingDockTurnsRedInTheLight() {
        ringingDock("dock-ringing-light", false);
    }

    /** With the main view closed the dock is the only sign of a ring, so the whole card says it, and goes back after. */
    private void ringingDock(String shots, boolean dark) {
        begin(shots, dark, settings("English"));
        open();
        cook.startTimer("Pasta", 60);
        cook.startTimer("Stock", 1800);
        settle();
        View dock = closeToDock();
        assertEquals(theme.color("surfaceContainerHigh"), ((GradientDrawable) dock.getBackground()).getColor().getDefaultColor());
        advance(61);
        assertEquals("the card is red", theme.color("error"), ((GradientDrawable) dock.getBackground()).getColor().getDefaultColor());
        TextView zero = find(Durations.clock(0));
        assertNotNull(zero);
        assertEquals(theme.color("onError"), zero.getCurrentTextColor());
        assertEquals(theme.color("onError"), find(s.timeIsUp).getCurrentTextColor());
        TextView stop = find(s.stop);
        assertNotNull(stop);
        assertTrue("Stop is a big enough target", stop.getHeight() >= theme.px(48));
        assertTrue("Stop is inside the dock", stop.getTop() >= 0 && stop.getBottom() <= dock.getHeight());
        shot("dock");
        tap(stop);
        settle();
        assertNull(find(s.timeIsUp));
        assertEquals("the card is back", theme.color("surfaceContainerHigh"), ((GradientDrawable) dock.getBackground()).getColor().getDefaultColor());
        TextView left = find(Durations.clock(1800 - 61));
        assertNotNull(left);
        assertEquals(theme.color("onSurface"), left.getCurrentTextColor());
        assertNull(find(s.stop));
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi", fontScale = 1.3f)
    public void theDockFitsLargerText() {
        largerTextInTheDock("dock-large-text", "Slovenščina");
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi", fontScale = 1.3f)
    public void theDockFitsLargerTextInGerman() {
        largerTextInTheDock("dock-large-text-de", "Deutsch");
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi", fontScale = 1.3f)
    public void theDockFitsLargerTextInFrench() {
        largerTextInTheDock("dock-large-text-fr", "Français");
    }

    private void largerTextInTheDock(String shots, String language) {
        begin(shots, true, settings(language));
        open();
        cook.startTimer("Pečenka", 5400);
        cook.startTimer("Riž", 6000);
        settle();
        View dock = closeToDock();
        TextView time = find(Durations.clock(5400) + "  +1");
        assertNotNull(time);
        assertWholeDock(dock, time, find("Pečenka"));
        shot("dock");
        cook.startTimer("Čaj", 60);
        advance(61);
        assertWholeDock(dock, find(Durations.clock(0)), find(s.timeIsUp));
        TextView stop = find(s.stop);
        assertTrue("Stop is inside the dock", stop.getTop() >= 0 && stop.getBottom() <= dock.getHeight());
        shot("dock-ringing");
        cutShort(dock, ownWords(s), "the dock");
    }

    // The same card in a window over another app.

    private View overApps() {
        Shown shown = host.systemOverlays.get(Cook.DOCK);
        assertNotNull("no card over other apps", shown);
        assertNotNull(shown.view);
        return shown.view;
    }

    private static void assertShows(View card, int seconds) {
        String clock = Durations.clock(seconds);
        assertNotNull("the card does not show " + clock, findText(card, text -> text.equals(clock)));
    }

    private static int ground(View card) {
        return ((GradientDrawable) card.getBackground()).getColor().getDefaultColor();
    }

    /** The card as it looks over a video. */
    private void shotOverVideo() {
        byte[] still = food("1");
        otherApp.setBackground(new BitmapDrawable(activity.getResources(), BitmapFactory.decodeByteArray(still, 0, still.length)));
        shot(otherApp, "card");
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void theCardOverAnotherAppCountsBesideTheKiosksOwnViews() {
        begin("over-apps", true, settings("English"));
        open();
        cook.startTimer("Pasta", 600);
        settle();
        // The panel is open, behind that app.
        View over = overApps();
        assertNull(host.overlays.get(Cook.DOCK));
        advance(5);
        assertShows(over, 595);
        shotOverVideo();
        View dock = closeToDock();
        assertNotSame(dock, over);
        advance(5);
        assertShows(dock, 590);
        assertShows(over, 590);
        // Opening takes the dashboard's card away, and the other one goes on.
        open();
        assertNull(host.overlays.get(Cook.DOCK));
        advance(5);
        assertSame(over, overApps());
        assertShows(over, 585);
        Shown shown = host.systemOverlays.get(Cook.DOCK);
        KsTheme light = theme(false);
        shown.factory.onThemeChanged(over, light);
        assertEquals(light.color("surfaceContainerHigh"), ground(over));
        // In another corner it is a new view, and the old one may go after that.
        Map<String, Object> moved = settings("English");
        moved.put("dockCorner", "Bottom left");
        cook.configure(moved);
        settle();
        assertNotSame(over, overApps());
        advance(5);
        assertShows(overApps(), 580);
    }

    /** Over another app the card may be all there is of the kiosk, and its Stop leaves that app in front. */
    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aRingingCardOverAnotherAppStopsWhereItIs() {
        begin("over-apps-ringing", true, settings("English"));
        host.noScreen = true;
        ActivityManager.AppTask kiosk = task(new Intent(Intent.ACTION_MAIN));
        tasks(kiosk);
        cook.startTimer("Pasta", 60);
        cook.startTimer("Stock", 1800);
        settle();
        View over = overApps();
        assertFalse(over.getKeepScreenOn());
        advance(10);
        assertNotNull(findText(over, text -> text.equals(Durations.clock(50) + "  +1")));
        advance(51);
        assertEquals("the card is red", theme.color("error"), ground(over));
        assertTrue("the screen stays on while it rings", over.getKeepScreenOn());
        assertNotNull(findText(over, text -> text.equals(s.timeIsUp)));
        shotOverVideo();
        findText(over, text -> text.equals(s.stop)).performClick();
        settle();
        assertEquals("the card is back", theme.color("surfaceContainerHigh"), ground(over));
        assertShows(over, 1800 - 61);
        assertFalse(over.getKeepScreenOn());
        assertFalse(Shadows.shadowOf(kiosk).hasMovedToFront());
        assertNull(host.overlays.get(Cook.MAIN));
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aTapOverAnotherAppBringsTheKioskForward() {
        tapOverAnotherApp("over-apps-tap");
    }

    @Test @Config(sdk = 27, qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aTapOverAnotherAppBringsTheKioskForwardOnAnOlderAndroid() {
        tapOverAnotherApp("over-apps-tap-27");
    }

    private void tapOverAnotherApp(String shots) {
        begin(shots, true, settings("English"));
        cook.startTimer("Pasta", 600);
        settle();
        // Nothing to bring forward: no task, one that is none of the kiosk's screen, and one that has just ended. The panel then stays closed.
        ActivityManager.AppTask other = task(new Intent("example.action.SET_UP"));
        ActivityManager.AppTask ended = ShadowAppTask.newInstance();
        for (ActivityManager.AppTask[] tasks : new ActivityManager.AppTask[][] {{}, {other}, {ended}}) {
            tasks(tasks);
            overApps().performClick();
            settle();
            assertNull(host.overlays.get(Cook.MAIN));
        }
        // On the dashboard the kiosk is in front already.
        ActivityManager.AppTask kiosk = task(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME));
        tasks(ended, other, kiosk);
        tap(host.overlays.get(Cook.DOCK).view);
        assertNotNull(host.overlays.get(Cook.MAIN));
        assertFalse(Shadows.shadowOf(kiosk).hasMovedToFront());
        closeToDock();
        overApps().performClick();
        settle();
        assertTrue(Shadows.shadowOf(kiosk).hasMovedToFront());
        assertFalse(Shadows.shadowOf(other).hasMovedToFront());
        assertNotNull(host.overlays.get(Cook.MAIN));
        assertNull("a second screen of the kiosk", Shadows.shadowOf(activity).getNextStartedActivity());
    }

    /** One of the kiosk's own tasks, by what it was started with. */
    private static ActivityManager.AppTask task(Intent started) {
        ActivityManager.RecentTaskInfo info = new ActivityManager.RecentTaskInfo();
        info.baseIntent = started;
        ActivityManager.AppTask task = ShadowAppTask.newInstance();
        Shadows.shadowOf(task).setTaskInfo(info);
        return task;
    }

    private void tasks(ActivityManager.AppTask... tasks) {
        Shadows.shadowOf((ActivityManager) activity.getSystemService(Context.ACTIVITY_SERVICE)).setAppTasks(Arrays.asList(tasks));
    }

    /** A timer left running in one recipe names that recipe while another is cooked, on the strip, in the sheet and in the dock. */
    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void aTimerFromAnotherRecipeNamesItsOwn() {
        begin("other-recipe", true, settings("English"));
        open();
        tap(find("Goveji golaž"));
        tap(find(s.startCooking));
        cook.startTimer("Sauce", 600);
        settle();
        cook.home();
        cook.openRecipe(new RecipeSource.Summary("2", "Palačinke", "", 20));
        settle();
        tap(find(s.startCooking));
        cook.startTimer("Batter", 1200);
        settle();
        TextView from = find("Goveji golaž");
        assertNotNull("the strip names the timer's own recipe", from);
        assertEquals(theme.color("onSurfaceVariant"), from.getCurrentTextColor());
        assertNotNull("its step is still there beside it", find(s.stepWord + " 1 · Sauce"));
        assertNotNull(find(s.stepWord + " 1 · Batter"));
        assertEquals("the recipe's own timer names none", 1, count(content, text -> text.equals("Goveji golaž")));
        shot("step");
        tap(described(s.timers));
        assertEquals("the sheet names it too", 2, count(content, text -> text.equals("Goveji golaž")));
        shot("sheet");
        View dock = closeToDock();
        assertNotNull(findText(dock, text -> text.equals(Durations.clock(600) + "  +1")));
        assertNotNull("the dock names the soonest timer's own recipe", findText(dock, text -> text.equals("Goveji golaž")));
        assertNull("not the one open now", findText(dock, text -> text.startsWith("Palačinke")));
        shot("dock");
    }

    /** With the kiosk's timers in the list, one set by voice goes by its own name, and one on another kiosk says which. */
    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void theKiosksTimersAreInTheList() {
        Map<String, Object> values = settings("English");
        values.put("kioskTimers", true);
        begin("kiosk-timers", true, values);
        open();
        tap(find("Goveji golaž"));
        tap(find(s.startCooking));
        cook.startTimer("Sauce", 1200);
        settle();
        theKioskHas(kioskTimer("01KD0000AB1111111111111111", "Pizza", 600, false, ""), kioskTimer("shared:utility/01KD0000AB2222222222222222", "Laundry", 900, false, "Utility room"));
        assertNotNull("the strip has the one set by voice", find("Pizza"));
        assertNotNull("and the one that is shared", find("Laundry"));
        TextView from = find("Utility room");
        assertNotNull("with the kiosk it runs on", from);
        assertEquals(theme.color("onSurfaceVariant"), from.getCurrentTextColor());
        assertNotNull("beside the recipe's own", find(s.stepWord + " 1 · Sauce"));
        shot("step");
        tap(described(s.timers));
        assertEquals("the sheet has it too", 2, count(content, text -> text.equals("Pizza")));
        assertEquals("and names the other kiosk", 2, count(content, text -> text.equals("Utility room")));
        shot("sheet");
        View dock = closeToDock();
        assertNotNull(findText(dock, text -> text.equals(Durations.clock(600) + "  +2")));
        assertNotNull("the dock says what its clock is of", findText(dock, text -> text.equals("Pizza")));
        assertNull("which is not the recipe", findText(dock, text -> text.startsWith("Goveji golaž")));
        shot("dock");
        // The kiosk rings it. The dock is as red as for any other, and Stop is for the kiosk to do.
        theKioskHas(kioskTimer("01KD0000AB1111111111111111", "Pizza", 0, true, ""), kioskTimer("shared:utility/01KD0000AB2222222222222222", "Laundry", 300, false, "Utility room"));
        assertEquals("the card is red", theme.color("error"), ((GradientDrawable) dock.getBackground()).getColor().getDefaultColor());
        assertNotNull(find(s.timeIsUp));
        shot("dock-ringing");
        int before = count("controlTimer");
        tap(find(s.stop));
        settle();
        assertEquals(before + 1, count("controlTimer"));
        assertNull(find(s.timeIsUp));
        assertNotNull("the next one is on another kiosk, and says so", findText(dock, text -> text.equals("Utility room · Laundry")));
    }

    /** What KS tells its plugins of its timers. */
    @SafeVarargs
    private final void theKioskHas(Map<String, Object>... timers) {
        Map<String, Object> state = new HashMap<>();
        state.put("canStart", true);
        state.put("now", clock.millis());
        state.put("timers", Arrays.<Object>asList((Object[]) timers));
        cook.onEvent("ks.timers.state", state);
        settle();
    }

    private Map<String, Object> kioskTimer(String id, String name, int left, boolean rings, String origin) {
        Map<String, Object> timer = new HashMap<>();
        timer.put("id", id);
        timer.put("name", name);
        timer.put("remaining", left);
        timer.put("duration", left);
        timer.put("active", !rings);
        timer.put("finished", rings);
        timer.put("origin", origin);
        timer.put("canEdit", !rings);
        timer.put("endsAt", rings ? null : clock.millis() + left * 1000L);
        return timer;
    }

    /** After End cooking no recipe is open, so the dock keeps the timer's own name, with its recipe in front. */
    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void theDockNamesATimerLeftAfterCooking() {
        begin("dock-after-cooking", true, settings("English"));
        open();
        tap(find("Goveji golaž"));
        tap(find(s.startCooking));
        cook.startTimer("Sauce", 600);
        settle();
        cook.endCooking();
        settle();
        assertNull(host.overlays.get(Cook.MAIN));
        assertNotNull(host.overlays.get(Cook.DOCK));
        View dock = host.overlays.get(Cook.DOCK).view;
        assertNotNull(findText(dock, text -> text.equals(Durations.clock(600))));
        assertNotNull("the dock says which timer counts down", findText(dock, text -> text.equals("Goveji golaž · " + s.stepWord + " 1 · Sauce")));
        shot("dock");
    }

    /** How many texts a person could see that match. */
    private static int count(View view, Words words) {
        if (view.getVisibility() != View.VISIBLE) return 0;
        int found = view instanceof TextView && words.match(((TextView) view).getText().toString()) ? 1 : 0;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) found += count(group.getChildAt(i), words);
        }
        return found;
    }

    /** Closes the main view and waits for the dock KS builds in its place. */
    private View closeToDock() {
        cook.execute("closeCookMode");
        settle();
        assertNull(host.overlays.get(Cook.MAIN));
        assertNotNull(host.overlays.get(Cook.DOCK));
        View dock = host.overlays.get(Cook.DOCK).view;
        assertNotNull(dock);
        return dock;
    }

    /** The time is not cut short, and both lines at their full height fit the dock's fixed height. */
    private void assertWholeDock(View dock, TextView time, TextView name) {
        assertNotNull(time);
        assertNotNull(name);
        assertEquals("the time is whole", 0, time.getLayout().getEllipsisCount(0));
        int both = fullHeight(time) + fullHeight(name);
        layout();
        assertTrue("the two lines fit: " + both + " > " + dock.getHeight(), both <= dock.getHeight());
    }

    /** A text's height with no limit from its parent. */
    private static int fullHeight(TextView view) {
        view.measure(View.MeasureSpec.makeMeasureSpec(view.getWidth(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        return view.getMeasuredHeight();
    }

    // Colors that read.

    /** The Material 3 roles, and success, as KS names them. */
    private static final Set<String> ROLES = new TreeSet<>(java.util.Arrays.asList("surface", "surfaceDim", "surfaceBright",
            "surfaceContainerLowest", "surfaceContainerLow", "surfaceContainer", "surfaceContainerHigh", "surfaceContainerHighest",
            "onSurface", "onSurfaceVariant", "primary", "onPrimary", "primaryContainer", "onPrimaryContainer", "secondary",
            "onSecondary", "secondaryContainer", "onSecondaryContainer", "tertiary", "onTertiary", "tertiaryContainer",
            "onTertiaryContainer", "error", "onError", "errorContainer", "onErrorContainer", "outline", "outlineVariant",
            "inverseSurface", "onInverseSurface", "inversePrimary", "shadow", "scrim", "success"));

    /** Every role the views ask for is in KS's colors here and in Warm kitchen's, dark and light, or a view would throw. */
    @Test public void everyColorTheViewsAskForIsInEveryPalette() throws IOException {
        File root = new File(System.getProperty("sources"));
        List<File> files = new ArrayList<>();
        Collections.addAll(files, new File(root, "src/io/github/vednolacni/cookmode").listFiles());
        Collections.addAll(files, new File(root, "sdk/src/me/jxl/kiosk/plugins").listFiles());
        Set<String> asked = new TreeSet<>();
        Pattern quoted = Pattern.compile("\"([a-z][A-Za-z]*)\"");
        Pattern unused = Pattern.compile("\\b(raisedCard|rowBackground|tappableRow)\\(|theme(\\(\\))?\\.panel\\(");
        for (File file : files) {
            // Looks names every role to define Warm kitchen, and asks for none.
            if (!file.getName().endsWith(".java") || file.getName().equals("Looks.java")) continue;
            String source = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
            if (file.getPath().contains("cookmode")) {
                assertFalse(file.getName() + " uses a surface of KS's views that this test leaves out", unused.matcher(source).find());
            } else if (file.getName().equals("KsTheme.java")) {
                // The surfaces for KS's views that Cook Mode does not use, with the roles they ask for.
                source = withoutMethods(source, "raisedCard", "panel", "rowBackground", "tappableRow");
            }
            Matcher word = quoted.matcher(source);
            while (word.find()) {
                if (ROLES.contains(word.group(1))) asked.add(word.group(1));
            }
        }
        assertTrue("the views' roles were found: " + asked, asked.contains("onPrimaryContainer") && asked.contains("onErrorContainer"));
        for (boolean dark : new boolean[] {true, false}) {
            String shade = dark ? "dark" : "light";
            for (String role : asked) {
                assertTrue("KS's " + shade + " colors here lack " + role, colors(dark).containsKey(role));
                assertTrue("Warm kitchen's " + shade + " colors lack " + role, Looks.warm(dark).containsKey(role));
            }
        }
    }

    /** The source without the methods of these names, each from its declaration to its closing brace. */
    private static String withoutMethods(String source, String... names) {
        for (String name : names) {
            Matcher declared = Pattern.compile("public [A-Za-z]+ " + name + "\\(").matcher(source);
            assertTrue("KsTheme has " + name, declared.find());
            int depth = 0;
            int end = source.indexOf('{', declared.end());
            do {
                char c = source.charAt(end++);
                if (c == '{') depth++;
                if (c == '}') depth--;
            } while (depth > 0);
            source = source.substring(0, declared.start()) + source.substring(end);
        }
        return source;
    }

    /** The longest label on the last page, logging the meal in Slovenian, is whole at 19 sp on the smallest screen. */
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi")
    public void theLogButtonIsWholeInSlovenianOnASmallTablet() {
        begin("small-sl", true, settings("Slovenščina"));
        open();
        tap(find("Goveji golaž"));
        tap(find(s.startCooking));
        for (int i = 0; i < 8 && find(s.finish) == null; i++) {
            later(400);
            tap(find(s.nextStep));
        }
        later(400);
        tap(find(s.finish));
        assertNotNull(find(s.enjoy));
        shot("9-finish");
        assertWholeLabel(find(s.logCooked));
        assertReadable("9-finish");
    }

    // The Look setting: Kiosk Satellite's light theme, and Warm kitchen in both.

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void theKioskLookInLight() {
        looks("look-ks-light", false, "Kiosk Satellite");
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void theWarmKitchenLookInDark() {
        looks("look-warm-dark", true, "Warm kitchen");
        // Back to Kiosk Satellite's colors as soon as the setting changes.
        Map<String, Object> values = settings("English");
        values.put("look", "Kiosk Satellite");
        cook.configure(values);
        settle();
        assertEquals("the panel's ground", theme.color("surface"), ground());
        assertNotNull(containing("Finely chop"));
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void theWarmKitchenLookInLight() {
        looks("look-warm-light", false, "Warm kitchen");
    }

    /** The first page, a recipe and its first step with a timer running, in English with food photos. */
    private void looks(String prefix, boolean dark, String look) {
        foodPhotos = true;
        english = true;
        Map<String, Object> values = settings("English");
        values.put("look", look);
        begin(prefix, dark, values);
        open();
        assertNotNull(find("Leftovers"));
        assertFalse("the photos are in", picturesPending(content));
        int ground = "Warm kitchen".equals(look) ? Looks.warm(dark).get("surface") : theme.color("surface");
        assertEquals("the panel's ground", ground, ground());
        shot("home");
        assertReadable("home");
        tap(find("Beef goulash"));
        assertNotNull(find(s.startCooking));
        shot("recipe");
        assertReadable("recipe");
        tap(find(s.startCooking));
        TextView step = containing("Finely chop");
        assertNotNull(step);
        settle();
        tapChip(step);
        advance(3);
        shot("step");
        assertReadable("step");
        tap(described(s.ingredients));
        assertReadable("step-ingredients");
        tap(described(s.ingredients));
        tap(described(s.timers));
        assertNotNull(find(s.newTimer));
        assertReadable("timers");
        tapAt(4, 4);
        assertNull(find(s.newTimer));
    }

    /** The panel's background color. */
    private int ground() {
        return ((ColorDrawable) mainView().getBackground()).getColor();
    }

    // The kiosk view: the same pages in a view of KS's own, under the header KS draws.

    /** What KS gives a plugin view: a layout class, the header it draws, and the drags the view keeps from Compass. */
    private final class ViewContext implements KsViewContext {
        final List<KsViewHeader> headers = new ArrayList<>();
        final List<View> claimedSideways = new ArrayList<>();
        final List<View> claimedOther = new ArrayList<>();
        int closes;
        /** The layout class of a tablet that was turned, or null for the one its screen gives. */
        String turned;
        @Override public String key() { return Cook.VIEW_KEY; }
        @Override public String layoutClass() {
            if (turned != null) return turned;
            android.util.DisplayMetrics display = activity.getResources().getDisplayMetrics();
            float wide = display.widthPixels / display.density;
            float tall = display.heightPixels / display.density;
            return wide < 640 ? LAYOUT_NARROW : tall < 600 ? LAYOUT_SHORT : LAYOUT_ROOMY;
        }
        @Override public boolean isFullBleed() { return false; }
        @Override public int headerInsetDp() { return 0; }
        @Override public String activeTab() { return ""; }
        @Override public Map<String, Object> activeUser() { return Collections.<String, Object>emptyMap(); }
        @Override public List<String> args() { return Collections.<String>emptyList(); }
        /** KS checks a header at once and throws at one it does not take, also in the middle of making the view. */
        @Override public void setHeader(KsViewHeader header) {
            if (header.trail() != null && header.trail().trim().length() > 40) throw new IllegalArgumentException("View header trail must be at most 40 characters");
            headers.add(header);
        }
        @Override public void claimTouch(View view, boolean horizontal, boolean vertical) {
            if (horizontal && !vertical) claimedSideways.add(view);
            else claimedOther.add(view);
        }
        @Override public void close() { closes++; }
        KsViewHeader header() { return headers.get(headers.size() - 1); }
    }

    /** About what KS's header takes on a tablet, and on a narrow screen where the tabs drop to a second row. */
    private static final int HEADER_DP = 56;
    private static final int HEADER_NARROW_DP = 112;

    private View kioskView;
    private View kioskHeader;
    private ViewContext viewContext;

    /**
     * KS builds the view on the main thread and puts it under its header, then shows it. The header is a plain band here,
     * on KS's ground: what KS draws in it is KS's own, and no picture of it is made up.
     */
    private void openView(int headerDp, String... args) {
        makeView(headerDp, args);
        settle();
    }

    /** Another view of Compass comes: KS hides this one and takes it apart. Coming back makes a new one. */
    private void leaveView() {
        host.viewFactory.onHide(kioskView);
        host.viewFactory.onDestroy(kioskView);
        content.removeView(kioskView);
        content.removeView(kioskHeader);
        kioskView = null;
        settle();
    }

    private void makeView(int headerDp, String... args) {
        viewContext = new ViewContext();
        View band = new View(activity);
        kioskHeader = band;
        band.setBackgroundColor(theme.groundColor());
        content.addView(band, new FrameLayout.LayoutParams(-1, theme.px(headerDp)));
        kioskView = host.viewFactory.create(activity, theme, viewContext);
        FrameLayout.LayoutParams under = new FrameLayout.LayoutParams(-1, -1);
        under.topMargin = theme.px(headerDp);
        content.addView(kioskView, under);
        host.viewFactory.onShow(kioskView, Arrays.asList(args));
    }

    /** Every button TalkBack can reach says what it is, by its words or by a description. */
    private static void assertNamed(View view) {
        List<String> nameless = new ArrayList<>();
        nameless(view, nameless);
        assertTrue("buttons without a name: " + nameless, nameless.isEmpty());
    }

    private static void nameless(View view, List<String> found) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (view.isClickable() && view.getWidth() > 0 && !named(view)) found.add(view.getClass().getSimpleName() + " " + view.getWidth() + "x" + view.getHeight() + " in a " + view.getParent().getClass().getSimpleName());
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) nameless(group.getChildAt(i), found);
        }
    }

    private static boolean named(View view) {
        if (view.getVisibility() != View.VISIBLE) return false;
        if (view.getContentDescription() != null && view.getContentDescription().length() > 0) return true;
        if (view instanceof TextView && ((TextView) view).getText().length() > 0) return true;
        // An empty field says its hint.
        if (view instanceof TextView && ((TextView) view).getHint() != null && ((TextView) view).getHint().length() > 0) return true;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) if (named(group.getChildAt(i))) return true;
        }
        return false;
    }

    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi")
    public void theKioskViewOnASmallTablet() {
        kioskViewWalk("view-small", true, HEADER_DP);
    }

    @Test @Config(qualifiers = "w600dp-h960dp-port-tvdpi")
    public void theKioskViewStandingUp() {
        kioskViewWalk("view-port", false, HEADER_NARROW_DP);
    }

    @Test @Config(qualifiers = "w400dp-h800dp-port-xhdpi")
    public void theKioskViewOnANarrowScreen() {
        kioskViewWalk("view-narrow", true, HEADER_NARROW_DP);
    }

    /** From the first page to a step and back, under KS's header, with no close button of its own and no swipes of its own. */
    private void kioskViewWalk(String shots, boolean dark, int headerDp) {
        english = true;
        foodPhotos = true;
        begin(shots, dark, settings("English"));
        openView(headerDp);
        assertNull("the window stays closed", host.overlays.get(Cook.MAIN));
        assertEquals("Open", host.entities.get("view"));
        assertEquals("the pages fill what the header leaves", content.getHeight() - theme.px(headerDp), kioskView.getHeight());
        assertNull("KS's header has the close button", described(s.close));
        assertNotNull(find("Leftovers"));
        assertEquals("the ground of KS's views", theme.groundColor(), ground());
        shot("1-home");
        assertReadable("1-home");
        assertNamed(kioskView);
        // Compass does not know a strip that scrolls sideways, so the timers' strip keeps its drags, and nothing else is claimed.
        // A rebuild makes a new strip, and claims it again.
        View strip = viewContext.claimedSideways.get(viewContext.claimedSideways.size() - 1);
        assertTrue(strip instanceof HorizontalScrollView);
        assertTrue("the strip on screen is the one claimed", strip.isAttachedToWindow());
        assertTrue(viewContext.claimedOther.isEmpty());
        assertTrue(viewContext.header().trail().isEmpty());
        assertFalse(viewContext.header().canGoBack());
        // On a narrow screen KS draws a header's only button over the page, where Next step is, so there the header has none.
        boolean narrow = KsViewContext.LAYOUT_NARROW.equals(viewContext.layoutClass());
        assertEquals(narrow ? 0 : 1, viewContext.header().actions().size());

        tap(find("Beef goulash"));
        assertNotNull(find(s.startCooking));
        assertNull(described(s.close));
        assertEquals("Beef goulash", viewContext.header().trail());
        assertTrue(viewContext.header().canGoBack());
        shot("2-recipe");
        assertReadable("2-recipe");
        assertNamed(kioskView);

        tap(find(s.startCooking));
        TextView step = containing("Finely chop");
        assertNotNull(step);
        assertNull(described(s.close));
        assertInView(find(s.nextStep));
        assertEquals(2, viewContext.header().tabs().size());
        assertEquals(Cook.TAB_COOKING, viewContext.header().activeTab());
        assertEquals(narrow ? 0 : 1, viewContext.header().actions().size());
        tapChip(step);
        advance(3);
        shot("3-step");
        assertReadable("3-step");
        assertNamed(kioskView);
        // A swipe across the step is Compass's: the step stays.
        String at = counter();
        swipe(0.8f, 0.6f, 0.2f, 0.6f);
        assertEquals(at, counter());
        tap(find(s.nextStep));
        assertNotEquals(at, counter());

        // The header's Timers opens the sheet, and on a narrow screen the page's own button does.
        if (narrow) tap(described(s.timers));
        else host.viewFactory.onAction(kioskView, Cook.ACTION_TIMERS);
        settle();
        assertNotNull(find(s.newTimer));
        assertReadable("3-timers");
        shot("4-timers");
        tapAt(4, theme.px(headerDp) + 4);
        assertNull(find(s.newTimer));

        // Back in the header goes where the page's own back goes, and the first tab to the first page.
        assertTrue(host.viewFactory.onBack(kioskView));
        settle();
        assertNotNull(find(s.ingredients));
        host.viewFactory.onTabSelected(kioskView, Cook.TAB_TODAY);
        settle();
        assertNotNull(find("Leftovers"));
        assertFalse("on the first page KS closes the view", host.viewFactory.onBack(kioskView));

        // Swiped away, the dock shows what is cooking, and going back to it finds the step.
        host.viewFactory.onHide(kioskView);
        settle();
        assertEquals("Closed", host.entities.get("view"));
        assertNotNull(host.overlays.get(Cook.DOCK));
        host.viewFactory.onShow(kioskView, Arrays.asList("cooking"));
        settle();
        assertNull(host.overlays.get(Cook.DOCK));
        assertNotNull(containing("Finely chop") == null ? find(s.nextStep) : containing("Finely chop"));
        host.viewFactory.onDestroy(kioskView);
        content.removeView(kioskView);
        settle();
        assertEquals("Closed", host.entities.get("view"));
    }

    /** With a place in Compass an action and the dock bring the kiosk view there, at the step it was left at. Without one the window opens. */
    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void whatOpensThePanelBringsTheKioskViewInCompass() {
        english = true;
        begin("view-opened", true, settings("English"));
        host.inCompass = true;
        cook.execute("openCookMode");
        assertNull("KS answers a little later", kioskView);
        settle();
        assertNotNull(kioskView);
        assertNull(host.overlays.get(Cook.MAIN));
        assertEquals("Open", host.entities.get("view"));
        tap(find("Beef goulash"));
        assertEquals("Beef goulash", viewContext.header().trail());
        tap(find(s.startCooking));
        tap(find(s.nextStep));
        String at = counter();

        View first = kioskView;
        leaveView();
        assertEquals("Closed", host.entities.get("view"));
        tap(host.overlays.get(Cook.DOCK).view);
        assertNotNull(kioskView);
        assertTrue("a new view", kioskView != first);
        assertNull(host.overlays.get(Cook.DOCK));
        assertNull(host.overlays.get(Cook.MAIN));
        assertEquals(at, counter());
        assertEquals("Beef goulash", viewContext.header().trail());
        assertTrue(viewContext.header().canGoBack());
        assertEquals(Cook.TAB_COOKING, viewContext.header().activeTab());
        shot("step");

        // Taken out of Compass, the same touch opens the window, with its own close button.
        leaveView();
        host.inCompass = false;
        tap(host.overlays.get(Cook.DOCK).view);
        assertNull(kioskView);
        assertNotNull(host.overlays.get(Cook.MAIN).view);
        assertNull(host.overlays.get(Cook.DOCK));
        assertEquals(at, counter());
        assertNotNull(described(s.close));
    }

    /**
     * KS takes 40 characters after the view's name and throws at more. While it makes the view that turns the plugin off,
     * with its timers, so a longer name is cut in the header and whole on the page.
     */
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi")
    public void aLongNameInTheKioskViewsHeader() {
        english = true;
        begin("view-long-name", true, settings("English"));
        String name = "Slow-cooked beef goulash with potatoes and dumplings";
        kitchen.put(new Recipe("1", name, "", "", 4, "", 0, 0, "", "", Collections.singletonList(
            new Recipe.Step("", "Chop the onions.", Recipe.Format.PLAIN, Collections.<Recipe.Ingredient>emptyList(), 0))));
        open();
        cook.openRecipe(new RecipeSource.Summary("1", name, "", 90));
        settle();
        // The recipe is open already when KS makes the view, as when the cook goes there from the panel.
        openView(HEADER_DP);
        String shown = "Slow-cooked beef goulash with potatoes…";
        assertEquals(shown, viewContext.header().trail());
        assertNotNull("the page has the whole name", find(name));
        assertNull("the window has gone", host.overlays.get(Cook.MAIN));

        // Opened again while it is up, as by its link: KS empties the header, and is told again.
        int told = viewContext.headers.size();
        host.viewFactory.onShow(kioskView, Collections.<String>emptyList());
        settle();
        assertEquals(told + 1, viewContext.headers.size());
        assertEquals(shown, viewContext.header().trail());
        assertTrue(viewContext.header().canGoBack());

        // Turned upright the header loses its only button, which KS would draw over Next step, and gets it back.
        tap(find(s.startCooking));
        assertEquals(1, viewContext.header().actions().size());
        viewContext.turned = KsViewContext.LAYOUT_NARROW;
        host.viewFactory.onLayoutChanged(kioskView, viewContext);
        settle();
        assertTrue(viewContext.header().actions().isEmpty());
        assertEquals(2, viewContext.header().tabs().size());
        assertEquals("Cooking", viewContext.header().tabs().get(1).get("label"));
        assertEquals(Cook.TAB_COOKING, viewContext.header().activeTab());
        assertEquals(shown, viewContext.header().trail());
        assertTrue(viewContext.header().canGoBack());
        viewContext.turned = null;
        host.viewFactory.onLayoutChanged(kioskView, viewContext);
        settle();
        assertEquals(1, viewContext.header().actions().size());

        // KS may take an old view away after the new one has come. Only the one at hand says that the panel has gone.
        View old = kioskView;
        openView(HEADER_DP);
        host.viewFactory.onHide(old);
        host.viewFactory.onDestroy(old);
        content.removeView(old);
        settle();
        assertEquals("Open", host.entities.get("view"));
        assertNull(host.overlays.get(Cook.DOCK));
        assertEquals(shown, viewContext.header().trail());
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void theKioskViewInKioskSatellitesDarkColors() {
        kioskViewLooks("view-ks-dark", true, "Kiosk Satellite");
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void theKioskViewInKioskSatellitesLightColors() {
        kioskViewLooks("view-ks-light", false, "Kiosk Satellite");
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void theKioskViewInWarmKitchenDark() {
        kioskViewLooks("view-warm-dark", true, "Warm kitchen");
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-tvdpi")
    public void theKioskViewInWarmKitchenLight() {
        kioskViewLooks("view-warm-light", false, "Warm kitchen");
    }

    /** Every text reads on its ground in the kiosk view too, whose ground with KS's colors is that of KS's views. */
    private void kioskViewLooks(String shots, boolean dark, String look) {
        english = true;
        foodPhotos = true;
        Map<String, Object> values = settings("English");
        values.put("look", look);
        begin(shots, dark, values);
        openView(HEADER_DP);
        int ground = "Warm kitchen".equals(look) ? Looks.warm(dark).get("surface") : theme.groundColor();
        assertEquals("the view's ground", ground, ground());
        assertReadable("home");
        tap(find("Beef goulash"));
        assertReadable("recipe");
        tap(find(s.startCooking));
        tapChip(containing("Finely chop"));
        advance(3);
        shot("step");
        assertReadable("step");
        tap(described(s.ingredients));
        assertReadable("step-ingredients");
        tap(described(s.ingredients));
        // Every step on one page, as the other way to cook.
        values.put("stepLayout", "All on one page");
        cook.configure(values);
        settle();
        shot("all-steps");
        assertReadable("all-steps");
        assertNull(described(s.close));
        // KS changes its theme: the view follows, still on KS's ground or Warm kitchen's.
        theme = theme(!dark);
        host.viewFactory.onThemeChanged(kioskView, theme);
        settle();
        int turned = "Warm kitchen".equals(look) ? Looks.warm(!dark).get("surface") : theme.groundColor();
        assertEquals(turned, ground());
        assertReadable("all-steps-turned");
    }


    private void shot(String name) {
        shot(content, name);
    }

    private void shot(View window, String name) {
        settle();
        File folder = new File(System.getProperty("screenshots"));
        folder.mkdirs();
        Bitmap bitmap = Bitmap.createBitmap(window.getWidth(), window.getHeight(), Bitmap.Config.ARGB_8888);
        window.draw(new Canvas(bitmap));
        try (FileOutputStream out = new FileOutputStream(new File(folder, prefix + "-" + name + ".png"))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        } catch (IOException failed) {
            throw new AssertionError(failed);
        }
    }
}

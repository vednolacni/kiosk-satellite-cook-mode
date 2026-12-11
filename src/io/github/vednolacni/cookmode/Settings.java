// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;

/** The validated settings KS passes to start and configure, read once into plain fields. */
final class Settings {
    /** The recipe app, with its name as the views say it. */
    enum App {
        TANDOOR("Tandoor"), NORISH("Norish"), MEALIE("Mealie");

        final String title;

        App(String title) {
            this.title = title;
        }
    }
    enum Voice { OFF, TABLET, HOME_ASSISTANT }
    enum MarkCooked { ASK, ALWAYS, NEVER }
    enum Tone { ALARM, BEEPS, SILENT }
    enum Look { KIOSK, WARM }

    private static final String KS_ACCENTS = "àáâãäåèéêëìíîïòóôõöùúûüñçýÿ";
    private static final String KS_PLAIN = "aaaaaaeeeeiiiiooooouuuuncyy";

    final App app;
    final String serverUrl;
    final String apiToken;
    /** Whether the first page shows the meal plan. Off, for a household that does not plan, the plan is still read. */
    final boolean showPlan;
    final int planDays;
    /** The step text's smallest size in sp, for its longest steps. */
    final int textSize;
    /** The largest, for its shortest steps. */
    final int textMost;
    final String language;
    /** Warm kitchen recolors the panel after Norish's look. The dock keeps KS's colors. */
    final Look look;
    final Voice voice;
    /** The kiosk's ESPHome node when voice is Home Assistant, such as ks_kitchen, or empty to work it out from the device's name. */
    final String kioskNode;
    final boolean autoRead;
    final MarkCooked markCooked;
    final boolean keepAwake;
    final int awakeMinutes;
    final Tone tone;
    final boolean mediaStream;
    final int ringMinutes;
    final boolean closeOnScreensaver;
    /** Start and follow timers through the kiosk's own, which needs Kiosk Satellite 2026.12.11. */
    final boolean kioskTimers;
    final boolean splitSteps;
    final boolean swipeSteps;
    final boolean dockOnTop;
    /** One of the OverlaySpec corner anchors. */
    final String dockCorner;

    Settings(Map<String, Object> values) {
        switch (text(values.get("recipeApp"))) {
            case "Norish": app = App.NORISH; break;
            case "Mealie": app = App.MEALIE; break;
            default: app = App.TANDOOR;
        }
        String address = text(values.get("serverUrl"));
        // Mealie's source keeps a path it cannot use, to say that it left it out.
        serverUrl = app == App.NORISH ? NorishSource.normalize(address) : app == App.MEALIE ? MealieSource.normalize(address) : TandoorSource.normalize(address);
        // A line break pasted along with it would fail in the request's header, with the token in the error's words.
        String token = text(values.get("apiToken")).replaceAll("\\p{Cntrl}", "");
        apiToken = token.regionMatches(true, 0, "Bearer ", 0, 7) ? token.substring(7).trim() : token;
        showPlan = !Boolean.FALSE.equals(values.get("showPlan"));
        planDays = clamp(number(values.get("planDays"), 7), 1, 14);
        switch (text(values.get("textSize"))) {
            case "Normal":
                textSize = 24;
                textMost = 34;
                break;
            case "Extra large":
                textSize = 34;
                textMost = 56;
                break;
            default:
                textSize = 28;
                textMost = 44;
        }
        language = text(values.get("language"));
        look = "Warm kitchen".equals(text(values.get("look"))) ? Look.WARM : Look.KIOSK;
        switch (text(values.get("readAloud"))) {
            case "Tablet voice": voice = Voice.TABLET; break;
            case "Home Assistant": voice = Voice.HOME_ASSISTANT; break;
            default: voice = Voice.OFF;
        }
        kioskNode = node(text(values.get("kioskNode")));
        autoRead = Boolean.TRUE.equals(values.get("autoRead"));
        // Norish keeps no cook log, so nothing asks to record one. Mealie records the day it was last made.
        String mark = app == App.NORISH ? "Never" : text(values.get("markCooked"));
        switch (mark) {
            case "Always": markCooked = MarkCooked.ALWAYS; break;
            case "Never": markCooked = MarkCooked.NEVER; break;
            default: markCooked = MarkCooked.ASK;
        }
        keepAwake = !Boolean.FALSE.equals(values.get("keepAwake"));
        awakeMinutes = clamp(number(values.get("awakeMinutes"), 90), 15, 240);
        switch (text(values.get("alarmTone"))) {
            case "Beeps": tone = Tone.BEEPS; break;
            case "Silent": tone = Tone.SILENT; break;
            default: tone = Tone.ALARM;
        }
        mediaStream = "Media".equals(values.get("alarmStream"));
        ringMinutes = clamp(number(values.get("ringMinutes"), 3), 1, 10);
        kioskTimers = Boolean.TRUE.equals(values.get("kioskTimers"));
        closeOnScreensaver = !Boolean.FALSE.equals(values.get("closeOnScreensaver"));
        splitSteps = !Boolean.FALSE.equals(values.get("splitSteps"));
        swipeSteps = !Boolean.FALSE.equals(values.get("swipeSteps"));
        dockOnTop = !Boolean.FALSE.equals(values.get("dockOnTop"));
        switch (text(values.get("dockCorner"))) {
            case "Top left": dockCorner = "top-left"; break;
            case "Bottom left": dockCorner = "bottom-left"; break;
            case "Bottom right": dockCorner = "bottom-right"; break;
            default: dockCorner = "top-right";
        }
    }

    /** Whether the server can be asked anything yet. */
    boolean configured() {
        return !serverUrl.isEmpty() && !apiToken.isEmpty();
    }

    /** What keeps the plugin from working, for its status, or null when nothing does. */
    String problem() {
        if (serverUrl.isEmpty()) return "Set the server address under Recipe server.";
        if (!serverUrl.startsWith("http://") && !serverUrl.startsWith("https://")) return "The server address must start with http:// or https://.";
        if (apiToken.isEmpty() && app == App.NORISH) return "Set the API key under Recipe server. Create it in Norish under Settings > User > API keys.";
        if (apiToken.isEmpty() && app == App.MEALIE) return "Set the API token under Recipe server. Create it in Mealie under your profile > API Tokens.";
        if (apiToken.isEmpty()) return "Set the API token under Recipe server. Create it in Tandoor under Settings > API with the scope \"read write\".";
        return null;
    }

    /** Whether the same app, server and token, so what was read still holds. */
    boolean sameServer(Settings other) {
        return other != null && app == other.app && serverUrl.equals(other.serverUrl) && apiToken.equals(other.apiToken);
    }

    /** Whether another app or address, where the recipe in hand means nothing. */
    boolean otherServer(Settings other) {
        return other == null || app != other.app || !serverUrl.equals(other.serverUrl);
    }

    /**
     * A node as it may be typed: ks-kitchen, ks_kitchen or the whole action esphome.ks_kitchen_announce. Anything else
     * than letters, digits and underscores is no node, and is read as none: the node is then worked out from the name.
     */
    static String node(String typed) {
        String node = typed.toLowerCase(Locale.ROOT).replace('-', '_');
        if (node.startsWith("esphome.")) node = node.substring("esphome.".length());
        if (node.endsWith("_announce")) node = node.substring(0, node.length() - "_announce".length());
        return node.matches("[a-z0-9_]+") ? node : "";
    }

    /** A device's name the way ESPHome names its node: Dedo&babi becomes dedo_babi. */
    static String slug(String name) {
        String plain = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
        return plain.replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
    }

    /** What KS itself makes of a device's name for a new node. It knows these accents only, so Otroška soba becomes otro_ka_soba. */
    static String ksSlug(String name) {
        StringBuilder plain = new StringBuilder();
        for (char letter : name.toLowerCase(Locale.ROOT).toCharArray()) {
            int accented = KS_ACCENTS.indexOf(letter);
            if (letter == 'ß') plain.append("ss");
            else plain.append(accented >= 0 ? KS_PLAIN.charAt(accented) : letter);
        }
        return plain.toString().replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
    }

    private static String text(Object value) {
        return value instanceof String ? ((String) value).trim() : "";
    }

    private static int number(Object value, int fallback) {
        return value instanceof Number ? (int) Math.round(((Number) value).doubleValue()) : fallback;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}

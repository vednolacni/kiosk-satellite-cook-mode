// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The manifest against the code: nothing declared that the plugin does not handle, and nothing used that is not declared. */
public final class ManifestTest {
    static final String SOURCE = "src/io/github/vednolacni/cookmode/";

    public static void main(String[] args) throws Exception {
        Map<String, Object> manifest = Json.object(Json.parse(read("kiosk-satellite-plugin.json")));
        String cook = read(SOURCE + "Cook.java");
        String settings = read(SOURCE + "Settings.java");

        // Every command runs, in any state.
        CookTest.fresh(CookTest.settings());
        CookTest.net.runAll();
        for (Object command : Json.list(manifest.get("commands"))) CookTest.cook.execute(Json.text(Json.object(command).get("id")));
        CookTest.net.runAll();

        // Every trigger fired is declared, and every declared one fires.
        Set<String> declared = ids(manifest.get("triggers"));
        assert declared.equals(found(cook, "fire\\(\"(\\w+)\"\\)")) : declared;
        assert declared.size() <= 20;

        // Every setting is read, and everything read is a setting.
        Set<String> keys = new LinkedHashSet<>();
        for (Object setting : Json.list(manifest.get("settings"))) keys.add(Json.text(Json.object(setting).get("key")));
        Set<String> read = found(settings, "values\\.get\\(\"(\\w+)\"\\)");
        read.addAll(found(cook, "values\\.get\\(\"(\\w+)\"\\)"));
        // Only the settings page uses it, to keep a long-unused field out of the way.
        read.add("showAdvanced");
        assert keys.equals(read) : "Settings " + keys + " read " + read;

        // Every button is handled.
        for (String button : ids(manifest.get("buttons"))) assert cook.contains("\"" + button + "\"") : button;

        // KS's limits, which it would otherwise only report when the plugin is installed.
        assert Json.list(manifest.get("settings")).size() <= 50 && Json.list(manifest.get("commands")).size() <= 20;
        assert Json.text(manifest.get("description")).length() <= 1000;
        assert Files.exists(Paths.get("assets", Json.text(manifest.get("icon"))));
        Set<String> earlier = new HashSet<>();
        Set<String> secrets = new HashSet<>();
        Map<String, List<Object>> options = new HashMap<>();
        for (Object item : Json.list(manifest.get("settings"))) {
            Map<String, Object> setting = Json.object(item);
            String key = Json.text(setting.get("key"));
            assert Json.text(setting.get("title")).length() <= 80 && Json.text(setting.get("description")).length() <= 400 : key;
            Map<String, Object> when = Json.object(setting.get("visibleWhen"));
            if (!when.isEmpty()) {
                String target = Json.text(when.get("key"));
                assert earlier.contains(target) && !secrets.contains(target) : key + " depends on " + target;
                assert !options.containsKey(target) || options.get(target).contains(when.containsKey("equals") ? when.get("equals") : when.get("notEquals")) : key + " depends on " + when;
            }
            if ("select".equals(setting.get("type"))) {
                options.put(key, Json.list(setting.get("options")));
                assert options.get(key).size() <= 32 && options.get(key).contains(setting.get("default")) : key;
            }
            if ("entity".equals(setting.get("type"))) {
                // KS lists the entities of one to eight domains, for a plugin that may read what Home Assistant has.
                List<Object> domains = Json.list(setting.get("domains"));
                assert "".equals(setting.get("default")) && Json.list(manifest.get("capabilities")).contains("host.read") : key;
                assert !domains.isEmpty() && domains.size() <= 8 : key;
                for (Object domain : domains) assert Json.text(domain).matches("[a-z][a-z0-9_]*") : key + " " + domain;
            }
            if ("secret".equals(setting.get("type"))) {
                assert "".equals(setting.get("default")) : key;
                secrets.add(key);
            }
            earlier.add(key);
        }
        dashboard(manifest);
        views(manifest, cook, read(SOURCE + "AndroidUi.java"));
        // KS lets only a plugin that declares it show over other apps, asks for the permission because of it, and refuses it before this release.
        assert Json.list(manifest.get("capabilities")).contains("overlay.system") && cook.contains("host.showSystemOverlay(");
        assert !older(Json.text(manifest.get("minAppVersion")), "2026.12.46") : manifest.get("minAppVersion");
        readme(Json.text(manifest.get("minAppVersion")));
        System.out.println("ManifestTest passed");
    }

    /**
     * KS shows the README of the release's tag before it installs or updates, where nothing can be mended any more. So
     * it names the oldest KS the manifest does, and every picture, file and heading it leads to is there.
     */
    static void readme(String oldest) throws Exception {
        String readme = read("README.md");
        assert Files.size(Paths.get("README.md")) <= 128 * 1024;
        assert readme.contains("/badge/Kiosk%20Satellite-" + oldest + "%2B-") && readme.contains("Kiosk Satellite **" + oldest + "** or newer")
            && readme.contains("**An older Kiosk Satellite:** " + oldest + " is needed") : "The README names another oldest KS than " + oldest;
        Matcher local = Pattern.compile("(?:src|srcset)=\"(?!https:)([^\"]+)\"|\\]\\((?!https:)([^)#]+)(?:#[^)]*)?\\)").matcher(readme);
        int files = 0;
        for (; local.find(); files++) {
            String path = local.group(1) != null ? local.group(1) : local.group(2);
            assert Files.exists(Paths.get(path)) : "The README leads to " + path;
        }
        assert files >= 20 : files;
        // KS opens a bare #part as a page of GitHub's that is not there, so a link to a part is a whole address.
        assert !readme.contains("](#") && !readme.contains("\"#") : "A link in the README that only works on GitHub";
        Set<String> parts = new HashSet<>();
        Matcher heading = Pattern.compile("(?m)^#{1,6} (.+)$").matcher(readme);
        while (heading.find()) parts.add(heading.group(1).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 -]", "").replace(' ', '-'));
        for (String part : found(readme, "kiosk-satellite-cook-mode#([^\")]+)[\")]")) assert parts.contains(part) : "The README has no " + part;
    }

    static final Pattern VIEW_ID = Pattern.compile("[a-z][a-z0-9_-]{0,39}");

    /**
     * The kiosk view, by the rules KS reads a manifest with, which it would otherwise only apply when the plugin is
     * installed: the keys of a view and of its actions, their lengths and names. The view the manifest declares is the
     * one the plugin registers, and the header's actions and tabs are ones the plugin handles.
     */
    static void views(Map<String, Object> manifest, String cook, String androidUi) {
        List<Object> views = Json.list(manifest.get("views"));
        assert Json.list(manifest.get("capabilities")).contains("view") == !views.isEmpty();
        // KS refuses a manifest with views before 2026.12.29, and Community Plugins one that names an older release.
        assert !older(Json.text(manifest.get("minAppVersion")), "2026.12.29") : manifest.get("minAppVersion");
        assert views.size() == 1;
        Map<String, Object> view = Json.object(views.get(0));
        assert Arrays.asList("key", "title", "icon", "layout", "template", "quickControls", "tabs", "actions").containsAll(view.keySet()) : view.keySet();
        String key = Json.text(view.get("key"));
        assert VIEW_ID.matcher(key).matches() && key.equals(Cook.VIEW_KEY) : key;
        assert found(cook, "registerView\\((\\w+),").equals(Collections.singleton("VIEW_KEY"));
        // The panel looks for this view in KS's list and has KS bring it, for which KS wants a capability each.
        assert (Json.text(manifest.get("id")) + "/" + key).equals(Cook.VIEW_ID) : Cook.VIEW_ID;
        assert Json.list(manifest.get("capabilities")).containsAll(Arrays.asList("host.read", "host.control"));
        String title = Json.text(view.get("title"));
        assert !title.isEmpty() && title.length() <= 40 && title.equals(manifest.get("name")) : title;
        assert ICON.matcher(Json.text(view.get("icon"))).matches();
        assert "standard".equals(view.get("layout")) && Boolean.TRUE.equals(view.get("quickControls"));
        // A Java view has no template, and its tabs come from the plugin, in the panel's language.
        assert !view.containsKey("template") && !view.containsKey("tabs");
        List<Object> actions = Json.list(view.get("actions"));
        assert actions.size() == 1;
        Map<String, Object> action = Json.object(actions.get(0));
        assert Arrays.asList("id", "label", "icon", "primary").containsAll(action.keySet()) : action.keySet();
        String id = Json.text(action.get("id"));
        assert VIEW_ID.matcher(id).matches() && id.equals(Cook.ACTION_TIMERS) && androidUi.contains("Cook.ACTION_TIMERS.equals(actionId)") : id;
        assert Json.text(action.get("label")).length() <= 32 && ICON.matcher(Json.text(action.get("icon"))).matches();
        // Not primary, which would stand out. On a narrow screen KS makes a floating button of an only action all the same,
        // so there the view's header has none, which the views tests check.
        assert !Boolean.TRUE.equals(action.get("primary"));
        for (String tab : Arrays.asList(Cook.TAB_TODAY, Cook.TAB_COOKING)) assert VIEW_ID.matcher(tab).matches() : tab;
        for (Strings strings : Arrays.asList(Strings.ENGLISH, Strings.SLOVENIAN, Strings.FRENCH, Strings.GERMAN)) {
            for (String label : Arrays.asList(strings.today, strings.recipes, strings.cooking, strings.timers)) assert !label.isEmpty() && label.length() <= 32 : label;
        }
    }

    // The cards and the dashboard to start from. Nothing here can draw a template, so everything a tablet would only
    // show as an empty place is checked by name: a block's keys, what an expression reads, and where a touch leads.

    static final Pattern KEY = Pattern.compile("[a-z][a-z0-9-]{0,39}");
    static final Pattern SETTING = Pattern.compile("[a-z][a-z0-9_]{0,31}");
    static final Pattern ICON = Pattern.compile("mdi:[a-z0-9-]+");
    static final Pattern ASSET = Pattern.compile("[a-zA-Z0-9][a-zA-Z0-9_.-]{0,127}(/[a-zA-Z0-9][a-zA-Z0-9_.-]{0,127})*\\.json");
    /** A card's own fields, which no setting of a plugin's card may be named after. */
    static final List<String> TAKEN = Arrays.asList("type", "grid_options", "visibility", "tap_action", "hold_action", "double_tap_action", "view_layout", "layout_options", "background_color");

    static void dashboard(Map<String, Object> manifest) throws Exception {
        String plugin = Json.text(manifest.get("id"));
        Set<String> commands = ids(manifest.get("commands"));
        List<Object> capabilities = Json.list(manifest.get("capabilities"));
        Map<String, Object> dashboard = Json.object(manifest.get("dashboard"));
        assert Arrays.asList("skins", "cards", "templates").containsAll(dashboard.keySet()) : dashboard.keySet();
        List<Object> cards = Json.list(dashboard.get("cards"));
        List<Object> templates = Json.list(dashboard.get("templates"));
        assert capabilities.contains("dashboard.card") == !cards.isEmpty() && capabilities.contains("dashboard.template") == dashboard.containsKey("templates");
        assert !cards.isEmpty() && cards.size() <= 16 && !templates.isEmpty() && templates.size() <= 8;
        // Links from a card to a command with something after it, and blocks that take no room while hidden.
        assert !older(Json.text(manifest.get("minAppVersion")), "2026.12.22") : manifest.get("minAppVersion");

        Map<String, Object> data = published();
        Map<String, Map<String, Map<String, Object>>> settingsOf = new LinkedHashMap<>();
        Set<String> said = new HashSet<>();
        for (Object item : cards) {
            Map<String, Object> card = Json.object(item);
            String key = Json.text(card.get("key"));
            assert Arrays.asList("key", "name", "description", "icon", "group", "template", "size", "settings", "popup").containsAll(card.keySet()) : key + " " + card.keySet();
            assert KEY.matcher(key).matches() && !settingsOf.containsKey(key) : key;
            // Named after what it shows: the picker already says that it is a card.
            String name = Json.text(card.get("name"));
            assert !name.isEmpty() && name.length() <= 40 && !name.toLowerCase(Locale.ROOT).contains("card") : name;
            assert !Json.text(card.get("description")).isEmpty() && Json.text(card.get("description")).length() <= 120 : key;
            assert ICON.matcher(Json.text(card.get("icon"))).matches() && Arrays.asList("controls", "information", "layout").contains(card.get("group")) : key;
            Map<String, Object> size = Json.object(card.get("size"));
            boolean tall = "auto".equals(size.get("rows"));
            assert Arrays.asList("columns", "rows").containsAll(size.keySet()) && whole(size.get("columns"), 1, 12) && (tall || whole(size.get("rows"), 1, 12)) : key + " " + size;

            Map<String, Map<String, Object>> rows = new LinkedHashMap<>();
            assert Json.list(card.get("settings")).size() <= 24 : key;
            for (Object each : Json.list(card.get("settings"))) {
                Map<String, Object> row = Json.object(each);
                String setting = Json.text(row.get("key"));
                assert Arrays.asList("key", "type", "name", "default", "min", "max", "step").containsAll(row.keySet()) : setting + " " + row.keySet();
                assert SETTING.matcher(setting).matches() && !TAKEN.contains(setting) && !rows.containsKey(setting) : setting;
                assert !Json.text(row.get("name")).isEmpty() && Json.text(row.get("name")).length() <= 40 : setting;
                if ("number".equals(row.get("type"))) {
                    assert whole(row.get("min"), -100_000, 100_000) && whole(row.get("max"), -100_000, 100_000) && whole(row.get("step"), 1, 100_000) : setting;
                    assert whole(row.get("default"), number(row.get("min")), number(row.get("max"))) : setting;
                } else {
                    assert "switch".equals(row.get("type")) && row.get("default") instanceof Boolean && row.size() == 4 : setting + " " + row;
                }
                rows.put(setting, row);
            }
            settingsOf.put(key, rows);

            Map<String, Object> template = asset(Json.text(card.get("template")), 65_536);
            Template checked = new Template(key, plugin, Json.text(manifest.get("name")), commands, rows.keySet(), data);
            checked.names(template);
            checked.block(template, true, false, new HashSet<String>());
            said.addAll(checked.words);
            assert checked.links > 0 : key + " opens nothing";
            // A card as tall as what it draws is laid out with no height to share out.
            assert tall && checked.shared == 0 : key;
        }
        // Each word the plugin sends is one that a card says, and a card reads no other.
        assert said.equals(Json.object(data.get(CardData.WORDS)).keySet()) : said;

        Set<String> keys = new HashSet<>();
        for (Object item : templates) {
            Map<String, Object> entry = Json.object(item);
            String key = Json.text(entry.get("key"));
            assert Arrays.asList("key", "name", "description", "template", "preview", "skin").containsAll(entry.keySet()) : key + " " + entry.keySet();
            assert KEY.matcher(key).matches() && keys.add(key) : key;
            assert !Json.text(entry.get("name")).isEmpty() && Json.text(entry.get("name")).length() <= 40 && Json.text(entry.get("description")).length() <= 120 : key;
            // It starts from the plugin's cards, each with settings it has and values they take.
            Map<String, Object> document = asset(Json.text(entry.get("template")), 131_072);
            Set<String> placed = new LinkedHashSet<>();
            assert !Json.list(document.get("views")).isEmpty() : key;
            for (Object view : Json.list(document.get("views"))) {
                assert whole(Json.object(view).get("max_columns"), 1, 4) && !Json.text(Json.object(view).get("path")).isEmpty() : view;
                for (Object section : Json.list(Json.object(view).get("sections"))) {
                    assert whole(Json.object(section).get("column"), 0, (int) number(Json.object(view).get("max_columns")) - 1) : section;
                    for (Object each : Json.list(Json.object(section).get("cards"))) {
                        Map<String, Object> card = Json.object(each);
                        assert whole(Json.object(card.get("grid_options")).get("columns"), 1, 12) : card;
                        String type = Json.text(card.get("type"));
                        if (!type.startsWith("plugin:")) continue;
                        String own = "plugin:" + plugin + "/";
                        assert type.startsWith(own) && settingsOf.containsKey(type.substring(own.length())) && placed.add(type) : type;
                        Map<String, Map<String, Object>> rows = settingsOf.get(type.substring(own.length()));
                        for (Map.Entry<String, Object> value : card.entrySet()) {
                            if (value.getKey().equals("type") || value.getKey().equals("grid_options")) continue;
                            Map<String, Object> row = rows.get(value.getKey());
                            assert row != null : type + " has no setting " + value.getKey();
                            if ("number".equals(row.get("type"))) assert whole(value.getValue(), number(row.get("min")), number(row.get("max"))) : type + " " + value;
                            else assert value.getValue() instanceof Boolean : type + " " + value;
                        }
                    }
                }
            }
            assert placed.size() == settingsOf.size() : placed;
        }
    }

    /** One of everything the plugin publishes for its cards, with each field that is only sometimes there. */
    static Map<String, Object> published() {
        LocalDate today = LocalDate.of(2026, 11, 1);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put(CardData.WORDS, CardData.words(Strings.ENGLISH));
        RecipeSource.Planned meal = new RecipeSource.Planned("1", today, "Lunch", 720, 0xFF3366CC, "7", "Pancakes", "", 2, "http://tandoor.local/p.jpg", 30);
        data.put(CardData.PLAN, CardData.plan(Collections.singletonList(meal), today, Strings.ENGLISH, "", url -> true));
        data.put(CardData.COOKING, CardData.cooking("Pancakes", 1, 2, "Mix.", Strings.ENGLISH));
        Timers timers = new Timers();
        timers.start("5 min", 300, "7", "Pancakes", 0, 0);
        timers.pause(timers.start("1 min", 60, "7", "Pancakes", 0, 0), 0);
        data.put(CardData.TIMERS, CardData.timers(timers.list(0)));
        return data;
    }

    static Map<String, Object> asset(String path, int most) throws Exception {
        assert ASSET.matcher(path).matches() && path.length() <= 240 : path;
        byte[] bytes = Files.readAllBytes(Paths.get("assets", path));
        assert bytes.length <= most : path + " takes " + bytes.length;
        Object parsed = Json.parse(new String(bytes, StandardCharsets.UTF_8));
        assert parsed instanceof Map : path;
        return Json.object(parsed);
    }

    static double number(Object value) {
        return ((Number) value).doubleValue();
    }

    static boolean whole(Object value, double least, double most) {
        return value instanceof Number && number(value) == Math.rint(number(value)) && number(value) >= least && number(value) <= most;
    }

    /** Whether a release of Kiosk Satellite came before another, as 2026.12.9 did before 2026.12.22. */
    static boolean older(String release, String than) {
        String[] a = release.split("\\.");
        String[] b = than.split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length ? Integer.parseInt(a[i]) : 0;
            int y = i < b.length ? Integer.parseInt(b[i]) : 0;
            if (x != y) return x < y;
        }
        return false;
    }

    /** One card's template, read as Kiosk Satellite 2026.12.22 reads it. */
    static final class Template {
        static final Map<String, List<String>> BLOCKS = new HashMap<>();
        static {
            BLOCKS.put("box", Arrays.asList("child", "children", "width", "height", "padding", "margin", "align", "fill", "radius", "border", "border_width", "clip"));
            BLOCKS.put("row", Arrays.asList("children", "gap", "justify", "align", "fill"));
            BLOCKS.put("column", BLOCKS.get("row"));
            BLOCKS.put("stack", Arrays.asList("children", "width", "height"));
            BLOCKS.put("text", Arrays.asList("text", "size", "weight", "color", "align", "max_lines", "line_height", "spacing"));
            BLOCKS.put("icon", Arrays.asList("icon", "size", "color"));
            BLOCKS.put("image", Arrays.asList("src", "width", "height", "fit", "radius"));
            BLOCKS.put("progress", Arrays.asList("value", "width", "height", "radius", "color", "track"));
            BLOCKS.put("repeat", Arrays.asList("items", "as", "template", "direction", "gap"));
        }
        static final List<String> EVERY = Arrays.asList("type", "visible", "opacity", "animate", "tap", "hold", "double_tap", "let", "flex");
        static final List<String> PLACES = Arrays.asList("top-left", "top", "top-right", "left", "center", "right", "bottom-left", "bottom", "bottom-right");
        static final List<String> SIZES = Arrays.asList("title", "name", "state", "disc", "inset", "pad", "gap", "radius", "row", "feature");
        static final List<String> SKIN = Arrays.asList("text", "muted", "primary", "card", "box", "background", "border", "fill", "inactive", "dark");
        static final List<String> NOW = Arrays.asList("second", "minute", "hour", "day", "month", "year", "weekday", "iso", "ms");
        static final List<String> FUNCTIONS = Arrays.asList("filter", "len", "encode", "max", "min", "ceil", "floor", "pad", "clamp", "alpha");
        /** What a template may not call a value of its own, because Kiosk Satellite has given the name away. */
        static final List<String> GIVEN = Arrays.asList("card", "entity", "config", "data", "now", "size", "skin", "views", "view", "player", "forecast", "calendars", "todo_lists", "item", "index", "value");
        static final Pattern QUOTED = Pattern.compile("'[^']*'");
        static final Pattern LETTER = Pattern.compile("\\p{L}");
        static final Pattern NAME = Pattern.compile("(?<![\\w.])([A-Za-z_]\\w*)((?:\\.[A-Za-z_]\\w*)*)(\\s*\\()?");
        static final Pattern LINK = Pattern.compile("ks://plugin/([^/'\\s]*)/?([^/'\\s]*)([^'\\s]*)");
        /** What Cook reads after a command in a link. After one that ends in a slash comes a value. */
        static final Map<String, List<String>> TAILS = new HashMap<>();
        static {
            TAILS.put("openCookMode", Arrays.asList("", "/cooking", "/meal/"));
            TAILS.put("stopAlarm", Arrays.asList("", "/dismiss", "/dismiss/"));
            TAILS.put("addMinute", Arrays.asList("", "/"));
        }
        /** What is joined on after such a slash: the meal's id, made safe for a link, or the timer's number. */
        static final Map<String, String> VALUES = new HashMap<>();
        static {
            VALUES.put("openCookMode/meal/", "encode\\(meal\\.id\\)");
            VALUES.put("stopAlarm/dismiss/", "t\\.id");
            VALUES.put("addMinute/", "t\\.id");
        }

        final String card;
        final String plugin;
        /** The plugin's name, the one thing a card says that Cook Mode did not send it. */
        final String name;
        final Set<String> commands;
        final Set<String> settings;
        /** What each name stands for, where it is something with fields. */
        final Map<String, Object> shapes = new HashMap<>();
        final Set<String> named = new HashSet<>();
        /** The words of the panel's language that the card reads. */
        final Set<String> words = new HashSet<>();
        int links;
        /** Blocks that ask for a share of a height nobody has measured. */
        int shared;

        Template(String card, String plugin, String name, Set<String> commands, Set<String> settings, Map<String, Object> data) {
            this.card = card;
            this.plugin = plugin;
            this.name = name;
            this.commands = commands;
            this.settings = settings;
            Map<String, Object> day = merged(Json.object(data.get(CardData.PLAN)).get("days"));
            shapes.put("data", data);
            // The names the templates give to what they read more than once or repeat over.
            shapes.put("cook", data.get(CardData.COOKING));
            shapes.put("day", day);
            shapes.put("d", day);
            shapes.put("meal", merged(day.get("meals")));
            shapes.put("t", merged(Json.object(data.get(CardData.TIMERS)).get("list")));
        }

        /** The fields of all the rows of a list, since some are only there on some rows. */
        static Map<String, Object> merged(Object list) {
            Map<String, Object> all = new LinkedHashMap<>();
            for (Object row : Json.list(list)) all.putAll(Json.object(row));
            assert !all.isEmpty();
            return all;
        }

        /** Every name the template makes: by let, by a repeat and by a function over a list. */
        void names(Object value) {
            if (value instanceof List) {
                for (Object item : Json.list(value)) names(item);
            } else if (value instanceof Map) {
                Map<String, Object> map = Json.object(value);
                for (String name : Json.object(map.get("let")).keySet()) assert !GIVEN.contains(name) && named.add(name) : card + " names " + name + " twice, or after something of KS's";
                if ("repeat".equals(map.get("type"))) {
                    assert map.get("as") instanceof String && !GIVEN.contains(map.get("as")) && named.add((String) map.get("as")) : card + " " + map.get("as");
                }
                for (Object item : map.values()) names(item);
            } else if (value instanceof String) {
                Matcher matcher = Pattern.compile("([A-Za-z_]\\w*)\\s*=>").matcher((String) value);
                while (matcher.find()) named.add(matcher.group(1));
            }
        }

        /**
         * A block: only keys it takes, only values they take, each expression reading only what is in sight where it
         * stands, and then the blocks inside it.
         */
        void block(Map<String, Object> block, boolean root, boolean stacked, Set<String> outer) {
            String type = Json.text(block.get("type"));
            List<String> own = BLOCKS.get(type);
            assert own != null : card + " has a block of type " + block.get("type");
            // The block's own names come first, each able to read those before it. The rest of the block reads them all.
            Set<String> scope = new HashSet<>(outer);
            for (Map.Entry<String, Object> each : Json.object(block.get("let")).entrySet()) {
                assert each.getValue() instanceof String || each.getValue() instanceof Number || each.getValue() instanceof Boolean : card + " let " + each.getKey();
                text(each.getValue(), scope);
                scope.add(each.getKey());
            }
            for (Map.Entry<String, Object> entry : block.entrySet()) {
                String key = entry.getKey();
                assert own.contains(key) || EVERY.contains(key) : card + ": a " + type + " takes no " + key;
                Object value = entry.getValue();
                if (key.equals("tap") || key.equals("hold") || key.equals("double_tap")) {
                    link(Json.object(value), scope);
                } else if (!key.equals("let") && !key.equals("child") && !key.equals("children") && !key.equals("template")) {
                    // A list or an object of expressions is not worked out piece by piece, so a value is one expression.
                    assert value instanceof String || value instanceof Number || value instanceof Boolean : card + ": " + type + "." + key + " is " + value;
                    text(value, scope);
                }
            }
            assert !(block.get("flex") instanceof String) : card + ": flex is read as it is written";
            // In a column, and in a list that runs down, a share of the room is a share of the height.
            if (stacked && block.containsKey("flex")) shared++;
            if (type.equals("column") && block.containsKey("fill")) shared++;
            if (type.equals("row") || type.equals("column")) {
                assert in(block, "align", "start", "center", "end", "stretch") && in(block, "justify", "start", "center", "end", "between", "around") && !(block.get("fill") instanceof String) : card + " " + type;
            } else if (type.equals("box")) {
                assert in(block, "align", PLACES.toArray(new String[0])) && !(block.containsKey("child") && block.containsKey("children")) : card + " " + block.get("align");
            } else if (type.equals("text")) {
                assert block.containsKey("text") && in(block, "weight", "light", "medium", "semibold", "bold") && in(block, "align", "start", "center", "end") : card + " " + block;
                // Written out, a text is the plugin's name or has no letters in it.
                Object written = block.get("text");
                assert !(written instanceof String) || ((String) written).startsWith("=") || written.equals(name) || !LETTER.matcher((String) written).find() : card + " says \"" + written + "\" itself";
            } else if (type.equals("icon")) {
                Object icon = block.get("icon");
                assert icon instanceof String && (((String) icon).startsWith("=") || ICON.matcher((String) icon).matches()) : card + " " + icon;
            } else if (type.equals("image")) {
                assert block.containsKey("src") && in(block, "fit", "cover", "contain", "fill") : card;
            } else if (type.equals("progress")) {
                assert block.containsKey("value") : card;
            } else if (type.equals("stack")) {
                // Sized, so that it does not take the whole card.
                assert block.containsKey("width") && block.containsKey("height") : card;
            } else if (type.equals("repeat")) {
                assert block.containsKey("items") && block.get("template") instanceof Map && in(block, "direction", "column", "row", "wrap") : card;
                // A list with nothing in it still has a gap before it, unless it is hidden.
                assert block.containsKey("visible") : card + " keeps a gap for an empty list of " + block.get("items");
            }
            if (root) assert type.equals("box") && block.containsKey("padding") : card + " keeps no room around what it draws";
            boolean down = type.equals("column") || type.equals("repeat") && (!block.containsKey("direction") || "column".equals(block.get("direction")));
            if (block.get("child") != null) block(Json.object(block.get("child")), false, false, scope);
            for (Object child : Json.list(block.get("children"))) block(Json.object(child), false, down, scope);
            if (block.get("template") != null) {
                // Each item of the list comes under the name the list gives it, there and nowhere else.
                Set<String> each = new HashSet<>(scope);
                each.add(Json.text(block.get("as")));
                each.add("index");
                block(Json.object(block.get("template")), false, down, each);
            }
        }

        static boolean in(Map<String, Object> block, String key, String... values) {
            return !block.containsKey(key) || Arrays.asList(values).contains(block.get(key));
        }

        /** A touch leads to one of the plugin's own commands, followed only by what Cook reads after it. */
        void link(Map<String, Object> action, Set<String> scope) {
            assert action.keySet().equals(new HashSet<>(Arrays.asList("action", "navigation_path"))) && "navigate".equals(action.get("action")) : card + " " + action;
            String path = Json.text(action.get("navigation_path"));
            text(path, scope);
            Matcher matcher = LINK.matcher(path);
            int found = 0;
            while (matcher.find()) {
                String command = matcher.group(2);
                String tail = matcher.group(3);
                assert plugin.equals(matcher.group(1)) && commands.contains(command) : card + " links to " + matcher.group();
                assert (TAILS.containsKey(command) ? TAILS.get(command) : Collections.singletonList("")).contains(tail) : card + " links to " + matcher.group();
                // After a slash the one value Cook reads there is joined on. After anything else the link is over.
                String rest = path.substring(matcher.end());
                assert tail.endsWith("/") ? rest.matches("'\\s*\\+\\s*" + VALUES.get(command + tail) + "\\s*([:)].*)?") : rest.isEmpty() || rest.matches("'\\s*([:)].*)?") : card + " " + path;
                found++;
            }
            assert found > 0 : card + " " + action;
            links += found;
        }

        /** A text in the template: an expression reads only what is in sight, and anything else is not one by mistake. */
        void text(Object value, Set<String> scope) {
            if (!(value instanceof String)) return;
            String text = (String) value;
            if (text.startsWith("=")) {
                expression(text.substring(1), scope);
            } else if (text.startsWith("skin.")) {
                assert SKIN.contains(text.substring(5)) && !text.equals("skin.dark") : card + " " + text;
            } else {
                Matcher path = Pattern.compile("([A-Za-z_]\\w*)(\\.[A-Za-z_]\\w*)+").matcher(text);
                boolean reads = path.matches() && (named.contains(path.group(1)) || shapes.containsKey(path.group(1)));
                assert !reads && !Pattern.compile("\\b(data|config|size|skin|now|card|entity)\\.[a-z]").matcher(text).find() && !text.contains("??") : card + ": is \"" + text + "\" meant as an expression?";
            }
        }

        void expression(String text, Set<String> scope) {
            assert text.indexOf('"') < 0 && text.indexOf('{') < 0 : card + " " + text;
            for (String literal : found(text, "'([^']*)'")) {
                if (literal.startsWith("mdi:")) assert ICON.matcher(literal).matches() : card + " " + literal;
            }
            // A card says nothing in a language of its own: its words come from the plugin, in the panel's language.
            // The letters it writes itself are the plugin's name, an icon's, a link's, and a word it only compares with.
            String shown = text.replaceAll("(==|!=)\\s*'[^']*'", "").replaceAll("'[^']*'\\s*(==|!=)", "");
            for (String literal : found(shown, "'([^']*)'")) {
                boolean own = literal.equals(name) || literal.startsWith("mdi:") || literal.startsWith("ks://plugin/");
                assert own || !LETTER.matcher(literal).find() : card + " says '" + literal + "' itself";
            }
            words.addAll(found(text, "data\\.words\\.(\\w+)"));
            String bare = QUOTED.matcher(text).replaceAll("''");
            // What a function over a list calls each item is in sight in that function's own words, up to the comma or
            // the bracket that ends them, and nowhere else.
            List<String> each = new ArrayList<>();
            List<int[]> reach = new ArrayList<>();
            Matcher lambda = Pattern.compile("([A-Za-z_]\\w*)\\s*=>").matcher(bare);
            while (lambda.find()) {
                int end = lambda.end();
                for (int depth = 0; end < bare.length(); end++) {
                    char c = bare.charAt(end);
                    if (c == '(' || c == '[') {
                        depth++;
                    } else if (c == ')' || c == ']') {
                        if (depth == 0) break;
                        depth--;
                    } else if (c == ',' && depth == 0) {
                        break;
                    }
                }
                each.add(lambda.group(1));
                reach.add(new int[] {lambda.start(), end});
            }
            Matcher matcher = NAME.matcher(bare);
            while (matcher.find()) {
                String name = matcher.group(1);
                boolean seen = scope.contains(name);
                for (int i = 0; i < each.size(); i++) seen |= each.get(i).equals(name) && reach.get(i)[0] <= matcher.start() && matcher.start() < reach.get(i)[1];
                String[] fields = matcher.group(2).isEmpty() ? new String[0] : matcher.group(2).substring(1).split("\\.");
                String where = card + ": " + matcher.group() + " in " + text;
                if (matcher.group(3) != null) {
                    assert fields.length == 0 && FUNCTIONS.contains(name) : where;
                } else if (name.equals("true") || name.equals("false") || name.equals("null")) {
                    assert fields.length == 0 : where;
                } else if (name.equals("size") || name.equals("skin") || name.equals("now")) {
                    assert fields.length == 1 && (name.equals("size") ? SIZES : name.equals("skin") ? SKIN : NOW).contains(fields[0]) : where;
                } else if (name.equals("config")) {
                    assert fields.length == 1 && settings.contains(fields[0]) : where;
                } else if (shapes.containsKey(name)) {
                    assert name.equals("data") || seen : where;
                    Object at = shapes.get(name);
                    for (String field : fields) {
                        assert at instanceof Map && Json.object(at).containsKey(field) : where;
                        at = Json.object(at).get(field);
                    }
                } else {
                    // A value the template worked out itself: a number, a text or a list, with nothing to read inside it.
                    assert seen && fields.length == 0 : where;
                }
            }
        }
    }

    static String read(String path) throws Exception {
        return new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8);
    }

    static Set<String> ids(Object items) {
        Set<String> ids = new LinkedHashSet<>();
        for (Object item : Json.list(items)) ids.add(Json.text(Json.object(item).get("id")));
        return ids;
    }

    static Set<String> found(String text, String pattern) {
        Set<String> found = new LinkedHashSet<>();
        Matcher matcher = Pattern.compile(pattern).matcher(text);
        while (matcher.find()) found.add(matcher.group(1));
        return found;
    }
}

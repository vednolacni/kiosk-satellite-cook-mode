// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * AnyListSource against local servers that answer the way AnyList's own apps are answered, as the community's clients
 * have learned it: a multipart sign-in for an access token and a refresh token, a refresh that can be refused, and one
 * protocol buffer answer that holds the whole account. An item for a shopping list goes to them in a message of its own.
 * The answers are built here from field numbers alone, by an encoder of the test's own, and the account is a made-up
 * one. Nothing of AnyList's or of any client's code is in here.
 */
public final class AnyListTest {
    static final String EMAIL = "kuhar@example.test";
    static final String PASSWORD = "geslo-s-presledkom 123";
    static final String GOLAZ = "a1000000000000000000000000000001";
    static final String PALACINKE = "a1000000000000000000000000000002";
    static final String JUHA = "a1000000000000000000000000000003";
    static final String RICET = "a1000000000000000000000000000004";
    static final String GONE = "a1000000000000000000000000000099";
    static final LocalDate TODAY = LocalDate.of(2026, 11, 18);
    static final List<String> requests = Collections.synchronizedList(new ArrayList<String>());
    /** What a server saw that AnyList would refuse, or that must never be sent. */
    static final List<String> wrong = Collections.synchronizedList(new ArrayList<String>());
    static final Map<String, String> servers = new LinkedHashMap<>();
    static final List<HttpServer> running = new ArrayList<>();
    static final AtomicLong clock = new AtomicLong(1_000_000L);

    /** A protocol buffer message built from field numbers. */
    static final class Enc {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();

        Enc varint(int field, long value) {
            tag(field, 0);
            raw(value);
            return this;
        }

        Enc str(int field, String text) {
            byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
            tag(field, 2);
            raw(bytes.length);
            out.write(bytes, 0, bytes.length);
            return this;
        }

        Enc msg(int field, Enc inner) {
            byte[] bytes = inner.out.toByteArray();
            tag(field, 2);
            raw(bytes.length);
            out.write(bytes, 0, bytes.length);
            return this;
        }

        Enc num(int field, double value) {
            tag(field, 1);
            long bits = Double.doubleToLongBits(value);
            for (int i = 0; i < 8; i++) out.write((int) (bits >>> (8 * i)) & 0xFF);
            return this;
        }

        /** A field of a kind the plugin has no use for, which must be passed over. */
        Enc fixed32(int field) {
            tag(field, 5);
            for (int i = 0; i < 4; i++) out.write(i);
            return this;
        }

        private void tag(int field, int wire) {
            raw(((long) field << 3) | wire);
        }

        private void raw(long value) {
            long rest = value;
            while ((rest & ~0x7FL) != 0) {
                out.write((int) ((rest & 0x7F) | 0x80));
                rest >>>= 7;
            }
            out.write((int) rest);
        }

        byte[] bytes() {
            return out.toByteArray();
        }
    }

    static Enc line(String raw, String name, String quantity, String note, boolean heading) {
        Enc line = new Enc().str(1, raw).str(2, name).str(3, quantity).str(4, note);
        if (heading) line.varint(7, 1);
        return line;
    }

    static Enc recipe(String id, String name, double added) {
        return new Enc().str(1, id).num(2, added + 1).str(3, name).num(16, added);
    }

    static Enc event(String id, String date, String title, String details, String recipeId, String label, int order, double scale) {
        Enc event = new Enc().str(1, id).str(3, "calendar").str(4, date).str(5, title).str(6, details).str(7, recipeId).str(8, label).varint(9, order);
        if (scale != 0) event.num(10, scale);
        return event;
    }

    /** Somebody has changed a recipe in AnyList. */
    static volatile boolean changed;

    /** The account: three recipes of its own and a fourth with its plain steps, a plan and a few things the plugin does not read. */
    static byte[] account() {
        Enc golaz = recipe(GOLAZ, "Golaž", 300)
            .str(5, "Boljši drugi dan.").str(7, "https://blog.example/golaz")
            .msg(8, line("Za golaž", "Za golaž", "", "", true))
            .msg(8, line("2 cups beef", "beef", "2 cups", "diced", false))
            .msg(8, line("1 1/2 kg onion", "onion", "1 1/2 kg", "", false))
            .msg(8, line("½ tsp paprika", "paprika", "½ tsp", "", false))
            .msg(8, line("2-3 cloves garlic", "garlic", "2-3 cloves", "", false))
            .msg(8, line("salt to taste", "salt", "to taste", "", false))
            .msg(8, line("", "", "", "", false))
            .str(9, "Brown the beef.").str(9, "  ").str(9, "Simmer for 2 hours.")
            .str(11, "photo1").str(13, "https://photos.example/golaz.jpg")
            .num(14, 2.5).varint(15, 4).varint(18, 7200).varint(19, 900).str(20, "4 servings").fixed32(99);
        Enc palacinke = recipe(PALACINKE, "Palačinke", 200).str(9, "Fry.").str(11, "p-h_o1").str(20, "12 pancakes").varint(19, 600);
        Enc juha = recipe(JUHA, "Juha", 100).str(9, "Boil.").str(20, "Serves 6").varint(18, 59)
            .msg(8, line("3 carrots", "carrots", "3", "", false))
            .msg(8, line("1 cup oil", "oil", "1 cup", "", false))
            .msg(8, line("2 tbsp oil", "oil", "2 tbsp", "for the top", false))
            .msg(8, line("1/3 Cup oil", "oil", "1/3 Cup", "", false))
            .msg(8, changed ? line("3 potatoes", "potatoes", "3", "", false) : line("2 eggs", "", "2", "", false))
            .msg(8, line("200 g", "", "200 g", "", false))
            .msg(8, line("1 carrot", "Carrots", "1", "čez noč", false));
        Enc ricet = recipe(RICET, "Ričet", 400).str(9, "Cook.").str(11, "../etc").str(13, "http://insecure.example/x.jpg").str(7, "not an address");
        Enc nameless = recipe("a1000000000000000000000000000005", " ", 50);
        Enc recipes = new Enc().num(1, 1).msg(3, golaz).msg(3, palacinke).msg(3, juha).msg(3, ricet).msg(3, nameless).msg(3, recipe(JUHA, "Duplicate", 1)).str(9, "recipe-data-id");
        Enc calendar = new Enc().str(1, "calendar")
            .msg(6, new Enc().str(1, "l-dinner").str(3, "calendar").str(4, "#FF8800").str(5, "Dinner").varint(6, 2))
            .msg(6, new Enc().str(1, "l-lunch").str(4, "#00AA55").str(5, "Lunch").varint(6, 1))
            .msg(6, new Enc().str(1, "l-brunch").str(4, "red").str(5, "Elevenses").varint(6, 5))
            .msg(4, event("e1", "2026-11-18", "Golaž", "", GOLAZ, "l-dinner", 1, 0))
            .msg(4, event("e2", "2026-11-18", "Eat out", "Pizza at Marco's", "", "l-dinner", 2, 0))
            .msg(4, event("e3", "2026-11-18", "Juha", "with bread", JUHA, "l-lunch", 1, 2))
            .msg(4, event("e4", "2026-11-19", "Gone", "a deleted recipe", GONE, "l-brunch", 1, 0))
            .msg(4, event("e5", "2026-11-19", "", "", "", "l-dinner", 1, 0))
            .msg(4, event("e6", "2026-11-18", "Palačinke", "", PALACINKE, "", 1, 1))
            .msg(4, event("e7", "2025-01-01", "Long ago", "", "", "l-dinner", 1, 0))
            .msg(4, event("e8", "garbage", "No date", "", "", "l-dinner", 1, 0))
            .msg(4, event("e9", "2026-11-18", "Ričet", "", RICET, "l-dinner", 0, 0.5));
        Enc lists = new Enc()
            .msg(1, new Enc().str(1, "list-old").num(2, 5).str(3, "Hardware").str(5, "u"))
            .msg(1, list(GROCERIES, "Groceries"))
            .msg(2, list(NAMELESS, " "))
            .msg(1, list("", "No id"))
            .str(3, "unmodified").str(5, "not there").str(5, NAMELESS).str(5, GROCERIES).msg(6, new Enc().str(1, GROCERIES));
        return new Enc().msg(1, lists).msg(3, recipes).msg(4, calendar).msg(5, new Enc().str(1, "this is not read")).bytes();
    }

    static final String GROCERIES = "b1000000000000000000000000000001";
    static final String NAMELESS = "b1000000000000000000000000000002";

    /** A shopping list with an item on it, which the plugin has no use for. */
    static Enc list(String id, String name) {
        return new Enc().str(1, id).str(3, name).msg(4, new Enc().str(1, "item").str(4, "milk"));
    }

    public static void main(String[] args) throws Exception {
        for (String flavor : new String[] {"ok", "expiring", "stale", "wrong", "locked", "web", "down", "limit", "garbage", "huge", "gate", "dead", "tiring", "both", "reading", "page", "nolists"}) start(flavor);
        try {
            settings();
            reading();
            quantities();
            probes();
            plans();
            lists();
            recipes();
            shopping();
            keeping();
            signIn();
            failures();
        } finally {
            for (HttpServer server : running) server.stop(0);
        }
        assert wrong.isEmpty() : wrong;
        System.out.println("AnyListTest passed");
    }

    static AnyListSource source(String flavor) {
        return new AnyListSource(servers.get(flavor), EMAIL, PASSWORD, new Http(), clock::get);
    }

    static void settings() {
        Map<String, Object> values = new HashMap<>();
        values.put("recipeApp", "AnyList");
        values.put("serverUrl", "http://ignored:1");
        values.put("accountEmail", " " + EMAIL + "\n");
        values.put("anyListPassword", "Bearer " + PASSWORD);
        values.put("markCooked", "Always");
        Settings settings = new Settings(values);
        // One cloud server, so a typed address means nothing, and a password is what was typed.
        assert settings.app == Settings.App.ANYLIST && AnyListSource.ADDRESS.equals(settings.serverUrl) && EMAIL.equals(settings.account);
        assert ("Bearer " + PASSWORD).equals(settings.password) && settings.problem() == null && settings.configured();
        // Spaces at its ends are the password's own, and a line break cannot be in a form.
        values.put("anyListPassword", " " + PASSWORD + " \n");
        assert (" " + PASSWORD + " ").equals(new Settings(values).password);
        values.put("anyListPassword", "Bearer " + PASSWORD);
        // Each app reads only its own secret. Switching from Tandoor leaves its token in the hidden field, and it is not sent to
        // AnyList as a password. Switching back leaves the password in its field, and it is not sent to the server as a token.
        values.put("apiToken", "tda_token");
        assert new Settings(values).password.equals("Bearer " + PASSWORD) && new Settings(values).apiToken.isEmpty();
        values.put("anyListPassword", "");
        assert new Settings(values).password.isEmpty() && !new Settings(values).configured() && new Settings(values).problem().contains("password");
        values.put("anyListPassword", PASSWORD);
        values.put("recipeApp", "Tandoor");
        values.put("serverUrl", "http://tandoor.example");
        Settings tandoor = new Settings(values);
        assert "tda_token".equals(tandoor.apiToken) && tandoor.password.isEmpty() && tandoor.configured();
        values.put("apiToken", "");
        assert !new Settings(values).configured() && new Settings(values).apiToken.isEmpty() && new Settings(values).password.isEmpty();
        values.put("recipeApp", "AnyList");
        values.put("apiToken", "");
        values.put("anyListPassword", "Bearer " + PASSWORD);
        // There is no cook log to record to.
        assert settings.markCooked == Settings.MarkCooked.NEVER;
        assert RecipeSource.of(settings, () -> 0L) instanceof AnyListSource;
        values.put("accountEmail", "");
        assert new Settings(values).problem().contains("account email") && !new Settings(values).configured();
        values.put("accountEmail", EMAIL);
        values.put("anyListPassword", "");
        assert new Settings(values).problem().contains("password") && !new Settings(values).configured();
        // Another account is another set of recipes.
        values.put("anyListPassword", PASSWORD);
        Settings same = new Settings(values);
        values.put("accountEmail", "drug@example.test");
        Settings other = new Settings(values);
        assert same.otherServer(other) && !same.sameServer(other);
        values.put("accountEmail", EMAIL);
        assert !same.otherServer(new Settings(values)) && same.sameServer(new Settings(values));
        // The account's email is read for AnyList only.
        values.put("recipeApp", "Mealie");
        values.put("serverUrl", "http://mealie.test");
        assert new Settings(values).account.isEmpty();
        Strings english = Strings.of("English", Settings.App.ANYLIST);
        assert "AnyList refused the email or password. Check both under Recipe server in the plugin settings.".equals(english.problemAuth) : english.problemAuth;
        assert english.notConfigured.contains("AnyList email and password") && "Newest".equals(english.recent) && "Open in AnyList".equals(english.openInApp);
        assert Strings.of("Français", Settings.App.ANYLIST).problemAuth.startsWith("AnyList a refusé l’adresse e-mail");
        assert Strings.of("Slovenščina", Settings.App.ANYLIST).openInApp.equals("Odpri v AnyListu");
        assert Strings.of("Deutsch", Settings.App.ANYLIST).openInApp.equals("In AnyList öffnen");
    }

    /** The answer, read: what the plugin has no use for is passed over, and a recipe with no name or a twin's id is not a recipe. */
    static void reading() {
        AnyListSource.Data data = AnyListSource.parse(account());
        assert data.recipes.size() == 4 && data.recipes.get(JUHA).name.equals("Juha") : data.recipes.keySet();
        assert data.labels.size() == 3 && data.events.size() == 9;
        AnyListSource.Stored golaz = data.recipes.get(GOLAZ);
        assert golaz.steps.size() == 3 && golaz.lines.size() == 7 && golaz.prepSeconds == 900 && golaz.cookSeconds == 7200 && golaz.created == 300;
        assert golaz.lines.get(0).heading && !golaz.lines.get(1).heading && "diced".equals(golaz.lines.get(1).note);
        // Empty is a valid answer: a new account.
        AnyListSource.Data empty = AnyListSource.parse(new byte[0]);
        assert empty.recipes.isEmpty() && empty.events.isEmpty();
        // Colors are RRGGBB, and nothing else is a color.
        assert AnyListSource.color("#FF8800") == 0xFFFF8800 && AnyListSource.color("00aa55") == 0xFF00AA55 && AnyListSource.color("red") == 0 && AnyListSource.color("") == 0;
        // Bytes that are no message fail whole, and a field of another kind than it is read for is read as empty.
        for (byte[] bad : new byte[][] {{(byte) 0x1A, (byte) 0x7F, 1}, {(byte) 0x80}, {0, 0}, {(byte) 0x1B}, "<html>".getBytes(StandardCharsets.UTF_8)}) {
            try {
                AnyListSource.parse(bad);
                assert false : Arrays.toString(bad);
            } catch (IllegalArgumentException expected) {
                // Fine.
            }
        }
        Enc changed = new Enc().msg(3, new Enc().msg(3, new Enc().varint(1, 5).str(3, "Juha").num(18, 3).str(20, "2")).msg(3, new Enc().str(1, "x").varint(3, 7).str(9, "step")));
        AnyListSource.Data other = AnyListSource.parse(changed.bytes());
        assert other.recipes.isEmpty();
    }

    /** What a quantity says: its amount, its unit, and when it says no amount to scale. */
    static void quantities() {
        double[] amount = new double[1];
        assert "cups".equals(AnyListSource.quantity("2 cups", amount)) && amount[0] == 2;
        assert "kg".equals(AnyListSource.quantity("1 1/2 kg", amount)) && amount[0] == 1.5;
        assert "cup".equals(AnyListSource.quantity("1/2 cup", amount)) && amount[0] == 0.5;
        assert "".equals(AnyListSource.quantity("¾", amount)) && amount[0] == 0.75;
        assert "cups".equals(AnyListSource.quantity("1½ cups", amount)) && amount[0] == 1.5;
        assert "tsp".equals(AnyListSource.quantity("1 ½ tsp", amount)) && amount[0] == 1.5;
        assert "g".equals(AnyListSource.quantity("1,5 g", amount)) && amount[0] == 1.5 && "ml".equals(AnyListSource.quantity("250.5 ml", amount)) && amount[0] == 250.5;
        assert "".equals(AnyListSource.quantity("3", amount)) && amount[0] == 3;
        // A range and words have nothing to scale, and a fraction with no denominator or an amount of nothing is no amount.
        for (String none : new String[] {"2-3 cloves", "2 to 3", "1 – 2 cups", "1 or 2", "to taste", "a pinch", "", "0 cups", "1/0 cup", "1 1/0 cup"}) assert AnyListSource.quantity(none, amount) == null : none;
        // Lines: an amount and a unit that scale, and words that stay beside the name.
        Recipe.Ingredient beef = AnyListSource.ingredient(new AnyListSource.Line("2 cups beef", "beef", "2 cups", "diced", false));
        assert beef.amount == 2 && "cups".equals(beef.unit) && "2 cups beef, diced".equals(beef.line(1, Language.ENGLISH)) && "4 cups beef, diced".equals(beef.line(2, Language.ENGLISH));
        Recipe.Ingredient garlic = AnyListSource.ingredient(new AnyListSource.Line("2-3 cloves garlic", "garlic", "2-3 cloves", "", false));
        assert !garlic.hasAmount() && "garlic, 2-3 cloves".equals(garlic.line(2, Language.ENGLISH)) : garlic.line(2, Language.ENGLISH);
        Recipe.Ingredient salt = AnyListSource.ingredient(new AnyListSource.Line("", "salt", "to taste", "fine", false));
        assert "salt, to taste, fine".equals(salt.line(1, Language.ENGLISH)) : salt.line(1, Language.ENGLISH);
        Recipe.Ingredient raw = AnyListSource.ingredient(new AnyListSource.Line("2 eggs", "", "2", "", false));
        assert raw.amount == 2 && "2 eggs".equals(raw.line(1, Language.ENGLISH)) : raw.line(1, Language.ENGLISH);
        Recipe.Ingredient heading = AnyListSource.ingredient(new AnyListSource.Line("Za omako", "", "", "", true));
        assert heading.header && "Za omako".equals(heading.food);
        assert AnyListSource.ingredient(new AnyListSource.Line("", "", "", "", false)) == null && AnyListSource.ingredient(new AnyListSource.Line("", "", "", "", true)) == null;
        // A quantity too long to be a unit is words.
        String long41 = "2 " + new String(new char[41]).replace('\0', 'x');
        Recipe.Ingredient odd = AnyListSource.ingredient(new AnyListSource.Line("", "tea", long41, "", false));
        assert !odd.hasAmount() && odd.note.equals(long41);
        // Servings: the first number, and the name it gives a serving, unless that is only the word servings.
        AnyListSource.Stored stored = new AnyListSource.Stored();
        for (Object[] row : new Object[][] {{"4", 4.0, ""}, {"4 servings", 4.0, ""}, {"Serves 6", 6.0, ""}, {"12 pancakes", 12.0, "pancakes"}, {"4-6", 4.0, ""}, {"2,5 l", 2.5, "l"},
            {"", 0.0, ""}, {"many", 0.0, ""}, {"0", 0.0, ""}, {"99999", 0.0, ""}}) {
            stored.servings = (String) row[0];
            assert AnyListSource.servings(stored) == (Double) row[1] : row[0];
            assert row[2].equals(AnyListSource.servingsText(stored.servings)) : row[0] + " " + AnyListSource.servingsText(stored.servings);
        }
        // Meals: the usual names count as the hours they are eaten.
        assert AnyListSource.slotOrder("Dinner", 2) == 18 * 60 && AnyListSource.slotOrder("Late Supper", 0) == 18 * 60 && AnyListSource.slotOrder("breakfast", 0) == 8 * 60;
        assert AnyListSource.slotOrder("Lunch", 1) == 12 * 60 && AnyListSource.slotOrder("Snacks", 3) == 21 * 60 && AnyListSource.slotOrder("Dessert", 3) == 19 * 60;
        assert AnyListSource.slotOrder("Elevenses", 5) == 24 * 60 + 6 && AnyListSource.slotOrder("", -1) == 24 * 60 + 1 && AnyListSource.slotOrder("x", 99999) == 24 * 60 + 1000;
    }

    static void probes() throws Exception {
        assert "Connected to AnyList, 4 recipes.".equals(source("ok").probe());
        assert new AnyListSource(servers.get("ok"), EMAIL, PASSWORD, new Http(), clock::get).planReach(TODAY).equals(LocalDate.MAX);
        for (String bad : new String[] {"", " "}) {
            try {
                new AnyListSource(servers.get("ok"), bad, PASSWORD, new Http(), clock::get).probe();
                assert false;
            } catch (RecipeSource.SourceException e) {
                assert e.kind == RecipeSource.SourceException.Kind.AUTH && e.getMessage().contains("email and password");
            }
        }
        try {
            new AnyListSource(servers.get("ok"), EMAIL, "", new Http(), clock::get).probe();
            assert false;
        } catch (RecipeSource.SourceException e) {
            assert e.kind == RecipeSource.SourceException.Kind.AUTH;
        }
    }

    static void plans() throws Exception {
        AnyListSource source = source("ok");
        List<RecipeSource.Planned> plan = source.mealPlan(TODAY, TODAY.plusDays(1));
        // Each day by its meals' hours: lunch, dinner in the order planned, and what has no label after them. The entry
        // with nothing in it, the one with no date, the one before and the one after are not in it.
        List<String> titles = new ArrayList<>();
        for (RecipeSource.Planned meal : plan) titles.add(meal.date + " " + meal.title);
        assert Arrays.asList("2026-11-18 Juha", "2026-11-18 Ričet", "2026-11-18 Golaž", "2026-11-18 Eat out", "2026-11-18 Palačinke", "2026-11-19 Gone").equals(titles) : titles;
        RecipeSource.Planned juha = plan.get(0);
        assert juha.recipeId.equals(JUHA) && "Lunch".equals(juha.slot) && juha.slotOrder == 12 * 60 && juha.color == 0xFF00AA55 && "with bread".equals(juha.note);
        // Planned for twice its recipe, which is for 6 servings, so 12.
        assert juha.servings == 12 && juha.minutes == 1 && juha.image.isEmpty();
        RecipeSource.Planned ricet = plan.get(1);
        // A recipe that says no servings counts as one, so half of it is half a serving, as with Mealie.
        assert ricet.servings == 0.5 && ricet.recipeId.equals(RICET) : ricet.servings;
        RecipeSource.Planned golaz = plan.get(2);
        assert golaz.recipeId.equals(GOLAZ) && golaz.color == 0xFFFF8800 && golaz.note.isEmpty() && golaz.servings == 0 && golaz.minutes == 135 : golaz.minutes;
        assert "https://photos.example/golaz.jpg".equals(golaz.image) && "Dinner".equals(golaz.slot);
        // A note is no recipe to cook, and says what it says.
        RecipeSource.Planned out = plan.get(3);
        assert out.recipeId == null && "Pizza at Marco's".equals(out.note) && out.minutes == 0 && out.image.isEmpty();
        // No label is no slot, and a recipe that is gone from the account stays as the note it was.
        assert plan.get(4).slot.isEmpty() && plan.get(4).recipeId.equals(PALACINKE);
        RecipeSource.Planned gone = plan.get(5);
        assert gone.recipeId == null && "a deleted recipe".equals(gone.note) && "Elevenses".equals(gone.slot) && gone.color == 0;
        // A range with only one day in it.
        assert source.mealPlan(TODAY.plusDays(1), TODAY.plusDays(1)).size() == 1 && source.mealPlan(TODAY.plusDays(5), TODAY.plusDays(6)).isEmpty();
        assert source.mealPlan(LocalDate.of(2025, 1, 1), LocalDate.of(2025, 1, 1)).get(0).title.equals("Long ago");
    }

    static void lists() throws Exception {
        AnyListSource source = source("ok");
        RecipeSource.Page all = source.recipes("", RecipeSource.Order.NAME, 1);
        List<String> names = new ArrayList<>();
        for (RecipeSource.Summary item : all.items) names.add(item.name);
        // By name without regard to accents: Palačinke sorts as Palacinke, after Juha and before Ričet.
        assert Arrays.asList("Golaž", "Juha", "Palačinke", "Ričet").equals(names) && all.total == 4 && !all.more : names;
        // The first photo it names over https, else AnyList's own address for a photo's id, and none for what is neither.
        assert "https://photos.example/golaz.jpg".equals(all.items.get(0).image);
        assert "https://photos.anylist.com/p-h_o1.jpg".equals(all.items.get(2).image) && all.items.get(1).image.isEmpty() && all.items.get(3).image.isEmpty();
        assert all.items.get(0).minutes == 135 && all.items.get(1).minutes == 1 && all.items.get(2).minutes == 10 && all.items.get(3).minutes == 0;
        // Newest first, by when each was added.
        RecipeSource.Page recent = source.recipes("", RecipeSource.Order.RECENT, 1);
        assert recent.items.get(0).name.equals("Ričet") && recent.items.get(3).name.equals("Juha") : recent.items.get(0).name;
        // Search folds case and accents, and every word must be in the name.
        assert source.recipes("ricet", RecipeSource.Order.NAME, 1).items.size() == 1 && source.recipes("PALACINKE", RecipeSource.Order.NAME, 1).total == 1;
        assert source.recipes("  juha   ", RecipeSource.Order.NAME, 1).total == 1 && source.recipes("golaz juha", RecipeSource.Order.NAME, 1).total == 0;
        assert source.recipes("nothing", RecipeSource.Order.NAME, 1).items.isEmpty() && !source.recipes("nothing", RecipeSource.Order.NAME, 1).more;
        // A page of 24, by its number, and one past the end is empty. Page 0 is the first.
        assert source.recipes("", RecipeSource.Order.NAME, 2).items.isEmpty() && source.recipes("", RecipeSource.Order.NAME, 0).items.size() == 4;
    }

    static void recipes() throws Exception {
        AnyListSource source = source("ok");
        Recipe golaz = source.recipe(GOLAZ);
        assert "Golaž".equals(golaz.name) && "Boljši drugi dan.".equals(golaz.description) && "https://blog.example/golaz".equals(golaz.sourceUrl) && golaz.webUrl.isEmpty();
        assert golaz.servings == 4 && golaz.servingsText.isEmpty() && golaz.workingMinutes == 135 && golaz.waitingMinutes == 0;
        // A blank step is none. The ingredients are the recipe's own list, a heading among them, and the one with nothing in it is none.
        assert golaz.steps.size() == 2 && "Simmer for 2 hours.".equals(golaz.steps.get(1).text) && golaz.steps.get(0).format == Recipe.Format.PLAIN && golaz.steps.get(1).seconds == 0;
        List<String> lines = new ArrayList<>();
        for (Recipe.Ingredient ingredient : golaz.ingredients()) lines.add(ingredient.line(1, Language.ENGLISH));
        assert Arrays.asList("Za golaž", "2 cups beef, diced", "1½ kg onion", "½ tsp paprika", "garlic, 2-3 cloves", "salt, to taste").equals(lines) : lines;
        assert golaz.ingredients().get(0).header && golaz.factor(8) == 2;
        // The servings it is for say what a serving is, when the recipe does, and an address that is no address is not a source.
        Recipe palacinke = source.recipe(PALACINKE);
        assert palacinke.servings == 12 && "pancakes".equals(palacinke.servingsText) && palacinke.workingMinutes == 10 && "https://photos.anylist.com/p-h_o1.jpg".equals(palacinke.image);
        assert source.recipe(RICET).sourceUrl.isEmpty() && source.recipe(RICET).image.isEmpty();
        assert source.recipe(" " + JUHA + " ").servings == 6 && source.recipe(JUHA).workingMinutes == 1;
        // A recipe AnyList does not have is gone. What was just read is not read again for it, but once that is a few seconds
        // old it is, since the recipe may have been added since, and a recipe that is gone does not bring the account every time.
        int before = requests.size();
        for (int i = 0; i < 3; i++) {
            try {
                source.recipe(GONE);
                assert false;
            } catch (RecipeSource.SourceException e) {
                assert e.kind == RecipeSource.SourceException.Kind.NOT_FOUND && e.getMessage().contains(GONE) : e.getMessage();
            }
        }
        assert requests.size() == before : requests.subList(before, requests.size());
        clock.addAndGet(11_000);
        for (int i = 0; i < 3; i++) {
            try {
                source.recipe(GONE);
                assert false;
            } catch (RecipeSource.SourceException e) {
                assert e.kind == RecipeSource.SourceException.Kind.NOT_FOUND;
            }
        }
        assert requests.size() == before + 1 : requests.subList(before, requests.size());
        try {
            source.recipe(null);
            assert false;
        } catch (RecipeSource.SourceException e) {
            assert e.kind == RecipeSource.SourceException.Kind.NOT_FOUND;
        }
        // Neither of these is written to AnyList.
        source.viewed(GOLAZ);
        try {
            source.cooked(GOLAZ, 4);
            assert false;
        } catch (RecipeSource.SourceException e) {
            assert e.kind == RecipeSource.SourceException.Kind.UNSUPPORTED;
        }
        assert source.imageHeaders("https://photos.anylist.com/x.jpg").isEmpty();
    }

    /** What went on a list, by the food that each line names, or by its own words. */
    static List<String> shop(AnyListSource source, String list, String recipe, double servings, List<Recipe.Ingredient> without) throws RecipeSource.SourceException {
        shopped.clear();
        added.clear();
        source.shop(list, recipe, servings, without, shopped::addAll);
        return said(shopped);
    }

    static List<String> said(List<Recipe.Ingredient> lines) {
        List<String> said = new ArrayList<>();
        for (Recipe.Ingredient line : lines) said.add(line.raw);
        return said;
    }

    /** What went the last time, also when it did not all go, and what the server was asked to add then. */
    static final List<Recipe.Ingredient> shopped = new ArrayList<>();
    static final List<String> added = Collections.synchronizedList(new ArrayList<String>());
    static final Set<String> ids = Collections.synchronizedSet(new HashSet<String>());
    /** How many items a server still takes before it asks for a pause. */
    static final java.util.concurrent.atomic.AtomicInteger mayAdd = new java.util.concurrent.atomic.AtomicInteger(1000);

    /** Each food goes on the chosen list as an item of its own, for the servings, and one by one. */
    static void shopping() throws Exception {
        final List<Recipe.Ingredient> none = Collections.emptyList();
        AnyListSource source = source("ok");
        // In the account's own order, and what that does not name comes last.
        List<RecipeSource.ShoppingList> lists = source.shoppingLists();
        assert lists.equals(Arrays.asList(new RecipeSource.ShoppingList(NAMELESS, ""), new RecipeSource.ShoppingList(GROCERIES, "Groceries"), new RecipeSource.ShoppingList("list-old", "Hardware"))) : lists.size();
        List<Recipe.Ingredient> juha = source.recipe(JUHA).ingredients();
        assert juha.size() == 7 && source.takes(juha.get(4)) && !source.takes(juha.get(5));

        // Lines of the same food are one item, amounts of one unit add up, and a line that names nothing to buy stays off.
        int before = requests.size();
        assert shop(source, GROCERIES, JUHA, 6, none).equals(Arrays.asList("3 carrots", "1 carrot", "1 cup oil", "2 tbsp oil", "1/3 Cup oil", "2 eggs")) : said(shopped);
        assert added.equals(Arrays.asList(GROCERIES + " carrots [4||4] (čez noč)", GROCERIES + " oil [||1⅓ cup, 2 tbsp] (for the top)", GROCERIES + " eggs [2||2] ()")) : added;
        assert requests.size() == before + 3 && requests.get(before).startsWith("POST /ok/data/shopping-lists/update access=A") : requests.subList(before, requests.size());
        // For the servings, with the amount and the unit apart where there is only one of each. What has no amount says so in words.
        assert shop(source, "list-old", GOLAZ, 6, none).size() == 5 && added.equals(Arrays.asList("list-old beef [3|cups|3 cups] (diced)", "list-old onion [2.25|kg|2¼ kg] ()",
            "list-old paprika [0.75|tsp|¾ tsp] ()", "list-old garlic [] (2-3 cloves)", "list-old salt [] (to taste)")) : added;
        // What is ticked off stays off, and of the oil only the rest goes.
        assert shop(source, GROCERIES, JUHA, 12, Arrays.asList(juha.get(0), juha.get(1), juha.get(3))).equals(Arrays.asList("2 tbsp oil", "2 eggs", "1 carrot")) : said(shopped);
        assert added.equals(Arrays.asList(GROCERIES + " oil [4|tbsp|4 tbsp] (for the top)", GROCERIES + " eggs [4||4] ()", GROCERIES + " Carrots [2||2] (čez noč)")) : added;
        before = requests.size();
        assert shop(source, GROCERIES, JUHA, 6, juha).isEmpty() && requests.size() == before;

        // AnyList asks for a pause halfway: what went is known, and only the rest goes with the next try.
        mayAdd.set(1);
        RecipeSource.SourceException pause = problem(() -> shop(source, GROCERIES, JUHA, 6, none));
        assert pause.kind == RecipeSource.SourceException.Kind.SERVER && pause.passing && said(shopped).equals(Arrays.asList("3 carrots", "1 carrot")) : pause.getMessage() + said(shopped);
        mayAdd.set(1000);
        assert shop(source, GROCERIES, JUHA, 6, new ArrayList<>(shopped)).equals(Arrays.asList("1 cup oil", "2 tbsp oil", "1/3 Cup oil", "2 eggs")) : said(shopped);

        // A list or a recipe that is gone. Nothing is sent for either.
        before = requests.size();
        assert problem(() -> shop(source, "gone", JUHA, 6, none)).kind == RecipeSource.SourceException.Kind.NOT_FOUND;
        assert problem(() -> shop(source, GROCERIES, GONE, 6, none)).kind == RecipeSource.SourceException.Kind.NOT_FOUND && requests.size() == before;

        // A token that has expired since is renewed, and the same item goes again. Who signed in is known from the sign-in.
        AnyListSource tiring = source("tiring");
        before = requests.size();
        assert shop(tiring, GROCERIES, JUHA, 6, none).size() == 6 && added.size() == 3 : added;
        assert requests.subList(before, requests.size()).equals(Arrays.asList("POST /tiring/auth/token", "POST /tiring/data/user-data/get access=A1", "POST /tiring/data/shopping-lists/update access=A1",
            "POST /tiring/auth/token/refresh", "POST /tiring/data/shopping-lists/update access=A2", "POST /tiring/data/shopping-lists/update access=A2", "POST /tiring/data/shopping-lists/update access=A2")) : requests.subList(before, requests.size());
        // An account that may only be read, and a page where AnyList's answer should be. Neither counts as gone on the list.
        RecipeSource.SourceException reading = problem(() -> shop(source("reading"), GROCERIES, JUHA, 6, none));
        assert reading.kind == RecipeSource.SourceException.Kind.SERVER && reading.getMessage().contains("refused to add to the shopping list (HTTP 403)") && shopped.isEmpty() : reading.getMessage();
        assert problem(() -> shop(source("page"), GROCERIES, JUHA, 6, none)).kind == RecipeSource.SourceException.Kind.NOT_API && shopped.isEmpty();

        // No list: none is made, and one that was made in AnyList since is found once what was kept is a few seconds old.
        AnyListSource bare = source("nolists");
        before = requests.size();
        assert bare.shoppingLists().isEmpty() && bare.shoppingLists().isEmpty() && requests.size() == before + 2;
        assert problem(() -> bare.newShoppingList("Shopping list")).kind == RecipeSource.SourceException.Kind.NOT_FOUND && requests.size() == before + 2;
        clock.addAndGet(11_000);
        assert bare.shoppingLists().size() == 3 && requests.size() == before + 3;

        // The ingredients go another way after the second item, so there is no third.
        added.clear();
        AnyListSource fresh = source("ok");
        fresh.shop(GROCERIES, JUHA, 6, none, went -> !went.isEmpty() && added.size() < 2);
        assert added.size() == 2 : added;
        // Somebody changes the recipe in AnyList. It goes as it was a few seconds ago at the most.
        changed = true;
        before = requests.size();
        clock.addAndGet(9_999);
        assert shop(fresh, GROCERIES, JUHA, 6, none).contains("2 eggs") && requests.size() == before + 3 : said(shopped);
        clock.addAndGet(1);
        assert shop(fresh, GROCERIES, JUHA, 6, none).contains("3 potatoes") && !said(shopped).contains("2 eggs") && requests.size() == before + 7 : said(shopped);
        changed = false;

        // AnyList takes its time with an item. Who wants a recipe that was kept does not wait for that.
        added.clear();
        asked = new CountDownLatch(1);
        answer = new CountDownLatch(1);
        Thread slow = new Thread(() -> quietly(() -> fresh.shop(GROCERIES, JUHA, 6, none, went -> false)));
        slow.start();
        assert asked.await(20, TimeUnit.SECONDS);
        assert fresh.recipe(GOLAZ).name.equals("Golaž") && added.isEmpty() : added;
        answer.countDown();
        slow.join();
        assert added.size() == 1 : added;

        // Two items are refused with the same token at once. It is renewed one time, for both.
        AnyListSource one = source("both");
        RecipeSource two = one.twin();
        one.recipe(JUHA);
        before = requests.size();
        asked = new CountDownLatch(2);
        answer = asked;
        added.clear();
        Thread other = new Thread(() -> quietly(() -> two.shop(GROCERIES, JUHA, 6, none, went -> false)));
        other.start();
        one.shop(GROCERIES, JUHA, 6, none, went -> false);
        other.join();
        asked = answer = null;
        List<String> made = new ArrayList<>(requests.subList(before, requests.size()));
        assert added.size() == 2 && made.size() == 5 && Collections.frequency(made, "POST /both/auth/token/refresh") == 1 && Collections.frequency(made, "POST /both/data/shopping-lists/update access=A2") == 2 : made;
    }

    /** While they are there, a server that is told of an item counts it down, and answers when the second is down too. */
    static volatile CountDownLatch asked;
    static volatile CountDownLatch answer;

    static void quietly(Attempt attempt) {
        try {
            attempt.run();
        } catch (Exception | Error e) {
            wrong.add("On a thread of its own: " + e);
        }
    }

    interface Attempt {
        void run() throws Exception;
    }

    static RecipeSource.SourceException problem(Attempt attempt) throws Exception {
        try {
            attempt.run();
        } catch (RecipeSource.SourceException e) {
            assert !e.getMessage().contains(PASSWORD) && !e.getMessage().contains("A1") : e.getMessage();
            return e;
        }
        throw new AssertionError("Nothing went wrong");
    }

    /** AnyList's place for a change to a shopping list: a form with one part, a message with one new item in it. */
    static void update(String flavor, HttpExchange exchange, byte[] body, String access) throws IOException {
        if (asked != null) {
            asked.countDown();
            try {
                answer.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException stopped) {
                throw new IOException(stopped);
            }
        }
        if (("tiring".equals(flavor) || "both".equals(flavor)) && "A1".equals(access) || access.isEmpty()) {
            reply(exchange, 401, "application/json", "{\"error\":\"token\"}");
            return;
        }
        if ("reading".equals(flavor)) {
            reply(exchange, 403, "text/plain", "no");
            return;
        }
        if ("page".equals(flavor)) {
            reply(exchange, 200, "text/html", "<html>Sign in to the network</html>");
            return;
        }
        if (mayAdd.getAndDecrement() <= 0) {
            reply(exchange, 429, "text/plain", "slow down");
            return;
        }
        String type = exchange.getRequestHeaders().getFirst("Content-Type");
        String boundary = type == null ? "" : type.replace("multipart/form-data; boundary=", "");
        String form = new String(body, StandardCharsets.ISO_8859_1);
        String head = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"operations\"\r\nContent-Type: application/octet-stream\r\n\r\n";
        String tail = "\r\n--" + boundary + "--\r\n";
        if (boundary.length() < 20 || !form.startsWith(head) || !form.endsWith(tail)) {
            wrong.add("Not a form with the operations: " + type + " " + form);
            return;
        }
        Proto operations = new Proto(form.substring(head.length(), form.length() - tail.length()).getBytes(StandardCharsets.ISO_8859_1));
        for (int count = 1; operations.next(); count++) {
            if (operations.field != 1 || count > 1) wrong.add("More than one operation");
            String handler = "", user = "", list = "", item = "", said = "";
            for (Proto operation = operations.message(); operation.next(); ) {
                switch (operation.field) {
                    case 1:
                        for (Proto about = operation.message(); about.next(); ) {
                            if (about.field == 1) made(about.string());
                            else if (about.field == 2) handler = about.string();
                            else if (about.field == 3) user = about.string();
                            else wrong.add("Metadata " + about.field);
                        }
                        break;
                    case 2: list = operation.string(); break;
                    case 3: made(item = operation.string()); break;
                    case 6: said = item(operation.message(), list, item, user); break;
                    default: wrong.add("Operation " + operation.field);
                }
            }
            if (!handler.equals("add-shopping-list-item") || !user.equals("u")) wrong.add("By " + user + " for " + handler);
            added.add(list + " " + said);
        }
        reply(exchange, 200, "application/x-protobuf", new Enc().msg(1, new Enc().str(1, "list").num(2, 1)).str(3, "operation").bytes());
    }

    /** The new item, which says the same of itself as the operation says of it. */
    static String item(Proto message, String list, String id, String user) {
        String name = "", details = "", quantity = "";
        int same = 0;
        while (message.next()) {
            switch (message.field) {
                case 1: if (message.string().equals(id)) same++; break;
                case 3: if (message.string().equals(list)) same++; break;
                case 4: name = message.string(); break;
                case 5: details = message.string(); break;
                case 12: if (message.string().equals(user)) same++; break;
                case 21:
                    String[] parts = {"", "", ""};
                    for (Proto much = message.message(); much.next(); ) parts[much.field - 1] = much.string();
                    quantity = String.join("|", parts);
                    if (parts[2].isEmpty()) wrong.add("A quantity without its words: " + name);
                    break;
                default: wrong.add("Item " + message.field);
            }
        }
        if (same != 3 || name.isEmpty()) wrong.add("Not the same item, list or user: " + name);
        return name + " [" + quantity + "] (" + details + ")";
    }

    /** An id the client made: as long as AnyList's own, and never the same twice. */
    static void made(String id) {
        if (!id.matches("[0-9a-f]{32}") || !ids.add(id)) wrong.add("An id: " + id);
    }

    /** Opening a recipe, a search and the plan share one answer for a minute, and it is asked for again after that. */
    static void keeping() throws Exception {
        AnyListSource source = source("ok");
        int before = requests.size();
        source.recipes("", RecipeSource.Order.NAME, 1);
        source.recipe(GOLAZ);
        source.mealPlan(TODAY, TODAY);
        source.recipes("juha", RecipeSource.Order.RECENT, 1);
        List<String> made = new ArrayList<>(requests.subList(before, requests.size()));
        assert made.size() == 2 && made.get(0).equals("POST /ok/auth/token") && made.get(1).startsWith("POST /ok/data/user-data/get") : made;
        clock.addAndGet(59_000);
        source.recipes("", RecipeSource.Order.NAME, 1);
        assert requests.size() == before + 2;
        clock.addAndGet(2_000);
        source.recipes("", RecipeSource.Order.NAME, 1);
        // The token still serves, so there is no second sign-in.
        assert requests.size() == before + 3 && requests.get(before + 2).startsWith("POST /ok/data/user-data/get") : requests.subList(before, requests.size());
        // Testing the connection never takes what was kept.
        source.probe();
        assert requests.size() == before + 4;
    }

    /** A token that has expired is refreshed, a refresh that is refused signs in again, and a wrong password is said so. */
    static void signIn() throws Exception {
        AnyListSource expiring = source("expiring");
        int before = requests.size();
        assert expiring.recipes("", RecipeSource.Order.NAME, 1).total == 4;
        List<String> made = new ArrayList<>(requests.subList(before, requests.size()));
        assert made.size() == 4 && made.get(0).equals("POST /expiring/auth/token") && made.get(1).equals("POST /expiring/data/user-data/get access=A1")
            && made.get(2).equals("POST /expiring/auth/token/refresh") && made.get(3).equals("POST /expiring/data/user-data/get access=A2") : made;
        before = requests.size();
        AnyListSource stale = source("stale");
        assert stale.recipes("", RecipeSource.Order.NAME, 1).total == 4;
        made = new ArrayList<>(requests.subList(before, requests.size()));
        assert made.size() == 5 && made.get(2).equals("POST /stale/auth/token/refresh") && made.get(3).equals("POST /stale/auth/token") && made.get(4).endsWith("access=A3") : made;
        try {
            source("wrong").recipes("", RecipeSource.Order.NAME, 1);
            assert false;
        } catch (RecipeSource.SourceException e) {
            assert e.kind == RecipeSource.SourceException.Kind.AUTH && e.getMessage().contains("email or password") && !e.getMessage().contains(PASSWORD) : e.getMessage();
        }
        // A password AnyList refused is not tried again for ten minutes, by a poll of the plan or of the list. Test connection, which
        // somebody pressed, tries at once.
        AnyListSource refused = source("wrong");
        before = requests.size();
        for (int i = 0; i < 3; i++) {
            try {
                refused.mealPlan(TODAY, TODAY);
                assert false;
            } catch (RecipeSource.SourceException e) {
                assert e.kind == RecipeSource.SourceException.Kind.AUTH;
            }
        }
        assert requests.size() == before + 1 : requests.subList(before, requests.size());
        clock.addAndGet(10 * 60_000L + 1);
        try {
            refused.mealPlan(TODAY, TODAY);
            assert false;
        } catch (RecipeSource.SourceException e) {
            assert e.kind == RecipeSource.SourceException.Kind.AUTH;
        }
        assert requests.size() == before + 2;
        try {
            refused.probe();
            assert false;
        } catch (RecipeSource.SourceException e) {
            assert e.kind == RecipeSource.SourceException.Kind.AUTH;
        }
        assert requests.size() == before + 3;
        // Test connection asks through a twin, which shares what the source in use has learned: its refusal is the source's
        // too, so the pages and the test never disagree about the password.
        before = requests.size();
        try {
            refused.twin().probe();
            assert false;
        } catch (RecipeSource.SourceException e) {
            assert e.kind == RecipeSource.SourceException.Kind.AUTH;
        }
        assert requests.size() == before + 1;
        try {
            refused.mealPlan(TODAY, TODAY);
            assert false;
        } catch (RecipeSource.SourceException e) {
            assert e.kind == RecipeSource.SourceException.Kind.AUTH;
        }
        assert requests.size() == before + 1 : requests.subList(before, requests.size());
        // And what the twin reads, the source in use does not read again.
        AnyListSource reading = source("ok");
        reading.mealPlan(TODAY, TODAY);
        before = requests.size();
        RecipeSource twin = reading.twin();
        assert twin instanceof AnyListSource && twin != reading;
        twin.mealPlan(TODAY, TODAY);
        reading.mealPlan(TODAY, TODAY);
        assert requests.size() == before : requests.subList(before, requests.size());
    }

    static void failures() throws Exception {
        expect("web", RecipeSource.SourceException.Kind.NOT_API, false);
        expect("down", RecipeSource.SourceException.Kind.SERVER, true);
        // Signed in, and still refused the data: that is not the password, and is not said to be.
        try {
            source("locked").probe();
            assert false;
        } catch (RecipeSource.SourceException e) {
            assert e.kind == RecipeSource.SourceException.Kind.SERVER && !e.passing && e.getMessage().contains("signed in") && !e.getMessage().contains("password") : e.getMessage();
        }
        expect("limit", RecipeSource.SourceException.Kind.SERVER, true);
        expect("garbage", RecipeSource.SourceException.Kind.PARSE, false);
        expect("gate", RecipeSource.SourceException.Kind.NOT_API, false);
        expect("dead", RecipeSource.SourceException.Kind.NETWORK, false);
        // An account larger than the plugin reads, says so, and not that something is broken.
        try {
            source("huge").recipes("", RecipeSource.Order.NAME, 1);
            assert false;
        } catch (RecipeSource.SourceException e) {
            assert e.kind == RecipeSource.SourceException.Kind.PARSE && e.getMessage().contains("larger") : e.getMessage();
        }
        // A broken answer is not kept, and the next call asks again.
        AnyListSource source = source("garbage");
        int before = requests.size();
        for (int i = 0; i < 2; i++) {
            try {
                source.recipes("", RecipeSource.Order.NAME, 1);
                assert false;
            } catch (RecipeSource.SourceException e) {
                assert e.kind == RecipeSource.SourceException.Kind.PARSE;
            }
        }
        assert requests.size() == before + 3 : requests.subList(before, requests.size());
        // A source that is told to stop leaves nothing open.
        source.cancel();
    }

    static void expect(String flavor, RecipeSource.SourceException.Kind kind, boolean passing) throws Exception {
        try {
            source(flavor).probe();
            assert false : flavor;
        } catch (RecipeSource.SourceException e) {
            assert e.kind == kind && e.passing == passing && !e.getMessage().contains(PASSWORD) : flavor + " " + e.kind + " " + e.getMessage();
        }
    }

    // The servers.

    static void start(String flavor) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        final int[] data = {0};
        final int[] tokens = {0};
        server.createContext("/" + flavor + "/", exchange -> {
            try {
                handle(flavor, exchange, data, tokens);
            } catch (RuntimeException e) {
                wrong.add(flavor + ": " + e);
                exchange.sendResponseHeaders(500, -1);
            } finally {
                exchange.close();
            }
        });
        if ("both".equals(flavor)) server.setExecutor(Executors.newCachedThreadPool(task -> {
            Thread thread = new Thread(task);
            thread.setDaemon(true);
            return thread;
        }));
        server.start();
        running.add(server);
        servers.put(flavor, "http://127.0.0.1:" + server.getAddress().getPort() + "/" + flavor);
        // A server that is not there: the port is known, and nothing listens on it.
        if ("dead".equals(flavor)) server.stop(0);
    }

    static void handle(String flavor, HttpExchange exchange, int[] data, int[] tokens) throws IOException {
        String path = exchange.getRequestURI().getPath().substring(flavor.length() + 1);
        String method = exchange.getRequestMethod();
        String access = auth(exchange.getRequestHeaders().getFirst("Authorization"));
        requests.add(method + " /" + flavor + path + (access.isEmpty() ? "" : " access=" + access));
        byte[] body = read(exchange.getRequestBody());
        if (!"POST".equals(method)) wrong.add("Not a POST: " + method + " " + path);
        if (!"3".equals(exchange.getRequestHeaders().getFirst("X-AnyLeaf-API-Version"))) wrong.add("No API version: " + path);
        if ("gate".equals(flavor)) {
            // Another server that sends the client somewhere else, which a client with a token must not follow.
            exchange.getResponseHeaders().add("Location", "http://127.0.0.2:1/steal");
            exchange.sendResponseHeaders(302, -1);
            return;
        }
        if ("/auth/token".equals(path)) {
            Map<String, String> form = form(exchange.getRequestHeaders().getFirst("Content-Type"), body);
            if (!access.isEmpty()) wrong.add("A sign-in with a token: " + flavor);
            if (!EMAIL.equals(form.get("email")) || "wrong".equals(flavor) || !PASSWORD.equals(form.get("password"))) {
                reply(exchange, 401, "application/json", "{\"error\":\"bad\"}");
                return;
            }
            tokens[0]++;
            // The first sign-in's token is the one that expires. A later one is a new token.
            String name = "A" + (flavor.equals("stale") ? (tokens[0] == 1 ? 1 : 3) : tokens[0] == 1 ? 1 : 2);
            reply(exchange, 200, "application/json", "{\"access_token\":\"" + name + "\",\"refresh_token\":\"R" + tokens[0] + "\",\"user_id\":\"u\"}");
            return;
        }
        if ("/auth/token/refresh".equals(path)) {
            Map<String, String> form = form(exchange.getRequestHeaders().getFirst("Content-Type"), body);
            if ("stale".equals(flavor) || !"R1".equals(form.get("refresh_token"))) {
                reply(exchange, 401, "application/json", "{\"error\":\"expired\"}");
                return;
            }
            reply(exchange, 200, "application/json", "{\"access_token\":\"A2\",\"refresh_token\":\"R2\"}");
            return;
        }
        if (exchange.getRequestHeaders().getFirst("X-AnyLeaf-Client-Identifier") == null) wrong.add("No client id: " + flavor);
        if ("/data/shopping-lists/update".equals(path)) {
            update(flavor, exchange, body, access);
            return;
        }
        if (!"/data/user-data/get".equals(path)) {
            reply(exchange, 404, "text/plain", "none");
            return;
        }
        if (body.length != 0) wrong.add("A body with the data request: " + body.length);
        data[0]++;
        if ("locked".equals(flavor)) {
            reply(exchange, 401, "application/json", "{\"error\":\"token\"}");
            return;
        }
        // The first token ends after its first use, wherever there is a later one.
        boolean expires = "expiring".equals(flavor) || "stale".equals(flavor);
        if (access.isEmpty() || (expires && "A1".equals(access)) || (!expires && !access.startsWith("A"))) {
            reply(exchange, 401, "application/json", "{\"error\":\"token\"}");
            return;
        }
        switch (flavor) {
            case "web": reply(exchange, 200, "text/html", "<html><body>Sign in to the network</body></html>"); return;
            case "down": reply(exchange, 503, "text/plain", "Service unavailable"); return;
            case "limit": reply(exchange, 429, "text/plain", "slow down"); return;
            case "garbage": reply(exchange, 200, "application/x-protobuf", new byte[] {0x1A, 0x7F, 1, 2, 3}); return;
            case "huge":
                exchange.getResponseHeaders().add("Content-Type", "application/x-protobuf");
                exchange.sendResponseHeaders(200, 25L * 1024 * 1024);
                byte[] chunk = new byte[64 * 1024];
                try {
                    for (int sent = 0; sent < 25 * 1024 * 1024; sent += chunk.length) exchange.getResponseBody().write(chunk);
                } catch (IOException clientLeft) {
                    // It has read what it takes.
                }
                return;
            case "nolists":
                if (data[0] == 1) {
                    reply(exchange, 200, "application/x-protobuf", new Enc().msg(1, new Enc().str(5, "gone")).bytes());
                    return;
                }
                // There are some now.
            default: reply(exchange, 200, "application/x-protobuf", account());
        }
    }

    static String auth(String header) {
        return header != null && header.startsWith("Bearer ") ? header.substring(7) : "";
    }

    /** A multipart form's fields, by name. The test's reading of the body is as plain as the client's writing of it. */
    static Map<String, String> form(String type, byte[] body) {
        Map<String, String> fields = new HashMap<>();
        if (type == null || !type.startsWith("multipart/form-data; boundary=")) {
            wrong.add("Not multipart: " + type);
            return fields;
        }
        String boundary = "--" + type.substring("multipart/form-data; boundary=".length());
        for (String part : new String(body, StandardCharsets.UTF_8).split(java.util.regex.Pattern.quote(boundary))) {
            java.util.regex.Matcher field = java.util.regex.Pattern.compile("^\r\nContent-Disposition: form-data; name=\"(\\w+)\"\r\n\r\n(.*)\r\n$", java.util.regex.Pattern.DOTALL).matcher(part);
            if (field.matches()) fields.put(field.group(1), field.group(2));
        }
        return fields;
    }

    static byte[] read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        return out.toByteArray();
    }

    static void reply(HttpExchange exchange, int status, String type, String text) throws IOException {
        reply(exchange, status, type, text.getBytes(StandardCharsets.UTF_8));
    }

    static void reply(HttpExchange exchange, int status, String type, byte[] body) throws IOException {
        exchange.getResponseHeaders().add("Content-Type", type);
        exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
        if (body.length > 0) exchange.getResponseBody().write(body);
    }
}

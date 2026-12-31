// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLDecoder;
import java.net.URLStreamHandler;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;

/**
 * MealieSource against local servers, each at the root of its own port as Mealie must be, that answer the way Mealie
 * v3.31, v3.0 and v2.3 do, the way v2.2 and a nightly build name themselves, and the way things in front of Mealie or
 * at its address answer. Where the versions differ: step times (durationSeconds) and seconds for the recipe's times
 * from 3.30 and 3.29, a meal planned at a multiple of its recipe (recipeScale) from 3.29, meals for a whole week from
 * 3.30, the snack, drink and dessert types from 3.7, last made for each household and field names in camelCase to
 * order by from 2.5, lines kept as text only (settings.disableAmount) until 3.1, and a filter that a cookbook with none
 * of its own makes Mealie drop, at least until 3.0. The v2.2 server also knows no last made to order by, so every
 * fallback is tried. The names server has recipes enough to look through by name, the plain one takes no filter on the
 * names, and the walled one has a firewall in front of it that lets none through. A recipe goes on a shopping list at a
 * place of its own for several at once, which v2.3 does not have, and only v3.31 leaves out by itself what is on hand.
 * The answers follow Mealie's OpenAPI description, documentation and release notes, and how it was seen to answer;
 * nothing of Mealie's own code is in here.
 *
 * The JDK's HttpURLConnection refuses PATCH, which Android's sends, so http goes through Wire here, a plain HTTP/1.1
 * connection of the test's own that sends any method as it is. The servers see the method that went on the wire.
 */
public final class MealieTest {
    static final String TOKEN = "eyJhbGciOiJIUzI1NiJ9.kuhinja.podpis";
    static final String GOLAZ = "1f0e2d3c-4b5a-4968-8776-a5b4c3d2e1f0";
    static final String RICET = "2a1b0c9d-8e7f-4a6b-9c5d-4e3f2a1b0c9d";
    static final String JUHA = "3b2c1d0e-9f8a-4b7c-8d6e-5f4a3b2c1d0e";
    static final String PALACINKE = "5d4e3f2a-1b0c-4d9e-8f7a-6b5c4d3e2f1a";
    static final String POTICA = "7a6b5c4d-3e2f-4a1b-9c8d-0e1f2a3b4c5d";
    static final String REZINE = "8b7c6d5e-4f3a-4b2c-8d1e-0f9a8b7c6d5e";
    static final String TEZKA = "9c8d7e6f-5a4b-4c3d-9e2f-1a0b9c8d7e6f";
    static final String LAZANJA = "ad9e8f70-6b5c-4d4e-8f3a-2b1c0d9e8f70";
    static final String MISSING = "4c3d2e1f-0a9b-4c8d-9e7f-6a5b4c3d2e1f";
    /** The household's two shopping lists, the newest first, and the one made while it is tested. The second has no name. */
    static final String MARKET = "e1a2b3c4-d5e6-4f70-8192-a3b4c5d6e7f8";
    static final String SHOP = "e2b3c4d5-e6f7-4081-92a3-b4c5d6e7f809";
    static final String MADE = "e3c4d5e6-f708-4192-a3b4-c5d6e7f8091a";
    /** A cookbook with Golaž and Ričet, one with a few quick recipes, and one with no filter, which holds every recipe. */
    static final String SUNDAY = "c1a2b3c4-d5e6-4f70-8192-a3b4c5d6e7f8";
    static final String QUICK = "c2b3c4d5-e6f7-4081-92a3-b4c5d6e7f809";
    static final String EVERYTHING = "c3c4d5e6-f708-4192-a3b4-c5d6e7f8091a";
    static final String FAMILY = "5d4c3b2a-1908-4f7e-8d6c-5b4a39281706";
    /** A Wednesday. */
    static final LocalDate TODAY = LocalDate.of(2026, 11, 18);
    static final Clock NOW = Clock.fixed(Instant.parse("2026-11-18T19:30:00Z"), ZoneOffset.UTC);
    static final List<String> requests = Collections.synchronizedList(new ArrayList<String>());
    /** What a server saw that Mealie would refuse or that must never be sent. */
    static final List<String> wrong = Collections.synchronizedList(new ArrayList<String>());
    /** Each server's address by what it answers like. */
    static final Map<String, String> servers = new LinkedHashMap<>();
    /** When each recipe was last made, on each server, by flavor and slug. */
    static final Map<String, String> made = new HashMap<>();
    /** What went on a shopping list, as the amount and the food or the words of each line. */
    static final List<String> bought = Collections.synchronizedList(new ArrayList<String>());
    /** Which request with a filter from now on goes wrong, or none at zero, and with what status. */
    static volatile int shaking;
    static volatile int shakes = 500;
    /** Whether the firewall lets nothing through, with a filter or without. */
    static volatile boolean shutOut;
    /** Whether every list of recipes goes wrong, with a filter or without. */
    static volatile boolean listless;
    /** Something that happens while the next list with a filter is on its way. */
    static volatile Runnable meanwhile;
    /** Whether a server cannot say whose the token is just now. */
    static volatile boolean selfless;
    /** Golaž's picture key, which a new picture changes. */
    static volatile String golazPicture = "Xy12";
    static final List<HttpServer> running = new ArrayList<>();

    public static void main(String[] args) throws Exception {
        URL.setURLStreamHandlerFactory(protocol -> "http".equals(protocol) ? new URLStreamHandler() {
            @Override protected URLConnection openConnection(URL url) {
                // What follows a # is the plugin's own and never goes on, also not to a proxy.
                if (url.getRef() != null) wrong.add("A fragment to the connection " + url);
                return new Wire(url);
            }
        } : null);
        for (String flavor : new String[] {"v3.31", "v3.0", "v2.3", "v2.2", "nightly", "proxy", "web", "gate", "broken", "failing", "strict", "refusing", "revoked", "echo",
            "readonly", "noslug", "renamed", "vanishing", "names", "plain", "walled", "alone", "long", "lapsed"}) {
            start(flavor);
        }
        try {
            settings();
            words();
            probes();
            plans();
            lists();
            searches();
            cookbooks();
            recipes();
            older();
            pictures();
            stepPictures();
            cooked();
            shopping();
            failures();
        } finally {
            for (HttpServer server : running) server.stop(0);
        }
        assert wrong.isEmpty() : wrong;
        System.out.println("MealieTest passed");
    }

    static MealieSource source(String flavor) {
        return new MealieSource(servers.get(flavor), TOKEN, new Http(), NOW);
    }

    static void settings() {
        assert "http://h:9000".equals(MealieSource.normalize(" http://h:9000/api/ ")) && "http://h:9000/mealie".equals(MealieSource.normalize("http://h:9000/mealie/API"));
        assert "http://api".equals(MealieSource.normalize("http://api/")) && "".equals(MealieSource.normalize(null));
        assert "http://h:9000".equals(MealieSource.root("http://h:9000/mealie")) && "home.example".equals(MealieSource.root("home.example"));
        Map<String, Object> values = new HashMap<>();
        values.put("recipeApp", "Mealie");
        values.put("serverUrl", "https://home.example/mealie/api/");
        values.put("apiToken", " Bearer " + TOKEN + "\n");
        values.put("markCooked", "Always");
        Settings mealie = new Settings(values);
        // The path stays in the setting, so the source can say it left it out.
        assert mealie.app == Settings.App.MEALIE && "https://home.example/mealie".equals(mealie.serverUrl) && TOKEN.equals(mealie.apiToken) : mealie.serverUrl;
        // Mealie records meals, so the setting holds.
        assert mealie.markCooked == Settings.MarkCooked.ALWAYS && mealie.problem() == null;
        assert RecipeSource.of(mealie, () -> 0L) instanceof MealieSource;
        values.put("apiToken", "");
        assert new Settings(values).problem().contains("in Mealie under your profile > API Tokens");
        values.put("apiToken", TOKEN);
        values.put("recipeApp", "Norish");
        Settings norish = new Settings(values);
        assert norish.otherServer(mealie) && norish.markCooked == Settings.MarkCooked.NEVER;
        // The types have the hours they are usually eaten at, a side right after dinner and a drink after the day's meals.
        assert MealieSource.slotOrder("breakfast") == 8 * 60 && MealieSource.slotOrder("lunch") == 12 * 60 && MealieSource.slotOrder("dinner") == 18 * 60;
        assert MealieSource.slotOrder("side") == 18 * 60 + 1 && MealieSource.slotOrder("dessert") == 19 * 60 && MealieSource.slotOrder("snack") == 21 * 60;
        assert MealieSource.slotOrder("drink") == 24 * 60 && MealieSource.slotOrder("brunch") == 24 * 60 + 1;
        assert new MealieSource("http://h", TOKEN, new Http()).planReach(TODAY).equals(LocalDate.MAX);
        // Versions: 2.3 and newer, and a nightly build, which says no number.
        for (String old : new String[] {"v2.2.0", "v1.12.0", "v0.5.6", "2.2.1"}) assert MealieSource.older(old) : old;
        for (String fine : new String[] {"v2.3.0", "v2.8.0", "v3.0.2", "v3.31.0", "v10.0.0", "nightly", "", "v3.31.0-rc1"}) assert !MealieSource.older(fine) : fine;
        // Times written as words, before 3.29 sent their seconds, days too.
        assert MealieSource.seconds("1 hour 30 minutes") == 5400 && MealieSource.seconds("45 min") == 2700 && MealieSource.seconds("2½ hours") == 9000;
        assert MealieSource.seconds("PT20M") == 1200 && MealieSource.seconds("P1DT2H") == 26 * 3600 && MealieSource.seconds("20") == 1200;
        assert MealieSource.seconds("1 day 2 hours") == 26 * 3600 && MealieSource.seconds("2 dni") == 2 * 24 * 3600 && MealieSource.seconds("1d 2h") == 26 * 3600;
        assert MealieSource.seconds("1 Tag und 30 Minuten") == 24 * 3600 + 1800 && MealieSource.seconds("2 dl") == 0;
        assert MealieSource.seconds("") == 0 && MealieSource.seconds("quick") == 0 && MealieSource.seconds("1 ura in pol") == 5400 && MealieSource.seconds("P") == 0;
        assert MealieSource.minutes(1200, "1 hour") == 20 && MealieSource.minutes(null, "1 hour") == 60 && MealieSource.minutes(0, null) == 0 && MealieSource.minutes(20, "") == 1;
        // A range is its lower end and not the sum of both, a limit is all the recipe says, and words count as numbers do.
        assert MealieSource.seconds("45 minutes to 1 hour") == 2700 && MealieSource.seconds("30 min - 1 h") == 1800 && MealieSource.seconds("between 1 and 2 hours") == 3600;
        assert MealieSource.seconds("up to 1 hour") == 3600 && MealieSource.seconds("največ 30 minut") == 1800 && MealieSource.seconds("30 minutes max") == 1800;
        assert MealieSource.seconds("an hour and 20 minutes") == 4800 && MealieSource.seconds("two hours") == 7200 && MealieSource.seconds("1 day, up to 2 hours") == 26 * 3600;
        assert MealieSource.seconds("20 minutes, up to 1 hour") == 1200 && MealieSource.seconds("uro in pol") == 5400 && MealieSource.seconds("1 hour to 30 minutes") == 1800;
        // Last made, with an offset or without one, which is UTC.
        assert Instant.parse("2026-11-17T18:00:00Z").equals(MealieSource.instant("2026-11-17T18:00:00"));
        assert Instant.parse("2026-11-17T17:00:00Z").equals(MealieSource.instant("2026-11-17T18:00:00+01:00")) && MealieSource.instant(null) == null;
        assert Instant.parse("2026-11-17T00:00:00Z").equals(MealieSource.instant("2026-11-17")) && MealieSource.instant("soon") == null;
        // An error's detail: words, an object's message, or what a request got wrong.
        assert "Could not validate credentials".equals(MealieSource.detail("{\"detail\":\"Could not validate credentials\"}"));
        assert "No Entry Found".equals(MealieSource.detail("{\"detail\":{\"message\":\"No Entry Found\",\"error\":true,\"exception\":null}}"));
        assert "start_date: Input should be a valid date; perPage: required".equals(MealieSource.detail(
            "{\"detail\":[{\"loc\":[\"query\",\"start_date\"],\"msg\":\"Input should be a valid date\",\"type\":\"date_from_datetime_parsing\"},{\"msg\":\"required\",\"loc\":[\"perPage\"]}]}"));
        assert "".equals(MealieSource.detail("<html></html>")) && "".equals(MealieSource.detail("{}"));
    }

    static void words() {
        Strings english = Strings.of("English", Settings.App.MEALIE);
        Strings slovenian = Strings.of("Slovenščina", Settings.App.MEALIE);
        Strings german = Strings.of("Deutsch", Settings.App.MEALIE);
        assert "Open in Mealie".equals(english.openInApp) && "Recently made".equals(english.recent) && "Prep and cook".equals(english.prep);
        assert "Odpri v Mealieju".equals(slovenian.openInApp) && "Nedavno skuhani".equals(slovenian.recent) && "Zabeleži v Mealieju kot skuhano".equals(slovenian.logCooked);
        assert "In Mealie öffnen".equals(german.openInApp) && "Zuletzt gekocht".equals(german.recent) && "Vorbereitung und Kochen".equals(german.prep);
        assert german.language == Language.GERMAN && german.decimalComma && "Abendessen".equals(german.slot("dinner"));
        assert "Mealie hat den API-Token abgelehnt. Erstelle unter deinem Profil > API-Tokens einen neuen.".equals(german.problemAuth);
        assert english.problemAuth.equals("Mealie refused the API token. Create a new one under your profile > API Tokens.") : english.problemAuth;
        assert slovenian.problemNotApi.equals("Ta naslov ne vodi do Mealiejevega API-ja. Morda je pred njim prijavna stran.") : slovenian.problemNotApi;
        // Mealie's tokens have no scopes, so a refused record is about the user's rights.
        assert "Mealie does not let the token's user change this recipe, so it cannot record the meal.".equals(english.problemReadOnly) : english.problemReadOnly;
        assert "Mealie uporabniku tega žetona ne dovoli spreminjati recepta, zato obroka ne more zabeležiti.".equals(slovenian.problemReadOnly) : slovenian.problemReadOnly;
        assert "The API token can only read, so Tandoor cannot record this.".equals(Strings.of("English", Settings.App.TANDOOR).problemReadOnly);
        assert "Ključ API je samo za branje, zato Norish tega ne more zabeležiti.".equals(Strings.of("Slovenščina", Settings.App.NORISH).problemReadOnly);
        // Mealie's seven types, named in each language.
        String[] types = {"breakfast", "lunch", "dinner", "side", "snack", "drink", "dessert"};
        List<String> inEnglish = new ArrayList<>();
        List<String> inSlovenian = new ArrayList<>();
        for (String type : types) {
            inEnglish.add(english.slot(type));
            inSlovenian.add(slovenian.slot(type));
        }
        assert inEnglish.equals(Arrays.asList("Breakfast", "Lunch", "Dinner", "Side", "Snack", "Drink", "Dessert")) : inEnglish;
        assert inSlovenian.equals(Arrays.asList("Zajtrk", "Kosilo", "Večerja", "Priloga", "Prigrizek", "Pijača", "Sladica")) : inSlovenian;
        assert "brunch".equals(english.slot("brunch"));
        // Norish's four as before, and Tandoor's own names stay the household's.
        assert "Večerja".equals(Strings.of("Slovenščina", Settings.App.NORISH).slot("Dinner")) && "Side".equals(Strings.of("Slovenščina", Settings.App.NORISH).slot("Side"));
        assert "Lunch".equals(Strings.of("Slovenščina", Settings.App.TANDOOR).slot("Lunch")) && "dinner".equals(Strings.of("Slovenščina", Settings.App.NORISH).slot("dinner"));
        assert "Open in Tandoor".equals(Strings.of("English", Settings.App.TANDOOR).openInApp) && "Newest".equals(Strings.of("English", Settings.App.NORISH).recent);
    }

    static void probes() throws Exception {
        requests.clear();
        assert "Connected to Mealie v3.31.0, 30 recipes.".equals(source("v3.31").probe());
        assert requests.equals(Arrays.asList("v3.31 GET /api/app/about - ", "v3.31 GET /api/users/self token ", "v3.31 GET /api/recipes?page=1&perPage=1 token ")) : requests;
        assert "Connected to Mealie v3.0.2, 30 recipes.".equals(source("v3.0").probe());
        assert "Connected to Mealie v2.3.0, 31 recipes.".equals(source("v2.3").probe());
        assert "Connected to Mealie nightly, 30 recipes.".equals(source("nightly").probe());
        // Too old, said before the token goes anywhere.
        requests.clear();
        RecipeSource.SourceException old = failure(() -> source("v2.2").probe());
        assert old.kind == RecipeSource.SourceException.Kind.UNSUPPORTED && old.getMessage().startsWith("This is Mealie v2.2.0. Cook Mode needs Mealie v2.3 or newer") : old.getMessage();
        assert requests.equals(Collections.singletonList("v2.2 GET /api/app/about - ")) : requests;
        // A path after the address goes, since Mealie cannot be served under one, and Test connection says so.
        MealieSource under = new MealieSource(servers.get("v3.31") + "/mealie/api/", TOKEN, new Http(), NOW);
        requests.clear();
        assert "Connected to Mealie v3.31.0, 30 recipes. Mealie runs only at the root of an address, so /mealie was left out of it.".equals(under.probe());
        for (String request : requests) assert !request.contains("/mealie") : request;
        // A wrong token, and nothing set.
        RecipeSource.SourceException refused = failure(() -> new MealieSource(servers.get("v3.31"), "wrong", new Http(), NOW).probe());
        assert refused.kind == RecipeSource.SourceException.Kind.AUTH && refused.getMessage().startsWith("Mealie refused the API token: Could not validate credentials.") : refused.getMessage();
        assert kind(() -> new MealieSource(servers.get("v3.31"), "", new Http(), NOW).probe()) == RecipeSource.SourceException.Kind.AUTH;
        assert kind(() -> new MealieSource("", TOKEN, new Http(), NOW).probe()) == RecipeSource.SourceException.Kind.HOST;
    }

    static void plans() throws Exception {
        MealieSource mealie = source("v3.31");
        requests.clear();
        List<RecipeSource.Planned> plan = mealie.mealPlan(TODAY, TODAY.plusDays(6));
        assert requests.get(0).equals("v3.31 GET /api/households/mealplans?start_date=2026-11-18&end_date=2026-11-24&perPage=-1&include_week_entries=true token ") : requests;
        List<String> titles = new ArrayList<>();
        for (RecipeSource.Planned meal : plan) titles.add(meal.date.getDayOfMonth() + " " + meal.slot + " " + meal.title + (meal.note.isEmpty() ? "" : " (" + meal.note + ")"));
        assert titles.equals(Arrays.asList("18 lunch Kosilo v službi (Kosilo v službi)", "18 lunch Golaž (Ostanki: od nedelje)", "18 dinner Golaž", "18 dinner Juha za ves teden (Juha za ves teden)",
            "18 side Ričet", "18 dessert Sladoled (iz skrinje)", "19 dinner Juha za ves teden (Juha za ves teden)", "19 snack Ričet",
            "20 dinner Juha za ves teden (Juha za ves teden)", "20 drink Kava (Kava)", "21 breakfast Palačinke", "21 dinner Juha za ves teden (Juha za ves teden)",
            "22 dinner Juha za ves teden (Juha za ves teden)")) : titles;
        RecipeSource.Planned work = plan.get(0);
        assert work.recipeId == null && "".equals(work.image) && work.servings == 0 && work.minutes == 0 && work.slotOrder == 12 * 60 && "13".equals(work.id) && !work.spread;
        RecipeSource.Planned dinner = plan.get(2);
        // Planned at one and a half times the recipe: six servings of its four.
        assert GOLAZ.equals(dinner.recipeId) && dinner.servings == 6 && dinner.minutes == 150 && dinner.color == 0 && dinner.slotOrder == 18 * 60 && !dinner.spread : dinner.servings;
        assert (servers.get("v3.31") + "/api/media/recipes/" + GOLAZ + "/images/min-original.webp#Xy12").equals(dinner.image) : dinner.image;
        RecipeSource.Planned side = plan.get(4);
        // Planned at the recipe's own: no servings of its own, and no picture where the recipe has none.
        assert RICET.equals(side.recipeId) && side.servings == 0 && "".equals(side.image) && side.minutes == 45;
        // The week's meal is on each of its days, and none of them is its own.
        assert plan.get(3).recipeId == null && "17".equals(plan.get(3).id) && plan.get(3).slotOrder == dinner.slotOrder && plan.get(3).spread && plan.get(12).spread;
        // A recipe that says no servings counts as one, so twice it is two.
        assert PALACINKE.equals(plan.get(10).recipeId) && plan.get(10).servings == 2;
        // Only what was asked for.
        assert mealie.mealPlan(TODAY.plusDays(1), TODAY.plusDays(1)).size() == 2;

        // v3.0: no week entries, no recipeScale, and none of the types 3.7 added. The meal is planned at the recipe's own.
        List<RecipeSource.Planned> three = source("v3.0").mealPlan(TODAY, TODAY.plusDays(6));
        titles.clear();
        for (RecipeSource.Planned meal : three) titles.add(meal.date.getDayOfMonth() + " " + meal.slot + " " + meal.title);
        assert titles.equals(Arrays.asList("18 lunch Kosilo v službi", "18 lunch Golaž", "18 dinner Golaž", "18 side Ričet")) : titles;
        assert three.get(2).servings == 0 && three.get(2).minutes == 150;
    }

    static void lists() throws Exception {
        MealieSource mealie = source("v3.31");
        requests.clear();
        RecipeSource.Page first = mealie.recipes("", RecipeSource.Order.NAME, 1);
        assert last().equals("v3.31 GET /api/recipes?page=1&perPage=24&orderBy=name&orderDirection=asc token ") : last();
        assert first.items.size() == 24 && first.more && first.total == 30;
        assert "Golaž".equals(first.items.get(0).name) && "Recept 01".equals(first.items.get(1).name) && first.items.get(0).minutes == 150 : first.items.get(0).name;
        assert (servers.get("v3.31") + "/api/media/recipes/" + GOLAZ + "/images/min-original.webp#Xy12").equals(first.items.get(0).image);
        RecipeSource.Page second = mealie.recipes("", RecipeSource.Order.NAME, 2);
        assert second.items.size() == 6 && !second.more && second.total == 30 && "Ričet".equals(second.items.get(5).name);
        // Accents folded by Mealie, so ricet finds Ričet. The search is sent as typed, once for the names with its word in
        // them, written as Mealie keeps them, and once for whatever else it finds.
        requests.clear();
        RecipeSource.Page found = mealie.recipes(" ričet ", RecipeSource.Order.NAME, 1);
        assert requests.equals(Arrays.asList(
            "v3.31 GET /api/recipes?page=1&perPage=24&search=ri%C4%8Det&queryFilter=nameNormalized+LIKE+%22%25ricet%25%22&orderBy=name&orderDirection=asc token ",
            "v3.31 GET /api/recipes?page=1&perPage=24&search=ri%C4%8Det&queryFilter=nameNormalized+NOT+LIKE+%22%25ricet%25%22&orderBy=name&orderDirection=asc token ")) : requests;
        assert found.items.size() == 1 && RICET.equals(found.items.get(0).id) && found.items.get(0).minutes == 45 && "".equals(found.items.get(0).image);
        assert mealie.recipes("ricet", RecipeSource.Order.NAME, 1).items.size() == 1;
        // Recently made: last made first, never made last.
        requests.clear();
        RecipeSource.Page recent = mealie.recipes("", RecipeSource.Order.RECENT, 1);
        assert requests.equals(Collections.singletonList("v3.31 GET /api/recipes?page=1&perPage=24&orderBy=lastMade&orderDirection=desc&orderByNullPosition=last token ")) : requests;
        assert "Golaž".equals(recent.items.get(0).name) && "Ričet".equals(recent.items.get(1).name) && "Recept 05".equals(recent.items.get(2).name) && recent.more;

        // Before 2.5 Mealie takes field names in snake_case only, and lists what was made last all the same.
        MealieSource older = source("v2.3");
        requests.clear();
        RecipeSource.Page made = older.recipes("", RecipeSource.Order.RECENT, 1);
        assert requests.equals(Arrays.asList("v2.3 GET /api/recipes?page=1&perPage=24&orderBy=lastMade&orderDirection=desc&orderByNullPosition=last token ",
            "v2.3 GET /api/recipes?page=1&perPage=24&orderBy=last_made&orderDirection=desc&orderByNullPosition=last token ")) : requests;
        assert "Golaž".equals(made.items.get(0).name) && "Ričet".equals(made.items.get(1).name) && "Recept 05".equals(made.items.get(2).name) && made.total == 31;
        requests.clear();
        older.recipes("", RecipeSource.Order.RECENT, 2);
        assert requests.equals(Collections.singletonList("v2.3 GET /api/recipes?page=2&perPage=24&orderBy=last_made&orderDirection=desc&orderByNullPosition=last token ")) : requests;
        // Its times are words.
        RecipeSource.Summary golaz = null;
        for (RecipeSource.Summary item : older.recipes("golaz", RecipeSource.Order.NAME, 1).items) golaz = item;
        assert golaz != null && golaz.minutes == 150;

        // A server that knows no last made at all lists the newest added, and is asked that way from then on.
        MealieSource oldest = source("v2.2");
        requests.clear();
        RecipeSource.Page newest = oldest.recipes("", RecipeSource.Order.RECENT, 1);
        assert requests.size() == 4 && requests.get(3).equals("v2.2 GET /api/recipes?page=1&perPage=24&orderBy=created_at&orderDirection=desc token ") : requests;
        assert "Ričet".equals(newest.items.get(0).name) && "Golaž".equals(newest.items.get(1).name);
        requests.clear();
        oldest.recipes("", RecipeSource.Order.RECENT, 2);
        assert requests.equals(Collections.singletonList("v2.2 GET /api/recipes?page=2&perPage=24&orderBy=created_at&orderDirection=desc token ")) : requests;
        // Any other 400 is trouble, not a field Mealie lacks.
        requests.clear();
        RecipeSource.SourceException refused = failure(() -> source("refusing").recipes("", RecipeSource.Order.RECENT, 1));
        assert refused.kind == RecipeSource.SourceException.Kind.SERVER && requests.size() == 1 && refused.getMessage().equals("Mealie answered HTTP 400: Search is not available.")
            : refused.getMessage();
    }

    /** The recipes with every word of a search in their name come first, and no recipe Mealie finds is lost or shown twice. */
    static void searches() throws Exception {
        assert MealieSource.nameWords(" Gobova JUHA, gobova ").equals(Arrays.asList("gobova", "juha")) : MealieSource.nameWords(" Gobova JUHA, gobova ");
        assert MealieSource.nameWords("Crème brûlée 2").equals(Arrays.asList("creme", "brulee", "2")) && MealieSource.nameWords("mac'n'cheese").equals(Arrays.asList("mac", "n", "cheese"));
        assert MealieSource.nameWords("Soße Łódź smørrebrød œuf").equals(Arrays.asList("sosse", "lodz", "smorrebrod", "oeuf")) : MealieSource.nameWords("Soße Łódź smørrebrød œuf");
        // Mealie's own way to ask for words as they stand, letters it writes in a way of its own, more words than a name has, and none.
        for (String plain : new String[] {"\"gobova juha\"", "борщ", "juha борщ", "1 2 3 4 5 6 7 8 9 10 11", "", " %_ \\ "}) assert MealieSource.nameWords(plain).isEmpty() : plain;
        assert MealieSource.nameWords("1 2 3 4 5 6 7 8 9 10").size() == 10;

        MealieSource mealie = source("names");
        // Mealie alone would begin with the buckwheat porridge, whose description names both.
        requests.clear();
        RecipeSource.Page both = mealie.recipes("juha gob", RecipeSource.Order.NAME, 1);
        assert names(both).equals(Arrays.asList("Gobova juha", "Kremna juha z gobami", "Ajdova kaša", "Bučna juha", "Rižota z gobami")) && !both.more && both.total == 5 : names(both);
        assert requests.size() == 2 && requests.get(0).contains("&queryFilter=nameNormalized+LIKE+%22%25juha%25%22+AND+nameNormalized+LIKE+%22%25gob%25%22&")
            && requests.get(1).contains("&queryFilter=nameNormalized+NOT+LIKE+%22%25juha%25%22+OR+nameNormalized+NOT+LIKE+%22%25gob%25%22&") : requests;
        // What the household made last goes first within each part.
        RecipeSource.Page made = mealie.recipes("juha gob", RecipeSource.Order.RECENT, 1);
        assert names(made).equals(Arrays.asList("Kremna juha z gobami", "Gobova juha", "Rižota z gobami", "Bučna juha", "Ajdova kaša")) : names(made);
        // Only in a description, and nowhere at all.
        assert names(mealie.recipes("dobra", RecipeSource.Order.NAME, 1)).equals(Collections.singletonList("Ajdova kaša"));
        RecipeSource.Page nothing = mealie.recipes("zmaj", RecipeSource.Order.NAME, 1);
        assert nothing.items.isEmpty() && !nothing.more && nothing.total == 0;

        // Thirty names, so a full page of them and a short one that the others fill up and go on from.
        requests.clear();
        RecipeSource.Page first = mealie.recipes("piškoti", RecipeSource.Order.NAME, 1);
        assert requests.size() == 1 && first.items.size() == 24 && first.more && "Piškoti 01".equals(first.items.get(0).name) : requests;
        RecipeSource.Page second = mealie.recipes("piškoti", RecipeSource.Order.NAME, 2);
        assert requests.size() == 3 && second.items.size() == 30 && second.more && second.total == 60 && "Piškoti 25".equals(second.items.get(0).name) && "Aranžma 01".equals(second.items.get(6).name)
            : names(second);
        RecipeSource.Page third = mealie.recipes("piškoti", RecipeSource.Order.NAME, 3);
        assert requests.size() == 5 && requests.get(4).contains("?page=2&") && third.items.size() == 6 && !third.more : names(third);
        Set<String> seen = new HashSet<>();
        for (RecipeSource.Page page : Arrays.asList(first, second, third)) for (RecipeSource.Summary item : page.items) assert seen.add(item.id) : item.name;
        assert seen.size() == 60;
        // Exactly one full page of names: the others begin on that page.
        RecipeSource.Page full = mealie.recipes("torta", RecipeSource.Order.NAME, 1);
        assert full.items.size() == 25 && !full.more && "Ajdova torta 24".equals(full.items.get(23).name) && "Biskvit".equals(full.items.get(24).name) : names(full);

        // A search in quotation marks goes to Mealie as it is, and so does every search to a server that refuses the filter once.
        requests.clear();
        mealie.recipes("\"gobova juha\"", RecipeSource.Order.NAME, 1);
        assert requests.equals(Collections.singletonList("names GET /api/recipes?page=1&perPage=24&search=%22gobova+juha%22&orderBy=name&orderDirection=asc token ")) : requests;
        MealieSource plain = source("plain");
        requests.clear();
        assert names(plain.recipes("ričet", RecipeSource.Order.NAME, 1)).equals(Collections.singletonList("Ričet"));
        assert requests.size() == 2 && requests.get(1).equals("plain GET /api/recipes?page=1&perPage=24&search=ri%C4%8Det&orderBy=name&orderDirection=asc token ") : requests;
        plain.recipes("golaž", RecipeSource.Order.NAME, 1);
        assert requests.size() == 3 : requests;
        // Nor is a firewall in front of Mealie set off again, once the search has got through it without the filter.
        MealieSource walled = source("walled");
        requests.clear();
        assert names(walled.recipes("ričet", RecipeSource.Order.NAME, 1)).equals(Collections.singletonList("Ričet"));
        assert requests.size() == 2 && requests.get(1).equals("walled GET /api/recipes?page=1&perPage=24&search=ri%C4%8Det&orderBy=name&orderDirection=asc token ") : requests;
        walled.recipes("golaž", RecipeSource.Order.NAME, 1);
        assert requests.size() == 3 && !last().contains("queryFilter") : requests;
        // One that lets nothing through says nothing about the filter, so the next search tries with the names again.
        MealieSource shut = source("walled");
        shutOut = true;
        requests.clear();
        assert kind(() -> shut.recipes("juha", RecipeSource.Order.NAME, 1)) == RecipeSource.SourceException.Kind.NOT_API && requests.size() == 2 : requests;
        shutOut = false;
        requests.clear();
        shut.recipes("juha", RecipeSource.Order.NAME, 1);
        assert requests.size() == 2 && requests.get(0).contains("queryFilter") : requests;
        // It can refuse either part of the search, with another status, and in JSON as Mealie would. Too many requests are
        // not the filter's fault either.
        for (int status : new int[] {401, 403, 404, 406, 429}) {
            for (int call = 1; call <= 2; call++) {
                MealieSource picky = source("names");
                shaking = call;
                shakes = status;
                requests.clear();
                assert picky.recipes("juha gob", RecipeSource.Order.NAME, 1).total == 5 && shaking == 0 && requests.size() == call + 1 && !last().contains("queryFilter") : status + " " + requests;
                requests.clear();
                assert picky.recipes("juha gob", RecipeSource.Order.NAME, 1).total == 5 && requests.get(0).contains("queryFilter") == (status == 429) : status + " " + requests;
            }
        }
        shakes = 500;
        // A server that fails with the filter only now and then: a search stays the way its first page went, since the
        // pages of the one say nothing of those of the other.
        MealieSource shaky = source("names");
        for (int call = 1; call <= 2; call++) {
            shaking = call;
            requests.clear();
            assert shaky.recipes("juha gob", RecipeSource.Order.NAME, 1).total == 5 && shaking == 0 && requests.size() == call + 1 && !last().contains("queryFilter") : requests;
        }
        shaking = 1;
        assert shaky.recipes("piškoti", RecipeSource.Order.NAME, 1).items.size() == 24;
        requests.clear();
        assert shaky.recipes("piškoti", RecipeSource.Order.NAME, 2).items.size() == 24 && requests.size() == 1 && !last().contains("queryFilter") : requests;
        // Another search tries with the names again, and so does the same one from its start.
        requests.clear();
        shaky.recipes("torta", RecipeSource.Order.NAME, 1);
        shaky.recipes("piškoti", RecipeSource.Order.NAME, 1);
        for (String request : requests) assert request.contains("queryFilter") : request;
        // On a later page it is trouble, whether with the names or with the others after them, and the page comes when it is asked for again.
        for (int call = 1; call <= 2; call++) {
            shaking = call;
            assert kind(() -> shaky.recipes("piškoti", RecipeSource.Order.NAME, 2)) == RecipeSource.SourceException.Kind.SERVER && shaking == 0 : call;
        }
        assert names(shaky.recipes("piškoti", RecipeSource.Order.NAME, 2)).equals(names(second));
        // A search that is read again in vain is still on show as it came, so its other pages come that way too.
        listless = true;
        assert kind(() -> shaky.recipes("piškoti", RecipeSource.Order.NAME, 1)) == RecipeSource.SourceException.Kind.SERVER;
        listless = false;
        assert names(shaky.recipes("piškoti", RecipeSource.Order.NAME, 2)).equals(names(second));
        // Of two searches at once the one that began last is on show, so the other one, which comes after it, says nothing
        // of its pages.
        for (String earlier : new String[] {"torta", "piškoti"}) {
            meanwhile = () -> {
                shaking = 1;
                try {
                    shaky.recipes("piškoti", RecipeSource.Order.NAME, 1);
                } catch (RecipeSource.SourceException trouble) {
                    throw new IllegalStateException(trouble);
                }
            };
            shaky.recipes(earlier, RecipeSource.Order.NAME, 1);
            requests.clear();
            shaky.recipes("piškoti", RecipeSource.Order.NAME, 2);
            assert requests.size() == 1 && !last().contains("queryFilter") : earlier + " " + requests;
        }
        shaky.recipes("piškoti", RecipeSource.Order.NAME, 1);
        // One that finds the filter wrong only on a later page does so each time. What is on show goes on with it all the
        // same, and the search starts anew without it.
        shaking = 1;
        shakes = 422;
        assert kind(() -> shaky.recipes("piškoti", RecipeSource.Order.NAME, 2)) == RecipeSource.SourceException.Kind.SERVER;
        shakes = 500;
        assert names(shaky.recipes("piškoti", RecipeSource.Order.NAME, 2)).equals(names(second));
        requests.clear();
        shaky.recipes("piškoti", RecipeSource.Order.NAME, 1);
        assert requests.size() == 1 && !last().contains("queryFilter") : requests;
        // Trouble of the search's own is told as it always was.
        RecipeSource.SourceException refused = failure(() -> source("refusing").recipes("juha", RecipeSource.Order.NAME, 1));
        assert refused.kind == RecipeSource.SourceException.Kind.SERVER && refused.getMessage().equals("Mealie answered HTTP 400: Search is not available.") : refused.getMessage();
        assert kind(() -> source("revoked").recipes("juha", RecipeSource.Order.NAME, 1)) == RecipeSource.SourceException.Kind.AUTH;
        assert kind(() -> source("proxy").recipes("juha", RecipeSource.Order.NAME, 1)) == RecipeSource.SourceException.Kind.NETWORK;
        // The older versions answer alike. Within a part Mealie's own order stays, which has the names with the search as a whole first.
        for (String flavor : new String[] {"v3.0", "v2.3"}) {
            RecipeSource.Page twos = source(flavor).recipes("recept 2", RecipeSource.Order.NAME, 1);
            assert names(twos).subList(0, 12).equals(Arrays.asList("Recept 20", "Recept 21", "Recept 22", "Recept 23", "Recept 24", "Recept 25", "Recept 26", "Recept 27", "Recept 28",
                "Recept 02", "Recept 12", "Recept 01")) && twos.total == 28 : flavor + " " + names(twos);
        }
    }

    static List<String> names(RecipeSource.Page page) {
        List<String> names = new ArrayList<>();
        for (RecipeSource.Summary item : page.items) names.add(item.name);
        return names;
    }

    static void cookbooks() throws Exception {
        MealieSource mealie = source("v3.31");
        requests.clear();
        List<RecipeSource.Cookbook> books = mealie.cookbooks();
        // Another household's is left out, and so is one with no name or an id that is none. The order is the household's own.
        List<String> titles = new ArrayList<>();
        for (RecipeSource.Cookbook book : books) titles.add(book.name);
        assert titles.equals(Arrays.asList("Nedeljska kosila", "Hitre večerje", "Vse")) : titles;
        assert requests.equals(Arrays.asList("v3.31 GET /api/households/cookbooks?page=1&perPage=-1 token ", "v3.31 GET /api/users/self token ")) : requests;
        // Whose the token is does not change, so it is asked for once.
        requests.clear();
        assert mealie.cookbooks().equals(books) && requests.size() == 1 : requests;
        // When nobody can say it just then, no cookbooks come, rather than everybody's, and the next time they do.
        MealieSource unsure = source("v3.31");
        requests.clear();
        selfless = true;
        assert kind(unsure::cookbooks) == RecipeSource.SourceException.Kind.SERVER && last().equals("v3.31 GET /api/users/self token ") : requests;
        selfless = false;
        assert unsure.cookbooks().equals(books) : unsure.cookbooks();

        requests.clear();
        RecipeSource.Page sunday = mealie.recipes("", RecipeSource.Order.NAME, SUNDAY, 1);
        assert names(sunday).equals(Arrays.asList("Golaž", "Ričet")) && last().equals("v3.31 GET /api/recipes?page=1&perPage=24&cookbook=" + SUNDAY + "&orderBy=name&orderDirection=asc token ") : requests;
        // A search looks inside it.
        requests.clear();
        assert names(mealie.recipes("golaž", RecipeSource.Order.NAME, SUNDAY, 1)).equals(Collections.singletonList("Golaž")) && requests.size() == 2 : requests;
        assert requests.get(0).contains("&search=gola%C5%BE&cookbook=" + SUNDAY + "&queryFilter=") && requests.get(1).contains("&cookbook=" + SUNDAY + "&queryFilter=") : requests;
        assert mealie.recipes("recept", RecipeSource.Order.NAME, SUNDAY, 1).items.isEmpty();
        assert names(mealie.recipes("", RecipeSource.Order.RECENT, SUNDAY, 1)).equals(Arrays.asList("Golaž", "Ričet"));
        // One that is gone, and an id that never was one, which is not sent.
        assert kind(() -> mealie.recipes("", RecipeSource.Order.NAME, MISSING, 1)) == RecipeSource.SourceException.Kind.NOT_FOUND;
        assert kind(() -> mealie.recipes("juha", RecipeSource.Order.NAME, MISSING, 1)) == RecipeSource.SourceException.Kind.NOT_FOUND;
        // Which is no trouble with the filter, so the next search looks for the names first as before.
        requests.clear();
        mealie.recipes("golaž", RecipeSource.Order.NAME, SUNDAY, 1);
        assert requests.size() == 2 && requests.get(0).contains("queryFilter") : requests;
        int before = requests.size();
        assert kind(() -> mealie.recipes("", RecipeSource.Order.NAME, "x&y=1", 1)) == RecipeSource.SourceException.Kind.NOT_FOUND && requests.size() == before;

        // A cookbook with no filter holds every recipe. Beside one the older versions drop the names, so it goes unnamed.
        for (String flavor : new String[] {"v3.31", "v3.0", "v2.3"}) {
            MealieSource each = source(flavor);
            assert each.cookbooks().size() == 3;
            requests.clear();
            RecipeSource.Page all = each.recipes("ričet", RecipeSource.Order.NAME, EVERYTHING, 1);
            assert names(all).equals(Collections.singletonList("Ričet")) && all.total == 1 : flavor + " " + names(all) + " " + all.total;
            for (String request : requests) assert !request.contains("cookbook=") : request;
            assert each.recipes("", RecipeSource.Order.NAME, EVERYTHING, 1).total == (flavor.equals("v2.3") ? 31 : 30);
            assert names(each.recipes("golaž", RecipeSource.Order.NAME, SUNDAY, 1)).equals(Collections.singletonList("Golaž"));
        }

        // One household, so nobody needs to ask whose the token is, and a Mealie that does not say lists them all.
        requests.clear();
        assert source("alone").cookbooks().size() == 1 && requests.size() == 1 : requests;
        assert source("noslug").cookbooks().size() == 4;
        // No cookbooks at all, and no such route.
        assert source("names").cookbooks().isEmpty() && kind(() -> source("v2.2").cookbooks()) == RecipeSource.SourceException.Kind.NOT_API;
        assert kind(() -> new MealieSource(servers.get("v3.31"), "wrong", new Http(), NOW).cookbooks()) == RecipeSource.SourceException.Kind.AUTH;
    }

    static void recipes() throws Exception {
        for (String flavor : new String[] {"v3.31", "v3.0"}) {
            boolean newest = flavor.equals("v3.31");
            MealieSource mealie = source(flavor);
            Recipe recipe = mealie.recipe(GOLAZ);
            assert last().equals(flavor + " GET /api/users/self token ") : last();
            assert requests.get(requests.size() - 2).equals(flavor + " GET /api/recipes/" + GOLAZ + " token ") : requests;
            String base = servers.get(flavor);
            assert GOLAZ.equals(recipe.id) && "Golaž".equals(recipe.name) && "Kot pri babici.".equals(recipe.description) && recipe.servings == 4 && "".equals(recipe.servingsText);
            // Prep and cook are the work, from seconds or from words, and the rest of the total is the wait.
            assert recipe.workingMinutes == 110 && recipe.waitingMinutes == 40 : flavor + " " + recipe.workingMinutes;
            assert (base + "/api/media/recipes/" + GOLAZ + "/images/original.webp#Xy12").equals(recipe.image) && (base + "/g/home/r/golaz").equals(recipe.webUrl) : recipe.webUrl;
            assert "https://example.org/golaz".equals(recipe.sourceUrl);
            List<Recipe.Ingredient> list = recipe.ingredients();
            List<String> lines = new ArrayList<>();
            for (Recipe.Ingredient ingredient : list) lines.add(ingredient.line(1, Language.ENGLISH));
            assert lines.equals(Arrays.asList("Meso", "800 g goveje meso, na kocke", "3 čebule", "1 tablespoon paprika", "sol in poper po okusu", "kumina, pinch",
                "Za postrežbo", "1 Polenta", "2 7-spice blend", "3 cl. česen")) : lines;
            // Plurals only for more than one, as Mealie writes them, a food's only by itself, and a decimal comma and
            // fractions of the plugin's own. A unit with only a plural abbreviation keeps it.
            assert "2 tablespoons paprika".equals(list.get(3).line(2, Language.ENGLISH)) && "½ tablespoon paprika".equals(list.get(3).line(0.5, Language.ENGLISH)) : list.get(3).line(0.5, Language.ENGLISH);
            assert "2 tablespoons paprika".equals(list.get(3).line(2, Language.GERMAN)) && "½ tablespoon paprika".equals(list.get(3).line(0.5, Language.GERMAN));
            assert "1 čebula".equals(list.get(2).line(1.0 / 3, Language.SLOVENIAN)) && "1200 g goveje meso, na kocke".equals(list.get(1).line(1.5, Language.SLOVENIAN)) && "1½ čebule".equals(list.get(2).line(0.5, Language.SLOVENIAN));
            assert "1 clove česen".equals(list.get(9).line(1.0 / 3, Language.ENGLISH)) && "4½ 7-spice blend".equals(list.get(8).line(2.25, Language.SLOVENIAN));
            assert list.get(0).header && list.get(6).header && !list.get(4).hasAmount() && "".equals(list.get(5).measure(1, Language.ENGLISH)) && list.get(8).hasAmount();
            assert recipe.steps.size() == 5 : recipe.steps.size();
            Recipe.Step brown = recipe.steps.get(0);
            assert "Priprava".equals(brown.title) && brown.format == Recipe.Format.MARKDOWN && "Meso popeci na masti.".equals(Instructions.render(brown, 1, false));
            assert brown.seconds == (newest ? 600 : 0) && brown.ingredients.size() == 1 && brown.ingredients.get(0) == list.get(1);
            Recipe.Step add = recipe.steps.get(1);
            assert "Priprava".equals(add.title) && add.ingredients.size() == 3 && add.ingredients.get(0) == list.get(2) && add.ingredients.get(1) == list.get(3) && add.seconds == 0;
            Recipe.Step stew = recipe.steps.get(2);
            assert "Kuhanje: Dušenje".equals(stew.title) && stew.seconds == (newest ? 5400 : 0);
            // A note the step names goes with it, from the version that links them.
            String stewText = Instructions.render(stew, 1, false);
            assert stewText.equals(newest ? "Duši 90 minut.\n\nNamig: Golaž je boljši naslednji dan." : "Duši 90 minut.") : stewText;
            // Salt that two steps name is ticked off in each apart, and apart from the list.
            Recipe.Ingredient early = add.ingredients.get(2);
            Recipe.Ingredient late = stew.ingredients.get(0);
            assert early != late && early != list.get(4) && late != list.get(4) && "sol in poper po okusu".equals(late.line(1, Language.ENGLISH));
            Recipe.Step serve = recipe.steps.get(3);
            assert "Kuhanje".equals(serve.title) && serve.ingredients.size() == 1 && serve.ingredients.get(0) == list.get(7);
            // A step with only its summary says that.
            Recipe.Step rest = recipe.steps.get(4);
            // The notes no step names come after the last step, where Mealie shows them.
            String restText = Instructions.render(rest, 1, false);
            assert "Kuhanje".equals(rest.title) && restText.equals(newest ? "Pusti počivati 10 minut.\n\nSplošna opomba." : "Pusti počivati 10 minut.\n\nNamig: Golaž je boljši naslednji dan.") && rest.ingredients.isEmpty() : restText;
            // The group is asked for once.
            mealie.recipe(GOLAZ);
            assert last().equals(flavor + " GET /api/recipes/" + GOLAZ + " token ") : last();

            // Counted in bowls, and no picture.
            Recipe ricet = mealie.recipe(RICET);
            assert ricet.servings == 6 && "bowls".equals(ricet.servingsText) && "".equals(ricet.image) && (base + "/g/home/r/ricet").equals(ricet.webUrl);
            assert ricet.workingMinutes == 15 && ricet.waitingMinutes == 30 && ricet.steps.size() == 1 && ricet.steps.get(0).ingredients.isEmpty();
            // No servings and no yield: one, which is what Mealie scales by.
            Recipe pancakes = mealie.recipe(PALACINKE);
            assert pancakes.servings == 1 && "".equals(pancakes.servingsText) && "4 jajca".equals(pancakes.ingredients().get(0).line(pancakes.factor(2), Language.SLOVENIAN));
            // Nothing to tell when one is opened.
            int before = requests.size();
            mealie.viewed(GOLAZ);
            assert requests.size() == before && mealie.imageHeaders(recipe.image).isEmpty() && !mealie.countsRequests();
        }
    }

    static void older() throws Exception {
        MealieSource mealie = source("v2.3");
        // Lines kept as text only, before 3.1: each shows as written, and none scales.
        Recipe juha = mealie.recipe(JUHA);
        List<String> lines = new ArrayList<>();
        for (Recipe.Ingredient ingredient : juha.ingredients()) lines.add(ingredient.line(2, Language.SLOVENIAN));
        assert lines.equals(Arrays.asList("Juha", "2 korenja", "1 l vode")) : lines;
        assert !juha.ingredients().get(1).hasAmount() && juha.servings == 4 && juha.steps.size() == 1;
        Recipe golaz = mealie.recipe(GOLAZ);
        assert golaz.workingMinutes == 110 && golaz.waitingMinutes == 40 && golaz.steps.get(2).seconds == 0;
        List<RecipeSource.Planned> plan = mealie.mealPlan(TODAY, TODAY);
        assert plan.size() == 4 && plan.get(2).servings == 0;
    }

    static void pictures() throws Exception {
        MealieSource mealie = source("v3.31");
        String picture = mealie.recipe(GOLAZ).image;
        // No query, which the tablet would not keep, and nothing with it, since Mealie's pictures are public.
        assert picture.indexOf('?') < 0 && mealie.imageHeaders(picture).isEmpty() && mealie.imageHeaders("https://cdn.example/x.jpg").isEmpty();
        requests.clear();
        Http http = new Http();
        Http.Response image = http.request("GET", picture, mealie.imageHeaders(picture), null, 1024);
        assert image.ok() && "WEBP".equals(image.text()) && "image/webp".equals(image.header("Content-Type"));
        // The key after the # never reaches the server, nor the connection, also after a redirect that names one.
        assert requests.equals(Collections.singletonList("v3.31 GET /api/media/recipes/" + GOLAZ + "/images/original.webp - ")) : requests;
        assert http.request("GET", servers.get("v3.31") + "/hop#Xy12", Collections.<String, String>emptyMap(), null, 1024).ok();
        // A new picture has a new key, so its address is another, which the tablet fetches and keeps apart.
        golazPicture = "Ab34";
        try {
            String changed = mealie.recipe(GOLAZ).image;
            assert !changed.equals(picture) && changed.endsWith("/images/original.webp#Ab34") && changed.startsWith(picture.substring(0, picture.indexOf('#')));
        } finally {
            golazPicture = "Xy12";
        }
        // A picture that is not there is Mealie's own 404, in JSON.
        Http.Response gone = http.request("GET", servers.get("v3.31") + "/api/media/recipes/" + RICET + "/images/original.webp", Collections.<String, String>emptyMap(), null, 1024);
        assert gone.status == 404 && gone.text().startsWith("{");
    }

    /** The photos Mealie's own page puts into a step's words are the step's pictures, and nothing else is. */
    static void stepPictures() throws Exception {
        MealieSource mealie = source("v3.31");
        String media = servers.get("v3.31") + "/api/media/recipes/" + POTICA + "/";
        // Saved at a moment, which follows the # so that another photo under the same name is another picture.
        String saved = "#20261201T1015301234560000";
        Recipe potica = mealie.recipe(POTICA);
        assert potica.steps.size() == 7 : potica.steps.size();
        // As the step's own upload writes it: the tag right after the words, the address from the server's root.
        assert potica.steps.get(0).pictures.equals(Collections.singletonList(media + "assets/testo.jpg" + saved)) : potica.steps.get(0).pictures;
        // As the embed button writes it: the whole address, as the browser that wrote it knew the server. Only the path counts.
        assert potica.steps.get(1).pictures.equals(Collections.singletonList(media + "assets/Razvaljano-1.JPG" + saved)) : potica.steps.get(1).pictures;
        // Markdown's own way, and the recipe's picture. A picture from anywhere else is not fetched and not shown.
        assert potica.steps.get(2).pictures.equals(Arrays.asList(media + "images/original.webp" + saved, media + "assets/nadev.png" + saved)) : potica.steps.get(2).pictures;
        // A step that is only its photo stays a step.
        assert potica.steps.get(3).pictures.equals(Collections.singletonList(media + "assets/pecena.jpg" + saved)) && potica.steps.get(3).seconds == 0;
        // Nothing but a file of a recipe on this server: no query, no way out of the folder, no other route.
        assert potica.steps.get(4).pictures.isEmpty() : potica.steps.get(4).pictures;
        // A mark that came with the recipe is no picture.
        assert potica.steps.get(5).pictures.isEmpty() && potica.steps.get(5).text.indexOf(Recipe.PICTURE) < 0;
        // No more than a dozen, whatever the words name.
        assert potica.steps.get(6).pictures.size() == 12 : potica.steps.get(6).pictures.size();
        List<String> words = new ArrayList<>();
        for (Recipe.Step step : potica.steps) words.add(Instructions.render(step, 1, false));
        assert words.equals(Arrays.asList("Zamesi testo.", "Razvaljaj.", "Namaži nadev.", "", "Speci.", "Okrasi.", "Postrezi.\n\nPotico hrani na hladnem.")) : words;
        List<Pages.Page> pages = Pages.of(potica, true);
        assert pages.size() == 7 && pages.get(3).pictures.equals(potica.steps.get(3).pictures) && pages.get(4).pictures.isEmpty() && pages.get(6).pictures.size() == 12;

        // Fetched as any picture of Mealie's: no token, and nothing of what follows the #.
        String photo = potica.steps.get(0).pictures.get(0);
        assert mealie.imageHeaders(photo).isEmpty();
        requests.clear();
        Http.Response image = new Http().request("GET", photo, mealie.imageHeaders(photo), null, 1024);
        assert image.ok() && "JPEG".equals(image.text()) && "image/jpeg".equals(image.header("Content-Type"));
        assert requests.equals(Collections.singletonList("v3.31 GET /api/media/recipes/" + POTICA + "/assets/testo.jpg - ")) : requests;

        // A Mealie that does not say when the recipe was saved: the plain address.
        Recipe older = source("v2.3").recipe(POTICA);
        assert older.steps.get(0).pictures.equals(Collections.singletonList(servers.get("v2.3") + "/api/media/recipes/" + POTICA + "/assets/testo.jpg")) : older.steps.get(0).pictures;
        // The recipes without photos in their steps have none.
        for (Recipe.Step step : mealie.recipe(GOLAZ).steps) assert step.pictures.isEmpty() && step.text.indexOf(Recipe.PICTURE) < 0;

        Recipe rezine = mealie.recipe(REZINE);
        String cuts = servers.get("v3.31") + "/api/media/recipes/" + REZINE + "/assets/";
        assert rezine.steps.size() == 7 : rezine.steps.size();
        // A photo in a comment is not shown, as nothing in a comment is, and the photo after it is still the one its words get.
        assert rezine.steps.get(0).pictures.equals(Collections.singletonList(cuts + "narezana.jpg" + saved)) : rezine.steps.get(0).pictures;
        String sliced = Instructions.marked(rezine.steps.get(0), 1, false);
        assert "Ohladi.\n\nNareži.".equals(Instructions.render(rezine.steps.get(0), 1, false)) && sliced.indexOf(Recipe.PICTURE) > sliced.indexOf("Nareži") : sliced;
        // Markdown's address in angle brackets, with a title after it or without.
        assert rezine.steps.get(1).pictures.equals(Arrays.asList(cuts + "kos.jpg" + saved, cuts + "kos-2.jpg" + saved)) : rezine.steps.get(1).pictures;
        assert "Postrezi.".equals(Instructions.render(rezine.steps.get(1), 1, false));
        // More spaces than anyone leaves are not searched through. What they held apart goes out of the words as any markup does.
        assert rezine.steps.get(2).pictures.isEmpty() && "Shrani.".equals(Instructions.render(rezine.steps.get(2), 1, false)) : rezine.steps.get(2).pictures;
        // PlainText takes a comment out for as long as it reads one, to the character. One character longer its words stay,
        // and a photo in it is still none: as a mark it would make the comment short enough to go, and take the mark along.
        assert rezine.steps.get(3).pictures.isEmpty() && "Zavij.".equals(Instructions.render(rezine.steps.get(3), 1, false)) : rezine.steps.get(3).pictures;
        assert rezine.steps.get(4).pictures.isEmpty() && Instructions.render(rezine.steps.get(4), 1, false).endsWith("x-->Zavij.") : rezine.steps.get(4).pictures;
        // The first of several openers starts the comment, and one that never ends is no comment.
        assert rezine.steps.get(5).pictures.equals(Collections.singletonList(cuts + "e.jpg" + saved)) && "Zloži.".equals(Instructions.render(rezine.steps.get(5), 1, false));
        assert rezine.steps.get(6).pictures.equals(Collections.singletonList(cuts + "f.jpg" + saved)) : rezine.steps.get(6).pictures;
        // However the words are written, each picture has its mark in what is shown, so none is taken for another.
        for (Recipe recipe : new Recipe[] {potica, rezine}) {
            for (Recipe.Step step : recipe.steps) {
                String shown = Instructions.marked(step, 1, false);
                int marks = 0;
                for (int i = 0; i < shown.length(); i++) if (shown.charAt(i) == Recipe.PICTURE) marks++;
                assert marks == step.pictures.size() : marks + " marks for " + step.pictures;
            }
        }

        // Words written to keep a search busy: full of openers that lead nowhere, and megabytes of them. Each opener is
        // looked at once, so the recipe comes as soon as any other of its size.
        long started = System.nanoTime();
        Recipe heavy = mealie.recipe(TEZKA);
        long took = (System.nanoTime() - started) / 1_000_000;
        assert took < 5000 : took + " ms";
        assert heavy.steps.size() == 6 : heavy.steps.size();
        for (Recipe.Step step : heavy.steps) assert step.pictures.isEmpty() && step.text.indexOf(Recipe.PICTURE) < 0 && step.text.length() <= 64 * 1024 : step.text.length();
        // A photo further on than a step's words are kept is not one of its pictures: nothing would say where it stood.
        assert heavy.steps.get(0).text.length() == 64 * 1024 && heavy.steps.get(0).text.startsWith("Mešaj. Mešaj. ");
    }

    static void cooked() throws Exception {
        // Last made only moves on: the household's day is older, so today goes. The slug is read by the id each time,
        // since a rename changes it, and the write goes with the method itself.
        MealieSource mealie = source("v3.31");
        requests.clear();
        mealie.cooked(GOLAZ, 6);
        assert requests.equals(Arrays.asList("v3.31 GET /api/recipes/" + GOLAZ + " token ", "v3.31 GET /api/households/self/recipes/golaz token ",
            "v3.31 PATCH /api/recipes/golaz/last-made token {\"timestamp\":\"2026-11-18T19:30:00Z\"}")) : requests;
        // Recorded now, so again now changes nothing, and counts as recorded.
        requests.clear();
        mealie.cooked(GOLAZ, 6);
        assert requests.equals(Arrays.asList("v3.31 GET /api/recipes/" + GOLAZ + " token ", "v3.31 GET /api/households/self/recipes/golaz token ")) : requests;
        // Another tablet recorded a later day meanwhile, which stays.
        made.put("v3.31 golaz", "2026-11-20T08:00:00+01:00");
        requests.clear();
        new MealieSource(servers.get("v3.31"), TOKEN, new Http(), Clock.fixed(Instant.parse("2026-11-19T12:00:00Z"), ZoneOffset.UTC)).cooked(GOLAZ, 4);
        assert requests.size() == 2 && !requests.get(1).contains("PATCH") : requests;
        // A recipe the household never made.
        requests.clear();
        mealie.cooked(RICET, 2);
        assert last().equals("v3.31 PATCH /api/recipes/ricet/last-made token {\"timestamp\":\"2026-11-18T19:30:00Z\"}") : requests;

        // Before 2.5 the route is not there, which FastAPI says in its own words, and the day is the recipe's own.
        MealieSource older = source("v2.3");
        requests.clear();
        older.cooked(GOLAZ, 4);
        assert requests.equals(Arrays.asList("v2.3 GET /api/recipes/" + GOLAZ + " token ", "v2.3 GET /api/households/self/recipes/golaz token ",
            "v2.3 PATCH /api/recipes/golaz/last-made token {\"timestamp\":\"2026-11-18T19:30:00Z\"}")) : requests;
        assert "2026-11-18T19:30:00Z".equals(made.get("v2.3 golaz"));

        // The slug renamed to another recipe between the reads, and a recipe gone between them: nothing is written.
        requests.clear();
        assert kind(() -> source("renamed").cooked(GOLAZ, 4)) == RecipeSource.SourceException.Kind.SERVER;
        RecipeSource.SourceException vanished = failure(() -> source("vanishing").cooked(GOLAZ, 4));
        assert vanished.kind == RecipeSource.SourceException.Kind.NOT_FOUND && vanished.getMessage().endsWith(": Recipe not found.") : vanished.getMessage();
        for (String request : requests) assert !request.contains("PATCH") : request;
        // A user who may not change the recipe, a recipe that is gone, one with no slug, and an id that is none.
        RecipeSource.SourceException refused = failure(() -> source("readonly").cooked(GOLAZ, 4));
        assert refused.kind == RecipeSource.SourceException.Kind.READ_ONLY && refused.getMessage().startsWith("Mealie refused to record this: Permission denied.") : refused.getMessage();
        assert kind(() -> source("v3.31").cooked(MISSING, 4)) == RecipeSource.SourceException.Kind.NOT_FOUND;
        assert kind(() -> source("noslug").cooked(GOLAZ, 4)) == RecipeSource.SourceException.Kind.NOT_FOUND;
        int before = requests.size();
        assert kind(() -> source("v3.31").cooked("../users/self", 4)) == RecipeSource.SourceException.Kind.NOT_FOUND && requests.size() == before;
    }

    /** What went on a list, as the source says it. */
    static List<Recipe.Ingredient> shop(RecipeSource source, String list, String recipeId, double servings, List<Recipe.Ingredient> without) throws RecipeSource.SourceException {
        List<Recipe.Ingredient> went = new ArrayList<>();
        source.shop(list, recipeId, servings, without, went::addAll);
        return went;
    }

    static void shopping() throws Exception {
        final List<Recipe.Ingredient> none = Collections.emptyList();
        MealieSource mealie = source("v3.31");
        requests.clear();
        assert mealie.shoppingLists().equals(Arrays.asList(new RecipeSource.ShoppingList(MARKET, "Tržnica"), new RecipeSource.ShoppingList(SHOP, "")));
        assert requests.equals(Collections.singletonList("v3.31 GET /api/households/shopping/lists?page=1&perPage=-1 token ")) : requests;
        requests.clear();
        assert mealie.newShoppingList("Nakupovalni seznam").equals(new RecipeSource.ShoppingList(MADE, "Nakupovalni seznam"));
        assert requests.equals(Collections.singletonList("v3.31 POST /api/households/shopping/lists token {\"name\":\"Nakupovalni seznam\"}")) : requests;

        // A recipe with nothing to leave out goes as a whole, and Mealie multiplies its amounts. This one says no servings.
        requests.clear();
        List<String> eggs = lines(shop(mealie, SHOP, PALACINKE, 2, none));
        assert eggs.equals(Collections.singletonList("2 jajca")) : eggs;
        assert requests.equals(Arrays.asList("v3.31 GET /api/recipes/" + PALACINKE + " token ",
            "v3.31 POST /api/households/shopping/lists/" + SHOP + "/recipe token [{\"recipeId\":\"" + PALACINKE + "\",\"recipeIncrementQuantity\":2}]")) : requests;
        assert took("4 jajce") : bought;
        assert shop(mealie, SHOP, PALACINKE, 0, none).size() == 1 && took("2 jajce") : bought;

        // Lines that were ticked stay off the list, also when the recipe was read again since. So does a line with nothing in it.
        List<Recipe.Ingredient> stew = source("v3.31").recipe(GOLAZ).ingredients();
        List<Recipe.Ingredient> have = new ArrayList<>();
        for (Recipe.Ingredient line : stew) if (Arrays.asList("paprika", "česen", "7-spice blend").contains(line.name(1)) || "sol in poper po okusu".equals(line.note)) have.add(line);
        assert have.size() == 4 : have.size();
        requests.clear();
        // What it says that went is the recipe's lines, for the servings it is for.
        List<String> went = lines(shop(mealie, MARKET.toUpperCase(Locale.ROOT), GOLAZ, 6, have));
        assert went.equals(Arrays.asList("800 g goveje meso, na kocke", "3 čebule", "kumina, pinch", "1 Polenta")) : went;
        assert took("1200 goveje meso", "4.5 čebula", "0 kumina", "1.5 Polenta") : bought;
        // A line and one that says the same are two, of which only as many stay off as were ticked.
        assert shop(mealie, SHOP, LAZANJA, 4, mealie.recipe(LAZANJA).ingredients().subList(0, 1)).size() == 3;
        assert took("1 jajce", "500 paradižnik", "250 mleko", "2 žlica moke") : bought;

        // What the household has on hand stays off too, in the recipe and in one inside it, though not another household's.
        for (String flavor : new String[] {"v3.31", "v3.0", "v2.3"}) {
            MealieSource each = source(flavor);
            requests.clear();
            assert shop(each, SHOP, LAZANJA, 2, none).size() == 4;
            assert took("0.5 jajce", "0.5 jajce", "250 paradižnik", "125 mleko", "1 žlica moke") : flavor + " " + bought;
            // The first time the household's name is asked for, or by v2.3, whose foods name none, the older place is found.
            assert requests.size() == 3 : requests;
            requests.clear();
            assert shop(each, SHOP, LAZANJA, 4, none).size() == 4 && took("1 jajce", "1 jajce", "500 paradižnik", "250 mleko", "2 žlica moke") && requests.size() == 2 : requests;
            // The recipe's own lines say so too: the butter, and a recipe inside it of which the household has everything.
            StringBuilder here = new StringBuilder();
            for (Recipe.Ingredient line : each.recipe(LAZANJA).ingredients()) here.append(line.header ? "" : line.onHand ? "+" : "-");
            assert here.toString().equals("---+-+") : flavor + " " + here;
        }
        // All that was wanted is on hand, so nothing is sent.
        List<Recipe.Ingredient> rest = new ArrayList<>();
        for (Recipe.Ingredient line : mealie.recipe(LAZANJA).ingredients()) if (!"maslo".equals(line.food)) rest.add(line);
        requests.clear();
        assert shop(mealie, SHOP, LAZANJA, 4, rest).isEmpty() && requests.size() == 1 && took() : requests;
        // Whose the token is cannot be asked just now. The recipe shows without what is on hand, and asks no more of it
        // than once. On a list it would bring what the household has, so there it waits for an answer.
        MealieSource unsaid = source("v3.31");
        selfless = true;
        requests.clear();
        for (Recipe.Ingredient line : unsaid.recipe(LAZANJA).ingredients()) assert !line.onHand : line.food;
        int asked = 0;
        for (String request : requests) if (request.contains("/api/users/self")) asked++;
        // Once for the foods, and once for the recipe's own page.
        assert asked == 2 : requests;
        assert kind(() -> shop(unsaid, SHOP, LAZANJA, 4, none)) == RecipeSource.SourceException.Kind.SERVER && took() && !last().contains("POST") : requests;
        selfless = false;
        assert shop(unsaid, SHOP, LAZANJA, 4, none).size() == 4 && took("1 jajce", "1 jajce", "500 paradižnik", "250 mleko", "2 žlica moke") : bought;

        // An older Mealie takes a recipe at the older place, which is remembered, as is not a list that is gone.
        MealieSource older = source("v2.3");
        requests.clear();
        assert shop(older, SHOP, PALACINKE, 1, none).size() == 1 && took("2 jajce");
        assert requests.size() == 3 && requests.get(1).startsWith("v2.3 POST /api/households/shopping/lists/" + SHOP + "/recipe token [") : requests;
        assert last().equals("v2.3 POST /api/households/shopping/lists/" + SHOP + "/recipe/" + PALACINKE + " token {\"recipeIncrementQuantity\":1}") : last();
        requests.clear();
        assert shop(older, SHOP, PALACINKE, 1, none).size() == 1 && took("2 jajce") && requests.size() == 2 : requests;
        requests.clear();
        RecipeSource.SourceException gone = failure(() -> shop(mealie, MISSING, PALACINKE, 1, none));
        assert gone.kind == RecipeSource.SourceException.Kind.NOT_FOUND && "Mealie no longer has this shopping list.".equals(gone.getMessage()) && requests.size() == 3 : gone.getMessage();
        requests.clear();
        assert shop(mealie, SHOP, PALACINKE, 1, none).size() == 1 && took("2 jajce") && last().contains("/recipe token [") && requests.size() == 2 : requests;
        // A recipe that kept its lines as text goes as they are.
        assert shop(older, SHOP, JUHA, 4, Collections.singletonList(older.recipe(JUHA).ingredients().get(1))).size() == 1 && took("1 1 l vode") : bought;

        // A recipe that is gone, and ids that are none, which are not sent.
        assert kind(() -> shop(mealie, SHOP, MISSING, 1, none)) == RecipeSource.SourceException.Kind.NOT_FOUND;
        requests.clear();
        assert kind(() -> shop(mealie, "../" + SHOP, PALACINKE, 1, none)) == RecipeSource.SourceException.Kind.NOT_FOUND;
        assert kind(() -> shop(mealie, null, PALACINKE, 1, none)) == RecipeSource.SourceException.Kind.NOT_FOUND;
        assert kind(() -> shop(mealie, SHOP, "palacinke", 1, none)) == RecipeSource.SourceException.Kind.NOT_FOUND && requests.isEmpty() : requests;
        // A user who may not change the list, and a login page in front of a session that has ended.
        RecipeSource.SourceException refused = failure(() -> shop(source("readonly"), SHOP, PALACINKE, 1, none));
        assert refused.kind == RecipeSource.SourceException.Kind.READ_ONLY && "Mealie refused to change the shopping list: Permission denied. The token's user may not.".equals(refused.getMessage()) : refused.getMessage();
        assert kind(() -> source("readonly").newShoppingList("Seznam")) == RecipeSource.SourceException.Kind.READ_ONLY;
        assert kind(() -> shop(source("lapsed"), SHOP, PALACINKE, 1, none)) == RecipeSource.SourceException.Kind.NOT_API;
        // The answer is the whole list, which can be more than the plugin reads. What it says is done all the same.
        assert took();
        assert shop(source("long"), SHOP, PALACINKE, 1, none).size() == 1 && took("2 jajce");
        assert kind(() -> source("v2.2").shoppingLists()) == RecipeSource.SourceException.Kind.NOT_API;
    }

    static List<String> lines(List<Recipe.Ingredient> ingredients) {
        List<String> lines = new ArrayList<>();
        for (Recipe.Ingredient ingredient : ingredients) lines.add(ingredient.line(1, Language.ENGLISH));
        return lines;
    }

    /** Whether exactly these lines went on a list since the last time this was asked. */
    static boolean took(String... lines) {
        List<String> went = new ArrayList<>(bought);
        if (!went.equals(Arrays.asList(lines))) return false;
        bought.clear();
        return true;
    }

    static void failures() throws Exception {
        MealieSource mealie = source("v3.31");
        int before = requests.size();
        assert kind(() -> mealie.recipe("golaz/../../users")) == RecipeSource.SourceException.Kind.NOT_FOUND && requests.size() == before;
        RecipeSource.SourceException gone = failure(() -> mealie.recipe(MISSING));
        assert gone.kind == RecipeSource.SourceException.Kind.NOT_FOUND && gone.getMessage().equals("Mealie has no recipe at /api/recipes/" + MISSING + ": No Entry Found.") : gone.getMessage();
        // A token refused, also one revoked.
        RecipeSource.SourceException wrongToken = failure(() -> new MealieSource(servers.get("v3.31"), "wrong", new Http(), NOW).mealPlan(TODAY, TODAY));
        assert wrongToken.kind == RecipeSource.SourceException.Kind.AUTH && wrongToken.getMessage().contains("profile > API Tokens") : wrongToken.getMessage();
        RecipeSource.SourceException revoked = failure(() -> source("revoked").recipes("", RecipeSource.Order.NAME, 1));
        assert revoked.kind == RecipeSource.SourceException.Kind.AUTH && revoked.getMessage().startsWith("Mealie refused the API token: Unauthorized.") : revoked.getMessage();
        // Something that sends the token back never gets it into a message.
        RecipeSource.SourceException echoed = failure(() -> source("echo").recipes("", RecipeSource.Order.NAME, 1));
        assert echoed.kind == RecipeSource.SourceException.Kind.AUTH && !echoed.getMessage().contains(TOKEN) && echoed.getMessage().contains("Bearer [token]") : echoed.getMessage();
        // Things in front of Mealie: a proxy while it is stopped, its 404, a web page, a password prompt.
        RecipeSource.SourceException proxy = failure(() -> source("proxy").mealPlan(TODAY, TODAY));
        assert proxy.kind == RecipeSource.SourceException.Kind.NETWORK && proxy.getMessage().startsWith("Mealie, or something in front of it, answered HTTP 502.") : proxy.getMessage();
        RecipeSource.SourceException proxyMissing = failure(() -> source("proxy").recipe(GOLAZ));
        assert proxyMissing.kind == RecipeSource.SourceException.Kind.NETWORK && proxyMissing.getMessage().startsWith("Something in front of Mealie answered 404") : proxyMissing.getMessage();
        RecipeSource.SourceException page = failure(() -> source("web").probe());
        assert page.kind == RecipeSource.SourceException.Kind.NOT_API && page.getMessage().startsWith("The address answered with a web page, not Mealie's API.") : page.getMessage();
        RecipeSource.SourceException gate = failure(() -> source("gate").recipes("", RecipeSource.Order.NAME, 1));
        assert gate.kind == RecipeSource.SourceException.Kind.NOT_API && gate.getMessage().startsWith("The address answered HTTP 401 with a web page") : gate.getMessage();
        // With a path that was left out, the trouble also says so.
        RecipeSource.SourceException under = failure(() -> new MealieSource(servers.get("web") + "/mealie", TOKEN, new Http(), NOW).recipes("", RecipeSource.Order.NAME, 1));
        assert under.getMessage().endsWith("Mealie runs only at the root of an address, so /mealie was left out of it.") : under.getMessage();
        // Mealie's own trouble: its plain 500, one it says in JSON, and a request it found wrong.
        RecipeSource.SourceException broken = failure(() -> source("broken").recipe(GOLAZ));
        assert broken.kind == RecipeSource.SourceException.Kind.NETWORK && broken.getMessage().contains("HTTP 500") : broken.getMessage();
        RecipeSource.SourceException failing = failure(() -> source("failing").recipe(GOLAZ));
        assert failing.kind == RecipeSource.SourceException.Kind.SERVER && failing.getMessage().equals("Mealie answered HTTP 500: database is locked.") : failing.getMessage();
        RecipeSource.SourceException strict = failure(() -> source("strict").mealPlan(TODAY, TODAY));
        assert strict.kind == RecipeSource.SourceException.Kind.SERVER && strict.getMessage().equals("Mealie answered HTTP 422: start_date: Input should be a valid date.") : strict.getMessage();
        // A route an old Mealie lacks, and a server nobody answers at, named without a user name or password.
        RecipeSource.SourceException noRoute = failure(() -> new MealieSource(servers.get("v2.2"), TOKEN, new Http(), NOW).mealPlan(TODAY, TODAY));
        assert noRoute.kind == RecipeSource.SourceException.Kind.NOT_API && noRoute.getMessage().startsWith("Mealie has nothing at /api/households/mealplans") : noRoute.getMessage();
        RecipeSource.SourceException away = failure(() -> new MealieSource("http://kuhinja:geslo@127.0.0.1:1", TOKEN, new Http(), NOW).recipes("", RecipeSource.Order.NAME, 1));
        assert away.kind == RecipeSource.SourceException.Kind.NETWORK && away.getMessage().startsWith("Could not reach Mealie at 127.0.0.1:1:") && !away.getMessage().contains("geslo")
            : away.getMessage();
    }

    // The servers.

    static void start(String flavor) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        // Several at once, as a real one.
        server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool(task -> {
            Thread thread = new Thread(task);
            thread.setDaemon(true);
            return thread;
        }));
        server.createContext("/", exchange -> {
            try {
                answer(flavor, exchange);
            } catch (RuntimeException bug) {
                wrong.add(flavor + " " + bug);
                send(exchange, 599, "");
            }
        });
        server.start();
        running.add(server);
        servers.put(flavor, "http://127.0.0.1:" + server.getAddress().getPort());
        made.put(flavor + " golaz", "2026-11-17T18:00:00");
    }

    static void answer(String flavor, HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getRawPath();
        String query = exchange.getRequestURI().getRawQuery();
        String auth = exchange.getRequestHeaders().getFirst("Authorization");
        boolean keyed = ("Bearer " + TOKEN).equals(auth);
        String body = read(exchange.getRequestBody());
        requests.add(flavor + " " + method + " " + path + (query == null ? "" : "?" + query) + " " + (auth == null ? "-" : keyed ? "token" : "other") + " " + body);
        if (path.endsWith("/") && path.length() > 1) wrong.add("Trailing slash " + path);
        if (exchange.getRequestHeaders().getFirst("X-HTTP-Method-Override") != null) wrong.add("A method override to " + path);
        if (body.length() > 0 && !exchange.getRequestHeaders().getFirst("Content-Type").startsWith("application/json")) wrong.add("Not JSON to " + path);
        if (path.equals("/hop")) {
            exchange.getResponseHeaders().add("Location", "/api/media/recipes/" + GOLAZ + "/images/original.webp#Ab34");
            send(exchange, 302, "");
            return;
        }
        if (path.startsWith("/api/media/")) {
            if (auth != null) wrong.add("A token with a picture " + path);
            if (query != null) wrong.add("A query with a picture " + path);
            if (path.equals("/api/media/recipes/" + GOLAZ + "/images/original.webp") || path.equals("/api/media/recipes/" + GOLAZ + "/images/min-original.webp")) {
                sendAs(exchange, 200, "WEBP", "image/webp");
            } else if (path.equals("/api/media/recipes/" + POTICA + "/assets/testo.jpg")) {
                sendAs(exchange, 200, "JPEG", "image/jpeg");
            } else {
                send(exchange, 404, "{\"detail\":\"Not Found\"}");
            }
            return;
        }
        if (path.equals("/api/app/about") && auth != null) wrong.add("A token to " + path);
        if (path.startsWith("/api/recipes/timeline")) wrong.add("A timeline event");
        switch (flavor) {
            case "proxy":
                if (path.startsWith("/api/recipes/")) send(exchange, 404, "404 page not found");
                else send(exchange, 502, "<html><body><h1>502 Bad Gateway</h1></body></html>");
                return;
            case "web":
                send(exchange, 200, "<!DOCTYPE html><html><body>Home</body></html>");
                return;
            case "walled":
                // A filter reads like an attack on a database.
                if (shutOut || (query != null && query.contains("queryFilter="))) {
                    send(exchange, 403, "<html><head><title>403 Forbidden</title></head><body><h1>This request was blocked</h1></body></html>");
                    return;
                }
                break;
            case "gate":
                send(exchange, 401, "<html><body>Sign in to continue</body></html>");
                return;
            case "broken":
                sendAs(exchange, 500, "Internal Server Error", "text/plain");
                return;
            case "failing":
                send(exchange, 500, "{\"detail\":\"database is locked\"}");
                return;
            case "strict":
                send(exchange, 422, "{\"detail\":[{\"type\":\"date_from_datetime_parsing\",\"loc\":[\"query\",\"start_date\"],\"msg\":\"Input should be a valid date\",\"input\":\"x\"}]}");
                return;
            case "refusing":
                send(exchange, 400, "{\"detail\":\"Search is not available\"}");
                return;
            case "echo":
                send(exchange, 401, "{\"detail\":\"Bad header Authorization: " + auth + "\"}");
                return;
            default:
        }
        if (path.equals("/api/app/about")) {
            String version = flavor.equals("v3.0") ? "v3.0.2" : flavor.equals("v2.3") ? "v2.3.0" : flavor.equals("v2.2") ? "v2.2.0" : flavor.equals("nightly") ? "nightly" : "v3.31.0";
            send(exchange, 200, "{\"production\":true,\"version\":\"" + version + "\",\"demoStatus\":false,\"allowSignup\":false,\"defaultGroupSlug\":\"home\",\"defaultHouseholdSlug\":\"family\"}");
            return;
        }
        if (!keyed || flavor.equals("revoked")) {
            exchange.getResponseHeaders().add("WWW-Authenticate", "Bearer");
            send(exchange, 401, flavor.equals("revoked") ? "{\"detail\":\"Unauthorized\"}" : "{\"detail\":\"Could not validate credentials\"}");
            return;
        }
        Map<String, String> params = params(query);
        boolean v2 = flavor.equals("v2.3");
        boolean before25 = v2 || flavor.equals("v2.2");
        boolean v331 = !flavor.equals("v3.0") && !before25;
        if (flavor.equals("v2.2") && path.startsWith("/api/households")) {
            send(exchange, 404, "{\"detail\":\"Not Found\"}");
            return;
        }
        if ("GET".equals(method) && path.equals("/api/users/self")) {
            if (selfless) {
                send(exchange, 503, "{\"detail\":\"Try again later\"}");
                return;
            }
            send(exchange, 200, "{\"id\":\"9e8d7c6b-5a49-4382-9172-6a5b4c3d2e1f\",\"username\":\"kuhinja\",\"fullName\":\"Kuhinja\",\"group\":\"Home\",\"household\":\"Family\","
                + (flavor.equals("noslug") ? "" : "\"householdId\":\"" + FAMILY + "\",")
                + "\"groupId\":\"0a1b2c3d-4e5f-4061-8172-93a4b5c6d7e8\",\"groupSlug\":\"home\",\"householdSlug\":\"family\",\"admin\":false}");
            return;
        }
        if ("GET".equals(method) && path.equals("/api/households/cookbooks")) {
            if (!"-1".equals(params.get("perPage"))) wrong.add("Cookbooks in pages");
            List<Object> books = new ArrayList<>();
            if (!flavor.equals("names")) {
                if (!flavor.equals("alone")) {
                    books.add(cookbook(EVERYTHING, "Vse", 3, "", FAMILY));
                    books.add(cookbook(QUICK, " Hitre večerje ", 2, "totalTime <= 30", FAMILY));
                    books.add(cookbook("c4d5e6f7-0819-42a3-b4c5-d6e7f8091a2b", "Sosedova", 1, "tags.name IN [\"sosed\"]", "6e5d4c3b-2a19-4087-9e6d-5c4b3a291807"));
                    books.add(cookbook("c5d5e6f7-0819-42a3-b4c5-d6e7f8091a2b", "  ", 1, "", FAMILY));
                    books.add(cookbook("zvezek", "Brez pravega id", 1, "", FAMILY));
                }
                books.add(cookbook(SUNDAY, "Nedeljska kosila", 1, "recipeCategory.name IN [\"nedelja\"]", FAMILY));
            }
            send(exchange, 200, Json.write(map("page", 1, "per_page", -1, "total", books.size(), "total_pages", 1, "items", books, "next", null, "previous", null)));
            return;
        }
        if ("GET".equals(method) && path.equals("/api/recipes")) {
            recipeList(flavor, exchange, params, v331, v2, before25);
            return;
        }
        if ("GET".equals(method) && path.startsWith("/api/recipes/")) {
            String key = path.substring("/api/recipes/".length());
            Map<String, Object> recipe = recipe(flavor, key, v331, v2);
            if (recipe == null) send(exchange, 404, "{\"detail\":{\"message\":\"No Entry Found\",\"error\":true,\"exception\":null}}");
            else send(exchange, 200, Json.write(recipe));
            return;
        }
        if ("GET".equals(method) && path.startsWith("/api/households/self/recipes/")) {
            String slug = path.substring("/api/households/self/recipes/".length());
            Map<String, Object> recipe = recipe(flavor, slug, v331, v2);
            // Before 2.5 the route is missing, which FastAPI answers in its own words. Mealie's own for a recipe it does not find says so.
            if (before25) send(exchange, 404, "{\"detail\":\"Not Found\"}");
            else if (recipe == null || flavor.equals("vanishing")) send(exchange, 404, "{\"detail\":\"Recipe not found\"}");
            else send(exchange, 200, Json.write(map("recipeId", flavor.equals("renamed") ? RICET : recipe.get("id"), "lastMade", made.get(flavor + " " + slug))));
            return;
        }
        if (path.matches("/api/recipes/[a-z-]+/last-made")) {
            if (!"PATCH".equals(method)) {
                send(exchange, 405, "{\"detail\":\"Method Not Allowed\"}");
                return;
            }
            if (flavor.equals("readonly")) {
                send(exchange, 403, "{\"detail\":{\"message\":\"Permission denied\",\"error\":true,\"exception\":null}}");
                return;
            }
            Object timestamp = Json.object(Json.parse(body)).get("timestamp");
            if (!(timestamp instanceof String) || MealieSource.instant(timestamp) == null) {
                send(exchange, 422, "{\"detail\":[{\"loc\":[\"body\",\"timestamp\"],\"msg\":\"Field required\"}]}");
                return;
            }
            String slug = path.split("/")[3];
            made.put(flavor + " " + slug, (String) timestamp);
            send(exchange, 200, Json.write(recipe(flavor, slug, v331, v2)));
            return;
        }
        if (path.startsWith("/api/households/shopping/lists")) {
            shoppingLists(flavor, exchange, method, path.substring("/api/households/shopping/lists".length()), params, body, v331, v2);
            return;
        }
        if ("GET".equals(method) && path.equals("/api/households/mealplans")) {
            if (!"-1".equals(params.get("perPage"))) wrong.add("A plan in pages");
            send(exchange, 200, Json.write(plan(flavor, params, v331, v2)));
            return;
        }
        send(exchange, 404, "{\"detail\":\"Not Found\"}");
    }

    /**
     * The shopping lists. Both ways to add a recipe answer with the whole list. A list that is not there is a 404 in
     * FastAPI's own words, the same as a place that is not there, but for v2.3, which does not expect it. A line sent back
     * must be one of the recipe's as it was sent, but for one that stands for another recipe, which may have fewer lines.
     */
    static void shoppingLists(String flavor, HttpExchange exchange, String method, String rest, Map<String, String> params, String body, boolean v331, boolean v2) throws IOException {
        if ("GET".equals(method) && rest.isEmpty()) {
            if (!"-1".equals(params.get("perPage"))) wrong.add("Shopping lists in pages");
            send(exchange, 200, Json.write(map("page", 1, "per_page", -1, "total", 3, "total_pages", 1, "next", null, "previous", null, "items", list(
                map("id", MARKET, "name", " Tržnica ", "extras", map(), "householdId", FAMILY), map("id", SHOP, "name", null, "extras", map(), "householdId", FAMILY), map("id", "seznam", "name", "Brez pravega id")))));
            return;
        }
        if (!"POST".equals(method)) {
            send(exchange, 405, "{\"detail\":\"Method Not Allowed\"}");
            return;
        }
        if (flavor.equals("readonly")) {
            send(exchange, 403, "{\"detail\":{\"message\":\"Permission denied\",\"error\":true,\"exception\":null}}");
            return;
        }
        if (flavor.equals("lapsed")) {
            send(exchange, 200, "<!DOCTYPE html><html><body>Sign in to continue</body></html>");
            return;
        }
        Object sent = Json.parse(body);
        if (rest.isEmpty()) {
            send(exchange, 201, Json.write(map("id", MADE, "name", Json.object(sent).get("name"), "listItems", list())));
            return;
        }
        String[] parts = rest.split("/");
        boolean several = parts.length == 3;
        if (several && v2) {
            send(exchange, 405, "{\"detail\":\"Method Not Allowed\"}");
            return;
        }
        if (!Arrays.asList(MARKET, SHOP, MADE).contains(parts[1])) {
            send(exchange, v2 ? 500 : 404, v2 ? "{\"detail\":{\"message\":\"An unexpected error occurred\",\"error\":true,\"exception\":null}}" : "{\"detail\":\"Not Found\"}");
            return;
        }
        Map<String, Object> wanted = Json.object(several && Json.list(sent).size() == 1 ? Json.list(sent).get(0) : sent);
        Map<String, Object> recipe = recipe(flavor, several ? Json.text(wanted.get("recipeId")) : parts[3], v331, v2);
        if (!"recipe".equals(parts[2]) || recipe == null || several == (sent instanceof Map) || !(wanted.get("recipeIncrementQuantity") instanceof Double)) {
            wrong.add("To a shopping list " + rest + " " + body);
            send(exchange, 422, "{\"detail\":[]}");
            return;
        }
        List<Object> own = Json.list(recipe.get("recipeIngredient"));
        boolean whole = wanted.get("recipeIngredients") == null;
        double times = (Double) wanted.get("recipeIncrementQuantity");
        for (Object line : whole ? own : Json.list(wanted.get("recipeIngredients"))) {
            boolean stands = false;
            for (Object each : own) {
                Map<String, Object> there = new LinkedHashMap<>(Json.object(each));
                Map<String, Object> here = new LinkedHashMap<>(Json.object(line));
                if (there.get("referencedRecipe") != null && here.get("referencedRecipe") != null) {
                    there.put("referencedRecipe", null);
                    here.put("referencedRecipe", null);
                }
                stands |= Json.write(there).equals(Json.write(here));
            }
            if (!stands) wrong.add("Not a line of the recipe's " + Json.write(line));
            buy(Json.object(line), times, whole && v331);
        }
        if (flavor.equals("long")) send(exchange, 200, "[\"" + filled("x", 4 * 1024 * 1024) + "\"]");
        else send(exchange, 200, Json.write(map("id", parts[1], "name", "Tržnica", "listItems", list(), "recipeReferences", list(map("recipeId", recipe.get("id"), "recipeQuantity", times)))));
    }

    /** One line goes on the list, or the lines of the recipe it stands for. Only the newest leaves out what is on hand, and only when it was sent no lines. */
    static void buy(Map<String, Object> line, double times, boolean leavesOut) {
        Map<String, Object> food = Json.object(line.get("food"));
        if (leavesOut && Json.list(food.get("householdsWithIngredientFood")).contains("family")) return;
        double amount = Json.number(line.get("quantity"), 0) * times;
        List<Object> inside = Json.list(Json.path(line, "referencedRecipe", "recipeIngredient"));
        for (Object each : inside) buy(Json.object(each), amount, leavesOut);
        if (!inside.isEmpty()) return;
        String name = !food.isEmpty() ? Json.text(food.get("name")) : line.get("referencedRecipe") != null ? Json.text(Json.path(line, "referencedRecipe", "name")) : Json.text(line.get("note"));
        bought.add(Json.text(amount) + " " + name);
    }

    static Map<String, Object> cookbook(String id, String name, int position, String filter, String household) {
        return map("id", id, "name", name, "description", "", "slug", name.trim().toLowerCase(Locale.ROOT).replace(' ', '-'), "position", position, "public", false, "queryFilterString", filter,
            "groupId", "0a1b2c3d-4e5f-4061-8172-93a4b5c6d7e8", "householdId", household, "queryFilter", map("parts", list()));
    }

    /** Recipes to look through by name: soups and mushrooms, thirty of biscuits and thirty that only mention them, and a page of cakes. */
    static List<Map<String, Object>> larder() {
        List<Map<String, Object>> all = new ArrayList<>();
        all.add(shelved("Bučna juha", "", null));
        all.add(shelved("Kremna juha z gobami", "", "2026-11-03T12:00:00"));
        all.add(shelved("Rižota z gobami", "", "2026-11-02T12:00:00"));
        all.add(shelved("Ajdova kaša", "Dobra juha in gobe zraven.", null));
        all.add(shelved("Gobova juha", "", "2026-11-01T12:00:00"));
        for (int i = 30; i >= 1; i--) {
            all.add(shelved(String.format("Piškoti %02d", i), "", null));
            all.add(shelved(String.format("Aranžma %02d", i), "Podlaga so piškoti.", null));
        }
        for (int i = 1; i <= 24; i++) all.add(shelved(String.format("Ajdova torta %02d", i), "", null));
        all.add(shelved("Biskvit", "Za vsako torto. Torta brez njega ni torta.", null));
        return all;
    }

    static Map<String, Object> shelved(String name, String description, String made) {
        return map("id", UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)).toString(), "slug", fold(name).replace(' ', '-'), "name", name, "description", description, "image", null,
            "totalTime", null, "createdAt", "2026-09-01T08:00:00", "lastMade", made);
    }

    /** The recipes, each as its summary: Golaž, Ričet and 28 more, and on v2.3 an old soup kept as text. */
    static List<Map<String, Object>> all(String flavor, boolean v331, boolean v2) {
        if (flavor.equals("names")) return larder();
        List<Map<String, Object>> all = new ArrayList<>();
        all.add(summary(recipe(flavor, GOLAZ, v331, v2)));
        all.add(summary(recipe(flavor, RICET, v331, v2)));
        if (v2) all.add(summary(recipe(flavor, JUHA, v331, v2)));
        for (int i = 1; i <= 28; i++) {
            String number = String.format("%02d", i);
            Map<String, Object> recipe = map("id", "00000000-0000-4000-8000-0000000000" + number, "slug", "recept-" + number, "name", "Recept " + number, "image", null,
                "recipeServings", 2, "recipeYieldQuantity", 0, "recipeYield", "", "totalTime", null, "prepTime", null, "performTime", null,
                "createdAt", "2026-09-" + number + "T08:00:00", "lastMade", i == 5 ? "2026-11-01T12:00:00" : null);
            if (v331) recipe.put("totalTimeSeconds", null);
            all.add(recipe);
        }
        return all;
    }

    static Map<String, Object> summary(Map<String, Object> recipe) {
        Map<String, Object> summary = new LinkedHashMap<>(recipe);
        for (String detail : new String[] {"recipeIngredient", "recipeInstructions", "settings", "notes", "nutrition"}) summary.remove(detail);
        return summary;
    }

    /**
     * The list in pages. Fields to order by are camelCase from 2.5 and snake_case before, and v2.2 here has no last made.
     * A field the server does not have is Mealie's 400 for an invalid order_by statement. A search takes any one of its
     * words, in the name or the description, and lists the names that hold it as a whole first, as Mealie does on SQLite.
     */
    static void recipeList(String flavor, HttpExchange exchange, Map<String, String> params, boolean v331, boolean v2, boolean before25) throws IOException {
        if (listless) {
            send(exchange, 500, "{\"detail\":\"database is locked\"}");
            return;
        }
        List<Map<String, Object>> items = new ArrayList<>(all(flavor, v331, v2));
        final String search = params.get("search");
        if (search != null) {
            // Words in quotation marks are asked for as they stand.
            boolean quoted = search.startsWith("\"") && search.endsWith("\"");
            String[] words = quoted ? new String[] {fold(search.replace("\"", ""))} : fold(search).split(" +");
            List<Map<String, Object>> found = new ArrayList<>();
            for (Map<String, Object> recipe : items) {
                String text = fold(Json.text(recipe.get("name"))) + "\n" + fold(Json.text(recipe.get("description")));
                for (String word : words) if (!word.isEmpty() && text.contains(word) && !found.contains(recipe)) found.add(recipe);
            }
            items = found;
        }
        String filter = params.get("queryFilter");
        String book = params.get("cookbook");
        if (book != null) {
            if (book.equals(SUNDAY)) {
                List<Map<String, Object>> found = new ArrayList<>();
                for (Map<String, Object> recipe : items) if (GOLAZ.equals(recipe.get("id")) || RICET.equals(recipe.get("id"))) found.add(recipe);
                items = found;
            } else if (book.equals(EVERYTHING)) {
                // With no filter of the cookbook's own, the one asked for is forgotten.
                if (!v331) filter = null;
            } else {
                send(exchange, 404, "{\"detail\":\"cookbook not found\"}");
                return;
            }
        }
        if (filter != null) {
            Runnable first = meanwhile;
            meanwhile = null;
            if (first != null) first.run();
            if (shaking > 0 && --shaking == 0) {
                send(exchange, shakes, "{\"detail\":\"database is locked\"}");
                return;
            }
            if (flavor.equals("plain")) {
                send(exchange, 400, "{\"detail\":\"invalid query string: 'RecipeModel' object has no attribute 'name_normalized'\"}");
                return;
            }
            List<Map<String, Object>> found = new ArrayList<>();
            for (Map<String, Object> recipe : items) if (passes(filter, fold(Json.text(recipe.get("name"))))) found.add(recipe);
            items = found;
        }
        String by = params.containsKey("orderBy") ? params.get("orderBy") : "name";
        Map<String, String> fields = new HashMap<>();
        fields.put("name", "name");
        fields.put(before25 ? "created_at" : "createdAt", "createdAt");
        if (!flavor.equals("v2.2")) fields.put(before25 ? "last_made" : "lastMade", "lastMade");
        if (!fields.containsKey(by)) {
            send(exchange, 400, "{\"detail\":\"Invalid order_by statement \\\"" + by + "\\\": \\\"" + by + "\\\" is invalid\"}");
            return;
        }
        final String field = fields.get(by);
        final boolean down = "desc".equals(params.get("orderDirection"));
        final boolean nullsLast = "last".equals(params.get("orderByNullPosition"));
        Collections.sort(items, (a, b) -> {
            if (search != null) {
                boolean one = fold(Json.text(a.get("name"))).contains(fold(search));
                if (one != fold(Json.text(b.get("name"))).contains(fold(search))) return one ? -1 : 1;
            }
            String x = Json.text(a.get(field));
            String y = Json.text(b.get(field));
            if (x.isEmpty() != y.isEmpty()) return x.isEmpty() == nullsLast ? 1 : -1;
            int order = field.equals("name") ? fold(x).compareTo(fold(y)) : x.compareTo(y);
            return down ? -order : order;
        });
        int page = Integer.parseInt(params.containsKey("page") ? params.get("page") : "1");
        int perPage = Integer.parseInt(params.containsKey("perPage") ? params.get("perPage") : "50");
        int pages = (items.size() + perPage - 1) / perPage;
        List<Map<String, Object>> shown = page < 1 ? new ArrayList<Map<String, Object>>() : items.subList(Math.min(items.size(), (page - 1) * perPage), Math.min(items.size(), page * perPage));
        Map<String, Object> answer = map("page", page, "per_page", perPage, "total", items.size(), "total_pages", pages, "items", shown,
            "next", page < pages ? "/recipes?page=" + (page + 1) + "&perPage=" + perPage : null, "previous", page > 1 ? "/recipes?page=" + (page - 1) + "&perPage=" + perPage : null);
        send(exchange, 200, Json.write(answer));
    }

    /** A name against a filter such as nameNormalized LIKE "%juha%" AND nameNormalized NOT LIKE "%gob%", with one kind of joining word. */
    static boolean passes(String filter, String name) {
        boolean any = filter.contains(" OR ");
        for (String part : filter.split(any ? " OR " : " AND ")) {
            java.util.regex.Matcher like = java.util.regex.Pattern.compile("nameNormalized (NOT )?LIKE \"%([a-z0-9]+)%\"").matcher(part);
            if (!like.matches()) {
                wrong.add("A filter " + filter);
                return false;
            }
            if (name.contains(like.group(2)) == (like.group(1) == null)) {
                if (any) return true;
            } else if (!any) {
                return false;
            }
        }
        return !any;
    }

    static Map<String, Object> recipe(String flavor, String key, boolean v331, boolean v2) {
        if (key.equals(GOLAZ) || key.equals("golaz")) {
            Map<String, Object> recipe = map("id", GOLAZ, "slug", flavor.equals("noslug") ? "" : "golaz", "name", "Golaž", "description", "Kot pri babici.", "image", golazPicture,
                "recipeServings", 4, "recipeYieldQuantity", 0, "recipeYield", "", "orgURL", "https://example.org/golaz",
                "prepTime", "20 minutes", "performTime", "1 hour 30 minutes", "totalTime", "2½ hours", "createdAt", "2026-10-01T08:00:00", "lastMade", made.get(flavor + " golaz"));
            if (v331) {
                recipe.put("prepTimeSeconds", 1200);
                recipe.put("performTimeSeconds", 5400);
                recipe.put("totalTimeSeconds", 9000);
                // The words say otherwise, so the seconds are seen to win.
                recipe.put("totalTime", "3 hours");
            }
            recipe.put("recipeIngredient", list(
                line("Meso", 800, unit("gram", "grams", "g", "", true), food("goveje meso", ""), "na kocke", "R1"),
                line(null, 3, null, food("čebula", "čebule"), "", "R2"),
                line(null, 1, unit("tablespoon", "tablespoons", "tbsp", "tbsps", false), food("paprika", "paprike"), "", "R3"),
                line(null, 0, null, null, "sol in poper po okusu", "R4"),
                line(null, null, unit("pinch", "pinches", "", "", false), food("kumina", ""), "", "R5"),
                withRecipe(line("Za postrežbo", 1, null, null, "", "R6"), "Polenta"),
                line(null, 2, null, null, "7-spice blend", "R7"),
                line(null, 3, unit("clove", "cloves", "", "cl.", true), food("česen", "česna"), "", "R9"),
                line(null, 0, null, null, "", "R8")));
            Map<String, Object> stew = step("Kuhanje", "Dušenje", "Duši 90 minut.", v331 ? 5400 : null, "R4");
            if (v331) {
                stew.put("noteReferences", list(map("referenceId", "N1"), map("referenceId", "N404"), map("referenceId", "N1")));
                recipe.put("notes", list(map("title", "Namig", "text", "Golaž je boljši naslednji dan.", "referenceId", "N1"),
                    map("title", "", "text", "Splošna opomba.", "referenceId", "N2")));
            } else {
                recipe.put("notes", list(map("title", "Namig", "text", "Golaž je boljši naslednji dan.")));
            }
            recipe.put("recipeInstructions", list(
                step("Priprava", "", "Meso **popeci** na masti.", v331 ? 600 : null, "R1"),
                step("", "", "Dodaj čebulo in papriko.", v331 ? 0 : null, "R2", "R3", "R4", "R404"),
                stew,
                step("", "", "  ", null),
                step("", "", "Postrezi s polento.", null, "R6", "R6"),
                step("", "Pusti počivati 10 minut.", "", null)));
            recipe.put("settings", v2 || flavor.equals("v3.0") ? map("public", true, "showNutrition", false, "disableAmount", false) : map("public", true, "showNutrition", false));
            return recipe;
        }
        if (key.equals(RICET) || key.equals("ricet")) {
            Map<String, Object> recipe = map("id", RICET, "slug", "ricet", "name", "Ričet", "description", "", "image", null, "recipeServings", 0, "recipeYieldQuantity", 6,
                "recipeYield", "6 bowls", "orgURL", null, "prepTime", "15 min", "performTime", "", "totalTime", "45 min", "createdAt", "2026-10-05T08:00:00",
                "lastMade", made.containsKey(flavor + " ricet") ? made.get(flavor + " ricet") : "2026-11-10T12:00:00");
            if (v331) recipe.put("totalTimeSeconds", 2700);
            recipe.put("recipeIngredient", list());
            recipe.put("recipeInstructions", list(step("", "", "Vse skuhaj skupaj.", null)));
            return recipe;
        }
        if (key.equals(PALACINKE) || key.equals("palacinke")) {
            Map<String, Object> recipe = map("id", PALACINKE, "slug", "palacinke", "name", "Palačinke", "image", null, "recipeServings", 0, "recipeYieldQuantity", 0,
                "recipeYield", "", "createdAt", "2026-08-01T08:00:00", "lastMade", null);
            recipe.put("recipeIngredient", list(line(null, 2, null, food("jajce", "jajca"), "", "P1")));
            recipe.put("recipeInstructions", list(step("", "", "Speci.", null)));
            return recipe;
        }
        if (key.equals(LAZANJA) || key.equals("lazanja")) {
            // Butter is on hand, in this household from the versions on that keep that for each, and flour only at the neighbours'.
            Map<String, Object> recipe = map("id", LAZANJA, "slug", "lazanja", "name", "Lazanja", "image", null, "recipeServings", 4, "recipeYieldQuantity", 0,
                "recipeYield", "", "createdAt", "2026-11-23T08:00:00", "lastMade", null);
            Map<String, Object> white = line(null, 0.5, null, null, "", "L6");
            white.put("referencedRecipe", map("id", "6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c", "name", "Bešamel", "slug", "besamel", "recipeIngredient", list(
                line(null, 500, unit("milliliter", "milliliters", "ml", "", true), food("mleko", ""), "", "B1"),
                line(null, 50, unit("gram", "grams", "g", "", true), kept(food("maslo", ""), v2, "family"), "", "B2"),
                line(null, 4, null, null, "žlica moke", "B3"))));
            Map<String, Object> only = line(null, 1, null, null, "", "L7");
            only.put("referencedRecipe", map("id", "7a8b9c0d-1e2f-4a3b-8c4d-5e6f7a8b9c0d", "name", "Prepraženo maslo", "slug", "maslo", "recipeIngredient", list(
                line(null, 100, unit("gram", "grams", "g", "", true), kept(food("maslo", ""), v2, "family"), "", "M1"))));
            recipe.put("recipeIngredient", list(
                line(null, 1, null, food("jajce", "jajca"), "", "L1"),
                line(null, 1, null, food("jajce", "jajca"), "", "L2"),
                line("Omaka", 500, unit("gram", "grams", "g", "", true), v2 ? food("paradižnik", "") : kept(food("paradižnik", ""), false, "neighbours"), "", "L3"),
                line(null, 20, unit("gram", "grams", "g", "", true), kept(food("maslo", ""), v2, "family"), "", "L4"),
                white, only));
            recipe.put("recipeInstructions", list(step("", "", "Zloži in speci.", null)));
            return recipe;
        }
        if (key.equals(POTICA) || key.equals("potica")) {
            Map<String, Object> recipe = map("id", POTICA, "slug", "potica", "name", "Potica", "image", null, "recipeServings", 12, "recipeYieldQuantity", 0,
                "recipeYield", "", "createdAt", "2026-11-20T08:00:00", "lastMade", null);
            if (v331) recipe.put("dateUpdated", "2026-12-01T10:15:30.123456+00:00");
            String own = "/api/media/recipes/" + POTICA + "/";
            StringBuilder many = new StringBuilder("Postrezi.");
            for (int i = 0; i < 20; i++) many.append("<img src=\"").append(own).append("assets/kos-").append(i).append(".jpg\" height=\"100%\" width=\"100%\"/>");
            Map<String, Object> serve = step("", "", many.toString(), null);
            serve.put("noteReferences", list(map("referenceId", "H1")));
            recipe.put("notes", list(map("title", "", "text", "Potico hrani na hladnem.", "referenceId", "H1")));
            recipe.put("recipeIngredient", list());
            recipe.put("recipeInstructions", list(
                step("", "", "Zamesi testo.<img src=\"" + own + "assets/testo.jpg\" height=\"100%\" width=\"100%\"/>", null),
                step("", "", "Razvaljaj.\n\n<IMG height=\"100%\" data-src=\"x\" SRC=\"https://recepti.example.org:9443/api/media/recipes/" + POTICA.toUpperCase(Locale.ROOT)
                    + "/assets/Razvaljano-1.JPG\" width=\"100%\"/>", null),
                step("", "", "Namaži nadev. ![slika recepta](" + own + "images/original.webp) ![drugje](https://example.com/x.jpg) ![nadev]( " + own + "assets/nadev.png \"Nadev\" )"
                    + " <img src=\"https://example.com/slike/nadev.jpg\">", null),
                step("", "", "<img src='" + own + "assets/pecena.jpg'/>", null),
                step("", "", "Speci. <img src=\"" + own + "assets/a.jpg?size=1\"> <img src=\"" + own + "assets/..%2F..%2Fb.jpg\"> <img src=\"" + own + "assets/../c.jpg\">"
                    + " <img src=\"/api/media/users/" + POTICA + "/profile.webp\"> <img data-src=\"" + own + "assets/d.jpg\" src=\"\"> <img src=\"" + own + "assets/e.jpg#x\">"
                    + " <img src=\"/api/recipes/" + POTICA + "/exports\"> <img src=\"" + own + "assets/\"> <img src=\"//example.com" + own + "assets/f.jpg\">"
                    + " <img src=\"javascript:alert(1)\"> <img src=\"/mealie" + own + "assets/g.jpg\"> <img src=" + own + "assets/h.jpg>", null),
                step("", "", "Okrasi.\uFFFC", null),
                serve));
            return recipe;
        }
        if (key.equals(REZINE) || key.equals("rezine")) {
            Map<String, Object> recipe = map("id", REZINE, "slug", "rezine", "name", "Rezine", "image", null, "recipeServings", 8, "recipeYieldQuantity", 0,
                "recipeYield", "", "createdAt", "2026-11-21T08:00:00", "lastMade", null);
            if (v331) recipe.put("dateUpdated", "2026-12-01T10:15:30.123456+00:00");
            String own = "/api/media/recipes/" + REZINE + "/assets/";
            String spaces = filled(" ", 30);
            String tag = "<img src=\"" + own + "c.jpg\">";
            recipe.put("recipeIngredient", list());
            recipe.put("recipeInstructions", list(
                step("", "", "<!-- <img src=\"" + own + "stara.jpg\"> ![prej](" + own + "prej.jpg) -->\n\nOhladi.\n\nNareži.<img src=\"" + own + "narezana.jpg\">", null),
                step("", "", "Postrezi. ![kos](<" + own + "kos.jpg>) ![kos](<" + own + "kos-2.jpg> \"Kos\")", null),
                step("", "", "Shrani. ![a](" + spaces + own + "a.jpg) <img src" + spaces + "=\"" + own + "b.jpg\">", null),
                step("", "", "<!--" + filled("x", PlainText.COMMENT_MOST - tag.length()) + tag + "-->Zavij.", null),
                step("", "", "<!--" + filled("x", PlainText.COMMENT_MOST + 1 - tag.length()) + tag + "-->Zavij.", null),
                step("", "", "<!--<!--<!-- stara <img src=\"" + own + "d.jpg\"> --> Zloži.<img src=\"" + own + "e.jpg\">", null),
                step("", "", "Pospravi. <!-- brez konca <img src=\"" + own + "f.jpg\">", null)));
            return recipe;
        }
        if (key.equals(TEZKA) || key.equals("tezka")) {
            Map<String, Object> recipe = map("id", TEZKA, "slug", "tezka", "name", "Težka", "image", null, "recipeServings", 1, "recipeYieldQuantity", 0,
                "recipeYield", "", "createdAt", "2026-11-22T08:00:00", "lastMade", null);
            String own = "/api/media/recipes/" + TEZKA + "/assets/";
            int kept = 64 * 1024;
            String openers = filled("![", 280);
            recipe.put("recipeIngredient", list());
            recipe.put("recipeInstructions", list(
                step("", "", filled("Mešaj. ", kept + 4096) + "<img src='" + own + "pozna.jpg'>", null),
                step("", "", filled(openers + "a](" + filled(" ", 20000), 3 * 1024 * 1024), null),
                step("", "", filled(openers + "a](" + filled("x", 1000) + " " + filled("y", 300), kept), null),
                step("", "", filled("<img " + filled("src='a' ", 960) + "\n", kept), null),
                step("", "", filled("<!--", kept), null),
                step("", "", filled("<!-- ", kept - 3) + "-->", null)));
            return recipe;
        }
        if (v2 && (key.equals(JUHA) || key.equals("stara-juha"))) {
            Map<String, Object> recipe = map("id", JUHA, "slug", "stara-juha", "name", "Stara juha", "image", null, "recipeServings", 4, "recipeYieldQuantity", 0, "recipeYield", "",
                "createdAt", "2026-11-11T08:00:00", "lastMade", null);
            Map<String, Object> carrots = line("Juha", 1, null, null, "2 korenja", "J1");
            carrots.put("display", "1 2 korenja");
            recipe.put("recipeIngredient", list(carrots, line(null, 1, null, null, "1 l vode", "J2")));
            recipe.put("recipeInstructions", list(step("", "", "Kuhaj.", null)));
            recipe.put("settings", map("public", true, "disableAmount", true));
            return recipe;
        }
        return null;
    }

    static Map<String, Object> plan(String flavor, Map<String, String> params, boolean v331, boolean v2) {
        LocalDate start = LocalDate.parse(params.get("start_date"));
        LocalDate end = LocalDate.parse(params.get("end_date"));
        boolean week = v331 && "true".equals(params.get("include_week_entries"));
        // Newer types and fields only where the version has them.
        List<Map<String, Object>> entries = new ArrayList<>();
        entries.add(entry(11, TODAY, null, "dinner", "", "", recipe(flavor, GOLAZ, v331, v2), v331 ? 1.5 : null));
        entries.add(entry(12, TODAY, null, "side", "", "", recipe(flavor, RICET, v331, v2), v331 ? 1.0 : null));
        entries.add(entry(13, TODAY, null, "lunch", "Kosilo v službi", "", null, v331 ? 1.0 : null));
        entries.add(entry(18, TODAY, null, "lunch", "Ostanki", v331 ? "od nedelje" : "", recipe(flavor, GOLAZ, v331, v2), v331 ? 1.0 : null));
        if (v331) {
            entries.add(entry(14, TODAY, null, "dessert", "Sladoled", "iz skrinje", null, 1.0));
            entries.add(entry(15, TODAY.plusDays(1), null, "snack", "", "", recipe(flavor, RICET, v331, v2), 1.0));
            entries.add(entry(16, TODAY.plusDays(2), null, "drink", "", "Kava", null, 1.0));
            entries.add(entry(21, TODAY.plusDays(3), null, "breakfast", "", "", recipe(flavor, PALACINKE, v331, v2), 2.0));
            entries.add(entry(19, TODAY.plusDays(9), null, "dinner", "Daleč", "", null, 1.0));
            // An empty one, with nothing to show.
            entries.add(entry(20, TODAY, null, "lunch", "", "", null, 1.0));
        }
        if (week) entries.add(entry(17, LocalDate.of(2026, 11, 16), LocalDate.of(2026, 11, 22), "dinner", "Juha za ves teden", "", null, 1.0));
        List<Map<String, Object>> items = new ArrayList<>();
        for (Map<String, Object> entry : entries) {
            LocalDate date = LocalDate.parse(Json.text(entry.get("date")));
            Object until = entry.get("endDate");
            boolean reaches = !date.isBefore(start) || (until != null && !LocalDate.parse((String) until).isBefore(start));
            if (!date.isAfter(end) && reaches) items.add(entry);
        }
        // Newest first, as Mealie orders it by default.
        Collections.reverse(items);
        return map("page", 1, "per_page", -1, "total", items.size(), "total_pages", 1, "items", items, "next", null, "previous", null);
    }

    static Map<String, Object> entry(int id, LocalDate date, LocalDate until, String type, String title, String text, Map<String, Object> recipe, Double scale) {
        Map<String, Object> entry = map("date", date.toString(), "entryType", type, "title", title, "text", text, "recipeId", recipe == null ? null : recipe.get("id"),
            "id", id, "groupId", "0a1b2c3d-4e5f-4061-8172-93a4b5c6d7e8", "userId", "9e8d7c6b-5a49-4382-9172-6a5b4c3d2e1f", "householdId", "5d4c3b2a-1908-4f7e-8d6c-5b4a39281706",
            "recipe", recipe == null ? null : summary(recipe));
        if (scale != null) entry.put("recipeScale", scale);
        if (until != null) entry.put("endDate", until.toString());
        return entry;
    }

    static Map<String, Object> line(String title, Number quantity, Map<String, Object> unit, Map<String, Object> food, String note, String reference) {
        StringBuilder display = new StringBuilder();
        if (quantity != null && quantity.doubleValue() > 0) display.append(quantity).append(' ');
        if (unit != null) display.append(unit.get("name")).append(' ');
        if (food != null) display.append(food.get("name")).append(' ');
        display.append(note);
        return map("quantity", quantity, "unit", unit, "food", food, "note", note, "isFood", food != null, "disableAmount", false, "display", display.toString().trim(),
            "title", title, "originalText", null, "referenceId", reference, "referencedRecipe", null);
    }

    static Map<String, Object> withRecipe(Map<String, Object> line, String name) {
        line.put("referencedRecipe", map("id", "5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b", "name", name, "slug", "polenta"));
        return line;
    }

    static Map<String, Object> unit(String name, String plural, String abbreviation, String pluralAbbreviation, boolean useAbbreviation) {
        return map("id", UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)).toString(), "name", name, "pluralName", plural, "description", "", "fraction", true,
            "abbreviation", abbreviation, "pluralAbbreviation", pluralAbbreviation, "useAbbreviation", useAbbreviation);
    }

    static Map<String, Object> food(String name, String plural) {
        return map("id", UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)).toString(), "name", name, "pluralName", plural, "description", "");
    }

    /** A food that a household has on hand, which older versions keep for everyone. */
    static Map<String, Object> kept(Map<String, Object> food, boolean everyone, String household) {
        if (everyone) food.put("onHand", true);
        else food.put("householdsWithIngredientFood", list(household));
        return food;
    }

    static Map<String, Object> step(String title, String summary, String text, Integer seconds, String... references) {
        List<Object> uses = new ArrayList<>();
        for (String reference : references) uses.add(map("referenceId", reference));
        Map<String, Object> step = map("id", UUID.randomUUID().toString(), "title", title, "summary", summary, "text", text, "ingredientReferences", uses);
        if (seconds != null) step.put("durationSeconds", seconds);
        return step;
    }

    /** The unit over and over, cut to this many characters. */
    static String filled(String unit, int length) {
        StringBuilder text = new StringBuilder(length + unit.length());
        while (text.length() < length) text.append(unit);
        return text.substring(0, length);
    }

    static Map<String, Object> map(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) map.put((String) pairs[i], pairs[i + 1]);
        return map;
    }

    static List<Object> list(Object... items) {
        return new ArrayList<>(Arrays.asList(items));
    }

    static String fold(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).trim();
    }

    static Map<String, String> params(String query) throws IOException {
        Map<String, String> params = new HashMap<>();
        if (query == null) return params;
        for (String pair : query.split("&")) {
            int equals = pair.indexOf('=');
            if (equals < 0) continue;
            params.put(pair.substring(0, equals), URLDecoder.decode(pair.substring(equals + 1), "UTF-8"));
        }
        return params;
    }

    static void send(HttpExchange exchange, int status, String text) throws IOException {
        boolean isJson = text.startsWith("{") || text.startsWith("[");
        sendAs(exchange, status, text, isJson ? "application/json" : "text/html");
    }

    static void sendAs(HttpExchange exchange, int status, String text, String type) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", type);
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    static String read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    static String last() {
        return requests.get(requests.size() - 1);
    }

    interface Call {
        void run() throws Exception;
    }

    static RecipeSource.SourceException failure(Call call) throws Exception {
        try {
            call.run();
        } catch (RecipeSource.SourceException failed) {
            return failed;
        }
        throw new AssertionError("The call was expected to fail");
    }

    static RecipeSource.SourceException.Kind kind(Call call) throws Exception {
        return failure(call).kind;
    }

    /**
     * A plain HTTP/1.1 connection, one request each, that sends any method as it is, as Android's does. The JDK's refuses
     * PATCH. It reads the whole answer at once, which is all these tests need.
     */
    static final class Wire extends HttpURLConnection {
        private final Map<String, String> headers = new LinkedHashMap<>();
        private ByteArrayOutputStream out;
        private Socket socket;
        private int code = -1;
        private final Map<String, List<String>> fields = new LinkedHashMap<>();
        private byte[] body = new byte[0];

        Wire(URL url) {
            super(url);
        }

        @Override public void setRequestMethod(String method) {
            this.method = method;
        }

        @Override public void setRequestProperty(String key, String value) {
            headers.put(key, value);
        }

        @Override public void connect() throws IOException {
            if (socket != null) return;
            socket = new Socket();
            socket.connect(new InetSocketAddress(url.getHost(), url.getPort() == -1 ? 80 : url.getPort()), getConnectTimeout());
            socket.setSoTimeout(getReadTimeout());
            connected = true;
        }

        @Override public OutputStream getOutputStream() {
            if (out == null) out = new ByteArrayOutputStream();
            return out;
        }

        private void exchange() throws IOException {
            if (code >= 0) return;
            connect();
            byte[] sent = out == null ? null : out.toByteArray();
            StringBuilder request = new StringBuilder(method).append(' ').append(url.getFile().isEmpty() ? "/" : url.getFile()).append(" HTTP/1.1\r\n");
            request.append("Host: ").append(url.getAuthority()).append("\r\n").append("Connection: close\r\n");
            for (Map.Entry<String, String> header : headers.entrySet()) request.append(header.getKey()).append(": ").append(header.getValue()).append("\r\n");
            if (sent != null) request.append("Content-Length: ").append(sent.length).append("\r\n");
            request.append("\r\n");
            OutputStream wire = socket.getOutputStream();
            wire.write(request.toString().getBytes(StandardCharsets.UTF_8));
            if (sent != null) wire.write(sent);
            wire.flush();
            InputStream in = new BufferedInputStream(socket.getInputStream());
            String status = lineOf(in);
            code = Integer.parseInt(status.split(" ")[1]);
            fields.put(null, Collections.singletonList(status));
            long length = -1;
            boolean chunked = false;
            for (String line = lineOf(in); !line.isEmpty(); line = lineOf(in)) {
                int colon = line.indexOf(':');
                String name = line.substring(0, colon).trim();
                String value = line.substring(colon + 1).trim();
                if (!fields.containsKey(name)) fields.put(name, new ArrayList<String>());
                fields.get(name).add(value);
                if (name.equalsIgnoreCase("Content-Length")) length = Long.parseLong(value);
                if (name.equalsIgnoreCase("Transfer-Encoding") && value.equalsIgnoreCase("chunked")) chunked = true;
            }
            ByteArrayOutputStream answer = new ByteArrayOutputStream();
            if (chunked) {
                for (int size = Integer.parseInt(lineOf(in).split(";")[0].trim(), 16); size > 0; size = Integer.parseInt(lineOf(in).split(";")[0].trim(), 16)) {
                    copy(in, answer, size);
                    lineOf(in);
                }
            } else if (length >= 0) {
                copy(in, answer, length);
            } else {
                copy(in, answer, Long.MAX_VALUE);
            }
            body = answer.toByteArray();
        }

        private static String lineOf(InputStream in) throws IOException {
            ByteArrayOutputStream line = new ByteArrayOutputStream();
            for (int c = in.read(); c != -1 && c != '\n'; c = in.read()) if (c != '\r') line.write(c);
            return new String(line.toByteArray(), StandardCharsets.ISO_8859_1);
        }

        private static void copy(InputStream in, ByteArrayOutputStream to, long most) throws IOException {
            byte[] buffer = new byte[8192];
            long left = most;
            while (left > 0) {
                int count = in.read(buffer, 0, (int) Math.min(buffer.length, left));
                if (count == -1) break;
                to.write(buffer, 0, count);
                left -= count;
            }
        }

        @Override public int getResponseCode() throws IOException {
            exchange();
            return code;
        }

        @Override public Map<String, List<String>> getHeaderFields() {
            try {
                exchange();
            } catch (IOException failed) {
                return Collections.emptyMap();
            }
            return fields;
        }

        @Override public String getHeaderField(String name) {
            for (Map.Entry<String, List<String>> field : getHeaderFields().entrySet()) {
                if (field.getKey() != null && field.getKey().equalsIgnoreCase(name)) return field.getValue().get(0);
            }
            return null;
        }

        @Override public long getContentLengthLong() {
            String length = getHeaderField("Content-Length");
            return length == null ? -1 : Long.parseLong(length);
        }

        @Override public InputStream getInputStream() throws IOException {
            exchange();
            if (code >= 400) throw new IOException("HTTP " + code);
            return new ByteArrayInputStream(body);
        }

        @Override public InputStream getErrorStream() {
            return code >= 400 ? new ByteArrayInputStream(body) : null;
        }

        @Override public void disconnect() {
            try {
                if (socket != null) socket.close();
            } catch (IOException closed) {
                // Gone already.
            }
        }

        @Override public boolean usingProxy() {
            return false;
        }
    }
}

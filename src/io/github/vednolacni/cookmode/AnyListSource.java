// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.SSLException;

/**
 * AnyList, which has no API of its own that it publishes: this is the one its own apps use, as the community's clients
 * have learned it. Nothing of any of them is in here, only what each says about the wire. An account signs in with its
 * email and password for an access token and a refresh token, which go to AnyList's own address only. The whole account
 * then comes in one protocol buffer answer: shopping lists, recipes and the meal plan. The source reads the recipes, the
 * plan and what the lists are called from it, keeps them for a minute so that opening a recipe, searching and the plan
 * share one answer, and asks again after that.
 *
 * <p>AnyList's ways stay here. It is one cloud server, so there is no address to set. A recipe keeps its ingredients as
 * lines of free text with a quantity such as "1 1/2 cups", which is read into an amount and a unit where it can be, and
 * is a list of its own, not part of the steps. Its steps are plain text, and its times are seconds. The meal plan is the
 * account's own, with a label for each meal, such as Dinner, that has a color and no time. AnyList keeps no cook log.
 * The plugin writes one thing to an account, new items for a shopping list, and never changes or removes what is there.
 * No message carries the password or a token.
 */
final class AnyListSource implements RecipeSource {
    /** AnyList's address, where its apps and the plugin go. */
    static final String ADDRESS = "https://www.anylist.com";
    /** Where AnyList keeps the photos of recipes, by the id of the photo, when a recipe does not give an address. */
    private static final String PHOTOS = "https://photos.anylist.com/";
    /** A whole account, with every recipe in it, comes in one answer. A few thousand recipes are a few megabytes. */
    private static final int LIMIT = 24 * 1024 * 1024;
    private static final int SMALL = 64 * 1024;
    /** How long an answer is kept before the next call asks again. */
    private static final long KEEP_MS = 60_000L;
    /** A recipe that is not in what was kept asks for the account again only when the answer is older than this. */
    private static final long SETTLE_MS = 10_000L;
    /** After AnyList refuses the email or password, nothing is sent to it for this long, so a wrong password is not tried every minute. */
    private static final long BAR_MS = 10 * 60_000L;
    private static final Pattern MARKS = Pattern.compile("\\p{M}");
    private static final int PAGE_SIZE = 24;
    /** More than any recipe has in one step. Text is read through patterns under the plugin's lock, so it has a limit. */
    private static final int STEP_TEXT_MOST = 64 * 1024;
    /** No time in a recipe is longer than this many minutes. */
    private static final long MINUTES_MOST = 100_000;
    private static final String API_VERSION = "3";
    /** A photo's id, which becomes a part of an address. */
    private static final Pattern PHOTO_ID = Pattern.compile("[A-Za-z0-9_-]{1,100}");

    private static final String VULGAR = "½¼¾⅓⅔⅛⅜⅝⅞⅕⅖⅗⅘⅙⅚";
    private static final double[] VULGAR_VALUE = {0.5, 0.25, 0.75, 1.0 / 3, 2.0 / 3, 0.125, 0.375, 0.625, 0.875, 0.2, 0.4, 0.6, 0.8, 1.0 / 6, 5.0 / 6};
    private static final Pattern MIXED = Pattern.compile("^([0-9]{1,4})\\s+([0-9]{1,4})\\s*[/⁄]\\s*([0-9]{1,4})(?![0-9])");
    private static final Pattern FRACTION = Pattern.compile("^([0-9]{1,4})\\s*[/⁄]\\s*([0-9]{1,4})(?![0-9])");
    private static final Pattern WHOLE_VULGAR = Pattern.compile("^([0-9]{1,4})\\s*([" + VULGAR + "])");
    private static final Pattern ONLY_VULGAR = Pattern.compile("^([" + VULGAR + "])");
    private static final Pattern DECIMAL = Pattern.compile("^([0-9]{1,6}(?:[.,][0-9]{1,3})?)(?![0-9])");
    /** What follows an amount that makes it a range, such as the -3 of 2-3, which does not scale as one amount does. */
    private static final Pattern RANGE = Pattern.compile("^(?:[-–—]|to\\b|or\\b)\\s*[0-9" + VULGAR + "].*", Pattern.CASE_INSENSITIVE);
    private static final Pattern NUMBER = Pattern.compile("[0-9]+(?:[.,][0-9]+)?");
    /** Words that a serving's name would only repeat. */
    private static final Pattern SERVINGS_WORD = Pattern.compile("(?i)(?:serves?|servings?|portions?|people|persons?)");
    private static final Pattern SERVING_NAME = Pattern.compile("\\p{L}[\\p{L} ]{0,28}");

    /** One ingredient line as AnyList keeps it. */
    static final class Line {
        final String raw;
        final String name;
        final String quantity;
        final String note;
        final boolean heading;

        Line(String raw, String name, String quantity, String note, boolean heading) {
            this.raw = raw;
            this.name = name;
            this.quantity = quantity;
            this.note = note;
            this.heading = heading;
        }
    }

    /** A recipe as AnyList keeps it. */
    static final class Stored {
        String id = "";
        String name = "";
        String note = "";
        /** The name folded to lower case without accents, for searching and ordering. */
        String key = "";
        String sourceUrl = "";
        String servings = "";
        double created;
        double modified;
        int prepSeconds;
        int cookSeconds;
        final List<String> steps = new ArrayList<>();
        final List<String> photoIds = new ArrayList<>();
        final List<String> photoUrls = new ArrayList<>();
        final List<Line> lines = new ArrayList<>();
    }

    /** A label of the meal plan, such as Dinner. */
    static final class Label {
        String name = "";
        int color;
        int sort;
    }

    /** One entry of the meal plan. */
    static final class Event {
        String id = "";
        String date = "";
        String title = "";
        String details = "";
        String recipeId = "";
        String labelId = "";
        int order;
        double scale;
    }

    /** What one answer holds of the account. */
    static final class Data {
        /** The shopping lists, in the order that the account keeps them. */
        final List<ShoppingList> lists = new ArrayList<>();
        final Map<String, Stored> recipes = new LinkedHashMap<>();
        final Map<String, Label> labels = new HashMap<>();
        final List<Event> events = new ArrayList<>();
    }

    private final String base;
    private final String email;
    private final String password;
    private final Http http;
    private final LongSupplier steadyMillis;
    /** AnyList's apps send an id of their own with each request, so the plugin sends one it made up. */
    private final String clientId = UUID.randomUUID().toString();
    /** What a source and its twin share, so that Test connection signs in, and lifts a refusal, for the source in use. Guarded by its own lock. */
    private static final class Session {
        String accessToken = "";
        String refreshToken = "";
        /** Who signed in, as AnyList's apps say with what they add. */
        String userId = "";
        Data data;
        long fetched;
        /** When the sign-in may be tried again after a refusal, on the steady clock, or 0 when it is not barred. */
        long barredUntil;
    }

    private final Session session;

    AnyListSource(String address, String email, String password, Http http, LongSupplier steadyMillis) {
        this(address, email, password, http, steadyMillis, new Session());
    }

    private AnyListSource(String address, String email, String password, Http http, LongSupplier steadyMillis, Session session) {
        this.session = session;
        this.base = address == null ? "" : address.trim();
        this.email = email == null ? "" : email.trim();
        this.password = password == null ? "" : password;
        this.http = http;
        this.steadyMillis = steadyMillis;
    }

    @Override
    public String probe() throws SourceException {
        if (email.isEmpty() || password.isEmpty()) throw new SourceException(SourceException.Kind.AUTH, "Set the AnyList email and password first.");
        // Test connection is somebody who has just typed something, so it tries again.
        synchronized (session) {
            session.barredUntil = 0;
        }
        Data fresh = fetch(true);
        int count = fresh.recipes.size();
        return "Connected to AnyList, " + count + (count == 1 ? " recipe." : " recipes.");
    }

    // The account's data.

    /** What the last answer held, or a new one when it is older than a minute, or when it must be new. */
    private Data fetch(boolean fresh) throws SourceException {
        synchronized (session) {
            long now = steadyMillis.getAsLong();
            if (!fresh && session.data != null && now - session.fetched >= 0 && now - session.fetched < KEEP_MS) return session.data;
            byte[] answer = account();
            try {
                session.data = parse(answer);
            } catch (IllegalArgumentException unreadable) {
                session.data = null;
                throw new SourceException(SourceException.Kind.PARSE, "AnyList sent an answer the plugin cannot read.", unreadable);
            }
            session.fetched = now;
            return session.data;
        }
    }

    /** A source for the same account that shares what this one has learned, with connections of its own. */
    @Override
    public RecipeSource twin() {
        return new AnyListSource(base, email, password, new Http(), steadyMillis, session);
    }

    /** The account's whole data. */
    private byte[] account() throws SourceException {
        return ask("/data/user-data/get", null, new byte[0], "the request for the account's data");
    }

    /** A request for the account, signing in first and again when the token has expired. */
    private byte[] ask(String path, String type, byte[] sent, String what) throws SourceException {
        String token = token("");
        Http.Response response = signed(token, path, type, sent);
        if (response.status == 401) response = signed(token(token), path, type, sent);
        // Signed in a moment ago, so this is not the password.
        if (response.status == 401 || response.status == 403) {
            throw new SourceException(SourceException.Kind.SERVER, "AnyList signed in, but refused " + what + " (HTTP " + response.status + ").");
        }
        if (!response.ok()) throw failed(response);
        byte[] body = response.body;
        // A page, not a protocol buffer: a login page or another server in front of AnyList.
        if (body.length > 0 && body[0] == '<') {
            throw new SourceException(SourceException.Kind.NOT_API, "The address answered with a web page, not AnyList's data. Check that nothing sits between this tablet and AnyList.");
        }
        return body;
    }

    /** The token to ask with, and a new one after AnyList refused it, unless another request has got that already. */
    private String token(String refused) throws SourceException {
        synchronized (session) {
            if (session.accessToken.isEmpty()) login();
            else if (session.accessToken.equals(refused)) refresh();
            return session.accessToken;
        }
    }

    private Http.Response signed(String token, String path, String type, byte[] sent) throws SourceException {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("X-AnyLeaf-API-Version", API_VERSION);
        headers.put("X-AnyLeaf-Client-Identifier", clientId);
        headers.put("Authorization", "Bearer " + token);
        if (type != null) headers.put("Content-Type", type);
        return send("POST", path, headers, sent, LIMIT);
    }

    /** Sign in with the email and password, for new tokens. */
    private void login() throws SourceException {
        long now = steadyMillis.getAsLong();
        if (session.barredUntil != 0 && now - session.barredUntil < 0) throw refused();
        Http.Response response = form("/auth/token", "email", email, "password", password);
        if (response.status == 400 || response.status == 401 || response.status == 403) {
            session.barredUntil = Math.max(1, now + BAR_MS);
            throw refused();
        }
        session.barredUntil = 0;
        tokens(response);
    }

    /** New tokens with the refresh token, or a new sign-in when AnyList no longer knows it. */
    private void refresh() throws SourceException {
        if (session.refreshToken.isEmpty()) {
            login();
            return;
        }
        Http.Response response = form("/auth/token/refresh", "refresh_token", session.refreshToken);
        if (response.status == 400 || response.status == 401 || response.status == 403) {
            login();
            return;
        }
        tokens(response);
    }

    private void tokens(Http.Response response) throws SourceException {
        if (!response.ok()) throw failed(response);
        Map<String, Object> tokens;
        try {
            tokens = Json.object(Json.parse(response.text().trim()));
        } catch (IllegalArgumentException notJson) {
            throw new SourceException(SourceException.Kind.NOT_API, "The address did not answer the way AnyList does. Check that nothing sits between this tablet and AnyList.", notJson);
        }
        String access = Json.text(tokens.get("access_token")).trim();
        String refresh = Json.text(tokens.get("refresh_token")).trim();
        if (access.isEmpty()) throw new SourceException(SourceException.Kind.PARSE, "AnyList signed in, but sent no access token.");
        session.accessToken = access;
        session.refreshToken = refresh;
        // Only a sign-in says it.
        String user = Json.text(tokens.get("user_id")).trim();
        if (!user.isEmpty()) session.userId = user;
    }

    private Http.Response form(String path, String... pairs) throws SourceException {
        String boundary = "cookmode" + newId();
        StringBuilder body = new StringBuilder();
        for (int i = 0; i < pairs.length; i += 2) {
            body.append("--").append(boundary).append("\r\nContent-Disposition: form-data; name=\"").append(pairs[i]).append("\"\r\n\r\n").append(pairs[i + 1]).append("\r\n");
        }
        body.append("--").append(boundary).append("--\r\n");
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("X-AnyLeaf-API-Version", API_VERSION);
        headers.put("Accept", "application/json");
        headers.put("Content-Type", "multipart/form-data; boundary=" + boundary);
        return send("POST", path, headers, body.toString().getBytes(StandardCharsets.UTF_8), SMALL);
    }

    /** An id as AnyList's apps make them. */
    private static String newId() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    private Http.Response send(String method, String path, Map<String, String> headers, byte[] body, int limit) throws SourceException {
        if (base.isEmpty()) throw new SourceException(SourceException.Kind.HOST, "Set the AnyList address first.");
        try {
            return http.request(method, base + path, headers, body, limit);
        } catch (Http.Refused refused) {
            throw new SourceException(SourceException.Kind.NOT_API, safe(refused.getMessage()) + ". Nothing was sent there.", refused);
        } catch (Http.TooLarge large) {
            throw new SourceException(SourceException.Kind.PARSE, "Your AnyList account is larger than this plugin reads (" + LIMIT / (1024 * 1024) + " MB).", large);
        } catch (UnknownHostException unknown) {
            throw new SourceException(SourceException.Kind.NETWORK, "This tablet cannot find " + host() + ".", unknown);
        } catch (SSLException secure) {
            throw new SourceException(SourceException.Kind.TLS, "The secure connection to " + host() + " failed: " + reason(secure)
                + ". The tablet may not trust the certificate, and Android 8.1 cannot use a server that only offers TLS 1.3.", secure);
        } catch (IOException failed) {
            throw new SourceException(SourceException.Kind.NETWORK, "Could not reach AnyList at " + host() + ": " + reason(failed), failed);
        }
    }

    private SourceException refused() {
        return new SourceException(SourceException.Kind.AUTH, "AnyList refused the email or password. Check them under Recipe server.");
    }

    private SourceException failed(Http.Response response) {
        boolean passing = response.status == 429 || response.status >= 500;
        String hint = response.status == 429 ? " AnyList asks for a pause." : response.status >= 500 ? " AnyList may be having trouble." : "";
        return new SourceException(SourceException.Kind.SERVER, "AnyList answered HTTP " + response.status + "." + hint, passing);
    }

    // Reading the answer.

    /** What a sync answer holds of the account: its shopping lists' names, its recipes, and the meal plan with its labels. Anything else in it is passed over. */
    static Data parse(byte[] answer) {
        Data data = new Data();
        Proto user = new Proto(answer);
        while (user.next()) {
            if (user.field == 1) {
                lists(user.message(), data.lists);
            } else if (user.field == 3) {
                Proto recipes = user.message();
                while (recipes.next()) {
                    if (recipes.field != 3) continue;
                    Stored recipe = recipe(recipes.message());
                    if (!recipe.id.isEmpty() && !recipe.name.trim().isEmpty() && !data.recipes.containsKey(recipe.id)) {
                        recipe.key = fold(recipe.name);
                        data.recipes.put(recipe.id, recipe);
                    }
                }
            } else if (user.field == 4) {
                Proto calendar = user.message();
                while (calendar.next()) {
                    if (calendar.field == 4) {
                        Event event = event(calendar.message());
                        if (!event.date.isEmpty()) data.events.add(event);
                    } else if (calendar.field == 6) {
                        Proto message = calendar.message();
                        String id = "";
                        Label label = new Label();
                        while (message.next()) {
                            switch (message.field) {
                                case 1: id = message.string(); break;
                                case 4: label.color = color(message.string()); break;
                                case 5: label.name = message.string().trim(); break;
                                case 6: label.sort = (int) message.integer(); break;
                                default:
                            }
                        }
                        if (!id.isEmpty()) data.labels.put(id, label);
                    }
                }
            }
        }
        return data;
    }

    private static void lists(Proto message, List<ShoppingList> lists) {
        Map<String, ShoppingList> named = new LinkedHashMap<>();
        List<String> order = new ArrayList<>();
        while (message.next()) {
            switch (message.field) {
                // As new or as changed, by what the one who asks has already, which is nothing here.
                case 1:
                case 2:
                    ShoppingList list = list(message.message());
                    if (!list.id.isEmpty()) named.put(list.id, list);
                    break;
                case 5: order.add(message.string().trim()); break;
                default:
            }
        }
        for (String id : order) {
            ShoppingList list = named.remove(id);
            if (list != null) lists.add(list);
        }
        lists.addAll(named.values());
    }

    private static ShoppingList list(Proto message) {
        String id = "", name = "";
        while (message.next()) {
            switch (message.field) {
                case 1: id = message.string().trim(); break;
                case 3: name = message.string().trim(); break;
                default:
            }
        }
        return new ShoppingList(id, name);
    }

    private static Stored recipe(Proto message) {
        Stored recipe = new Stored();
        while (message.next()) {
            switch (message.field) {
                case 1: recipe.id = message.string().trim(); break;
                case 2: recipe.modified = message.number(); break;
                case 3: recipe.name = message.string().trim(); break;
                case 5: recipe.note = message.string().trim(); break;
                case 7: recipe.sourceUrl = message.string().trim(); break;
                case 8: recipe.lines.add(line(message.message())); break;
                case 9: recipe.steps.add(message.string()); break;
                case 11: recipe.photoIds.add(message.string().trim()); break;
                case 13: recipe.photoUrls.add(message.string().trim()); break;
                case 16: recipe.created = message.number(); break;
                case 18: recipe.cookSeconds = (int) message.integer(); break;
                case 19: recipe.prepSeconds = (int) message.integer(); break;
                case 20: recipe.servings = message.string().trim(); break;
                default:
            }
        }
        return recipe;
    }

    private static Line line(Proto message) {
        String raw = "", name = "", quantity = "", note = "";
        boolean heading = false;
        while (message.next()) {
            switch (message.field) {
                case 1: raw = message.string().trim(); break;
                case 2: name = message.string().trim(); break;
                case 3: quantity = message.string().trim(); break;
                case 4: note = message.string().trim(); break;
                case 7: heading = message.flag(); break;
                default:
            }
        }
        return new Line(raw, name, quantity, note, heading);
    }

    private static Event event(Proto message) {
        Event event = new Event();
        while (message.next()) {
            switch (message.field) {
                case 1: event.id = message.string().trim(); break;
                case 4: event.date = message.string().trim(); break;
                case 5: event.title = message.string().trim(); break;
                case 6: event.details = message.string().trim(); break;
                case 7: event.recipeId = message.string().trim(); break;
                case 8: event.labelId = message.string().trim(); break;
                case 9: event.order = (int) message.integer(); break;
                case 10: event.scale = message.number(); break;
                default:
            }
        }
        return event;
    }

    /** A color as AnyList writes it, #RRGGBB, as opaque ARGB. Anything else is no color. */
    static int color(String hex) {
        String digits = hex.startsWith("#") ? hex.substring(1) : hex;
        if (!digits.matches("[0-9A-Fa-f]{6}")) return 0;
        return 0xFF000000 | Integer.parseInt(digits, 16);
    }

    // The meal plan.

    @Override
    public List<Planned> mealPlan(LocalDate first, LocalDate last) throws SourceException {
        Data account = fetch(false);
        List<Planned> plan = new ArrayList<>();
        final Map<Planned, Long> places = new java.util.IdentityHashMap<>();
        int place = 0;
        for (Event event : account.events) {
            place++;
            LocalDate day = date(event.date);
            if (day == null || day.isBefore(first) || day.isAfter(last)) continue;
            Stored recipe = event.recipeId.isEmpty() ? null : account.recipes.get(event.recipeId);
            Label label = account.labels.get(event.labelId);
            String shown;
            String note;
            if (recipe != null) {
                // The recipe is the meal. The entry's own words go under it, and its title only when it says something else.
                shown = recipe.name;
                String said = event.title.equals(shown) ? "" : event.title;
                String more = event.details.equals(shown) ? "" : event.details;
                note = said.isEmpty() ? more : more.isEmpty() ? said : said + ": " + more;
            } else {
                // A note such as "Eat out", or a recipe that is gone from the account.
                shown = !event.title.isEmpty() ? event.title : event.details;
                note = !event.details.isEmpty() ? event.details : event.title;
            }
            if (shown.isEmpty()) continue;
            String slot = label == null ? "" : label.name;
            double servings = 0;
            if (recipe != null && event.scale > 0 && !Double.isInfinite(event.scale) && Math.abs(event.scale - 1) > 1e-9) {
                // A recipe that says no servings counts as one, so that a meal planned at twice or half of it still says so, as with Mealie.
                double own = servings(recipe);
                servings = event.scale * (own > 0 ? own : 1);
            }
            Planned meal = new Planned(event.id, day, slot, slotOrder(slot, label == null ? -1 : label.sort), label == null ? 0 : label.color, recipe == null ? null : recipe.id, shown, note,
                servings, recipe == null ? "" : image(recipe), recipe == null ? 0 : minutes(recipe));
            plan.add(meal);
            places.put(meal, event.order * 100_000L + place);
        }
        Collections.sort(plan, new Comparator<Planned>() {
            @Override public int compare(Planned a, Planned b) {
                int byDate = a.date.compareTo(b.date);
                if (byDate != 0) return byDate;
                if (a.slotOrder != b.slotOrder) return Integer.compare(a.slotOrder, b.slotOrder);
                return Long.compare(places.get(a), places.get(b));
            }
        });
        return plan;
    }

    /**
     * A label's place in the day. AnyList's labels have no time, so the usual names count as the hours those meals are
     * eaten, and Cook today's meal finds the one that comes next. Any other label comes after them, in the order the
     * account keeps its labels.
     */
    static int slotOrder(String label, int sort) {
        String name = label.toLowerCase(Locale.ROOT);
        if (name.contains("breakfast")) return 8 * 60;
        if (name.contains("brunch")) return 10 * 60;
        if (name.contains("lunch")) return 12 * 60;
        if (name.contains("dinner") || name.contains("supper")) return 18 * 60;
        if (name.contains("dessert")) return 19 * 60;
        if (name.contains("snack")) return 21 * 60;
        return 24 * 60 + 1 + Math.max(0, Math.min(999, sort));
    }

    /** A plan's date, which AnyList sends as a plain YYYY-MM-DD. */
    private static LocalDate date(String text) {
        if (text.length() < 10) return null;
        try {
            return LocalDate.parse(text.substring(0, 10));
        } catch (DateTimeParseException unreadable) {
            return null;
        }
    }

    // Recipes.

    @Override
    public Page recipes(String query, Order order, int page) throws SourceException {
        Data account = fetch(false);
        List<String> words = new ArrayList<>();
        for (String word : fold(query == null ? "" : query).split("\\s+")) if (!word.isEmpty()) words.add(word);
        List<Stored> found = new ArrayList<>();
        for (Stored recipe : account.recipes.values()) {
            String name = recipe.key;
            boolean all = true;
            for (String word : words) all &= name.contains(word);
            if (all) found.add(recipe);
        }
        if (order == Order.RECENT) {
            // What was added last, as AnyList's own order for new recipes is.
            Collections.sort(found, new Comparator<Stored>() {
                @Override public int compare(Stored a, Stored b) {
                    int byAdded = Double.compare(added(b), added(a));
                    return byAdded != 0 ? byAdded : a.key.compareTo(b.key);
                }
            });
        } else {
            Collections.sort(found, new Comparator<Stored>() {
                @Override public int compare(Stored a, Stored b) {
                    int byName = a.key.compareTo(b.key);
                    return byName != 0 ? byName : a.id.compareTo(b.id);
                }
            });
        }
        int from = Math.min(found.size(), (Math.max(1, page) - 1) * PAGE_SIZE);
        int to = Math.min(found.size(), from + PAGE_SIZE);
        List<Summary> items = new ArrayList<>();
        for (Stored recipe : found.subList(from, to)) items.add(new Summary(recipe.id, recipe.name, image(recipe), minutes(recipe)));
        return new Page(items, to < found.size(), found.size());
    }

    private static double added(Stored recipe) {
        return recipe.created > 0 ? recipe.created : recipe.modified;
    }

    /** Lower case without accents, so ricet finds Ričet. */
    private static String fold(String text) {
        return MARKS.matcher(Normalizer.normalize(text, Normalizer.Form.NFD)).replaceAll("").toLowerCase(Locale.ROOT);
    }

    private Stored stored(String id) throws SourceException {
        String key = id == null ? "" : id.trim();
        Stored stored = fetch(false).recipes.get(key);
        // A recipe added a moment ago is not in what was kept, but one that is simply gone must not bring the whole account each time it is asked for.
        if (stored == null && settled()) stored = fetch(true).recipes.get(key);
        if (stored == null) throw new SourceException(SourceException.Kind.NOT_FOUND, "AnyList has no recipe " + key + ".");
        return stored;
    }

    @Override
    public Recipe recipe(String id) throws SourceException {
        Stored stored = stored(id);
        List<Recipe.Step> steps = new ArrayList<>();
        for (String step : stored.steps) {
            String text = step.trim();
            if (text.isEmpty()) continue;
            if (text.length() > STEP_TEXT_MOST) text = text.substring(0, STEP_TEXT_MOST);
            steps.add(new Recipe.Step("", text, Recipe.Format.PLAIN, Collections.<Recipe.Ingredient>emptyList(), 0));
        }
        List<Recipe.Ingredient> list = new ArrayList<>();
        for (Line line : stored.lines) {
            Recipe.Ingredient ingredient = ingredient(line);
            if (ingredient != null) list.add(ingredient);
        }
        double servings = servings(stored);
        // Prep and cook are both the work, as Norish and Mealie count them.
        int working = minutes(stored);
        String source = stored.sourceUrl.startsWith("http://") || stored.sourceUrl.startsWith("https://") ? stored.sourceUrl : "";
        return new Recipe(stored.id, stored.name, stored.note, image(stored), servings, servingsText(stored.servings), working, 0, "", source, steps, list);
    }

    /** Whether what was kept is old enough that somebody may have added a recipe or a list since, or changed one. */
    private boolean settled() {
        synchronized (session) {
            return session.data != null && steadyMillis.getAsLong() - session.fetched >= SETTLE_MS;
        }
    }

    /** The recipe's first photo as an address: one it names itself over https, or AnyList's own for the photo's id. */
    private static String image(Stored recipe) {
        for (String url : recipe.photoUrls) if (url.startsWith("https://") && url.length() <= 2000) return url;
        for (String id : recipe.photoIds) if (PHOTO_ID.matcher(id).matches()) return PHOTOS + id + ".jpg";
        return "";
    }

    private static int minutes(Stored recipe) {
        long seconds = Math.max(0, (long) recipe.prepSeconds) + Math.max(0, (long) recipe.cookSeconds);
        return (int) Math.min(MINUTES_MOST, seconds == 0 ? 0 : Math.max(1, (seconds + 30) / 60));
    }

    /** The servings a recipe is written for: the first number in what AnyList keeps as words, such as "4 servings", or 0. */
    static double servings(Stored recipe) {
        Matcher number = NUMBER.matcher(recipe.servings);
        if (!number.find()) return 0;
        double value = Double.parseDouble(number.group().replace(',', '.'));
        return value > 0 && value < 10_000 ? value : 0;
    }

    /** What a serving is called when the recipe says so, such as "cookies" in "12 cookies". The word "servings" says nothing more. */
    static String servingsText(String words) {
        Matcher number = NUMBER.matcher(words);
        if (!number.find()) return "";
        String after = words.substring(number.end()).trim();
        return SERVING_NAME.matcher(after).matches() && !SERVINGS_WORD.matcher(after).matches() ? after : "";
    }

    /**
     * One ingredient line. AnyList keeps the quantity as text, unit and all: "1 1/2 cups". Its amount and unit are read
     * from that where the text has a number to scale, so that the amount follows the servings. A quantity that is a
     * range, "2-3 cups", or only words, "a pinch", has no amount to scale, so it stays beside the name as it was written.
     */
    static Recipe.Ingredient ingredient(Line line) {
        String title = line.name.isEmpty() ? line.raw : line.name;
        if (line.heading) return title.isEmpty() ? null : Recipe.Ingredient.header(title);
        if (line.name.isEmpty() && line.raw.isEmpty()) return null;
        double amount = Double.NaN;
        String unit = "";
        String note = line.note;
        if (!line.quantity.isEmpty()) {
            double[] value = new double[1];
            String rest = quantity(line.quantity, value);
            if (rest != null && rest.length() <= 40) {
                amount = value[0];
                unit = rest;
            } else {
                note = note.isEmpty() ? line.quantity : line.quantity + ", " + note;
            }
        }
        String raw = line.raw.isEmpty() ? line.name : line.raw;
        return new Recipe.Ingredient(false, amount, unit, unit, line.name, "", note, raw);
    }

    /**
     * The amount at the start of a quantity, put in value[0], and what follows it, which is the unit. Null when the text
     * starts with no amount, or says a range.
     */
    static String quantity(String text, double[] value) {
        String quantity = text.trim();
        Matcher match;
        double amount;
        int end;
        if ((match = MIXED.matcher(quantity)).find() && Integer.parseInt(match.group(3)) != 0) {
            amount = Integer.parseInt(match.group(1)) + (double) Integer.parseInt(match.group(2)) / Integer.parseInt(match.group(3));
            end = match.end();
        } else if ((match = FRACTION.matcher(quantity)).find() && Integer.parseInt(match.group(2)) != 0) {
            amount = (double) Integer.parseInt(match.group(1)) / Integer.parseInt(match.group(2));
            end = match.end();
        } else if ((match = WHOLE_VULGAR.matcher(quantity)).find()) {
            amount = Integer.parseInt(match.group(1)) + VULGAR_VALUE[VULGAR.indexOf(match.group(2))];
            end = match.end();
        } else if ((match = ONLY_VULGAR.matcher(quantity)).find()) {
            amount = VULGAR_VALUE[VULGAR.indexOf(match.group(1))];
            end = match.end();
        } else if ((match = DECIMAL.matcher(quantity)).find()) {
            amount = Double.parseDouble(match.group(1).replace(',', '.'));
            end = match.end();
        } else {
            return null;
        }
        String rest = quantity.substring(end).trim();
        // A number or a slash is left over from something that is no amount, such as 1 1/0 or 1/2/3.
        if (amount <= 0 || RANGE.matcher(rest).matches() || rest.startsWith("/") || (!rest.isEmpty() && Character.isDigit(rest.charAt(0)))) return null;
        value[0] = amount;
        return rest;
    }

    // Shopping lists.

    @Override
    public List<ShoppingList> shoppingLists() throws SourceException {
        List<ShoppingList> lists = fetch(false).lists;
        return lists.isEmpty() && settled() ? fetch(true).lists : lists;
    }

    /** The plugin puts items on a list, and leaves which lists there are to the account. */
    @Override
    public ShoppingList newShoppingList(String name) throws SourceException {
        throw new SourceException(SourceException.Kind.NOT_FOUND, "Your AnyList account has no shopping list. Make one in AnyList first.");
    }

    /** An item is known by its name. */
    @Override
    public boolean takes(Recipe.Ingredient line) {
        return !line.food(1).isEmpty();
    }

    /**
     * Each food goes as a new item of its own, as AnyList's apps send what somebody types: one request for one item. What
     * is on the list already is neither read nor changed. The recipe goes as it is by now, so what was kept of it does for
     * a few seconds only.
     */
    @Override
    public void shop(String list, String recipeId, double servings, List<Recipe.Ingredient> without, Basket went) throws SourceException {
        if (settled()) fetch(true);
        Stored stored = stored(recipeId);
        boolean there = false;
        for (ShoppingList each : shoppingLists()) there |= each.id.equals(list);
        if (!there) throw new SourceException(SourceException.Kind.NOT_FOUND, "AnyList no longer has that shopping list.");
        double own = servings(stored);
        double factor = own > 0 && servings > 0 ? servings / own : 1;
        List<Recipe.Ingredient> left = new ArrayList<>(without);
        List<Recipe.Ingredient> lines = new ArrayList<>();
        for (Line kept : stored.lines) {
            Recipe.Ingredient line = ingredient(kept);
            if (line != null && !line.header && !line.takeFrom(left) && takes(line)) lines.add(line);
        }
        for (ShoppingItem item : ShoppingItem.of(lines)) {
            add(list, item, factor);
            if (!went.add(item.lines)) return;
        }
    }

    /** One new item. AnyList itself finds the category for one that comes without, by its name. It goes outside the session's lock, so a slow answer holds up nobody who reads what was kept. */
    private void add(String list, ShoppingItem item, double factor) throws SourceException {
        String id = newId();
        List<String> amounts = new ArrayList<>();
        Proto.Writer quantity = new Proto.Writer();
        for (Recipe.Ingredient sum : item.sums) {
            if (!sum.hasAmount()) continue;
            // The apps show the words, and count with the amount and the unit where there is only one of each.
            if (item.sums.size() == 1) quantity.string(1, Amounts.digits(sum.amount * factor, false)).string(2, sum.unit);
            amounts.add(sum.measure(factor, Language.ENGLISH));
        }
        quantity.string(3, String.join(", ", amounts));
        String user;
        synchronized (session) {
            user = session.userId;
        }
        Proto.Writer added = new Proto.Writer().string(1, id).string(3, list).string(4, item.food()).string(5, String.join(", ", item.notes())).string(12, user);
        if (!amounts.isEmpty()) added.message(21, quantity);
        Proto.Writer change = new Proto.Writer().message(1, new Proto.Writer().string(1, newId()).string(2, "add-shopping-list-item").string(3, user))
            .string(2, list).string(3, id).message(6, added);
        // A form with one part of bytes, which Latin-1 leaves as they are.
        String boundary = "cookmode" + newId();
        String form = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"operations\"\r\nContent-Type: application/octet-stream\r\n\r\n"
            + new String(new Proto.Writer().message(1, change).bytes(), StandardCharsets.ISO_8859_1) + "\r\n--" + boundary + "--\r\n";
        ask("/data/shopping-lists/update", "multipart/form-data; boundary=" + boundary, form.getBytes(StandardCharsets.ISO_8859_1), "to add to the shopping list");
    }

    @Override
    public void viewed(String recipeId) {
        // AnyList keeps no list of what was viewed.
    }

    @Override
    public void cooked(String recipeId, double servings) throws SourceException {
        throw new SourceException(SourceException.Kind.UNSUPPORTED, "AnyList keeps no cook log.");
    }

    /** AnyList's photos are public, so nothing goes with them, and neither does a token to any other address. */
    @Override
    public Map<String, String> imageHeaders(String url) {
        return Collections.emptyMap();
    }

    @Override
    public void cancel() {
        http.cancelAll();
    }

    // Messages.

    /** The host and port of the address, for a message. */
    private String host() {
        try {
            URL server = new URL(base);
            return server.getHost() + (server.getPort() == -1 ? "" : ":" + server.getPort());
        } catch (MalformedURLException bad) {
            return "AnyList";
        }
    }

    private String reason(IOException failed) {
        if (failed instanceof MalformedURLException) return "the address is not a valid web address";
        String message = failed.getMessage();
        return message == null || message.isEmpty() ? failed.getClass().getSimpleName() : safe(message);
    }

    /** Words for a message with the password and the tokens taken out, wherever they are in them. */
    private String safe(String words) {
        String clean = words == null ? "" : words;
        String[] secrets;
        synchronized (session) {
            secrets = new String[] {password, session.accessToken, session.refreshToken};
        }
        for (String secret : secrets) {
            if (secret.length() >= 4) clean = clean.replace(secret, "[secret]");
        }
        return clean;
    }
}

// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import java.util.*;

/** A recipe's ingredients on their way to a shopping list: the recipe app's own, or a to-do list in Home Assistant. */
public final class ShoppingTest {
    static final String LIST = "todo.shopping_list";

    /** A kiosk connected to a Home Assistant with one to-do list. */
    static final class Kiosk extends CookTest.Host {
        String entityStatus = "available";
        /** What the list can do: 1 is new items, 64 a description with them, and the others change what is there. */
        Object features = 1 + 2 + 4;
        /** Why KS does not say, or null when it does. */
        String error;
        int looks;

        @Override public void executeCommand(String command, Map<String, Object> arguments, CommandCallback callback) {
            super.executeCommand(command, arguments, callback);
            if (!"getHaEntityState".equals(command)) return;
            assert arguments.equals(Collections.singletonMap("entityId", LIST)) : arguments;
            looks++;
            Map<String, Object> entity = new HashMap<>();
            entity.put("entityId", LIST);
            entity.put("status", entityStatus);
            entity.put("state", "3");
            entity.put("attributes", features == null ? new HashMap<>() : Collections.singletonMap("supported_features", features));
            callback.onResult(error == null, error == null ? entity : null, error);
        }

        /** What was sent to the list since the last time, as the item and its description. */
        List<String> sent() {
            List<String> sent = new ArrayList<>();
            for (Map<String, Object> call : haCalls) {
                assert "call_service".equals(call.get("type")) && "todo".equals(call.get("domain")) && "add_item".equals(call.get("service")) && call.size() == 5 : call;
                assert Collections.singletonMap("entity_id", LIST).equals(call.get("target")) : call;
                Map<String, Object> data = Json.object(call.get("service_data"));
                assert data.size() == (data.containsKey("description") ? 2 : 1) : data;
                sent.add(data.get("item") + (data.containsKey("description") ? " | " + data.get("description") : ""));
            }
            haCalls.clear();
            return sent;
        }

        /** Home Assistant answers the call it was last sent. */
        void answers(boolean ok, String error) {
            assert haAnswers.size() == 1 : haAnswers.size();
            haAnswers.remove(0).onResult(ok, null, error);
        }
    }

    static final CookTest.TestClock clock = new CookTest.TestClock();
    static Kiosk host;
    static CookTest.FakeUi ui;
    static CookTest.Net net;
    static CookTest.Source source;
    static Cook cook;

    static Recipe.Ingredient line(double amount, String unit, String food, String plural, String note) {
        return new Recipe.Ingredient(false, amount, unit, "", food, plural, note, "");
    }

    static Map<String, Object> settings(String app, String list) {
        Map<String, Object> values = CookTest.settings();
        values.put("recipeApp", app);
        values.put("todoList", list);
        // AnyList is signed in to, with no address and no token.
        values.put("accountEmail", "cook@example.test");
        values.put("anyListPassword", "made-up");
        return values;
    }

    /** The same without the recipe app's own list, which goes by a switch of its own. */
    static Map<String, Object> noList(String app) {
        Map<String, Object> values = settings(app, "");
        values.put("appShopping", false);
        return values;
    }

    /** The recipe's page, with the plugin fresh from its start. */
    static void open(Map<String, Object> values, Recipe recipe) {
        host = new Kiosk();
        ui = new CookTest.FakeUi();
        net = new CookTest.Net();
        source = new CookTest.Source();
        source.recipe = recipe;
        cook = new Cook(ui, clock, net, settings -> source);
        cook.start(host, values);
        cook.execute("openCookMode");
        openAgain("7");
        host.haCalls.clear();
    }

    static void openAgain(String id) {
        cook.openRecipe(new RecipeSource.Summary(id, "Pancakes", "", 30));
        net.runAll();
        source.calls.clear();
    }

    static Shopping.State state() {
        return ui.model.shopping;
    }

    /** Home Assistant takes all that is still to go. */
    static List<String> takesAll() {
        List<String> sent = new ArrayList<>();
        while (!host.haAnswers.isEmpty()) {
            sent.addAll(host.sent());
            host.answers(true, null);
            if (ui.posted(Shopping.NEXT_MS)) ui.run(Shopping.NEXT_MS);
        }
        return sent;
    }

    static List<String> took(String... items) {
        return Arrays.asList(items);
    }

    public static void main(String[] args) {
        items();
        homeAssistant();
        halfway();
        behind();
        inTheWay();
        onHand();
        ownList();
        oneByOne();
        anotherWay();
        noPlace();
        changedRecipe();
        whichList();
        severalRecipes();
        changes();
        System.out.println("ShoppingTest passed");
    }

    /** One item for each food, with all there is to say of it. */
    static void items() {
        Language english = Language.ENGLISH;
        List<ShoppingItem> items = ShoppingItem.of(Arrays.asList(
            line(200, "g", "flour", "", "sifted"), line(2, "", "egg", "eggs", ""), line(1.5, "cup", "Milk", "", ""), line(Double.NaN, "", "salt", "", "to taste"),
            line(50, "g", "Flour", "", "for dusting"), line(1, "tbsp", "flour", "", "sifted"), line(1, "", "egg", "eggs", ""), line(1, "tsp", "salt", "", "")));
        assert items.size() == 4 : items.size();
        assert items.get(0).food().equals("flour") && items.get(0).description(1, english).equals("250 g, 1 tbsp, sifted, for dusting") : items.get(0).description(1, english);
        assert items.get(0).text(2, english).equals("500 g, 2 tbsp flour, sifted, for dusting") : items.get(0).text(2, english);
        assert items.get(1).food().equals("egg") && items.get(1).text(1, english).equals("3 eggs") && items.get(1).description(1, english).equals("3");
        assert items.get(1).text(1.0 / 3, english).equals("1 egg") : items.get(1).text(1.0 / 3, english);
        assert items.get(2).food().equals("Milk") && items.get(2).text(1, english).equals("1.5 cup Milk") && items.get(2).text(1, Language.SLOVENIAN).equals("1,5 cup Milk");
        assert items.get(3).text(1, english).equals("1 tsp salt, to taste") && items.get(3).description(1, english).equals("1 tsp, to taste") : items.get(3).text(1, english);
        assert items.get(0).lines.size() == 3 && items.get(1).lines.size() == 2 && items.get(3).lines.size() == 2;

        // Lines that name no food are their own words, with the amount in front scaled like any other.
        Recipe.Ingredient typed = new Recipe.Ingredient(false, 200, "g", "", "", "", "", "200 g moke");
        Recipe.Ingredient again = new Recipe.Ingredient(false, 100, "g", "", "", "", "", "100 g moke");
        Recipe.Ingredient words = new Recipe.Ingredient(false, Double.NaN, "", "", "", "", "Sol in poper", "");
        items = ShoppingItem.of(Arrays.asList(typed, words, again));
        assert items.size() == 2 && items.get(0).text(2, english).equals("600 g moke") && items.get(0).food().equals("moke") && items.get(0).description(1, english).equals("300 g");
        assert items.get(1).text(1, english).equals("Sol in poper") && items.get(1).food().equals("Sol in poper") && items.get(1).description(1, english).isEmpty();

        // A unit that Norish keeps by its id is named in the panel's language, by the amount as it is written here.
        Recipe.Ingredient oil = new Recipe.Ingredient(false, 1, "tablespoon", "", "olje", "", "", "olje", "tablespoon");
        items = ShoppingItem.of(Arrays.asList(oil, new Recipe.Ingredient(false, Double.NaN, "", "", "olje", "", "", "olje", "to_taste")));
        assert items.size() == 1 && items.get(0).text(2, Language.SLOVENIAN).equals("2 žlici olje") && items.get(0).text(1.5, Language.SLOVENIAN).equals("1,5 žlice olje") : items.get(0).text(2, Language.SLOVENIAN);
        // Mealie's plurals start above one.
        Recipe.Ingredient cups = new Recipe.Ingredient(false, 0.5, "cup", "cups", "sugar", "", "", "", "", true);
        items = ShoppingItem.of(Arrays.asList(cups, cups));
        assert items.get(0).text(1, english).equals("1 cup sugar") && items.get(0).text(1.5, english).equals("1.5 cups sugar") : items.get(0).text(1.5, english);

        for (Object[] each : new Object[][] {{0.333333, "0.33"}, {0.5, "0.5"}, {2.0, "2"}, {1.999, "2"}, {12.34, "12.3"}, {437.5, "438"}, {0.004, "0.004"}, {0.0, ""}, {Double.NaN, ""}}) {
            assert Amounts.digits((Double) each[0], false).equals(each[1]) : each[0] + " " + Amounts.digits((Double) each[0], false);
        }
        assert Amounts.digits(0.25, true).equals("0,25");
    }

    static void homeAssistant() {
        // Without a list there is no button, and neither is there with an entity that is no list.
        open(noList("Tandoor"), CookTest.recipe());
        assert state() == Shopping.State.NONE;
        cook.shop();
        assert host.looks == 0 && net.queue.isEmpty();
        Map<String, Object> light = noList("Tandoor");
        light.put("todoList", "light.kitchen");
        open(light, CookTest.recipe());
        assert state() == Shopping.State.NONE;

        open(settings("Tandoor", LIST), CookTest.recipe());
        assert state() == Shopping.State.ADD;
        cook.shop();
        // One item after the other. A second tap meanwhile does nothing.
        assert state() == Shopping.State.BUSY && host.looks == 1 && host.sent().equals(took("200 g flour, sifted"));
        cook.shop();
        assert host.looks == 1 && host.haAnswers.size() == 1;
        host.answers(true, null);
        assert state() == Shopping.State.BUSY && host.haCalls.isEmpty() && ui.posted(Shopping.NEXT_MS);
        ui.run(Shopping.NEXT_MS);
        assert host.sent().equals(took("2 eggs"));
        host.answers(true, null);
        assert state() == Shopping.State.DONE && !ui.posted(Shopping.NEXT_MS) && ui.model.banner == null;

        // It is all there, so another tap asks first.
        cook.shop();
        assert ui.model.confirm.equals("The ingredients are already on the shopping list. Add them again?") && ui.model.confirmLabel.equals("Add again") && ui.model.choices.isEmpty() && host.looks == 1;
        cook.confirm(false);
        assert ui.model.confirm == null && state() == Shopping.State.DONE && host.looks == 1;
        // For other servings, and to a list that keeps a description.
        cook.changeServings(-1);
        host.features = 127.0;
        cook.shop();
        cook.confirm(true);
        assert takesAll().equals(took("flour | 150 g, sifted", "egg | 1.5")) && state() == Shopping.State.DONE;

        // It stays so when the recipe is opened again, read anew, and for a day.
        openAgain("8");
        source.recipe = CookTest.recipe();
        openAgain("7");
        assert state() == Shopping.State.DONE;
        clock.minutes(24 * 60 - 1);
        openAgain("8");
        openAgain("7");
        assert state() == Shopping.State.DONE;
        clock.minutes(1);
        openAgain("8");
        openAgain("7");
        assert state() == Shopping.State.ADD;

        // What is ticked is at hand. The rest goes, and what is unticked later is a rest again.
        Recipe.Ingredient flour = ui.model.ingredients.get(0);
        cook.toggle(flour);
        assert state() == Shopping.State.REST;
        cook.shop();
        assert takesAll().equals(took("egg | 2")) && state() == Shopping.State.DONE;
        cook.toggle(flour);
        assert state() == Shopping.State.REST;
        cook.shop();
        assert takesAll().equals(took("flour | 200 g, sifted")) && state() == Shopping.State.DONE;
        // Ticked at the shelf, it is still on the list. With nothing there and all of it ticked, all of it is at hand.
        cook.toggle(flour);
        assert state() == Shopping.State.DONE;
        clock.minutes(24 * 60);
        cook.toggle(ui.model.ingredients.get(1));
        assert state() == Shopping.State.ON_HAND;
        cook.toggle(flour);
        assert state() == Shopping.State.REST;
        // So it is when all of it went on the list and then was ticked, line by line, on the way out of the bag.
        cook.shop();
        takesAll();
        cook.toggle(ui.model.ingredients.get(1));
        cook.shop();
        takesAll();
        assert state() == Shopping.State.DONE;
        cook.toggle(flour);
        assert state() == Shopping.State.DONE;
        cook.toggle(ui.model.ingredients.get(1));
        assert state() == Shopping.State.ON_HAND;

        // Two lines that say the same are two to buy, and one of them ticked leaves the other.
        Recipe.Ingredient egg = line(1, "", "egg", "eggs", "");
        Recipe.Ingredient another = line(1, "", "egg", "eggs", "");
        List<Recipe.Ingredient> lines = Arrays.asList(Recipe.Ingredient.header("Batter"), egg, another, line(Double.NaN, "", "", "", ""));
        Recipe eggs = new Recipe("7", "Eggs", "", "", 0, "", 0, 0, "", "", Collections.singletonList(new Recipe.Step("", "Fry.", Recipe.Format.PLAIN, lines, 0)));
        open(settings("Norish", LIST), eggs);
        cook.toggle(egg);
        cook.shop();
        assert takesAll().equals(took("1 egg")) && state() == Shopping.State.DONE;
        cook.toggle(egg);
        assert state() == Shopping.State.REST;
        cook.shop();
        assert takesAll().equals(took("1 egg")) && state() == Shopping.State.DONE;
    }

    /** Something fails in the middle. What is there is there, and the next try goes on with the rest. */
    static void halfway() {
        open(settings("Tandoor", LIST), CookTest.recipe());
        cook.shop();
        host.answers(true, null);
        ui.run(Shopping.NEXT_MS);
        assert host.sent().equals(took("200 g flour, sifted", "2 eggs"));
        host.answers(false, "unreachable: Home Assistant did not answer");
        assert "The ingredients of Pancakes could not all be put on the shopping list.".equals(ui.model.banner) && state() == Shopping.State.REST : ui.model.banner;
        assert host.statusError && host.status.equals("Home Assistant did not put egg on todo.shopping_list: unreachable: Home Assistant did not answer") : host.status;
        // Try again is about the shopping, on whichever page it is, and reads nothing else anew.
        cook.startCooking();
        cook.refresh();
        assert ui.model.banner == null && source.calls.isEmpty() && net.queue.isEmpty() && host.looks == 2 && host.sent().equals(took("2 eggs"));
        host.answers(true, null);
        cook.backToRecipe();
        assert state() == Shopping.State.DONE && !host.statusError && ui.model.banner == null : host.status;

        // The button does the same, and says that it worked.
        open(settings("Tandoor", LIST), CookTest.recipe());
        cook.shop();
        host.sent();
        host.answers(false, "timeout: No answer within 25 seconds");
        assert ui.model.banner != null && state() == Shopping.State.ADD;
        cook.shop();
        assert takesAll().equals(took("200 g flour, sifted", "2 eggs")) && ui.model.banner == null && state() == Shopping.State.DONE;
        // Nothing is left to try again.
        cook.refresh();
        assert host.looks == 2 && !source.calls.contains("lists");

        // The first page clears the banner, and what it then reads again is its own.
        open(settings("Tandoor", LIST), CookTest.recipe());
        cook.shop();
        host.sent();
        host.answers(false, null);
        cook.home();
        assert ui.model.banner == null;
        cook.refresh();
        assert host.looks == 1 && !net.queue.isEmpty();

        // One that fails while the first page is up says so there, and to read that page again is about both.
        open(settings("Tandoor", LIST), CookTest.recipe());
        cook.shop();
        host.sent();
        cook.home();
        net.queue.clear();
        host.answers(false, null);
        assert "The ingredients of Pancakes could not all be put on the shopping list.".equals(ui.model.banner) : ui.model.banner;
        cook.refresh();
        assert ui.model.banner == null && host.looks == 2 && host.sent().equals(took("200 g flour, sifted")) && !net.queue.isEmpty();
    }

    /** Something else fails first, and then the banner of the shopping comes over its own. Try again is about both. */
    static void behind() {
        RecipeSource.SourceException down = new RecipeSource.SourceException(RecipeSource.SourceException.Kind.SERVER, "Mealie answered 500.");
        String trouble = "The ingredients of Pancakes could not all be put on the shopping list.";
        // The next recipe does not come, so its page has nothing on it but the banner.
        open(settings("Mealie", ""), CookTest.recipe());
        source.lists.add(new RecipeSource.ShoppingList("a", "Groceries"));
        cook.shop();
        Runnable first = net.queue.remove(0);
        source.fail = down;
        cook.openRecipe(new RecipeSource.Summary("8", "Dough", "", 30));
        net.runAll();
        assert ui.model.recipe == null && !ui.model.recipeLoading && ui.model.banner != null && !trouble.equals(ui.model.banner) : ui.model.banner;
        first.run();
        assert trouble.equals(ui.model.banner) : ui.model.banner;
        source.fail = null;
        source.calls.clear();
        source.recipe = of("8", line(1, "l", "milk", "", ""));
        cook.refresh();
        assert ui.model.recipeLoading && ui.model.banner == null;
        net.runAll();
        assert source.calls.equals(took("lists", "shop 7 for 4.0 on a without nothing", "recipe 8", "viewed 8")) : source.calls;
        assert ui.model.recipe == source.recipe && ui.model.banner == null && !host.statusError : host.status;

        // One that is still on its way is not asked for twice.
        open(settings("Mealie", ""), CookTest.recipe());
        source.lists.add(new RecipeSource.ShoppingList("a", "Groceries"));
        cook.shop();
        first = net.queue.remove(0);
        cook.openRecipe(new RecipeSource.Summary("8", "Dough", "", 30));
        source.fail = down;
        first.run();
        source.fail = null;
        assert trouble.equals(ui.model.banner) && ui.model.recipeLoading;
        source.calls.clear();
        cook.refresh();
        net.runAll();
        assert source.calls.equals(took("recipe 8", "viewed 8", "lists", "shop 7 for 4.0 on a without nothing")) && ui.model.recipe != null : source.calls;

        // The meal could not be recorded either.
        open(settings("Tandoor", LIST), CookTest.recipe());
        cook.shop();
        cook.startCooking();
        while (ui.model.page != Model.Page.FINISH) cook.next();
        source.fail = down;
        cook.logCooked();
        net.runAll();
        assert ui.model.banner != null && !trouble.equals(ui.model.banner) : ui.model.banner;
        host.sent();
        host.answers(false, null);
        assert trouble.equals(ui.model.banner) : ui.model.banner;
        source.fail = null;
        source.calls.clear();
        cook.refresh();
        net.runAll();
        assert source.calls.equals(took("cooked 7 4.0")) && ui.model.logged && host.looks == 2 && host.sent().equals(took("200 g flour, sifted")) && ui.model.banner == null : source.calls;
    }

    /** What Home Assistant says of the list before anything is sent, and a kiosk with too much to do. */
    static void inTheWay() {
        String[][] ends = {
            {"missing", "Home Assistant has no todo.shopping_list, or the user of the kiosk's token may not see it. Choose the list again under Shopping list."},
            {"unavailable", "The list todo.shopping_list is unavailable in Home Assistant."},
            {"not_configured", "The list todo.shopping_list is in Home Assistant, and Kiosk Satellite has no address and token for it yet."},
        };
        for (String[] end : ends) {
            open(settings("Mealie", LIST), CookTest.recipe());
            host.entityStatus = end[0];
            cook.shop();
            assert state() == Shopping.State.ADD && host.haCalls.isEmpty() && ui.model.banner != null && host.status.equals(end[1]) : end[0] + ": " + host.status;
        }
        // A list only for reading. One that does not say what it can do is asked to do it, without a description.
        open(settings("Tandoor", LIST), CookTest.recipe());
        host.features = 2 + 4;
        cook.shop();
        assert state() == Shopping.State.ADD && host.haCalls.isEmpty() && host.status.equals("The list todo.shopping_list takes no new items from Home Assistant.") : host.status;
        host.features = null;
        host.entityStatus = "unknown";
        cook.shop();
        assert takesAll().equals(took("200 g flour, sifted", "2 eggs")) && state() == Shopping.State.DONE;

        // KS opens its connection with the first question, so it may not be there yet.
        open(settings("Tandoor", LIST), CookTest.recipe());
        host.entityStatus = "connecting";
        cook.shop();
        assert state() == Shopping.State.BUSY && host.looks == 1;
        ui.run(Shopping.AGAIN_MS);
        assert state() == Shopping.State.BUSY && host.looks == 2;
        host.entityStatus = "available";
        ui.run(Shopping.AGAIN_MS);
        assert takesAll().equals(took("200 g flour, sifted", "2 eggs")) && host.looks == 3;
        // It does not wait for ever.
        open(settings("Tandoor", LIST), CookTest.recipe());
        host.entityStatus = "disconnected";
        cook.shop();
        for (int i = 0; i < Shopping.TRIES; i++) ui.run(Shopping.AGAIN_MS);
        assert state() == Shopping.State.ADD && !ui.posted(Shopping.AGAIN_MS) && host.looks == Shopping.TRIES + 1;
        assert host.status.equals("Home Assistant could not be asked for todo.shopping_list: Kiosk Satellite is not connected to it") : host.status;
        host.error = "KS could not complete this command";
        cook.shop();
        for (int i = 0; i < Shopping.TRIES; i++) ui.run(Shopping.AGAIN_MS);
        assert host.status.equals("Home Assistant could not be asked for todo.shopping_list: KS could not complete this command") : host.status;

        // KS takes so many calls and no more. One that it refuses goes a little later, and the others after it.
        open(settings("Tandoor", LIST), CookTest.recipe());
        host.refuse = true;
        cook.shop();
        assert state() == Shopping.State.BUSY && host.looks == 0;
        host.refuse = false;
        ui.run(Shopping.AGAIN_MS);
        host.refuse = true;
        host.answers(true, null);
        ui.run(Shopping.NEXT_MS);
        for (int i = 1; i < Shopping.TRIES; i++) ui.run(Shopping.AGAIN_MS);
        host.refuse = false;
        ui.run(Shopping.AGAIN_MS);
        assert host.sent().equals(took("200 g flour, sifted", "2 eggs")) && state() == Shopping.State.BUSY;
        host.answers(true, null);
        assert state() == Shopping.State.DONE;
    }

    /** What the household has, as its recipe app says. */
    static void onHand() {
        Recipe.Ingredient flour = line(200, "g", "flour", "", "");
        Recipe.Ingredient water = line(1, "l", "water", "", "").kept();
        Recipe.Ingredient salt = line(Double.NaN, "", "salt", "", "").kept();
        Recipe bread = new Recipe("7", "Bread", "", "", 0, "", 0, 0, "", "", Collections.singletonList(new Recipe.Step("", "Bake.", Recipe.Format.PLAIN, Arrays.asList(flour, water, salt), 0)));
        open(settings("Tandoor", LIST), bread);
        assert state() == Shopping.State.ADD;
        cook.shop();
        assert takesAll().equals(took("200 g flour")) && state() == Shopping.State.DONE;
        // All that is not ticked is on hand, so there is nothing to put on a list.
        open(settings("Tandoor", LIST), bread);
        cook.toggle(flour);
        assert state() == Shopping.State.ON_HAND;
        cook.shop();
        assert host.looks == 0 && state() == Shopping.State.ON_HAND;
        cook.toggle(water);
        cook.toggle(salt);
        assert state() == Shopping.State.ON_HAND;
        // A recipe without ingredients, or with nothing but titles for them, has nothing to put anywhere.
        Recipe toast = new Recipe("7", "Toast", "", "", 0, "", 0, 0, "", "", Collections.singletonList(new Recipe.Step("", "Toast it.", Recipe.Format.PLAIN, Collections.singletonList(Recipe.Ingredient.header("Bread")), 0)));
        open(settings("Tandoor", LIST), toast);
        assert state() == Shopping.State.NONE;
    }

    /** The recipe app's own list, here Mealie's, which takes the recipe in one go. */
    static void ownList() {
        open(settings("Mealie", ""), CookTest.recipe());
        source.lists.add(new RecipeSource.ShoppingList("a", "Groceries"));
        assert state() == Shopping.State.ADD;
        cook.changeServings(1);
        cook.shop();
        assert state() == Shopping.State.BUSY && net.queue.size() == 1;
        cook.shop();
        assert net.queue.size() == 1;
        net.runAll();
        assert state() == Shopping.State.DONE && source.calls.equals(took("lists", "shop 7 for 5.0 on a without nothing")) && host.looks == 0 : source.calls;
        // Once more, now without the flour.
        cook.toggle(ui.model.ingredients.get(0));
        cook.shop();
        cook.confirm(true);
        net.runAll();
        assert source.calls.subList(2, 4).equals(took("lists", "shop 7 for 5.0 on a without flour")) && state() == Shopping.State.DONE : source.calls;

        // Then the flour after all, without what is there already.
        cook.toggle(ui.model.ingredients.get(0));
        assert state() == Shopping.State.REST;
        cook.shop();
        net.runAll();
        assert source.calls.get(5).equals("shop 7 for 5.0 on a without egg") && state() == Shopping.State.DONE : source.calls;

        // A household without a list gets one, named in the panel's language.
        Map<String, Object> slovenian = settings("Mealie", "");
        slovenian.put("language", "Slovenščina");
        open(slovenian, CookTest.recipe());
        cook.shop();
        net.runAll();
        assert source.calls.equals(took("lists", "new list Nakupovalni seznam", "shop 7 for 4.0 on made without nothing")) : source.calls;

        // Meanwhile all of it came to be on hand, as Mealie says when it is asked. That holds until the recipe is read again.
        open(settings("Mealie", ""), CookTest.recipe());
        source.lists.add(new RecipeSource.ShoppingList("a", "Groceries"));
        source.allOnHand = true;
        cook.shop();
        net.runAll();
        assert state() == Shopping.State.ON_HAND;
        source.recipe = CookTest.recipe();
        openAgain("8");
        openAgain("7");
        assert state() == Shopping.State.ADD;

        // The app does not answer. The cook reads that, and the plugin's page why.
        open(settings("Mealie", ""), CookTest.recipe());
        source.lists.add(new RecipeSource.ShoppingList("a", "Groceries"));
        source.fail = new RecipeSource.SourceException(RecipeSource.SourceException.Kind.NETWORK, "Could not reach Mealie at mealie.local: connection refused");
        cook.shop();
        net.runAll();
        assert state() == Shopping.State.ADD && "The ingredients of Pancakes could not all be put on the shopping list.".equals(ui.model.banner) && host.status.equals("Could not reach Mealie at mealie.local: connection refused");
        source.fail = null;
        cook.refresh();
        net.runAll();
        assert source.calls.equals(took("lists", "lists", "shop 7 for 4.0 on a without nothing")) && ui.model.banner == null && state() == Shopping.State.DONE : source.calls;
        // Nor does something unforeseen end the app.
        open(settings("Mealie", ""), CookTest.recipe());
        source.bug = new IllegalStateException("x");
        cook.shop();
        net.runAll();
        assert state() == Shopping.State.ADD && ui.model.banner != null && host.status.startsWith("Cook Mode could not read the answer") : host.status;

        // Every app has one, and the switch turns the button off.
        for (String app : new String[] {"Tandoor", "Norish", "Mealie", "AnyList"}) {
            open(settings(app, ""), CookTest.recipe());
            assert state() == Shopping.State.ADD : app;
            open(noList(app), CookTest.recipe());
            assert state() == Shopping.State.NONE : app;
        }
        // A to-do list in Home Assistant is used in its place.
        Map<String, Object> off = noList("Mealie");
        off.put("todoList", LIST);
        open(off, CookTest.recipe());
        cook.shop();
        assert host.looks == 1 && net.queue.isEmpty();
        open(settings("Mealie", LIST), CookTest.recipe());
        cook.shop();
        assert host.looks == 1 && net.queue.isEmpty();
    }

    /** An app that takes the lines one by one. What is there when it fails is there, and the next try is about the rest. */
    static void oneByOne() {
        RecipeSource.SourceException limit = new RecipeSource.SourceException(RecipeSource.SourceException.Kind.LIMIT, "Norish has had too many requests.");
        open(settings("Norish", ""), CookTest.recipe());
        source.lists.add(RecipeSource.ShoppingList.ONLY);
        source.halfway = limit;
        source.goBefore = 1;
        cook.shop();
        net.runAll();
        assert state() == Shopping.State.REST && "The ingredients of Pancakes could not all be put on the shopping list.".equals(ui.model.banner) && host.status.equals("Norish has had too many requests.") : state() + " " + host.status;
        source.halfway = null;
        cook.refresh();
        net.runAll();
        assert source.calls.equals(took("lists", "shop 7 for 4.0 on  without nothing", "shop 7 for 4.0 on  without flour")) && state() == Shopping.State.DONE && ui.model.banner == null : source.calls;

        // All of it once more, and halfway again. The button is then about the rest too, for the servings by then.
        source.calls.clear();
        source.halfway = limit;
        cook.shop();
        cook.confirm(true);
        net.runAll();
        assert state() == Shopping.State.REST && ui.model.banner != null : state();
        source.halfway = null;
        cook.changeServings(1);
        cook.shop();
        net.runAll();
        assert source.calls.equals(took("lists", "shop 7 for 4.0 on  without nothing", "lists", "shop 7 for 5.0 on  without flour")) && state() == Shopping.State.DONE && ui.model.banner == null : source.calls;
        // Once more, and it fails with the first of it. So what is there from before still is, and Try again is about all of it.
        source.calls.clear();
        source.halfway = limit;
        source.goBefore = 0;
        cook.shop();
        cook.confirm(true);
        net.runAll();
        assert state() == Shopping.State.DONE && ui.model.banner != null : state();
        source.halfway = null;
        cook.refresh();
        net.runAll();
        assert last(source.calls).equals("shop 7 for 5.0 on  without nothing") && state() == Shopping.State.DONE && ui.model.banner == null : source.calls;

        // A line that changed in the app since goes as it is there by now, and not a second time with the rest.
        Recipe.Ingredient eggs = line(2, "", "egg", "eggs", "");
        open(settings("AnyList", ""), of("7", line(200, "g", "flour", "", ""), eggs));
        source.lists.add(new RecipeSource.ShoppingList("a", "Groceries"));
        source.recipe = of("7", line(250, "g", "flour", "", ""), eggs);
        source.halfway = limit;
        source.goBefore = 1;
        cook.shop();
        net.runAll();
        assert ui.model.banner != null;
        source.halfway = null;
        cook.refresh();
        net.runAll();
        assert last(source.calls).equals("shop 7 for 2.0 on a without flour") && state() == Shopping.State.DONE : source.calls + " " + state();

        // All that is in hand went, and what failed is something that the recipe got in the app since. So the button is about that, and not about all of it once more.
        Recipe.Ingredient flour = line(200, "g", "flour", "", "");
        open(settings("Norish", ""), of("7", flour, eggs));
        source.lists.add(RecipeSource.ShoppingList.ONLY);
        source.recipe = of("7", flour, eggs, line(1, "l", "milk", "", ""));
        source.halfway = limit;
        source.goBefore = 2;
        cook.shop();
        net.runAll();
        assert state() == Shopping.State.REST && ui.model.banner != null : state();
        // Another recipe has nothing to do with that.
        source.recipe = of("8", flour);
        openAgain("8");
        cook.toggle(flour);
        assert state() == Shopping.State.ON_HAND : state();
        source.recipe = of("7", flour, eggs);
        openAgain("7");
        assert state() == Shopping.State.REST : state();
        source.recipe = of("7", flour, eggs, line(1, "l", "milk", "", ""));
        source.halfway = null;
        // Called off when it asks for the list, it is still so.
        RecipeSource.ShoppingList market = new RecipeSource.ShoppingList("b", "Market");
        source.lists.add(market);
        cook.shop();
        net.runAll();
        assert ui.model.choices.size() == 2;
        cook.confirm(false);
        assert state() == Shopping.State.REST : state();
        source.lists.remove(market);
        cook.changeServings(1);
        cook.shop();
        assert ui.model.confirm == null && state() == Shopping.State.BUSY : state();
        net.runAll();
        assert last(source.calls).equals("shop 7 for 3.0 on  without flour egg") && state() == Shopping.State.DONE && ui.model.banner == null : source.calls + " " + state();
    }

    /** The settings send the ingredients another way while an app is taking them one by one. The one that is under way arrives, and no more follow. */
    static void anotherWay() {
        open(settings("Norish", ""), CookTest.recipe());
        source.lists.add(RecipeSource.ShoppingList.ONLY);
        source.afterOne = () -> cook.configure(noList("Norish"));
        cook.shop();
        net.runAll();
        assert !source.calls.contains("a second one") && state() == Shopping.State.NONE && ui.model.banner == null : source.calls + " " + state();
        // Nothing is remembered of it on the way it goes now.
        source.afterOne = null;
        cook.configure(settings("Norish", ""));
        assert state() == Shopping.State.ADD : state();
        // Without a change they all go.
        source.calls.clear();
        source.afterOne = () -> {};
        cook.shop();
        net.runAll();
        assert source.calls.contains("a second one") && state() == Shopping.State.DONE : source.calls + " " + state();
    }

    /** Tandoor's list is one of foods, so a line without one has no place there. Then it is neither sent nor a rest. */
    static void noPlace() {
        Recipe.Ingredient flour = line(200, "g", "flour", "", "");
        Recipe.Ingredient eggs = line(2, "", "egg", "eggs", "");
        open(settings("Tandoor", ""), of("7", flour, eggs));
        source.lists.add(RecipeSource.ShoppingList.ONLY);
        source.takesNo = "egg";
        openAgain("8");
        openAgain("7");
        assert state() == Shopping.State.ADD;
        cook.shop();
        net.runAll();
        assert state() == Shopping.State.DONE : state();
        source.recipe = of("9", eggs);
        openAgain("9");
        assert state() == Shopping.State.NONE : state();
        cook.shop();
        assert net.queue.isEmpty();
        // Any list in Home Assistant takes it.
        cook.configure(settings("Tandoor", LIST));
        assert state() == Shopping.State.ADD;
        cook.shop();
        assert takesAll().equals(took("2 eggs")) && state() == Shopping.State.DONE;
    }

    /** Several lists, and somebody to say which. */
    static void whichList() {
        RecipeSource.ShoppingList groceries = new RecipeSource.ShoppingList("a", "Groceries");
        RecipeSource.ShoppingList market = new RecipeSource.ShoppingList("b", "");
        open(settings("Mealie", ""), CookTest.recipe());
        source.lists.addAll(Arrays.asList(groceries, market));
        cook.shop();
        net.runAll();
        assert ui.model.confirm.equals("Which shopping list for Pancakes?") && ui.model.confirmLabel == null && ui.model.choices.equals(Arrays.asList(groceries, market)) && state() == Shopping.State.ADD;
        // No answer, and a yes that a touch on its way could still bring, change nothing.
        cook.confirm(true);
        assert ui.model.confirm == null && ui.model.choices.isEmpty() && net.queue.isEmpty() && source.calls.equals(took("lists"));
        cook.choose(market);
        assert net.queue.isEmpty();
        cook.shop();
        net.runAll();
        cook.choose(new RecipeSource.ShoppingList("c", "Another"));
        assert ui.model.confirm != null && net.queue.isEmpty();
        cook.choose(market);
        assert ui.model.confirm == null && state() == Shopping.State.BUSY;
        net.runAll();
        assert source.calls.subList(1, 3).equals(took("lists", "shop 7 for 4.0 on b without nothing")) && state() == Shopping.State.DONE : source.calls;

        // Another try goes to the same list, unless that is what is gone.
        open(settings("Mealie", ""), CookTest.recipe());
        source.lists.addAll(Arrays.asList(groceries, market));
        cook.shop();
        net.runAll();
        cook.choose(market);
        source.fail = new RecipeSource.SourceException(RecipeSource.SourceException.Kind.SERVER, "Mealie answered 500.");
        net.runAll();
        assert ui.model.banner != null;
        source.fail = new RecipeSource.SourceException(RecipeSource.SourceException.Kind.NOT_FOUND, "Mealie no longer has this shopping list.");
        cook.refresh();
        net.runAll();
        assert ui.model.banner != null && source.calls.equals(took("lists", "shop 7 for 4.0 on b without nothing", "shop 7 for 4.0 on b without nothing")) : source.calls;
        source.fail = null;
        source.lists.remove(market);
        cook.refresh();
        net.runAll();
        assert source.calls.subList(3, 5).equals(took("lists", "shop 7 for 4.0 on a without nothing")) && state() == Shopping.State.DONE : source.calls;

        // It fails, and the next try is called off when it asks for the list. So the banner is still right, and Try again still works.
        open(settings("Mealie", ""), CookTest.recipe());
        source.lists.addAll(Arrays.asList(groceries, market));
        cook.shop();
        net.runAll();
        cook.choose(market);
        source.fail = new RecipeSource.SourceException(RecipeSource.SourceException.Kind.SERVER, "Mealie answered 500.");
        net.runAll();
        source.fail = null;
        cook.shop();
        net.runAll();
        assert ui.model.choices.size() == 2;
        cook.confirm(false);
        assert ui.model.banner != null && state() == Shopping.State.ADD : state();
        source.calls.clear();
        cook.refresh();
        net.runAll();
        assert source.calls.equals(took("shop 7 for 4.0 on b without nothing")) && state() == Shopping.State.DONE && ui.model.banner == null : source.calls;

        // Try again while the button's own try is under way is no second one.
        open(settings("Mealie", ""), CookTest.recipe());
        source.lists.add(groceries);
        source.fail = new RecipeSource.SourceException(RecipeSource.SourceException.Kind.SERVER, "Mealie answered 500.");
        cook.shop();
        net.runAll();
        assert ui.model.banner != null;
        source.fail = null;
        source.calls.clear();
        cook.shop();
        cook.refresh();
        net.runAll();
        assert source.calls.equals(took("lists", "shop 7 for 4.0 on a without nothing")) && state() == Shopping.State.DONE && ui.model.banner == null : source.calls;

        // By the time the lists are here the cook has gone on, and is asked there.
        open(settings("Mealie", ""), CookTest.recipe());
        source.lists.addAll(Arrays.asList(groceries, market));
        cook.shop();
        cook.startCooking();
        net.runAll();
        assert ui.model.page == Model.Page.STEP && "Which shopping list for Pancakes?".equals(ui.model.confirm);
        cook.choose(market);
        net.runAll();
        assert last(source.calls).equals("shop 7 for 4.0 on b without nothing") && ui.model.confirm == null && ui.model.banner == null : source.calls;
        cook.backToRecipe();
        assert state() == Shopping.State.DONE;
        // The panel has gone, or shows another question. That is told like a failure, and Try again asks.
        for (boolean closed : new boolean[] {true, false}) {
            open(settings("Mealie", ""), CookTest.recipe());
            source.lists.addAll(Arrays.asList(groceries, market));
            cook.shop();
            cook.startCooking();
            cook.next();
            if (closed) cook.close();
            else cook.askEnd();
            String other = ui.model.confirm;
            net.runAll();
            assert ui.model.choices.isEmpty() && (closed ? other == null : other != null && other.equals(ui.model.confirm)) : ui.model.confirm;
            assert host.statusError && host.status.equals("There are several shopping lists, and nobody was there to choose one.") : host.status;
            if (closed) cook.execute("openCookMode");
            else cook.confirm(false);
            assert "The ingredients of Pancakes could not all be put on the shopping list.".equals(ui.model.banner) : ui.model.banner;
            cook.refresh();
            net.runAll();
            assert ui.model.choices.size() == 2 && ui.model.banner == null;
            cook.choose(groceries);
            net.runAll();
            assert last(source.calls).equals("shop 7 for 4.0 on a without nothing") && !host.statusError : source.calls;
        }
        // The question goes with the page it was on, whatever turns that: a clap, the header, another recipe.
        open(settings("Mealie", ""), CookTest.recipe());
        source.lists.addAll(Arrays.asList(groceries, market));
        cook.shop();
        net.runAll();
        assert ui.model.confirm != null;
        cook.next();
        assert ui.model.page == Model.Page.STEP && ui.model.confirm == null && ui.model.choices.isEmpty();
        cook.choose(market);
        assert net.queue.isEmpty();
        cook.backToRecipe();
        cook.shop();
        net.runAll();
        assert ui.model.confirm != null;
        cook.home();
        assert ui.model.page == Model.Page.HOME && ui.model.confirm == null && ui.model.choices.isEmpty();
        cook.backToPlan();
        openAgain("8");
        assert ui.model.confirm == null && ui.model.choices.isEmpty() && state() == Shopping.State.ADD;

        // All of it once more, and then on none of them, or the app does not answer: what went before is still there.
        open(settings("Mealie", ""), CookTest.recipe());
        source.lists.addAll(Arrays.asList(groceries, market));
        cook.shop();
        net.runAll();
        cook.choose(market);
        net.runAll();
        assert state() == Shopping.State.DONE;
        for (boolean answers : new boolean[] {true, false}) {
            source.fail = answers ? null : new RecipeSource.SourceException(RecipeSource.SourceException.Kind.SERVER, "Mealie answered 500.");
            cook.shop();
            cook.confirm(true);
            assert state() == Shopping.State.BUSY;
            net.runAll();
            assert ui.model.choices.isEmpty() != answers && (ui.model.banner == null) == answers;
            cook.confirm(false);
            assert state() == Shopping.State.DONE;
        }
        // Try again is still once more, so it does go, and is there twice.
        source.fail = null;
        source.lists.remove(market);
        source.calls.clear();
        cook.refresh();
        net.runAll();
        assert source.calls.equals(took("lists", "shop 7 for 4.0 on a without nothing")) && state() == Shopping.State.DONE && ui.model.banner == null : source.calls;
    }

    /** The app takes the recipe as it has it by then, which somebody may have changed since it was read here. */
    static void changedRecipe() {
        Recipe.Ingredient flour = line(200, "g", "flour", "", "");
        Recipe.Ingredient eggs = line(2, "", "egg", "eggs", "");
        Recipe.Ingredient milk = line(1, "l", "milk", "", "");
        open(settings("Mealie", ""), of("7", flour, eggs));
        source.lists.add(new RecipeSource.ShoppingList("a", "Groceries"));
        source.recipe = of("7", line(200, "g", "flour", "", ""), milk);
        cook.shop();
        net.runAll();
        // The eggs are in the recipe no longer, so the button does not go on offering them.
        assert state() == Shopping.State.DONE;
        // Read again it has the milk, and that is on the list too.
        openAgain("8");
        openAgain("7");
        assert ui.model.ingredients.contains(milk) && state() == Shopping.State.DONE : state();
        // The eggs come back, and are what is still to go.
        source.recipe = of("7", flour, eggs, milk);
        openAgain("8");
        openAgain("7");
        assert state() == Shopping.State.REST;
        cook.shop();
        net.runAll();
        assert last(source.calls).equals("shop 7 for 2.0 on a without flour milk") && state() == Shopping.State.DONE : source.calls;

        // Something new in it went along with the rest. It is not in the recipe on show, and does not go again with the eggs.
        open(settings("Mealie", ""), of("7", flour, eggs));
        source.lists.add(new RecipeSource.ShoppingList("a", "Groceries"));
        source.recipe = of("7", flour, eggs, milk);
        cook.toggle(eggs);
        cook.shop();
        net.runAll();
        assert last(source.calls).equals("shop 7 for 2.0 on a without egg") && state() == Shopping.State.DONE : source.calls;
        cook.toggle(eggs);
        assert state() == Shopping.State.REST;
        cook.shop();
        net.runAll();
        assert last(source.calls).equals("shop 7 for 2.0 on a without flour milk") && state() == Shopping.State.DONE : source.calls;

        // Of two lines that say the same one was ticked off, and when it is no longer, it is still to go.
        Recipe.Ingredient more = line(200, "g", "flour", "", "");
        open(settings("Mealie", ""), of("7", flour, more));
        source.lists.add(new RecipeSource.ShoppingList("a", "Groceries"));
        cook.toggle(more);
        cook.shop();
        net.runAll();
        assert state() == Shopping.State.DONE;
        cook.toggle(more);
        assert state() == Shopping.State.REST : state();

        // All of it once more, which fails at first, and by the next try it is on hand. What the app says last is what holds.
        open(settings("Mealie", ""), of("7", flour, eggs));
        source.lists.add(new RecipeSource.ShoppingList("a", "Groceries"));
        cook.shop();
        net.runAll();
        source.fail = new RecipeSource.SourceException(RecipeSource.SourceException.Kind.SERVER, "Mealie answered 500.");
        cook.shop();
        cook.confirm(true);
        net.runAll();
        assert state() == Shopping.State.DONE && ui.model.banner != null;
        source.fail = null;
        source.allOnHand = true;
        cook.refresh();
        net.runAll();
        assert state() == Shopping.State.ON_HAND && ui.model.banner == null : state();
    }

    static Recipe of(String id, Recipe.Ingredient... lines) {
        return new Recipe(id, "Dough", "", "", 2, "", 0, 0, "", "", Collections.singletonList(new Recipe.Step("", "Mix.", Recipe.Format.PLAIN, Arrays.asList(lines), 0)));
    }

    static String last(List<String> all) {
        return all.get(all.size() - 1);
    }

    /** Two recipes on their way at once. What one could not do is not made good by the other. */
    static void severalRecipes() {
        open(settings("Mealie", ""), CookTest.recipe());
        source.lists.add(new RecipeSource.ShoppingList("a", "Groceries"));
        cook.shop();
        Runnable first = net.queue.remove(0);
        source.recipe = of("8", line(1, "l", "milk", "", ""));
        cook.openRecipe(new RecipeSource.Summary("8", "Dough", "", 30));
        net.runAll();
        source.calls.clear();
        cook.shop();
        source.fail = new RecipeSource.SourceException(RecipeSource.SourceException.Kind.SERVER, "Mealie answered 500.");
        first.run();
        source.fail = null;
        String trouble = "The ingredients of Pancakes could not all be put on the shopping list.";
        assert trouble.equals(ui.model.banner) && host.statusError && state() == Shopping.State.BUSY : ui.model.banner;
        net.runAll();
        assert state() == Shopping.State.DONE && trouble.equals(ui.model.banner) && host.statusError && host.status.equals("Mealie answered 500.") : ui.model.banner + " " + host.status;
        // Try again is about the one that failed, also after the other one went.
        source.calls.clear();
        cook.refresh();
        net.runAll();
        assert source.calls.equals(took("lists", "shop 7 for 4.0 on a without nothing")) && ui.model.banner == null && !host.statusError : source.calls + " " + host.status;

        // The same when the other one starts only then. Try again finds several lists by now, and asks with the other recipe on show.
        open(settings("Mealie", ""), CookTest.recipe());
        source.lists.add(new RecipeSource.ShoppingList("a", "Groceries"));
        cook.shop();
        first = net.queue.remove(0);
        source.recipe = of("8", line(1, "l", "milk", "", ""));
        cook.openRecipe(new RecipeSource.Summary("8", "Dough", "", 30));
        net.runAll();
        source.fail = new RecipeSource.SourceException(RecipeSource.SourceException.Kind.SERVER, "Mealie answered 500.");
        first.run();
        source.fail = null;
        cook.shop();
        net.runAll();
        assert state() == Shopping.State.DONE && trouble.equals(ui.model.banner) : ui.model.banner;
        source.lists.add(new RecipeSource.ShoppingList("b", "Market"));
        cook.refresh();
        net.runAll();
        assert "Which shopping list for Pancakes?".equals(ui.model.confirm) && ui.model.banner == null : ui.model.confirm;
        cook.choose(source.lists.get(1));
        net.runAll();
        assert last(source.calls).equals("shop 7 for 4.0 on b without nothing") && ui.model.banner == null && !host.statusError : source.calls;

        // Its trouble is on show no more once the cook has gone on, and then a recipe that went says that all is well.
        open(settings("Mealie", ""), CookTest.recipe());
        source.lists.add(new RecipeSource.ShoppingList("a", "Groceries"));
        source.fail = new RecipeSource.SourceException(RecipeSource.SourceException.Kind.SERVER, "Mealie answered 500.");
        cook.shop();
        net.runAll();
        source.fail = null;
        source.recipe = of("8", line(1, "l", "milk", "", ""));
        openAgain("8");
        assert ui.model.banner == null;
        cook.shop();
        net.runAll();
        assert state() == Shopping.State.DONE && !host.statusError : host.status;
    }

    /** The settings change while something is on its way, and the plugin stops. */
    static void changes() {
        open(settings("Tandoor", LIST), CookTest.recipe());
        cook.shop();
        PluginAnswer late = new PluginAnswer(host);
        cook.configure(noList("Tandoor"));
        assert state() == Shopping.State.NONE;
        late.comes();
        assert !ui.posted(Shopping.NEXT_MS) && ui.model.banner == null;
        // Another list has none of it.
        cook.configure(settings("Tandoor", LIST));
        assert state() == Shopping.State.ADD;
        cook.shop();
        takesAll();
        assert state() == Shopping.State.DONE;
        Map<String, Object> smaller = settings("Tandoor", LIST);
        smaller.put("textSize", "Normal");
        cook.configure(smaller);
        assert state() == Shopping.State.DONE;
        cook.configure(settings("Tandoor", "todo.other"));
        assert state() == Shopping.State.ADD;

        // A failure and a question about the list before go with it, and nothing else does.
        open(settings("Tandoor", LIST), CookTest.recipe());
        host.entityStatus = "missing";
        cook.shop();
        assert ui.model.banner != null;
        cook.configure(smaller);
        assert ui.model.banner != null;
        cook.configure(noList("Tandoor"));
        assert ui.model.banner == null;
        open(settings("Mealie", ""), CookTest.recipe());
        source.lists.addAll(Arrays.asList(new RecipeSource.ShoppingList("a", "Groceries"), new RecipeSource.ShoppingList("b", "Market")));
        cook.shop();
        net.runAll();
        assert ui.model.confirm != null;
        cook.configure(settings("Mealie", LIST));
        assert ui.model.confirm == null && ui.model.choices.isEmpty() && state() == Shopping.State.ADD;
        // So does the question whether all of it is to go there once more. One about something else stays.
        cook.shop();
        takesAll();
        cook.shop();
        assert ui.model.confirm != null;
        cook.configure(settings("Mealie", ""));
        assert ui.model.confirm == null && state() == Shopping.State.ADD;
        cook.startCooking();
        cook.next();
        cook.askEnd();
        assert ui.model.confirm != null;
        cook.configure(settings("Mealie", LIST));
        assert ui.model.confirm != null;
        cook.confirm(false);

        // Mealie's lists are read, and by then the ingredients go elsewhere: nothing is written to the one before.
        open(settings("Mealie", ""), CookTest.recipe());
        cook.shop();
        source.whileListed = () -> cook.configure(settings("Mealie", LIST));
        net.runAll();
        assert source.calls.equals(took("lists")) && state() == Shopping.State.ADD && ui.model.banner == null : source.calls;

        // The same when a list was chosen, and what goes on it was still waiting for its turn.
        for (String app : new String[] {"Mealie", "AnyList"}) {
            open(settings(app, ""), CookTest.recipe());
            source.lists.addAll(Arrays.asList(new RecipeSource.ShoppingList("a", "Groceries"), new RecipeSource.ShoppingList("b", "Market")));
            cook.shop();
            net.runAll();
            cook.choose(source.lists.get(0));
            source.calls.clear();
            cook.configure(settings(app, LIST));
            net.runAll();
            assert source.calls.isEmpty() && state() == Shopping.State.ADD && ui.model.banner == null : app + " " + source.calls;
        }

        // A new token for the same server leaves what is on the list, and ends what was on its way through the old one.
        open(settings("Mealie", ""), CookTest.recipe());
        source.lists.add(new RecipeSource.ShoppingList("a", "Groceries"));
        cook.shop();
        net.runAll();
        CookTest.Source old = source;
        old.calls.clear();
        old.whileListed = () -> {
            source = new CookTest.Source();
            source.recipe = old.recipe;
            source.lists.addAll(old.lists);
            Map<String, Object> token = settings("Mealie", "");
            token.put("apiToken", "another");
            cook.configure(token);
        };
        cook.shop();
        cook.confirm(true);
        assert state() == Shopping.State.BUSY;
        net.runAll();
        assert source != old && old.calls.equals(took("lists", "cancel")) && !source.calls.toString().contains("shop") : old.calls + " " + source.calls;
        assert state() == Shopping.State.DONE && ui.model.banner == null : state();

        // Stopped halfway, nothing more is sent, whatever still answers.
        open(settings("Tandoor", LIST), CookTest.recipe());
        cook.shop();
        late = new PluginAnswer(host);
        cook.stop();
        late.comes();
        assert !ui.posted(Shopping.NEXT_MS) && host.sent().equals(took("200 g flour, sifted"));
        open(settings("Tandoor", LIST), CookTest.recipe());
        cook.shop();
        host.answers(true, null);
        assert ui.posted(Shopping.NEXT_MS);
        cook.stop();
        assert !ui.posted(Shopping.NEXT_MS);
        open(settings("Mealie", ""), CookTest.recipe());
        cook.shop();
        cook.stop();
        net.runAll();
    }

    /** Home Assistant's answer to a call from before a change. */
    static final class PluginAnswer {
        private final me.jxl.kiosk.plugins.PluginHost.CommandCallback callback;

        PluginAnswer(Kiosk host) {
            callback = host.haAnswers.remove(0);
        }

        void comes() {
            callback.onResult(true, null, null);
        }
    }
}

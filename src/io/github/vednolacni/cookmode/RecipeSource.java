// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.LongSupplier;

/**
 * A recipe app the plugin can cook from: Tandoor, Norish, Mealie and AnyList. KitchenOwl and Grocy fit the same shape: see
 * docs/DESIGN.md for how each maps. Every method blocks on the network, so the plugin calls them only on its own
 * network thread, and each throws SourceException with a message fit for the user.
 */
interface RecipeSource {
    /** Why a call failed, with a message the plugin can show as it is. */
    final class SourceException extends Exception {
        private static final long serialVersionUID = 1L;

        /** LIMIT: the app has had too many requests with this key for now, and the source sends none until it may. */
        enum Kind { AUTH, READ_ONLY, HOST, NOT_API, NOT_FOUND, PRIVATE, NETWORK, LOCAL_NAME, TLS, SERVER, PARSE, UNSUPPORTED, LIMIT }

        final Kind kind;
        /**
         * The trouble may pass by itself soon, and asking again costs the key nothing: a server that answers but is not
         * ready yet, or Norish 0.25, which refuses a key in its hour after too many requests as it refuses a wrong one.
         */
        final boolean passing;

        SourceException(Kind kind, String message) {
            this(kind, message, false);
        }

        SourceException(Kind kind, String message, boolean passing) {
            super(message);
            this.kind = kind;
            this.passing = passing;
        }

        SourceException(Kind kind, String message, Throwable cause) {
            super(message, cause);
            this.kind = kind;
            this.passing = false;
        }
    }

    /** One meal on one day of the meal plan. */
    final class Planned {
        final String id;
        final LocalDate date;
        /** The meal's slot, such as Lunch, or an empty string. */
        final String slot;
        /** Orders the slots of a day: the slot's time in minutes after midnight when known, else its own order. */
        final int slotOrder;
        /** The slot's color as ARGB, or 0. */
        final int color;
        /** The recipe to cook, or null for a note such as "Eat out". */
        final String recipeId;
        final String title;
        final String note;
        /** The servings planned, or 0 for the recipe's own. */
        final double servings;
        final String image;
        final int minutes;
        /** Planned for several days at once, such as Mealie's meal for a whole week, so it is no day's own meal. */
        final boolean spread;

        Planned(String id, LocalDate date, String slot, int slotOrder, int color, String recipeId, String title, String note, double servings, String image, int minutes) {
            this(id, date, slot, slotOrder, color, recipeId, title, note, servings, image, minutes, false);
        }

        Planned(String id, LocalDate date, String slot, int slotOrder, int color, String recipeId, String title, String note, double servings, String image, int minutes,
                boolean spread) {
            this.spread = spread;
            this.id = id;
            this.date = date;
            this.slot = slot;
            this.slotOrder = slotOrder;
            this.color = color;
            this.recipeId = recipeId;
            this.title = title;
            this.note = note;
            this.servings = servings;
            this.image = image;
            this.minutes = minutes;
        }

        /** By value, so a list read again with nothing new in it leaves the view alone. */
        @Override public boolean equals(Object other) {
            if (!(other instanceof Planned)) return false;
            Planned meal = (Planned) other;
            return slotOrder == meal.slotOrder && spread == meal.spread && color == meal.color && servings == meal.servings && minutes == meal.minutes && Objects.equals(id, meal.id)
                && Objects.equals(date, meal.date) && Objects.equals(slot, meal.slot) && Objects.equals(recipeId, meal.recipeId) && Objects.equals(title, meal.title)
                && Objects.equals(note, meal.note) && Objects.equals(image, meal.image);
        }

        @Override public int hashCode() {
            return Objects.hash(id, date, title);
        }
    }

    /** A recipe in a list: search results, all recipes, recently viewed. */
    final class Summary {
        final String id;
        final String name;
        final String image;
        final int minutes;

        Summary(String id, String name, String image, int minutes) {
            this.id = id;
            this.name = name;
            this.image = image;
            this.minutes = minutes;
        }

        /** By value, like Planned. */
        @Override public boolean equals(Object other) {
            if (!(other instanceof Summary)) return false;
            Summary recipe = (Summary) other;
            return minutes == recipe.minutes && Objects.equals(id, recipe.id) && Objects.equals(name, recipe.name) && Objects.equals(image, recipe.image);
        }

        @Override public int hashCode() {
            return Objects.hash(id, name);
        }
    }

    /** A cookbook of the app's own, which gathers some of its recipes under a name. */
    final class Cookbook {
        final String id;
        final String name;

        Cookbook(String id, String name) {
            this.id = id;
            this.name = name;
        }

        /** By value, like Planned. */
        @Override public boolean equals(Object other) {
            if (!(other instanceof Cookbook)) return false;
            Cookbook book = (Cookbook) other;
            return Objects.equals(id, book.id) && Objects.equals(name, book.name);
        }

        @Override public int hashCode() {
            return Objects.hash(id, name);
        }
    }

    /** A shopping list of the app's own. */
    final class ShoppingList {
        /** The one list of an app that has no more of them, and so no name for it either. */
        static final ShoppingList ONLY = new ShoppingList("", "");

        final String id;
        /** Empty for one that its app has no name for. */
        final String name;

        ShoppingList(String id, String name) {
            this.id = id;
            this.name = name;
        }

        /** By value, like Planned. */
        @Override public boolean equals(Object other) {
            if (!(other instanceof ShoppingList)) return false;
            ShoppingList list = (ShoppingList) other;
            return Objects.equals(id, list.id) && Objects.equals(name, list.name);
        }

        @Override public int hashCode() {
            return Objects.hash(id, name);
        }
    }

    /** One page of a recipe list. */
    final class Page {
        final List<Summary> items;
        final boolean more;
        final int total;

        Page(List<Summary> items, boolean more, int total) {
            this.items = Collections.unmodifiableList(new ArrayList<>(items));
            this.more = more;
            this.total = total;
        }
    }

    /** The source for the app the settings name. steadyMillis is a clock nobody can set that counts while the tablet sleeps. */
    static RecipeSource of(Settings settings, LongSupplier steadyMillis) {
        if (settings.app == Settings.App.NORISH) return new NorishSource(settings.serverUrl, settings.apiToken, new Http(), steadyMillis);
        if (settings.app == Settings.App.MEALIE) return new MealieSource(settings.serverUrl, settings.apiToken, new Http());
        if (settings.app == Settings.App.ANYLIST) return new AnyListSource(settings.serverUrl, settings.account, settings.password, new Http(), steadyMillis);
        return new TandoorSource(settings.serverUrl, settings.apiToken, new Http());
    }

    /** How the recipe list is ordered. RECENT is what the app knows as recent: viewed in Tandoor, added in Norish, made in Mealie. */
    enum Order { NAME, RECENT }

    /** Check the address and the token. Returns what Test connection reports, such as "Connected to Tandoor 2.7.2, 140 recipes." */
    String probe() throws SourceException;

    /** The meals planned from first to last, both included, in date and slot order. */
    List<Planned> mealPlan(LocalDate first, LocalDate last) throws SourceException;

    /** The last day the app can tell the meals of while its server is on serverDay, or later. Most can tell any day. */
    default LocalDate planReach(LocalDate serverDay) {
        return LocalDate.MAX;
    }

    /** How often to read the plan while nobody asks for it, given how often the plugin would. */
    default long planRefresh(long usual) {
        return usual;
    }

    /** Whether the app counts each request against a limit, also one it answers with an error. */
    default boolean countsRequests() {
        return false;
    }

    /** A source for the same server that knows what this one has learned, with connections of its own, or null. */
    default RecipeSource twin() {
        return null;
    }

    /** Recipes matching query, or all recipes when it is empty. page counts from 1. */
    Page recipes(String query, Order order, int page) throws SourceException;

    /** The same out of one cookbook, by its id, or out of all recipes when that is empty. NOT_FOUND when the cookbook is gone. */
    default Page recipes(String query, Order order, String cookbook, int page) throws SourceException {
        return recipes(query, order, page);
    }

    /** The app's cookbooks, in its own order. None for an app that keeps none, or none the plugin reads. */
    default List<Cookbook> cookbooks() throws SourceException {
        return Collections.emptyList();
    }

    Recipe recipe(String id) throws SourceException;

    /** The app's shopping lists, in its own order. None for an app that keeps none, or none the plugin adds to. */
    default List<ShoppingList> shoppingLists() throws SourceException {
        return Collections.emptyList();
    }

    /** Makes a shopping list with this name. Throws UNSUPPORTED when the plugin cannot in this app. */
    default ShoppingList newShoppingList(String name) throws SourceException {
        throw new SourceException(SourceException.Kind.UNSUPPORTED, "Cook Mode adds to no shopping list of this app.");
    }

    /** Hears what is on a shopping list now. */
    interface Basket {
        /** These lines are there, as the recipe has them now. False when no more are to follow, since the ingredients go another way by now. */
        boolean add(List<Recipe.Ingredient> lines);
    }

    /** Whether the app's shopping lists have a place for such a line of a recipe. Asks nobody, so it may be called anywhere. */
    default boolean takes(Recipe.Ingredient line) {
        return true;
    }

    /**
     * Puts a recipe's ingredients for these servings on a shopping list, all but the lines in without, which are lines
     * of the recipe as it was read before. They come on top of what waits on the list, so asked twice it adds them
     * twice. NOT_FOUND when the recipe or the list is gone.
     *
     * @param went is told of the lines once they are on the list, so also of what went before a failure, and of none
     *     when the household has everything on hand, as the app knows it.
     */
    default void shop(String list, String recipeId, double servings, List<Recipe.Ingredient> without, Basket went) throws SourceException {
        throw new SourceException(SourceException.Kind.UNSUPPORTED, "Cook Mode adds to no shopping list of this app.");
    }

    /** Tell the app the recipe was opened, for its recently viewed list. Optional: does nothing when unsupported. */
    void viewed(String recipeId) throws SourceException;

    /** Tell the app the recipe was cooked. Throws UNSUPPORTED when the app cannot record it. */
    void cooked(String recipeId, double servings) throws SourceException;

    /**
     * Headers an image request needs, such as a key for apps that protect their pictures. Never the token for another
     * host. Null when the picture is not to be asked for now.
     */
    Map<String, String> imageHeaders(String url);

    /** Close open connections, so a stopping plugin is not held up by a slow server. The source is of no use after this. */
    void cancel();
}

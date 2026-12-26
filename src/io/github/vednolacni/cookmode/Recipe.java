// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A recipe as the cooking view needs it, whichever app it came from. Sources fill it in, and the views never see an
 * app's own JSON. Amounts are stored for the recipe's own servings and scaled when shown. Immutable.
 */
final class Recipe {
    /** How a step's text is written. Tandoor sends HTML whose amounts are tags the client scales. */
    enum Format { PLAIN, MARKDOWN, TANDOOR_HTML }

    /**
     * Stands in a step's text where one of its pictures was: U+FFFC, Unicode's own character for an object left out of
     * the words. The first one is the first of the step's pictures, and so on. Instructions takes them out of what is read.
     */
    static final char PICTURE = 0xFFFC;

    /** One ingredient line. A header groups the lines after it, such as "For the sauce". */
    static final class Ingredient {
        final boolean header;
        /** The amount for the recipe's own servings, or NaN when the line has none, as with "salt to taste". */
        final double amount;
        final String unit;
        final String unitPlural;
        final String food;
        final String foodPlural;
        final String note;
        /** The line as the recipe first had it, shown when there is no food name. */
        final String raw;
        /** A unit an app keeps as an id, such as Norish's tablespoon, which Units names in the view's language. Empty otherwise. */
        final String unitKey;
        /** Plural names only for more than one, as Mealie writes them: ½ cup, 2 cups. Otherwise for anything but one. */
        final boolean pluralOverOne;
        /** The household has this food, or never shops for it, as its app keeps. It stays off a shopping list. */
        final boolean onHand;

        Ingredient(boolean header, double amount, String unit, String unitPlural, String food, String foodPlural, String note, String raw) {
            this(header, amount, unit, unitPlural, food, foodPlural, note, raw, "");
        }

        Ingredient(boolean header, double amount, String unit, String unitPlural, String food, String foodPlural, String note, String raw, String unitKey) {
            this(header, amount, unit, unitPlural, food, foodPlural, note, raw, unitKey, false);
        }

        Ingredient(boolean header, double amount, String unit, String unitPlural, String food, String foodPlural, String note, String raw, String unitKey, boolean pluralOverOne) {
            this(header, amount, unit, unitPlural, food, foodPlural, note, raw, unitKey, pluralOverOne, false);
        }

        private Ingredient(boolean header, double amount, String unit, String unitPlural, String food, String foodPlural, String note, String raw, String unitKey, boolean pluralOverOne, boolean onHand) {
            this.pluralOverOne = pluralOverOne;
            this.onHand = onHand;
            this.header = header;
            this.amount = amount;
            this.unit = unit;
            this.unitPlural = unitPlural;
            this.food = food;
            this.foodPlural = foodPlural;
            this.note = note;
            this.raw = raw;
            this.unitKey = unitKey;
        }

        static Ingredient header(String title) {
            return new Ingredient(true, Double.NaN, "", "", title, "", "", title);
        }

        /** The same line of a food that is on hand. */
        Ingredient kept() {
            return new Ingredient(header, amount, unit, unitPlural, food, foodPlural, note, raw, unitKey, pluralOverOne, true);
        }

        boolean hasAmount() {
            return !header && !Double.isNaN(amount) && amount > 0;
        }

        /** One line with the amounts of both, or null when they are of different units. A line without an amount adds nothing to the other's. */
        Ingredient plus(Ingredient other) {
            if (!other.hasAmount()) return this;
            if (!hasAmount()) return other;
            if (!unit.equalsIgnoreCase(other.unit) || !unitKey.equals(other.unitKey)) return null;
            return new Ingredient(header, amount + other.amount, unit, unitPlural, food, foodPlural, note, raw, unitKey, pluralOverOne, onHand);
        }

        /**
         * Whether the other line says the same, as this one does after the recipe was read again. It is no equals, since two
         * lines of a recipe that say the same are still two to tick off. What is on hand can change in between.
         */
        boolean same(Ingredient other) {
            return header == other.header && Double.compare(amount, other.amount) == 0 && unit.equals(other.unit) && unitPlural.equals(other.unitPlural) && food.equals(other.food)
                && foodPlural.equals(other.foodPlural) && note.equals(other.note) && raw.equals(other.raw) && unitKey.equals(other.unitKey) && pluralOverOne == other.pluralOverOne;
        }

        /** Takes one line that says the same out of these, so of two that say the same each counts for one. False when there is none. */
        boolean takeFrom(List<Ingredient> lines) {
            for (int i = 0; i < lines.size(); i++) {
                if (!lines.get(i).same(this)) continue;
                lines.remove(i);
                return true;
            }
            return false;
        }

        /** The amount for these servings as text, such as 1½, or an empty string. */
        String amountText(double factor, boolean decimalComma) {
            return hasAmount() ? Amounts.format(amount * factor, decimalComma) : "";
        }

        /**
         * The amount and its unit for these servings, such as 200 g, or an empty string. A unit kept as an id is named in
         * the language, as Norish does not speak them all. Words such as "to taste" stand
         * without an amount.
         */
        String measure(double factor, Language language) {
            return measure(factor, amountText(factor, language.decimalComma), language);
        }

        /** The same with the amount in digits alone, such as 1.5 cups. Where there is none, words such as "to taste" say nothing of how much. */
        String digits(double factor, Language language) {
            return hasAmount() ? measure(factor, Amounts.digits(amount * factor, language.decimalComma), language) : "";
        }

        private String measure(double factor, String amount, Language language) {
            if (!unitKey.isEmpty()) {
                String words = Units.words(unitKey, language);
                if (!words.isEmpty()) return amount.isEmpty() ? words : amount + " " + words;
                // A measure without a number, such as a pinch, still says what it is.
                if (amount.isEmpty()) return Units.name(unitKey, 1, "1", language);
                return amount + " " + Units.name(unitKey, this.amount * factor, amount, language);
            }
            if (amount.isEmpty()) return "";
            String unitName = plural(factor) && !unitPlural.isEmpty() ? unitPlural : unit;
            return unitName.isEmpty() ? amount : amount + " " + unitName;
        }

        /** What the line is about: "flour, sifted". */
        String name(double factor) {
            if (header) return food;
            String foodName = plural(factor) && !foodPlural.isEmpty() ? foodPlural : food;
            if (foodName.isEmpty()) return (note.isEmpty() ? rawName() : note).trim();
            return (note.isEmpty() ? foodName : foodName + ", " + note).trim();
        }

        /** The same without the note, but for a line that has nothing else: "flour". */
        String food(double factor) {
            return (food.trim().isEmpty() ? name(factor) : plural(factor) && !foodPlural.isEmpty() ? foodPlural : food).trim();
        }

        /** With nothing else to go on, the line as first written, without the amount and unit that are shown scaled beside it. */
        private String rawName() {
            String rest = raw.trim();
            if (!hasAmount()) return rest;
            // All that says the amount again: ca. 200, 2 do 3, 1–2, 1 and 1/2, pol.
            rest = rest.replaceFirst("(?i)^(?:(?:ca|cca|pribl|approx)\\.? +|(?:približno|okoli|okrog|about|etwa|pol|half) +)?[0-9½¼¾⅓⅔.,/⁄ –—-]*(?:(?:do|to|bis|and|in|und) +[0-9½¼¾⅓⅔.,/⁄ –—-]+)?", "");
            for (String name : new String[] {unitPlural, unit}) {
                boolean stands = !name.isEmpty() && rest.regionMatches(true, 0, name, 0, name.length()) && (rest.length() == name.length() || !Character.isLetter(rest.charAt(name.length())));
                if (stands) return rest.substring(name.length()).replaceFirst("^[.,:;]+", "").trim();
            }
            // Another form of the unit than Tandoor keeps: 2 žlici for žlica, 2 cups for cup.
            String word = rest.split(" ", 2)[0];
            boolean sameUnit = unit.length() >= 3 && word.length() <= unit.length() + 2 && word.regionMatches(true, 0, unit, 0, unit.length() - 1);
            return sameUnit ? rest.substring(word.length()).trim() : rest;
        }

        /** The whole line: "200 g flour, sifted", or "salt, to taste" when words stand for the amount. */
        String line(double factor, Language language) {
            String measure = measure(factor, language);
            String name = name(factor);
            if (!hasAmount() && !measure.isEmpty()) return name.isEmpty() ? measure : name + ", " + measure;
            return measure.isEmpty() ? name : measure + " " + name;
        }

        /** Plural names are used unless the amount is one, as Tandoor does, or for more than one where the app says so. */
        private boolean plural(double factor) {
            if (pluralOverOne) return hasAmount() && amount * factor > 1.0001;
            return hasAmount() && Math.abs(amount * factor - 1) >= 0.0001;
        }
    }

    /** One step of the method. */
    static final class Step {
        /** The step's own name, or an empty string. */
        final String title;
        /** The text as the source wrote it, rendered for the chosen servings by Instructions. */
        final String text;
        final Format format;
        final List<Ingredient> ingredients;
        /** How long the step takes, in seconds, when the source says. 0 otherwise. */
        final int seconds;
        /** The step's own photos as absolute addresses, in the order of the PICTURE marks in its text. Mostly none. */
        final List<String> pictures;

        Step(String title, String text, Format format, List<Ingredient> ingredients, int seconds) {
            this(title, text, format, ingredients, seconds, Collections.<String>emptyList());
        }

        Step(String title, String text, Format format, List<Ingredient> ingredients, int seconds, List<String> pictures) {
            this.title = title;
            this.text = text;
            this.format = format;
            this.ingredients = Collections.unmodifiableList(new ArrayList<>(ingredients));
            this.seconds = seconds;
            this.pictures = Collections.unmodifiableList(new ArrayList<>(pictures));
        }
    }

    final String id;
    final String name;
    final String description;
    /** An absolute address, or an empty string. */
    final String image;
    /** The servings the amounts are written for, or 0 when unknown. */
    final double servings;
    /** What a serving is called, such as "pieces". Empty means servings. */
    final String servingsText;
    final int workingMinutes;
    final int waitingMinutes;
    /** The recipe's page in its app. */
    final String webUrl;
    /** Where the recipe came from, such as a blog, or an empty string. */
    final String sourceUrl;
    final List<Step> steps;
    /** The recipe's own list, for apps that keep one apart from the steps, as Norish does. Empty when the steps hold them. */
    private final List<Ingredient> list;
    /** What the steps say about ovens and long waits, found on the network thread when the recipe comes, or null. */
    volatile Hints.Found hints;

    Recipe(String id, String name, String description, String image, double servings, String servingsText, int workingMinutes, int waitingMinutes, String webUrl, String sourceUrl, List<Step> steps) {
        this(id, name, description, image, servings, servingsText, workingMinutes, waitingMinutes, webUrl, sourceUrl, steps, Collections.<Ingredient>emptyList());
    }

    Recipe(String id, String name, String description, String image, double servings, String servingsText, int workingMinutes, int waitingMinutes, String webUrl, String sourceUrl, List<Step> steps,
           List<Ingredient> list) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.image = image;
        this.servings = servings;
        this.servingsText = servingsText;
        this.workingMinutes = workingMinutes;
        this.waitingMinutes = waitingMinutes;
        this.webUrl = webUrl;
        this.sourceUrl = sourceUrl;
        this.steps = Collections.unmodifiableList(new ArrayList<>(steps));
        this.list = Collections.unmodifiableList(new ArrayList<>(list));
    }

    /**
     * Every ingredient in order: the recipe's own list when it has one, else each step's lines, with a header before them
     * when several steps have their own.
     */
    List<Ingredient> ingredients() {
        if (!list.isEmpty()) return new ArrayList<>(list);
        List<Ingredient> all = new ArrayList<>();
        int stepsWithIngredients = 0;
        for (Step step : steps) if (!step.ingredients.isEmpty()) stepsWithIngredients++;
        for (Step step : steps) {
            if (step.ingredients.isEmpty()) continue;
            boolean ownHeader = !step.ingredients.get(0).header;
            if (stepsWithIngredients > 1 && ownHeader && !step.title.isEmpty()) all.add(Ingredient.header(step.title));
            all.addAll(step.ingredients);
        }
        return all;
    }

    /** How much to scale amounts for the chosen servings. */
    double factor(double chosenServings) {
        return servings > 0 && chosenServings > 0 ? chosenServings / servings : 1;
    }

    int totalMinutes() {
        return workingMinutes + waitingMinutes;
    }
}

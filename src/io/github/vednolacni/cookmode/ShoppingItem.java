// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * One item for a shopping list that takes them one by one, as the to-do lists in Home Assistant and AnyList's do: a food
 * of a recipe, from every line that names it. A list whose items have a description gets the food by its plain name,
 * which reads the same whichever recipe it is for, and how much of it beside that. Any other list gets it all in one
 * text. Amounts for Home Assistant are in digits, 1.5 rather than 1½, since the shopping apps behind some of these lists
 * read them.
 */
final class ShoppingItem {
    /** The lines it stands for, in the recipe's order. */
    final List<Recipe.Ingredient> lines = new ArrayList<>();
    /** The same with the amounts of one unit in one. */
    final List<Recipe.Ingredient> sums = new ArrayList<>();

    private ShoppingItem() {}

    /** The items for these lines, in the order that their foods come in. */
    static List<ShoppingItem> of(List<Recipe.Ingredient> lines) {
        Map<String, ShoppingItem> items = new LinkedHashMap<>();
        for (Recipe.Ingredient line : lines) {
            String food = plain(line).toLowerCase(Locale.ROOT);
            ShoppingItem item = items.get(food);
            if (item == null) items.put(food, item = new ShoppingItem());
            item.add(line);
        }
        return new ArrayList<>(items.values());
    }

    /** What a line is about without its amount and note: the food, or the line's own words where it names none. */
    private static String plain(Recipe.Ingredient line) {
        return (line.food.trim().isEmpty() ? line.name(1) : line.food).trim();
    }

    private void add(Recipe.Ingredient line) {
        lines.add(line);
        for (int i = 0; i < sums.size(); i++) {
            Recipe.Ingredient sum = sums.get(i).plus(line);
            if (sum == null) continue;
            sums.set(i, sum);
            return;
        }
        sums.add(line);
    }

    /** The food by itself, such as flour. */
    String food() {
        return plain(lines.get(0));
    }

    /** How much of it, and what the recipe notes about it, such as "200 g, sifted", or an empty string. */
    String description(double factor, Language language) {
        List<String> parts = amounts(factor, language);
        parts.addAll(notes());
        return String.join(", ", parts);
    }

    /** All in one, such as "200 g flour, sifted" or "3 onions". */
    String text(double factor, Language language) {
        List<String> amounts = amounts(factor, language);
        List<String> parts = notes();
        // The food is in the plural or not by the amount in front of it.
        parts.add(0, amounts.isEmpty() ? food() : String.join(", ", amounts) + " " + sums.get(sums.size() - 1).food(factor));
        return String.join(", ", parts);
    }

    private List<String> amounts(double factor, Language language) {
        List<String> amounts = new ArrayList<>();
        for (Recipe.Ingredient sum : sums) if (sum.hasAmount()) amounts.add(sum.digits(factor, language));
        return amounts;
    }

    /** What the lines note, each once. The note of a line that names no food is what stands for the food already. */
    List<String> notes() {
        Set<String> notes = new LinkedHashSet<>();
        for (Recipe.Ingredient line : lines) if (!line.food.trim().isEmpty()) notes.add(line.note.trim());
        notes.remove("");
        return new ArrayList<>(notes);
    }
}

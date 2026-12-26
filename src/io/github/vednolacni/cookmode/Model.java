// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * What the main view shows, worked out by the controller so the view only lays it out. A view rebuilds a page only
 * when pageVersion changes: rebuilding under a finger swallows its tap, and timers tick separately in place.
 */
final class Model {
    enum Page { HOME, RECIPE, STEP, FINISH }

    /** One day of the meal plan. */
    static final class Day {
        final String label;
        final List<RecipeSource.Planned> meals;

        Day(String label, List<RecipeSource.Planned> meals) {
            this.label = label;
            this.meals = Collections.unmodifiableList(meals);
        }
    }

    /**
     * One step on the page that shows them all. Its number is the one its own page would have, so the timers, the cards
     * and Home Assistant call it the same in either layout.
     */
    static final class Step {
        final int number;
        /** Empty where the step before has the same one: a title names every step after it, and a list says it once. */
        final String title;
        final List<StepText.Run> runs;
        final StepText.Run ownTimer;
        final List<Recipe.Ingredient> ingredients;
        final List<String> pictures;
        final String fixedNote;

        Step(int number, String title, List<StepText.Run> runs, StepText.Run ownTimer, List<Recipe.Ingredient> ingredients, List<String> pictures, String fixedNote) {
            this.number = number;
            this.title = title;
            this.runs = runs;
            this.ownTimer = ownTimer;
            this.ingredients = ingredients;
            this.pictures = pictures;
            this.fixedNote = fixedNote;
        }
    }

    final Page page;
    /** Changes whenever the current page's content changes. */
    final long pageVersion;
    final Strings strings;
    /** The step text's smallest and largest sizes in sp. Short steps get the room they leave. */
    final int textSize;
    final int textMost;
    /** A problem to show above the page, in the panel's language, or null. */
    final String banner;
    /** A question that needs an answer before anything else, or null, and the word for yes, or null where the answer is one of the lists. */
    final String confirm;
    final String confirmLabel;
    /** The shopping lists to choose from, or none for a question that takes a yes. */
    final List<RecipeSource.ShoppingList> choices;

    // Home.
    final String date;
    final boolean configured;
    /** Whether the meal plan has its place on the first page. Without it the recipes take the whole page. */
    final boolean showsPlan;
    final List<Day> days;
    final boolean planLoading;
    final String query;
    final RecipeSource.Order order;
    final List<RecipeSource.Summary> recipes;
    final boolean recipesLoading;
    final boolean recipesMore;
    /** The app's cookbooks, or none, and the id of the one the recipes are out of, or an empty string for all of them. */
    final List<RecipeSource.Cookbook> cookbooks;
    final String cookbook;

    // Recipe, step and finish.
    /** The recipe, or null while it loads, with name and image from the list it was opened from. */
    final Recipe recipe;
    final String recipeName;
    final String recipeImage;
    final boolean recipeLoading;
    final double servings;
    final double factor;
    final Set<Recipe.Ingredient> checked;
    final List<Recipe.Ingredient> ingredients;
    /** What there is to do about putting them on a shopping list. */
    final Shopping.State shopping;
    /** The step to continue at, counted from 1, or 0 when cooking has not started. */
    final int resumeAt;

    // Step.
    /** The step at hand, counted from 1. With every step on one page, that is the first one not folded. */
    final int pageNumber;
    final int pageCount;
    /** No other step is left after the one at hand, so Next ends the cooking. */
    final boolean lastStep;
    /** Every step where they are all on one page, the same list for as long as it says the same, or null where each has its own. */
    final List<Step> steps;
    /** The steps on that page folded to their number, counted from 0. */
    final Set<Integer> folded;
    final String stepTitle;
    final List<StepText.Run> runs;
    /** The step's own time when its text does not name it, or null. */
    final StepText.Run ownTimer;
    final List<Recipe.Ingredient> stepIngredients;
    final String previousPeek;
    final String nextPeek;
    /** Ready around this time, as text, or an empty string. */
    final String readyAround;
    final boolean canRead;
    final boolean swipes;
    /**
     * A note that the numbers in the words do not change with the servings, or an empty string. With every step on one page
     * it is said here for them all, unless some of the numbers do change, and then by each step for itself.
     */
    final String fixedNote;
    /** The step's own photos that go with this page's words, as addresses. Mostly none. */
    final List<String> stepPictures;
    /** Where the app's plan ends before the days asked for, or an empty string. */
    final String planNote;

    // Finish.
    final boolean canLogCooked;
    final boolean logged;

    Model(Page page, long pageVersion, Strings strings, int textSize, int textMost, String banner, String confirm, String confirmLabel, String date, boolean configured, List<Day> days, boolean planLoading,
          String query, RecipeSource.Order order, List<RecipeSource.Summary> recipes, boolean recipesLoading, boolean recipesMore, List<RecipeSource.Cookbook> cookbooks, String cookbook,
          Recipe recipe, String recipeName, String recipeImage, boolean recipeLoading, double servings, double factor, Set<Recipe.Ingredient> checked,
          List<Recipe.Ingredient> ingredients, int resumeAt, int pageNumber, int pageCount, String stepTitle, List<StepText.Run> runs, StepText.Run ownTimer,
          List<Recipe.Ingredient> stepIngredients, String previousPeek, String nextPeek, String readyAround, boolean canRead, boolean swipes, String fixedNote, boolean canLogCooked, boolean logged,
          String planNote, List<String> stepPictures, boolean showsPlan, boolean lastStep, List<Step> steps, Set<Integer> folded, Shopping.State shopping, List<RecipeSource.ShoppingList> choices) {
        this.page = page;
        this.pageVersion = pageVersion;
        this.strings = strings;
        this.textSize = textSize;
        this.textMost = textMost;
        this.banner = banner;
        this.confirm = confirm;
        this.confirmLabel = confirmLabel;
        this.choices = choices;
        this.date = date;
        this.configured = configured;
        this.showsPlan = showsPlan;
        this.days = days;
        this.planLoading = planLoading;
        this.query = query;
        this.order = order;
        this.recipes = recipes;
        this.recipesLoading = recipesLoading;
        this.recipesMore = recipesMore;
        this.cookbooks = cookbooks;
        this.cookbook = cookbook;
        this.recipe = recipe;
        this.recipeName = recipeName;
        this.recipeImage = recipeImage;
        this.recipeLoading = recipeLoading;
        this.servings = servings;
        this.factor = factor;
        this.checked = checked;
        this.ingredients = ingredients;
        this.shopping = shopping;
        this.resumeAt = resumeAt;
        this.pageNumber = pageNumber;
        this.pageCount = pageCount;
        this.lastStep = lastStep;
        this.steps = steps;
        this.folded = folded;
        this.stepTitle = stepTitle;
        this.runs = runs;
        this.ownTimer = ownTimer;
        this.stepIngredients = stepIngredients;
        this.previousPeek = previousPeek;
        this.nextPeek = nextPeek;
        this.readyAround = readyAround;
        this.canRead = canRead;
        this.swipes = swipes;
        this.fixedNote = fixedNote;
        this.stepPictures = stepPictures;
        this.planNote = planNote;
        this.canLogCooked = canLogCooked;
        this.logged = logged;
    }
}

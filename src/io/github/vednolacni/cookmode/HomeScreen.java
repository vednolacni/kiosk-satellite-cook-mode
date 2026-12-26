// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * The first page: the meal, the plan and every recipe. Today's meals come first, one tap from cooking, and the recipes
 * are there for anyone who does not plan at all. A household that never plans can turn the plan off, and the recipes
 * take the whole page. The two lists update apart from the search field, which keeps what is typed in it through every
 * answer.
 */
final class HomeScreen implements Screen {
    private static final long SEARCH_AFTER_MS = 500L;
    private static final int THUMBNAIL_WIDTH_DP = 112;
    private static final int CELL_WIDTH_DP = 240;
    /** How narrow a grid cell may get before the grid drops a column. */
    private static final int CELL_MIN_DP = 170;
    /** The most recipes in a row with the plan on the page, and with the page to themselves. */
    private static final int COLUMNS_MOST = 5;
    private static final int COLUMNS_MOST_NO_PLAN = 8;
    /**
     * Below this height the keys shrink, and while they are up the date and, beside the results, the plan make way, so a
     * row of results stays in view above them with its names.
     */
    private static final int SHORT_SCREEN_DP = 560;
    private static final int QUERY_MOST = 60;
    /** The chips before the cookbooks: every recipe, and the recent ones. */
    private static final int ORDERS = 2;
    /** The widest a cookbook's chip gets before its name is cut short. */
    private static final int COOKBOOK_WIDTH_DP = 260;

    private final Parts parts;
    private final Ui.Actions actions;
    private final Images images;
    private final Runnable underFinger;
    /** Told of a view that scrolls sideways, so that Compass leaves it its drags. */
    private final Consumer<View> sideways;
    /** How many recipes a row of the grid holds as the page is built, and when a plan beside it has made way. */
    private final int columnsBeside;
    private final int columnsAlone;
    private int columns;
    /** Whether the meal plan is on the page, which Show the meal plan turns off. */
    private final boolean withPlan;
    /** Whether the plan has a pane of its own beside the recipes, as it does on a wide screen. */
    private final boolean beside;
    private final boolean shortScreen;
    private final View root;
    private final View header;
    private final TextView date;
    private final TextView message;
    private final View body;
    private final TextView search;
    private final ImageView clear;
    private final Keypad keypad;
    /** The orders and the cookbooks, which scroll sideways when they are more than the screen is wide. */
    private final HorizontalScrollView orders;
    private final LinearLayout orderRow;
    private final TextView orderAll;
    private final TextView orderRecent;
    private final LinearLayout plan;
    /** The plan's own scrolling pane on a wide screen, or nothing. */
    private final View planPane;
    private final View recipesTitle;
    /** The rows of recipes. What is under them changes apart, so a word there does not rebuild them. */
    private final LinearLayout rows;
    private final LinearLayout footer;
    private final ScrollView gridScroll;
    private final Runnable searchLater = () -> Parts.guard(this::searchNow);

    private String typed = "";
    private String query = "";
    /** What the lists show, to leave them alone when an answer changed nothing. */
    private final List<RecipeSource.Planned> shownMeals = new ArrayList<>();
    private List<RecipeSource.Summary> shownRecipes;
    private String shownPlanState;
    private String shownFooter;
    private List<RecipeSource.Cookbook> shownCookbooks = Collections.emptyList();
    /** The chosen cookbook's chip is new, so the row scrolls to it once it has its place. */
    private View sought;
    private String answered;
    private boolean listLoading;

    HomeScreen(Parts parts, Ui.Actions actions, Images images, Strings strings, boolean wide, boolean withPlan, int widthPx, int heightPx, Runnable underFinger, Consumer<View> sideways) {
        this.parts = parts;
        this.actions = actions;
        this.images = images;
        this.underFinger = underFinger;
        this.sideways = sideways;
        this.withPlan = withPlan;
        beside = wide && withPlan;
        // The recipes get the wider column next to the plan, or all of a screen with no plan beside them. A wide screen
        // without the plan is all recipes, in as many columns as keep a cell its width.
        int gridWidth = beside ? widthPx * 7 / 12 : widthPx;
        columnsBeside = Math.max(2, Math.min(withPlan ? COLUMNS_MOST : COLUMNS_MOST_NO_PLAN, (gridWidth - parts.px(32)) / parts.px(CELL_MIN_DP)));
        columnsAlone = Math.max(2, Math.min(COLUMNS_MOST, (widthPx - parts.px(72)) / parts.px(CELL_MIN_DP)));
        columns = columnsBeside;
        shortScreen = heightPx < parts.px(SHORT_SCREEN_DP);

        LinearLayout page = parts.column();
        page.setPadding(parts.px(20), parts.px(12), parts.px(20), 0);
        root = page;

        LinearLayout top = parts.row();
        date = parts.text("", 22, 700, "onSurface", 1);
        top.addView(date, parts.fill(1));
        top.addView(parts.iconButton("mdi:refresh", strings.retry, "onSurfaceVariant", 48, actions::refresh));
        if (!parts.inView()) {
            View close = parts.iconButton("mdi:close", strings.close, "onSurface", 48, actions::close);
            LinearLayout.LayoutParams closeAt = new LinearLayout.LayoutParams(parts.px(48), parts.px(48));
            closeAt.setMarginStart(parts.px(8));
            top.addView(close, closeAt);
        }
        page.addView(top, parts.wide());
        header = top;

        message = parts.text("", 20, 400, "onSurfaceVariant", 0);
        message.setGravity(Gravity.CENTER);
        message.setPadding(parts.px(32), parts.px(48), parts.px(32), parts.px(48));
        message.setVisibility(View.GONE);
        page.addView(message, parts.wide());

        search = searchField(strings);
        clear = parts.iconButton("mdi:close-circle-outline", strings.cancel, "onSurfaceVariant", 44, () -> {
            type("");
            searchNow();
        });
        clear.setBackground(null);
        clear.setVisibility(View.GONE);
        LinearLayout searchRow = parts.row();
        searchRow.addView(search, parts.fill(1));
        searchRow.addView(clear);

        orderRow = parts.row();
        orderAll = chip(strings.all, () -> actions.showOrder(RecipeSource.Order.NAME));
        orderRecent = chip(strings.recent, () -> actions.showOrder(RecipeSource.Order.RECENT));
        orderRow.addView(orderAll, parts.wrap());
        orderRow.addView(orderRecent, parts.after(8));
        orderRow.addOnLayoutChangeListener((row, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> showSought());
        orders = new HorizontalScrollView(parts.context());
        orders.setHorizontalScrollBarEnabled(false);
        // A chip cut off at the edge says there is more, and one that ends just there would not.
        orders.setHorizontalFadingEdgeEnabled(true);
        orders.setFadingEdgeLength(parts.px(24));
        orders.addView(orderRow, new HorizontalScrollView.LayoutParams(Parts.WRAP, Parts.WRAP));

        plan = parts.column();
        rows = parts.column();
        footer = parts.column();
        LinearLayout grid = parts.column();
        grid.addView(rows, parts.wide());
        grid.addView(footer, parts.wide());
        grid.addView(new View(parts.context()), new LinearLayout.LayoutParams(1, parts.px(20)));
        recipesTitle = parts.text(strings.recipes, 16, 700, "onSurface", 1);
        // With no plan above them the recipes need no title of their own.
        if (!withPlan) recipesTitle.setVisibility(View.GONE);

        if (beside) {
            LinearLayout panes = parts.row();
            panes.setGravity(Gravity.TOP);
            panes.setBaselineAligned(false);
            LinearLayout.LayoutParams left = new LinearLayout.LayoutParams(0, Parts.MATCH, 5);
            left.setMarginEnd(parts.px(24));
            planPane = scroller(plan);
            panes.addView(planPane, left);
            LinearLayout right = parts.column();
            right.addView(searchRow, parts.wide(4));
            right.addView(orders, parts.wide(10));
            gridScroll = scroller(grid);
            right.addView(gridScroll, new LinearLayout.LayoutParams(Parts.MATCH, 0, 1));
            panes.addView(right, new LinearLayout.LayoutParams(0, Parts.MATCH, 7));
            body = panes;
        } else {
            LinearLayout column = parts.column();
            column.addView(searchRow, parts.wide(4));
            LinearLayout both = parts.column();
            both.addView(plan, parts.wide());
            both.addView(recipesTitle, parts.wide(20));
            both.addView(orders, parts.wide(8));
            both.addView(grid, parts.wide());
            gridScroll = scroller(both);
            column.addView(gridScroll, new LinearLayout.LayoutParams(Parts.MATCH, 0, 1));
            body = column;
            planPane = null;
        }
        page.addView(body, new LinearLayout.LayoutParams(Parts.MATCH, 0, 1));

        keypad = new Keypad(parts, strings, shortScreen ? 42 : 52, new Keypad.Keys() {
            @Override public void typed(String letter) {
                if (typed.length() < QUERY_MOST) searchSoon(typed + letter.toLowerCase(Locale.ROOT));
            }

            @Override public void erase() {
                if (!typed.isEmpty()) searchSoon(typed.substring(0, typed.length() - 1));
            }

            @Override public void close() {
                searchNow();
                showKeypad(false);
            }

            @Override public void search() {
                searchNow();
                showKeypad(false);
            }
        });
        page.addView(keypad.view(), parts.wide());
    }

    @Override public View view() {
        return root;
    }

    @Override public void show(Model model) {
        date.setText(model.date);
        message.setVisibility(model.configured ? View.GONE : View.VISIBLE);
        message.setText(model.strings.notConfigured);
        body.setVisibility(model.configured ? View.VISIBLE : View.GONE);
        if (!model.configured) {
            keypad.show(false);
            showSearching();
            return;
        }
        query = model.query;
        // What the cook is typing wins over the answer to what they typed before.
        if (!keypad.open() && !model.query.equals(typed.trim())) type(model.query);
        boolean every = model.cookbook.isEmpty();
        choose(orderAll, every && model.order == RecipeSource.Order.NAME);
        choose(orderRecent, every && model.order == RecipeSource.Order.RECENT);
        showCookbooks(model);
        showPlan(model);
        showGrid(model);
        // The server answers again, so a picture that failed, perhaps with Wi-Fi still joining, gets another try.
        boolean listCame = listLoading && !model.recipesLoading;
        listLoading = model.recipesLoading;
        if (listCame && model.banner == null) {
            askAgain(plan, THUMBNAIL_WIDTH_DP);
            askAgain(rows, CELL_WIDTH_DP);
        }
    }

    private void askAgain(View view, int widthDp) {
        if (view instanceof ImageView) {
            ImageView picture = (ImageView) view;
            Object url = picture.getTag();
            if (url instanceof String && !((String) url).isEmpty() && picture.getDrawable() == null) {
                images.load(picture, (String) url, actions::imageHeaders, parts.px(widthDp));
            }
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) askAgain(group.getChildAt(i), widthDp);
        }
    }

    /** Stop what is waiting. The page is going away, and may come back. */
    void leave() {
        search.removeCallbacks(searchLater);
        keypad.show(false);
        showSearching();
    }

    // The search field.

    private TextView searchField(Strings strings) {
        TextView field = parts.text("", 16, 400, "onSurface", 1);
        field.setHint(strings.searchHint);
        field.setHintTextColor(parts.theme().color("onSurfaceVariant"));
        field.setBackground(parts.field());
        field.setPadding(parts.px(14), parts.px(11), parts.px(14), parts.px(11));
        field.setMinHeight(parts.px(48));
        field.setGravity(Gravity.CENTER_VERTICAL);
        Drawable glass = parts.icon("mdi:magnify", "onSurfaceVariant");
        if (glass != null) {
            glass.setBounds(0, 0, parts.px(22), parts.px(22));
            field.setCompoundDrawablesRelative(glass, null, null, null);
            field.setCompoundDrawablePadding(parts.px(10));
        }
        Parts.onTap(field, () -> showKeypad(true));
        return field;
    }

    private void type(String text) {
        typed = text;
        search.setText(text);
        clear.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
        showSearching();
    }

    private void searchSoon(String text) {
        type(text);
        search.removeCallbacks(searchLater);
        search.postDelayed(searchLater, SEARCH_AFTER_MS);
    }

    private void searchNow() {
        search.removeCallbacks(searchLater);
        String text = typed.trim();
        if (!text.equals(query)) actions.search(text);
    }

    private void showKeypad(boolean open) {
        keypad.show(open);
        showSearching();
        // The keys go, and a card comes up under the finger that pressed one.
        if (!open) underFinger.run();
    }

    /**
     * While searching, what is found goes first. On a wide screen the plan can stay beside it, unless the keys leave too
     * little height on a short screen. That comes and goes with the keys, which start their own touch wait as they go.
     * Keys coming up start no wait, except on a short screen, where the date makes way and the search field and the
     * results move up under the finger, so a press that lands twice would open the recipe now under it. With the plan
     * turned off, the card of what is being cooked is all that stands above the results: it makes way for the keys and
     * is back when they go, since a search left in the field must not hide the way back to the step.
     */
    private void showSearching() {
        boolean searching = keypad.open() || !typed.isEmpty();
        boolean cramped = shortScreen && keypad.open();
        orders.setVisibility(keypad.open() ? View.GONE : View.VISIBLE);
        boolean headerWas = header.getVisibility() == View.VISIBLE;
        header.setVisibility(cramped ? View.GONE : View.VISIBLE);
        if (headerWas && cramped) underFinger.run();
        if (beside) {
            planPane.setVisibility(cramped ? View.GONE : View.VISIBLE);
            regrid(cramped ? columnsAlone : columnsBeside);
            return;
        }
        plan.setVisibility((withPlan ? searching : keypad.open()) ? View.GONE : View.VISIBLE);
        recipesTitle.setVisibility(searching || !withPlan ? View.GONE : View.VISIBLE);
    }

    /** The app's cookbooks after the orders, one of which is always chosen. They stay as they are until the app has others. */
    private void showCookbooks(Model model) {
        if (!model.cookbooks.equals(shownCookbooks)) {
            if (shownCookbooks.isEmpty()) sideways.accept(orders);
            shownCookbooks = model.cookbooks;
            while (orderRow.getChildCount() > ORDERS) orderRow.removeViewAt(orderRow.getChildCount() - 1);
            for (RecipeSource.Cookbook book : shownCookbooks) {
                TextView chip = chip(book.name, () -> actions.showCookbook(book));
                if (book.id.equals(model.cookbook)) sought = chip;
                orderRow.addView(chip, parts.after(8));
            }
        }
        for (int i = 0; i < shownCookbooks.size(); i++) choose((TextView) orderRow.getChildAt(ORDERS + i), shownCookbooks.get(i).id.equals(model.cookbook));
    }

    /** A page made anew, as when the tablet is turned, starts its row with the chosen cookbook in view. */
    private void showSought() {
        if (sought == null || sought.getWidth() == 0) return;
        orders.scrollTo(Math.max(0, sought.getLeft() - parts.px(48)), 0);
        sought = null;
    }

    private TextView chip(String label, Runnable chosen) {
        TextView chip = parts.text(label, 14, 600, "onSurfaceVariant", 1);
        chip.setGravity(Gravity.CENTER);
        chip.setMinHeight(parts.px(48));
        chip.setPadding(parts.px(16), parts.px(8), parts.px(16), parts.px(8));
        chip.setMaxWidth(parts.px(COOKBOOK_WIDTH_DP));
        // Measured with its check mark and kept that wide, so the row does not move when another is chosen.
        chip.setCompoundDrawablesRelative(check(), null, null, null);
        chip.setCompoundDrawablePadding(parts.px(6));
        int any = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        chip.measure(any, any);
        chip.setMinWidth(chip.getMeasuredWidth());
        Parts.onTap(chip, chosen);
        return chip;
    }

    /**
     * The chosen chip shows in more than a shade, which is under 1.3:1 from the others in KS's colors: it has a check
     * mark, and TalkBack hears that it is selected.
     */
    private void choose(TextView chip, boolean selected) {
        if (chip.getBackground() != null && chip.isSelected() == selected) return;
        chip.setBackground(parts.ripple(parts.theme().color(selected ? "primaryContainer" : "surfaceContainerHigh"), 100));
        chip.setTextColor(parts.theme().color(selected ? "onPrimaryContainer" : "onSurfaceVariant"));
        chip.setCompoundDrawablesRelative(selected ? check() : null, null, null, null);
        chip.setSelected(selected);
    }

    private Drawable check() {
        Drawable check = parts.icon("mdi:check", "onPrimaryContainer");
        if (check != null) check.setBounds(0, 0, parts.px(18), parts.px(18));
        return check;
    }

    // The meal plan.

    private void showPlan(Model model) {
        List<RecipeSource.Planned> meals = new ArrayList<>();
        if (withPlan) for (Model.Day day : model.days) meals.addAll(day.meals);
        // What the rows show and nothing else, since building them again under a finger takes its tap: the day, which names
        // today and tomorrow, whether there is anything to say about an empty today, and the card of what is being cooked.
        // With the plan turned off that card is all there is.
        String cooking = model.resumeAt + (model.resumeAt > 0 ? "|" + model.recipeName + "|" + model.recipeImage : "");
        boolean loadingToday = withPlan && model.planLoading && model.days.get(0).meals.isEmpty();
        String state = withPlan ? model.date + "|" + loadingToday + "|" + cooking + "|" + model.planNote : cooking;
        if (meals.equals(shownMeals) && state.equals(shownPlanState)) return;
        shownMeals.clear();
        shownMeals.addAll(meals);
        shownPlanState = state;
        plan.removeAllViews();
        images.newest();
        if (model.resumeAt > 0) plan.addView(resumeCard(model), parts.wide(4));
        if (!withPlan) {
            if (model.resumeAt > 0) {
                // The card keeps the order chips under it a little further off.
                plan.addView(new View(parts.context()), new LinearLayout.LayoutParams(1, parts.px(8)));
                // It is new at the top of a list the cook may have left further down, and it is the way back to the step.
                gridScroll.scrollTo(0, 0);
            }
            return;
        }
        boolean first = true;
        for (Model.Day day : model.days) {
            TextView heading = parts.text(day.label, first ? 18 : 15, 700, "onSurfaceVariant", 1);
            if (first) {
                // KS's teal as text this size is under 4.5:1, so today keeps it in a bar beside its name.
                GradientDrawable bar = parts.round(parts.theme().color("primary"), 2);
                bar.setBounds(0, 0, parts.px(4), parts.px(20));
                heading.setCompoundDrawablesRelative(bar, null, null, null);
                heading.setCompoundDrawablePadding(parts.px(8));
            }
            plan.addView(heading, parts.wide(first ? 12 : 22));
            for (RecipeSource.Planned meal : day.meals) plan.addView(mealRow(meal, first, model.strings), parts.wide(first ? 10 : 6));
            if (first && day.meals.isEmpty()) {
                String empty = model.planLoading ? model.strings.loading : model.strings.nothingToday;
                plan.addView(parts.text(empty, 16, 400, "onSurfaceVariant", 0), parts.wide(8));
            }
            first = false;
        }
        if (!model.planNote.isEmpty()) plan.addView(parts.text(model.planNote, 14, 400, "onSurfaceVariant", 0), parts.wide(18));
        View end = new View(parts.context());
        plan.addView(end, new LinearLayout.LayoutParams(1, parts.px(20)));
    }

    /** The recipe being cooked: one tap back to the step it was left at. */
    private View resumeCard(Model model) {
        Strings strings = model.strings;
        LinearLayout card = parts.row();
        card.setBackground(parts.ripple(parts.theme().color("primaryContainer"), parts.theme().radiusRow()));
        card.setPadding(parts.px(12), parts.px(12), parts.px(12), parts.px(12));
        ImageView picture = parts.picture(parts.theme().radiusControl());
        images.load(picture, model.recipeImage, actions::imageHeaders, parts.px(THUMBNAIL_WIDTH_DP));
        card.addView(picture, new LinearLayout.LayoutParams(parts.px(72), parts.px(72)));
        LinearLayout words = parts.column();
        words.addView(parts.text(strings.cooking, 13, 600, "onSurfaceVariant", 1), parts.wide());
        words.addView(parts.text(model.recipeName, 18, 700, "onSurface", 2), parts.wide());
        // On a small tablet it takes a second line in German.
        words.addView(parts.text(String.format(strings.continueAt, model.resumeAt), 14, 500, "onSurface", 2), parts.wide(2));
        LinearLayout.LayoutParams wordsAt = parts.fill(1);
        wordsAt.setMarginStart(parts.px(14));
        card.addView(words, wordsAt);
        card.addView(parts.iconButton("mdi:stop", strings.endCooking, "onSurface", 48, actions::askEnd));
        Parts.onTap(card, actions::resumeCooking);
        return card;
    }

    private View mealRow(RecipeSource.Planned meal, boolean today, Strings strings) {
        LinearLayout row = parts.row();
        row.setBackground(parts.ripple(parts.theme().color("surfaceContainerHigh"), parts.theme().radiusRow()));
        row.setPadding(parts.px(10), parts.px(10), parts.px(14), parts.px(10));
        row.setMinimumHeight(parts.px(56));
        boolean recipe = meal.recipeId != null;
        if (recipe) {
            ImageView picture = parts.picture(parts.theme().radiusControl());
            images.load(picture, meal.image, actions::imageHeaders, parts.px(THUMBNAIL_WIDTH_DP));
            int size = parts.px(today ? 84 : 56);
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(size, size);
            at.setMarginEnd(parts.px(14));
            row.addView(picture, at);
        }
        LinearLayout words = parts.column();
        if (!meal.slot.isEmpty()) {
            TextView slot = parts.text(strings.slot(meal.slot), 13, 600, "onSurfaceVariant", 1);
            if (meal.color != 0) {
                // The color picked for the meal in Tandoor promises no contrast as text, so it is a dot beside the name.
                GradientDrawable dot = new GradientDrawable();
                dot.setShape(GradientDrawable.OVAL);
                dot.setColor(meal.color);
                dot.setBounds(0, 0, parts.px(10), parts.px(10));
                slot.setCompoundDrawablesRelative(dot, null, null, null);
                slot.setCompoundDrawablePadding(parts.px(6));
            }
            words.addView(slot, parts.wide());
        }
        words.addView(parts.text(meal.title, today ? 19 : 16, 600, "onSurface", 2), parts.wide());
        String details = detail(meal);
        if (!details.isEmpty()) words.addView(parts.text(details, 13, 400, "onSurfaceVariant", 1), parts.wide());
        row.addView(words, parts.fill(1));
        Parts.onTap(row, () -> actions.openPlanned(meal));
        return row;
    }

    private static String detail(RecipeSource.Planned meal) {
        StringBuilder text = new StringBuilder();
        if (meal.minutes > 0) text.append(meal.minutes).append(" min");
        if (!meal.note.isEmpty() && !meal.note.equals(meal.title)) {
            if (text.length() > 0) text.append(" · ");
            text.append(meal.note);
        }
        return text.toString();
    }

    // Every recipe.

    private void showGrid(Model model) {
        if (!model.recipes.equals(shownRecipes)) showRows(model.recipes);
        showFooter(model);
        // The answer to a new question starts at its top. Loading more of the same stays where it is.
        String question = model.query + "|" + model.order + "|" + model.cookbook;
        if (!model.recipesLoading && !question.equals(answered)) {
            // With no pane of its own the plan, or the card of what is being cooked, can be above the list, and the cook is
            // not looking for that.
            boolean above = !beside && plan.getVisibility() == View.VISIBLE && plan.getChildCount() > 0;
            if (answered != null) gridScroll.scrollTo(0, Math.min(gridScroll.getScrollY(), above ? orders.getTop() : 0));
            answered = question;
        }
    }

    /** More of the same list only adds rows, so what is on the screen is not built again under a finger. */
    private void showRows(List<RecipeSource.Summary> recipes) {
        boolean more = shownRecipes != null && recipes.size() >= shownRecipes.size() && recipes.subList(0, shownRecipes.size()).equals(shownRecipes);
        // The answer to a new question goes before the pictures of what it replaces.
        if (shownRecipes != null && !more) images.newest();
        int keep = more ? shownRecipes.size() / columns : 0;
        while (rows.getChildCount() > keep) rows.removeViewAt(rows.getChildCount() - 1);
        shownRecipes = recipes;
        for (int at = keep * columns; at < recipes.size(); at += columns) {
            LinearLayout row = parts.row();
            row.setGravity(Gravity.TOP);
            row.setBaselineAligned(false);
            for (int column = 0; column < columns; column++) {
                LinearLayout.LayoutParams cellAt = parts.fill(1);
                if (column > 0) cellAt.setMarginStart(parts.px(12));
                int index = at + column;
                if (index < recipes.size()) {
                    row.addView(cell(recipes.get(index)), cellAt);
                } else {
                    // A plain view takes all the height it is offered, and the page would offer its own: a short last row
                    // would push what is under the rows off the screen.
                    cellAt.height = 0;
                    row.addView(new View(parts.context()), cellAt);
                }
            }
            rows.addView(row, parts.wide(12));
        }
    }

    /** The grid in a new number of columns, when the plan beside it has made way or come back. */
    private void regrid(int count) {
        if (count == columns) return;
        columns = count;
        if (shownRecipes == null) return;
        List<RecipeSource.Summary> recipes = shownRecipes;
        shownRecipes = null;
        rows.removeAllViews();
        showRows(recipes);
    }

    private void showFooter(Model model) {
        // With a problem in the banner, an empty list says nothing about the recipes.
        boolean narrowed = !model.query.isEmpty() && !model.cookbook.isEmpty();
        String state = model.recipesLoading ? "loading" : model.recipes.isEmpty() && model.banner == null ? (narrowed ? "none here" : "none") : model.recipesMore ? "more" : "";
        if (state.equals(shownFooter)) return;
        shownFooter = state;
        footer.removeAllViews();
        if (state.equals("loading")) {
            TextView loading = parts.text(model.strings.loading, 15, 400, "onSurfaceVariant", 1);
            loading.setGravity(Gravity.CENTER);
            loading.setPadding(0, parts.px(16), 0, parts.px(16));
            footer.addView(loading, parts.wide());
        } else if (state.equals("more")) {
            footer.addView(parts.pill(model.strings.loadMore, false, actions::loadMore), under(16));
        } else if (!state.isEmpty()) {
            TextView none = parts.text(model.strings.noRecipes, 16, 400, "onSurfaceVariant", 0);
            none.setGravity(Gravity.CENTER);
            none.setPadding(0, parts.px(32), 0, narrowed ? 0 : parts.px(32));
            footer.addView(none, parts.wide());
            // The chips are out of sight while the keys are up, so it is easy to forget that a cookbook is chosen.
            if (narrowed) footer.addView(parts.pill(model.strings.searchAll, false, () -> actions.showOrder(RecipeSource.Order.NAME)), under(16));
        }
    }

    private LinearLayout.LayoutParams under(int topDp) {
        LinearLayout.LayoutParams at = parts.wide(topDp);
        at.gravity = Gravity.CENTER_HORIZONTAL;
        return at;
    }

    private View cell(RecipeSource.Summary recipe) {
        LinearLayout cell = parts.column();
        cell.setBackground(parts.ripple(parts.theme().color("surfaceContainerHigh"), parts.theme().radiusRow()));
        // The photo runs to the cell's edges and the cell's own rounded corners cut it, so it gets the cell's whole width.
        // A rounded outline clips on every Android this runs on, which a picture rounded at its top only would not.
        cell.setClipToOutline(true);
        cell.setPadding(0, 0, 0, parts.px(10));
        ImageView picture = parts.picture(0);
        images.load(picture, recipe.image, actions::imageHeaders, parts.px(CELL_WIDTH_DP));
        cell.addView(picture, new LinearLayout.LayoutParams(Parts.MATCH, parts.px(112)));
        cell.addView(parts.text(recipe.name, 15, 600, "onSurface", 2), inCell(8));
        if (recipe.minutes > 0) cell.addView(parts.text(recipe.minutes + " min", 13, 400, "onSurfaceVariant", 1), inCell(2));
        Parts.onTap(cell, () -> actions.openRecipe(recipe));
        return cell;
    }

    /** The words under a cell's photo keep off its edges. */
    private LinearLayout.LayoutParams inCell(int topDp) {
        LinearLayout.LayoutParams at = parts.wide(topDp);
        at.setMarginStart(parts.px(10));
        at.setMarginEnd(parts.px(10));
        return at;
    }

    private ScrollView scroller(View content) {
        ScrollView scroll = new ScrollView(parts.context());
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.addView(content, new ScrollView.LayoutParams(Parts.MATCH, Parts.WRAP));
        return scroll;
    }
}

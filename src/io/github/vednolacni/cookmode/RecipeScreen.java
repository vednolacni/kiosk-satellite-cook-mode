// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** A recipe before cooking: its picture, times, servings and ingredients, and the big button that starts. */
final class RecipeScreen implements Screen {
    private static final int PICTURE_WIDTH_DP = 640;
    /** The picture takes this share of the screen's height, so what matters stays in view on a small tablet. */
    private static final int PICTURE_SHARE_PERCENT = 24;
    private static final int PICTURE_LEAST_DP = 110;
    private static final int PICTURE_MOST_DP = 240;
    /**
     * Beside the ingredients, on a screen wide enough for two columns, the picture's column has room for the words under a
     * taller picture, so it takes more height there. A short screen keeps the smaller share.
     */
    private static final int WIDE_PICTURE_SHARE_PERCENT = 32;
    private static final int WIDE_PICTURE_MOST_DP = 280;
    /** Below this height the summary shows little more than the picture and the name before it has to scroll. */
    private static final int SHORT_SCREEN_DP = 560;

    private final Parts parts;
    private final Ui.Actions actions;
    private final Images images;
    private final View root;
    private final ImageView picture;
    private final TextView name;
    private final TextView description;
    private final TextView times;
    private final FlowLayout hints;
    private final LinearLayout servings;
    private final TextView servingsText;
    private final TextView status;
    private final View ingredientsTitle;
    private final TextView shop;
    private final IngredientList ingredients;
    private final TextView start;
    private final View read;
    private final TextView openInApp;
    private String shownImage;
    private Recipe shownRecipe;
    private Shopping.State shownShopping;

    RecipeScreen(Parts parts, Ui.Actions actions, Images images, Strings strings, boolean wide, int heightPx) {
        this.parts = parts;
        this.actions = actions;
        this.images = images;

        LinearLayout page = parts.column();
        page.setPadding(parts.px(20), parts.px(12), parts.px(20), parts.px(16));
        root = page;

        LinearLayout header = parts.row();
        header.addView(parts.iconButton("mdi:arrow-left", strings.back, "onSurface", 48, actions::previous));
        View gap = new View(parts.context());
        header.addView(gap, new LinearLayout.LayoutParams(0, 1, 1));
        openInApp = parts.pill(strings.openInApp, "mdi:open-in-new", false, actions::openInApp);
        header.addView(openInApp, parts.wrap());
        read = parts.iconButton("mdi:volume-high", strings.read, "onSurface", 48, actions::read);
        header.addView(read, gapped(48));
        if (!parts.inView()) header.addView(parts.iconButton("mdi:close", strings.close, "onSurface", 48, actions::close), gapped(48));
        page.addView(header, parts.wide());

        // Rounded like KS's cards, as it stands alone at the top of the page.
        picture = parts.picture(parts.theme().radiusCard());
        name = parts.text("", 26, 700, "onSurface", 3);
        description = parts.text("", 15, 400, "onSurfaceVariant", 3);
        times = parts.text("", 15, 500, "onSurfaceVariant", 2);
        hints = new FlowLayout(parts.context(), parts.px(6));
        hints.setVisibility(View.GONE);

        servings = parts.row();
        View minus = parts.iconButton("mdi:minus", strings.fewerServings, "onSurface", 52, () -> {});
        parts.repeating(minus, () -> actions.changeServings(-1));
        servingsText = parts.text("", 18, 600, "onSurface", 1);
        servingsText.setGravity(Gravity.CENTER);
        View plus = parts.iconButton("mdi:plus", strings.moreServings, "onSurface", 52, () -> {});
        parts.repeating(plus, () -> actions.changeServings(1));
        servings.addView(minus);
        servings.addView(servingsText, parts.fill(1));
        servings.addView(plus);

        status = parts.text("", 16, 400, "onSurfaceVariant", 0);
        shop = shopButton(strings, actions::shop);
        // What a tap has led to is said aloud where a screen reader is on.
        shop.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        String[] says = {strings.shop, strings.shopRest, strings.shopping, strings.shopped, strings.shopOnHand};
        ingredientsTitle = new Heading(parts.context(), parts.px(12), parts.px(8), parts.text(strings.ingredients, 18, 700, "onSurface", 1), shop, shopButton(strings, () -> {}), says);
        ingredients = new IngredientList(parts, actions, "surface");
        start = parts.pill(strings.startCooking, true, actions::startCooking);
        start.setMinHeight(parts.px(64));

        LinearLayout summary = parts.column();
        LinearLayout list = parts.column();
        boolean shortScreen = heightPx < parts.px(SHORT_SCREEN_DP);
        boolean larger = wide && !shortScreen;
        int share = larger ? WIDE_PICTURE_SHARE_PERCENT : PICTURE_SHARE_PERCENT;
        int most = parts.px(larger ? WIDE_PICTURE_MOST_DP : PICTURE_MOST_DP);
        int pictureHeight = Math.max(parts.px(PICTURE_LEAST_DP), Math.min(most, heightPx * share / 100));
        summary.addView(picture, new LinearLayout.LayoutParams(Parts.MATCH, pictureHeight));
        summary.addView(name, parts.wide(14));
        // A night's soaking, found only by scrolling, is found too late, so the hints come right under the name, before
        // the description. The taller picture beside the ingredients would otherwise push them out of view.
        summary.addView(hints, parts.wide(8));
        summary.addView(description, parts.wide(8));
        summary.addView(times, parts.wide(8));
        // Beside the photo the button is right under the page's own, so it keeps the room between two buttons.
        list.addView(ingredientsTitle, parts.wide(wide ? 8 : 16));
        list.addView(status, parts.wide(8));
        list.addView(ingredients.view(), parts.wide(6));

        if (wide) {
            LinearLayout both = parts.row();
            both.setGravity(Gravity.TOP);
            both.setBaselineAligned(false);
            LinearLayout left = parts.column();
            left.addView(scroller(summary), new LinearLayout.LayoutParams(Parts.MATCH, 0, 1));
            left.addView(servings, parts.wide(8));
            left.addView(start, parts.wide(8));
            LinearLayout.LayoutParams leftAt = new LinearLayout.LayoutParams(0, Parts.MATCH, 5);
            leftAt.setMarginEnd(parts.px(28));
            both.addView(left, leftAt);
            both.addView(scroller(list), new LinearLayout.LayoutParams(0, Parts.MATCH, 6));
            page.addView(both, new LinearLayout.LayoutParams(Parts.MATCH, 0, 1));
        } else {
            LinearLayout both = parts.column();
            both.addView(summary, parts.wide());
            both.addView(list, parts.wide());
            page.addView(scroller(both), new LinearLayout.LayoutParams(Parts.MATCH, 0, 1));
            page.addView(servings, parts.wide(8));
            page.addView(start, parts.wide(8));
        }
    }

    @Override public View view() {
        return root;
    }

    @Override public void show(Model model) {
        Strings strings = model.strings;
        Recipe recipe = model.recipe;
        name.setText(model.recipeName);
        if (!model.recipeImage.equals(shownImage)) {
            shownImage = model.recipeImage;
            images.newest();
            images.load(picture, model.recipeImage, actions::imageHeaders, parts.px(PICTURE_WIDTH_DP));
        }
        boolean ready = recipe != null;
        read.setVisibility(ready && model.canRead ? View.VISIBLE : View.GONE);
        openInApp.setVisibility(ready && !recipe.webUrl.isEmpty() ? View.VISIBLE : View.GONE);
        boolean steps = ready && !recipe.steps.isEmpty();
        start.setVisibility(steps ? View.VISIBLE : View.GONE);
        start.setText(model.resumeAt > 0 ? String.format(strings.continueAt, model.resumeAt) : strings.startCooking);
        ingredientsTitle.setVisibility(ready && !model.ingredients.isEmpty() ? View.VISIBLE : View.GONE);
        showShopping(model.shopping, strings);
        if (!ready) {
            status.setText(model.recipeLoading ? strings.loading : "");
            status.setVisibility(model.recipeLoading ? View.VISIBLE : View.GONE);
            description.setVisibility(View.GONE);
            times.setVisibility(View.GONE);
            hints.setVisibility(View.GONE);
            servings.setVisibility(View.GONE);
            ingredients.view().setVisibility(View.GONE);
            return;
        }
        status.setText(strings.noSteps);
        status.setVisibility(steps ? View.GONE : View.VISIBLE);
        description.setText(PlainText.fromMarkdown(recipe.description));
        description.setVisibility(recipe.description.isEmpty() ? View.GONE : View.VISIBLE);
        String time = times(recipe, strings);
        times.setText(time);
        times.setVisibility(time.isEmpty() ? View.GONE : View.VISIBLE);
        if (recipe != shownRecipe) {
            shownRecipe = recipe;
            showHints(recipe, strings);
        }
        servings.setVisibility(recipe.servings > 0 ? View.VISIBLE : View.GONE);
        servingsText.setText(strings.servings(model.servings, recipe.servingsText));
        ingredients.view().setVisibility(View.VISIBLE);
        ingredients.show(model);
    }

    private TextView shopButton(Strings strings, Runnable action) {
        TextView button = parts.pill(strings.shop, "mdi:cart-plus", false, action);
        button.setMinHeight(parts.px(48));
        // A long language takes a second line on a narrow screen rather than losing its end.
        button.setMaxLines(2);
        return button;
    }

    /** The button that puts the ingredients on a shopping list says what became of that too, and is no button while there is nothing to do. */
    private void showShopping(Shopping.State state, Strings strings) {
        if (state == shownShopping) return;
        shownShopping = state;
        shop.setVisibility(state == Shopping.State.NONE ? View.GONE : View.VISIBLE);
        shop.setEnabled(state != Shopping.State.BUSY && state != Shopping.State.ON_HAND);
        String icon = "mdi:cart-plus";
        switch (state) {
            case NONE: return;
            case REST: shop.setText(strings.shopRest); break;
            case BUSY: shop.setText(strings.shopping); icon = "mdi:cart-arrow-down"; break;
            case DONE: shop.setText(strings.shopped); icon = "mdi:check"; break;
            case ON_HAND: shop.setText(strings.shopOnHand); icon = "mdi:check"; break;
            default: shop.setText(strings.shop);
        }
        parts.iconBefore(shop, icon, "onPrimaryContainer");
    }

    /**
     * The ingredients' title with a button at the other end of its row, or under it where a narrow screen or a long
     * language leaves too little room for both. The button's longest label decides, not the one it has now: ticking off
     * the first ingredient changes the label, and the lines under it must stay under the finger that goes on to the next.
     * Under the title the button has the room of its tallest label for the same reason.
     */
    private static final class Heading extends ViewGroup {
        private final View title;
        private final TextView button;
        /** Another button like it, which is never on show. The labels are tried on this one. */
        private final TextView ruler;
        /** All that the button says at one time or another. */
        private final String[] says;
        private final int beside;
        private final int below;
        /** How tall the tallest label makes the button, and at which width that was. */
        private int tallest;
        private int triedAt = -1;

        Heading(Context context, int beside, int below, View title, TextView button, TextView ruler, String[] says) {
            super(context);
            this.beside = beside;
            this.below = below;
            this.title = title;
            this.button = button;
            this.ruler = ruler;
            this.says = says;
            // A text view in no layout asks for these when its words change.
            ruler.setLayoutParams(new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
            addView(title);
            addView(button);
        }

        /** Whether both are in one row at this width. Only for a button that has been measured, since one that has not says nothing of the room its icon takes. */
        private boolean oneRow(int width) {
            float longest = 0;
            for (String label : says) longest = Math.max(longest, button.getPaint().measureText(label));
            return title.getMeasuredWidth() + beside + (int) Math.ceil(longest) + button.getCompoundPaddingLeft() + button.getCompoundPaddingRight() <= width;
        }

        /** How tall the button is at this width with the label that makes it the tallest. */
        private int tallest(int width, int most, int any) {
            if (width != triedAt) {
                triedAt = width;
                tallest = 0;
                for (String label : says) {
                    ruler.setText(label);
                    ruler.measure(most, any);
                    tallest = Math.max(tallest, ruler.getMeasuredHeight());
                }
            }
            return tallest;
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            int most = MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST);
            int any = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
            title.measure(most, any);
            int height = title.getMeasuredHeight();
            if (button.getVisibility() != GONE) {
                button.measure(most, any);
                height = oneRow(width) ? Math.max(height, button.getMeasuredHeight()) : height + below + Math.max(tallest(width, most, any), button.getMeasuredHeight());
            }
            setMeasuredDimension(width, resolveSize(height, heightSpec));
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            int width = right - left;
            boolean row = button.getVisibility() != GONE && oneRow(width);
            int titleTop = row ? (bottom - top - title.getMeasuredHeight()) / 2 : 0;
            title.layout(0, titleTop, title.getMeasuredWidth(), titleTop + title.getMeasuredHeight());
            if (button.getVisibility() == GONE) return;
            int buttonLeft = row ? width - button.getMeasuredWidth() : 0;
            int buttonTop = row ? (bottom - top - button.getMeasuredHeight()) / 2 : title.getMeasuredHeight() + below;
            button.layout(buttonLeft, buttonTop, buttonLeft + button.getMeasuredWidth(), buttonTop + button.getMeasuredHeight());
        }
    }

    /**
     * What is worth knowing before starting, such as a night's soaking. A hint is no button, so it has no fill: in a
     * pill it looked like the plus and minus under it. The night's icon is tertiary, 3:1 or more as an icon in every look,
     * but under 4.5:1 as text in KS's light colors, so the words stay onSurface.
     */
    private void showHints(Recipe recipe, Strings strings) {
        hints.removeAllViews();
        for (Hints.Hint hint : Hints.of(recipe, strings)) {
            TextView chip = parts.text(hint.text, 15, 600, "onSurface", 1);
            chip.setPadding(0, parts.px(4), parts.px(10), parts.px(4));
            chip.setGravity(Gravity.CENTER_VERTICAL);
            Drawable icon = parts.icon(hint.icon, Hints.NIGHT.equals(hint.icon) ? "tertiary" : "onSurfaceVariant");
            if (icon != null) {
                icon.setBounds(0, 0, parts.px(18), parts.px(18));
                chip.setCompoundDrawablesRelative(icon, null, null, null);
                chip.setCompoundDrawablePadding(parts.px(6));
            }
            hints.addView(chip);
        }
        hints.setVisibility(hints.getChildCount() == 0 ? View.GONE : View.VISIBLE);
    }

    private static String times(Recipe recipe, Strings strings) {
        StringBuilder text = new StringBuilder();
        if (recipe.workingMinutes > 0) text.append(strings.prep).append(' ').append(strings.duration(recipe.workingMinutes));
        if (recipe.waitingMinutes > 0) {
            if (text.length() > 0) text.append(" · ");
            text.append(strings.waiting).append(' ').append(strings.duration(recipe.waitingMinutes));
        }
        return text.toString();
    }

    private LinearLayout.LayoutParams gapped(int size) {
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(parts.px(size), parts.px(size));
        at.setMarginStart(parts.px(8));
        return at;
    }

    private ScrollView scroller(View content) {
        ScrollView scroll = new ScrollView(parts.context());
        scroll.addView(content, new ScrollView.LayoutParams(Parts.MATCH, Parts.WRAP));
        return scroll;
    }
}

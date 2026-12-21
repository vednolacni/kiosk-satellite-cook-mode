// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * What stands around the steps while cooking, the same whether a step has the screen to itself or they are all on one
 * page: the recipe and the way out at the top, and at the bottom how far along the cooking is and the tools, which stay
 * in one place so a thumb finds Next without looking.
 */
final class CookingFrame {
    /** A wet finger can land twice. Steps change at most this often by touch, so one press cannot skip a step. */
    private static final long MOVE_GAP_MS = 350L;
    /** Next's label and arrow sit together this far apart, with the button's own padding as the least on each side. */
    private static final int NEXT_PADDING_DP = 20;
    /**
     * Below this width, as on a phone, the tools and Next do not fit beside each other, and Next has a row of its own under
     * them. Only where the screen stands up: one lying down has no height to give away.
     */
    private static final int ONE_ROW_FROM_DP = 500;
    /** The progress bar's thickness. */
    private static final int METER_DP = 6;

    private final Parts parts;
    private final Ui.Actions actions;
    private final Images images;
    private final LinearLayout page;
    /** Between the two, for the steps and the ingredients side by side. */
    final LinearLayout middle;
    private final ImageView thumbnail;
    /** The number of the step at hand, or null on a page that numbers every step itself. */
    private final TextView number;
    private final TextView name;
    private final TextView subtitle;
    private final View meter;
    private final LinearLayout meterTrack;
    private final TextView counter;
    private final TextView ready;
    private final ImageView readButton;
    /** Opens the ingredients, or null where they are always there. */
    private final ImageView panelButton;
    private final TextView next;
    private String shownImage;
    private long lastMove;

    CookingFrame(Parts parts, Ui.Actions actions, Images images, Strings strings, boolean withPlan, boolean wide, int widthPx, int heightPx, boolean numbered, Runnable back, Runnable openTimers, Runnable togglePanel) {
        this.parts = parts;
        this.actions = actions;
        this.images = images;
        page = parts.column();

        // The recipe, and the way out.
        LinearLayout header = parts.row();
        header.setPadding(parts.px(16), parts.px(10), parts.px(16), parts.px(6));
        thumbnail = parts.picture(parts.theme().radiusControl());
        header.addView(thumbnail, new LinearLayout.LayoutParams(parts.px(48), parts.px(48)));
        if (numbered) {
            number = parts.stepNumber();
            parts.stepNumber(number, true);
            // TalkBack hears the number in the words beside it, so the circle is not read twice.
            number.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams numberAt = new LinearLayout.LayoutParams(Parts.WRAP, parts.px(Parts.NUMBER_DP));
            numberAt.setMarginStart(parts.px(12));
            header.addView(number, numberAt);
        } else {
            number = null;
        }
        LinearLayout titles = parts.column();
        name = parts.text("", 16, 700, "onSurface", 1);
        subtitle = parts.text("", 14, 500, "onSurfaceVariant", 1);
        titles.addView(name, parts.wide());
        titles.addView(subtitle, parts.wide());
        LinearLayout.LayoutParams titlesAt = parts.fill(1);
        titlesAt.setMarginStart(parts.px(12));
        titlesAt.setMarginEnd(parts.px(12));
        header.addView(titles, titlesAt);
        // The first page is named for what it shows: the meal plan, or only the recipes where the plan is turned off.
        header.addView(parts.iconButton("mdi:home-outline", withPlan ? strings.plan : strings.recipes, "onSurface", 48, actions::home));
        // In the kiosk view its header has the close button.
        if (!parts.inView()) header.addView(parts.iconButton("mdi:close", strings.close, "onSurface", 48, actions::close), gapped(48));
        page.addView(header, parts.wide());

        middle = parts.row();
        middle.setGravity(Gravity.TOP);
        middle.setBaselineAligned(false);
        page.addView(middle, new LinearLayout.LayoutParams(Parts.MATCH, 0, 1));

        // How far along, in a rounded bar above the tools. KS's teal stands only 2.67:1 from the track in the dark, so the
        // bar is a second sign beside the step count under it, never the only one.
        float rounded = METER_DP / 2f;
        meterTrack = parts.row();
        meterTrack.setBackground(parts.round(parts.theme().color("surfaceContainerHighest"), rounded));
        // The track's round ends also cut the filled part, which is square where it stops short of them.
        meterTrack.setClipToOutline(true);
        meter = new View(parts.context());
        meter.setBackground(parts.round(parts.theme().color("primary"), rounded));
        meterTrack.addView(meter, new LinearLayout.LayoutParams(0, Parts.MATCH, 0));
        LinearLayout.LayoutParams meterAt = new LinearLayout.LayoutParams(Parts.MATCH, parts.px(METER_DP));
        meterAt.setMargins(parts.px(16), 0, parts.px(16), 0);
        page.addView(meterTrack, meterAt);

        counter = parts.text("", 18, 700, "onSurface", 1);
        ready = parts.text("", 14, 400, "onSurfaceVariant", 1);
        LinearLayout progress = parts.column();
        progress.addView(counter, parts.wide());
        progress.addView(ready, parts.wide());

        readButton = parts.iconButton("mdi:volume-high", strings.read, "onSurface", 56, actions::read);
        next = parts.pill(strings.nextStep, "mdi:arrow-right", true, () -> move(actions::next));
        parts.iconAfter(next);
        next.setMinHeight(parts.px(72));
        next.setMinWidth(parts.px(wide ? 240 : 170));
        next.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (right - left != oldRight - oldLeft) view.post(() -> Parts.guard(this::centerNext));
        });

        LinearLayout tools = parts.row();
        tools.addView(parts.iconButton("mdi:arrow-left", strings.back, "onSurface", 56, () -> move(back)));
        tools.addView(parts.iconButton("mdi:timer-outline", strings.timers, "onSurface", 56, openTimers), gapped(56));
        tools.addView(readButton, gapped(56));
        panelButton = togglePanel == null ? null : parts.iconButton("mdi:format-list-checks", strings.ingredients, "onSurface", 56, togglePanel);
        if (panelButton != null) tools.addView(panelButton, gapped(56));

        LinearLayout bar = parts.column();
        // Above the tools 8 dp, so with the 6 dp progress bar the step keeps its room on a short screen.
        bar.setPadding(parts.px(16), parts.px(8), parts.px(16), parts.px(12));
        if (wide) {
            LinearLayout line = parts.row();
            line.addView(tools, parts.wrap());
            LinearLayout.LayoutParams progressAt = parts.fill(1);
            progressAt.setMarginStart(parts.px(24));
            progressAt.setMarginEnd(parts.px(24));
            line.addView(progress, progressAt);
            line.addView(next, parts.wrap());
            bar.addView(line, parts.wide());
        } else if (widthPx >= parts.px(ONE_ROW_FROM_DP) || widthPx > heightPx) {
            bar.addView(progress, parts.wide());
            LinearLayout line = parts.row();
            line.addView(tools, parts.fill(1));
            line.addView(next, parts.wrap());
            bar.addView(line, parts.wide(8));
        } else {
            bar.addView(progress, parts.wide());
            bar.addView(tools, parts.wide(8));
            bar.addView(next, parts.wide(8));
        }
        page.addView(bar, parts.wide());
    }

    View view() {
        return page;
    }

    /** Everything but the steps. under is the line below the recipe's name, or empty. */
    void show(Model model, String under) {
        Strings strings = model.strings;
        name.setText(model.recipeName);
        if (!model.recipeImage.equals(shownImage)) {
            shownImage = model.recipeImage;
            images.newest();
            images.load(thumbnail, model.recipeImage, actions::imageHeaders, parts.px(112));
        }
        subtitle.setText(under);
        subtitle.setVisibility(under.isEmpty() ? View.GONE : View.VISIBLE);
        if (number != null) number.setText(String.valueOf(model.pageNumber));
        counter.setText(model.pageNumber + " / " + model.pageCount);
        ready.setText(model.readyAround);
        ready.setVisibility(model.readyAround.isEmpty() ? View.GONE : View.VISIBLE);
        String nextLabel = model.lastStep ? strings.finish : strings.nextStep;
        if (!nextLabel.contentEquals(next.getText())) {
            next.setText(nextLabel);
            centerNext();
        }
        readButton.setVisibility(model.canRead ? View.VISIBLE : View.GONE);
        LinearLayout.LayoutParams filled = (LinearLayout.LayoutParams) meter.getLayoutParams();
        filled.weight = model.pageNumber;
        meter.setLayoutParams(filled);
        meterTrack.setWeightSum(Math.max(1, model.pageCount));
    }

    /** Whether the ingredients are open, on the button that opens them. */
    void panel(boolean open) {
        if (panelButton == null) return;
        // Open shows in more than a shade: KS's teal fill stands 3.6:1 or more from the page, and its white icon 4.4:1 from it.
        panelButton.setBackground(parts.ripple(parts.theme().color(open ? "primary" : "surfaceContainerHigh"), 100));
        panelButton.setImageDrawable(parts.icon("mdi:format-list-checks", open ? "onPrimary" : "onSurface"));
        panelButton.setSelected(open);
    }

    /** A step change asked for by touch. */
    void move(Runnable action) {
        long now = SystemClock.uptimeMillis();
        if (now - lastMove < MOVE_GAP_MS) return;
        lastMove = now;
        action.run();
    }

    /**
     * Next is wider than its words, and a TextView puts its arrow at the far edge, away from them. Even padding on both
     * sides keeps the label and the arrow together in the middle. It changes only when the width or the words do, and
     * a padding the same as before is not set again, so the layout it asks for does not come back here.
     */
    private void centerNext() {
        int width = next.getWidth();
        if (width <= 0) return;
        int arrow = next.getCompoundPaddingEnd() - next.getPaddingEnd();
        int words = (int) Math.ceil(next.getPaint().measureText(next.getText().toString()));
        int side = Math.max(parts.px(NEXT_PADDING_DP), (width - words - arrow) / 2);
        if (side == next.getPaddingStart() && side == next.getPaddingEnd()) return;
        next.setPaddingRelative(side, next.getPaddingTop(), side, next.getPaddingBottom());
    }

    private LinearLayout.LayoutParams gapped(int size) {
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(parts.px(size), parts.px(size));
        at.setMarginStart(parts.px(8));
        return at;
    }
}

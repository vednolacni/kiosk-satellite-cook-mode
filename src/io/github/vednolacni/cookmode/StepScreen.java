// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import android.graphics.Paint;
import android.os.Bundle;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/**
 * Cooking itself: one step in large letters, readable from across the kitchen, with the steps around it fading away.
 * The durations the text names are timers to tap and the step's ingredients sit under it. {@link MethodScreen} is the
 * other way to cook, with every step on one page.
 */
final class StepScreen implements Screen {
    /** Below this height the steps around the current one take room the current one needs. */
    private static final int PEEKS_FROM_DP = 520;
    /** Below this height, or with the timer strip above the page, the steps around take one line each and leave the rest. */
    private static final int WHOLE_PEEKS_FROM_DP = 720;
    private static final int TEXT_STEP_SP = 2;
    /** A chip cannot wrap, so a step whose chip is wider than its line goes below the chosen size, but never below this. */
    private static final int CHIP_FLOOR_SP = 20;
    /** The chips are 40 dp high and 8 dp apart. A touch this far past one still lands on it, a 48 dp target in no more room. */
    static final int CHIP_REACH_DP = 4;
    private static final int NOTE_GAP_DP = 12;
    private static final int TITLE_GAP_DP = 20;
    private static final int CHIPS_GAP_DP = 8;
    private static final int STORY_PADDING_DP = 16;

    private final Parts parts;
    private final Ui.Actions actions;
    private final CookingFrame frame;
    private final TextView previousPeek;
    private final TextView nextPeek;
    private final boolean peeks;
    private final boolean shortPeeks;
    private final View strip;
    private int peekLines = 2;
    private final ScrollView scroll;
    /** The words with the step's own photos beside or under them. */
    private final StepPhotos body;
    private final LinearLayout story;
    private final StepWords text;
    private final TextView fixedNote;
    private final Runnable openTimers;
    private final Swipes swipes;
    private final TextView chipsTitle;
    private final FlowLayout chips;
    private final View panel;
    private final IngredientList ingredients;
    private final List<StepChip> stepChips = new ArrayList<>();
    private String shownStep;
    private int textLeast;
    private int textMost;
    private int textShown;
    private boolean fitComing;
    /** What the size was last worked out for. The same room and words need no second look. */
    private int fitWidth;
    private int fitRoom;
    private CharSequence fitWords;
    private boolean panelOpen;

    private static final class StepChip {
        final Recipe.Ingredient ingredient;
        final TextView view;

        StepChip(Recipe.Ingredient ingredient, TextView view) {
            this.ingredient = ingredient;
            this.view = view;
        }
    }

    StepScreen(Parts parts, Ui.Actions actions, Images images, Strings strings, boolean withPlan, boolean wide, int widthPx, int heightPx, boolean panelOpen, Runnable openTimers, View strip) {
        this.parts = parts;
        this.actions = actions;
        this.panelOpen = panelOpen;
        this.openTimers = openTimers;
        this.strip = strip;
        peeks = heightPx >= parts.px(PEEKS_FROM_DP);
        shortPeeks = heightPx < parts.px(WHOLE_PEEKS_FROM_DP);
        frame = new CookingFrame(parts, actions, images, strings, withPlan, wide, widthPx, heightPx, true, actions::previous, openTimers, this::togglePanel);
        Runnable forward = () -> frame.move(actions::next);
        Runnable backward = () -> frame.move(actions::previous);

        // The step between the ones around it.
        LinearLayout column = parts.column();
        column.setPadding(parts.px(wide ? 56 : 24), 0, parts.px(wide ? 56 : 24), 0);
        previousPeek = peek(backward);
        column.addView(previousPeek, parts.wide(4));
        text = new StepWords(parts, 30, 500, this::startOrShow);
        text.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                text.offerTimers(info);
            }

            @Override public boolean performAccessibilityAction(View host, int action, Bundle arguments) {
                return text.startOffered(action) || super.performAccessibilityAction(host, action, arguments);
            }
        });
        fixedNote = parts.fixedNote();
        chipsTitle = parts.text(strings.forThisStep, 13, 600, "onSurfaceVariant", 1);
        chips = new FlowLayout(parts.context(), parts.px(8), parts.px(CHIP_REACH_DP));
        story = parts.column();
        story.setGravity(Gravity.CENTER_VERTICAL);
        story.setPadding(0, parts.px(STORY_PADDING_DP), 0, parts.px(STORY_PADDING_DP));
        story.addView(text, parts.wide());
        story.addView(fixedNote, parts.wide(NOTE_GAP_DP));
        story.addView(chipsTitle, parts.wide(TITLE_GAP_DP));
        // The chips' reach is padding of their own, taken back from the gap above them and the room below.
        story.addView(chips, parts.wide(CHIPS_GAP_DP - CHIP_REACH_DP));
        scroll = new ScrollView(parts.context());
        scroll.setFillViewport(true);
        scroll.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            // The room changed, when the page first shows, a timer comes or the list opens beside it.
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) fitBeforeDrawing();
        });
        scroll.addView(story, new ScrollView.LayoutParams(Parts.MATCH, Parts.WRAP));
        body = new StepPhotos(parts, images, actions::imageHeaders, scroll);
        column.addView(body, new LinearLayout.LayoutParams(Parts.MATCH, 0, 1));
        nextPeek = peek(forward);
        column.addView(nextPeek, parts.wide());
        swipes = new Swipes(parts.context(), parts, scroll, forward, backward);
        swipes.addView(column, new FrameLayout.LayoutParams(Parts.MATCH, Parts.MATCH));
        frame.middle.addView(swipes, new LinearLayout.LayoutParams(0, Parts.MATCH, 1));

        // All the ingredients, beside the step on a wide screen and over it on a narrow one.
        ingredients = new IngredientList(parts, actions, "surfaceContainerHigh");
        LinearLayout inner = parts.column();
        inner.setPadding(parts.px(20), parts.px(12), parts.px(16), parts.px(16));
        inner.addView(parts.text(strings.ingredients, 18, 700, "onSurface", 1), parts.wide());
        inner.addView(ingredients.view(), parts.wide(6));
        ScrollView panelScroll = new ScrollView(parts.context());
        panelScroll.setBackground(parts.round(parts.theme().color("surfaceContainerHigh"), parts.theme().radiusRow()));
        panelScroll.addView(inner, new ScrollView.LayoutParams(Parts.MATCH, Parts.WRAP));
        panel = panelScroll;
        LinearLayout.LayoutParams panelAt = new LinearLayout.LayoutParams(wide ? parts.px(360) : Parts.MATCH, Parts.MATCH);
        panelAt.setMargins(wide ? 0 : parts.px(12), parts.px(4), parts.px(12), parts.px(8));
        frame.middle.addView(panel, panelAt);
        showPanel();
    }

    @Override public View view() {
        return frame.view();
    }

    boolean panelOpen() {
        return panelOpen;
    }

    @Override public void show(Model model) {
        String step = model.strings.stepWord + " " + model.pageNumber;
        frame.show(model, model.stepTitle.isEmpty() ? step : step + " · " + model.stepTitle);
        // In the kiosk view a swipe moves Compass, and Next and the commands turn the step.
        swipes.on(model.swipes && !parts.inView());

        // A step change, steps split otherwise or new servings mean new words. Anything else, such as ticking an ingredient,
        // leaves the page be.
        String showing = model.pageNumber + "/" + model.pageCount + "|" + model.factor + "|" + model.textSize + "|" + model.textMost + "|" + model.stepPictures;
        if (!showing.equals(shownStep)) {
            shownStep = showing;
            showStep(model);
        }
        for (StepChip chip : stepChips) chip(chip, model.checked.contains(chip.ingredient));
        if (model.recipe != null) ingredients.show(model);
    }

    private void showStep(Model model) {
        textLeast = model.textSize;
        textMost = model.textMost;
        text.show(model.runs, model.strings.startTimer);
        fixedNote.setText(model.fixedNote);
        fixedNote.setVisibility(model.fixedNote.isEmpty() ? View.GONE : View.VISIBLE);
        body.show(model.stepPictures);
        // A long step can be read from its start, and a new step does not begin scrolled.
        scroll.scrollTo(0, 0);
        previousPeek.setText(firstLine(model.previousPeek));
        previousPeek.setVisibility(peeks && !model.previousPeek.isEmpty() ? View.VISIBLE : View.GONE);
        nextPeek.setText(firstLine(model.nextPeek));
        nextPeek.setVisibility(peeks && !model.nextPeek.isEmpty() ? View.VISIBLE : View.GONE);

        chips.removeAllViews();
        stepChips.clear();
        if (model.ownTimer != null) chips.addView(parts.timerChip(model.ownTimer, () -> startOrShow(model.ownTimer)));
        for (Recipe.Ingredient ingredient : model.stepIngredients) {
            if (ingredient.header) continue;
            TextView view = parts.text(ingredient.line(model.factor, model.strings.language), Math.max(15, Math.min(24, model.textSize * 0.6f)), 500, "onSurface", 1);
            view.setPadding(parts.px(14), parts.px(8), parts.px(14), parts.px(8));
            view.setMinHeight(parts.px(40));
            view.setGravity(Gravity.CENTER_VERTICAL);
            view.setBackground(parts.ripple(parts.theme().color("surfaceContainerHigh"), 100));
            Parts.onTap(view, () -> actions.toggle(ingredient));
            chips.addView(view);
            stepChips.add(new StepChip(ingredient, view));
        }
        showStepChips();
        fitText();
    }

    /**
     * The largest size at which the words and what is under them fit without scrolling, so a short step can be read from
     * across the kitchen. A step too long for the smallest size scrolls.
     */
    private void fitText() {
        showPeekLines();
        int width = scroll.getWidth();
        int room = scroll.getHeight() - story.getPaddingTop() - story.getPaddingBottom();
        if (width <= 0 || room <= 0 || textMost == 0) return;
        room -= under(fixedNote, width, NOTE_GAP_DP) + under(chipsTitle, width, TITLE_GAP_DP) + under(chips, width, CHIPS_GAP_DP - CHIP_REACH_DP);
        CharSequence words = text.getText();
        if (width == fitWidth && room == fitRoom && words == fitWords) return;
        fitWidth = width;
        fitRoom = room;
        fitWords = words;
        TextPaint paint = new TextPaint(text.getPaint());
        DisplayMetrics metrics = parts.context().getResources().getDisplayMetrics();
        int size = textLeast;
        for (int sp = textMost; sp > textLeast; sp -= TEXT_STEP_SP) {
            paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, metrics));
            StaticLayout layout = StaticLayout.Builder.obtain(words, 0, words.length(), paint, width).setLineSpacing(0, StepWords.LINE_SPACING).build();
            if (layout.getHeight() <= room && (!(words instanceof Spanned) || ChipSpan.widest((Spanned) words, paint) <= width)) {
                size = sp;
                break;
            }
        }
        // A chip wider than the line at the chosen size would be cut off at the edge. Only the chip has to fit here: a step
        // that is too long for its room scrolls, as it does at the chosen size.
        if (size == textLeast && words instanceof Spanned) {
            while (size > CHIP_FLOOR_SP) {
                paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, size, metrics));
                if (ChipSpan.widest((Spanned) words, paint) <= width) break;
                size = Math.max(CHIP_FLOOR_SP, size - TEXT_STEP_SP);
            }
        }
        if (size != textShown) {
            textShown = size;
            text.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        }
    }

    /**
     * The room is only known during layout, after which the frame would be drawn at the old size and jump on the next one.
     * So the size is worked out just before drawing, and a frame with a new size is left out for the layout it needs.
     */
    private void fitBeforeDrawing() {
        // In case nothing comes to draw, when the page is not on the screen.
        scroll.post(() -> Parts.guard(this::fitText));
        if (fitComing) return;
        fitComing = true;
        final ViewTreeObserver observer = scroll.getViewTreeObserver();
        observer.addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                fitComing = false;
                // The window's own observer took over from this one if the view was not attached yet.
                (observer.isAlive() ? observer : scroll.getViewTreeObserver()).removeOnPreDrawListener(this);
                int before = textShown;
                int linesBefore = peekLines;
                Parts.guard(StepScreen.this::fitText);
                return textShown == before && peekLines == linesBefore;
            }
        });
    }

    private int under(View view, int width, int gapDp) {
        if (view.getVisibility() != View.VISIBLE) return 0;
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.AT_MOST), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        return view.getMeasuredHeight() + parts.px(gapDp);
    }

    /** With the whole list open beside the step, its own ingredients would only take the step's room. */
    private void showStepChips() {
        for (StepChip chip : stepChips) chip.view.setVisibility(panelOpen ? View.GONE : View.VISIBLE);
        chipsTitle.setVisibility(stepChips.isEmpty() || panelOpen ? View.GONE : View.VISIBLE);
        boolean any = false;
        for (int i = 0; i < chips.getChildCount(); i++) any |= chips.getChildAt(i).getVisibility() == View.VISIBLE;
        chips.setVisibility(any ? View.VISIBLE : View.GONE);
        story.setPadding(0, parts.px(STORY_PADDING_DP), 0, parts.px(any ? STORY_PADDING_DP - CHIP_REACH_DP : STORY_PADDING_DP));
        // A page that is only its photos gives them the words' room as well.
        boolean worded = text.length() > 0 || fixedNote.getVisibility() == View.VISIBLE || any;
        scroll.setVisibility(worded || !body.hasPhotos() ? View.VISIBLE : View.GONE);
    }

    /** A timer the step names starts once. Pressing it again shows how it is doing. */
    private void startOrShow(StepText.Run timer) {
        if (!actions.stepTimer(timer.text, timer.seconds)) openTimers.run();
    }

    private void chip(StepChip chip, boolean checked) {
        chip.view.setTextColor(parts.theme().color(checked ? "onSurfaceVariant" : "onSurface"));
        int flags = chip.view.getPaintFlags();
        chip.view.setPaintFlags(checked ? flags | Paint.STRIKE_THRU_TEXT_FLAG : flags & ~Paint.STRIKE_THRU_TEXT_FLAG);
        Parts.ticked(chip.view, checked);
    }

    /**
     * The steps around take a line each on a short screen, and when running timers take a row above the page, so the step
     * keeps the room for its own words. The strip comes and goes with the timers, which changes the room and so comes here.
     */
    private void showPeekLines() {
        int lines = shortPeeks || strip.getVisibility() == View.VISIBLE ? 1 : 2;
        if (lines == peekLines) return;
        peekLines = lines;
        previousPeek.setMaxLines(lines);
        nextPeek.setMaxLines(lines);
    }

    private TextView peek(Runnable action) {
        TextView peek = parts.text("", 16, 400, "onSurfaceVariant", 2);
        peek.setPadding(0, parts.px(8), 0, parts.px(8));
        peek.setMinHeight(parts.px(44));
        Parts.onTap(peek, action);
        return peek;
    }

    private static String firstLine(String text) {
        int line = text.indexOf('\n');
        return line < 0 ? text : text.substring(0, line);
    }

    private void togglePanel() {
        panelOpen = !panelOpen;
        showPanel();
    }

    private void showPanel() {
        panel.setVisibility(panelOpen ? View.VISIBLE : View.GONE);
        showStepChips();
        // Without the step's own ingredients under them, the words have more room.
        fitText();
        frame.panel(panelOpen);
    }
}

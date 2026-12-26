// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import me.jxl.kiosk.plugins.KsTheme;

/** The small pieces the views are built from, in the KS theme. Main thread only. */
final class Parts {
    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    /** The circle a step's number stands in. */
    static final int NUMBER_DP = 36;
    /** How long a plus or minus must be held before it repeats. Fast taps would trip the Kiosk Mode exit gesture. */
    private static final long REPEAT_AFTER_MS = 450L;
    private static final long REPEAT_EVERY_MS = 180L;
    /** How far past its edge a finger on a plus or minus may slide and still mean it. */
    private static final int SLIDE_DP = 16;
    private static final View.AccessibilityDelegate TICKED = new Ticked(true);
    private static final View.AccessibilityDelegate UNTICKED = new Ticked(false);

    private final Context base;
    private Context context;
    private KsTheme theme;
    /** The pages are in the kiosk view, whose header has the close button and whose swipes belong to Compass. */
    private boolean inView;

    Parts(Context context, KsTheme theme) {
        base = context;
        theme(theme);
    }

    /** New views take their scroll bars and overscroll glow from their context, whose own theme KS never changes. */
    void theme(KsTheme theme) {
        this.theme = theme;
        context = new ContextThemeWrapper(base, theme.isDark() ? android.R.style.Theme_DeviceDefault_NoActionBar : android.R.style.Theme_DeviceDefault_Light_NoActionBar);
    }

    KsTheme theme() {
        return theme;
    }

    void inView(boolean inView) {
        this.inView = inView;
    }

    boolean inView() {
        return inView;
    }

    Context context() {
        return context;
    }

    int px(float dp) {
        return theme.px(dp);
    }

    /**
     * Click listeners and posted work run on the main thread, outside the callbacks KS guards. The session can end
     * between a tap and the host call, and anything thrown there, an Error too, would end the app, so it is dropped.
     */
    static void guard(Runnable action) {
        try {
            action.run();
        } catch (Throwable anything) {
            // Usually the plugin is stopping. Whatever it is, Kiosk Satellite goes on.
        }
    }

    static void onTap(View view, Runnable action) {
        view.setOnClickListener(tapped -> guard(action));
    }

    TextView text(String value, float sp, int weight, String role, int lines) {
        TextView view = new TextView(context);
        view.setText(value);
        theme.styleText(view, sp, weight, role);
        if (lines > 0) {
            view.setMaxLines(lines);
            view.setEllipsize(TextUtils.TruncateAt.END);
        }
        return view;
    }

    LinearLayout row() {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    LinearLayout column() {
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    /**
     * A pill button, filled for the main thing on a page. KS's white on its teal is 4.37:1, under the 4.5:1 that small
     * text needs, so a filled label is large and bold, where 3:1 is enough. Its teal as quiet text is under 4:1 on KS's
     * grounds, so a quiet pill is tonal instead: its own fill under a text color made for it, 7.5:1 or more in every look.
     */
    TextView pill(String label, boolean filled, Runnable action) {
        TextView pill = new TextView(context);
        pill.setText(label);
        theme.stylePill(pill, filled);
        if (filled) {
            theme.styleText(pill, 19, 700, "onPrimary");
            // A long label, such as logging in the recipe app in Slovenian, takes a second line rather than losing its end.
            pill.setMaxLines(2);
        } else {
            pill.setBackground(ripple(theme.color("primaryContainer"), 100));
            pill.setTextColor(theme.color("onPrimaryContainer"));
        }
        // KS's typeface at weight 600 can draw wider than Android measures it, and TextView cuts its text off at the edge it
        // measured, so a long label lost its last letter. A shadow that shows nothing moves that edge into the padding.
        pill.setShadowLayer(pill.getTextSize() / 2, 0, 0, Color.TRANSPARENT);
        onTap(pill, action);
        return pill;
    }

    /** The same with an icon before the label. */
    TextView pill(String label, String icon, boolean filled, Runnable action) {
        TextView pill = pill(label, filled, action);
        iconBefore(pill, icon, filled ? "onPrimary" : "onPrimaryContainer");
        return pill;
    }

    /** The icon before a pill's label, for one whose label changes. */
    void iconBefore(TextView pill, String icon, String role) {
        Drawable glyph = icon(icon, role);
        if (glyph != null) glyph.setBounds(0, 0, px(20), px(20));
        pill.setCompoundDrawablesRelative(glyph, null, null, null);
        pill.setCompoundDrawablePadding(px(8));
    }

    /** Moves a pill's icon after its label, for a button that leads onward. */
    void iconAfter(TextView pill) {
        pill.setCompoundDrawablesRelative(null, null, pill.getCompoundDrawablesRelative()[0], null);
    }

    /** A round icon button with a touch target of size dp. */
    ImageView iconButton(String icon, String description, String role, int size, Runnable action) {
        ImageView button = new ImageView(context) {
            /**
             * A finger held past the long-press moment. Android lets go of such a press without a click once the tooltip
             * has shown, so a slow press with wet or floury hands would only name the button. It acts here instead,
             * and then names itself. True always, so the release that follows takes no second step even when the
             * tooltip was still up from a press just before and did not show again.
             */
            @Override
            public boolean performLongClick(float x, float y) {
                guard(action);
                super.performLongClick(x, y);
                return true;
            }
        };
        button.setImageDrawable(icon(icon, role));
        button.setScaleType(ImageView.ScaleType.CENTER);
        button.setContentDescription(description);
        // An icon alone can leave a first-time cook guessing, so a long press names it.
        button.setTooltipText(description);
        button.setBackground(ripple(theme.color("surfaceContainerHigh"), 100));
        button.setLayoutParams(new LinearLayout.LayoutParams(px(size), px(size)));
        onTap(button, action);
        return button;
    }

    /**
     * A circle for a step's number, which grows into a pill for one of three digits. Its colors come with
     * {@link #stepNumber(TextView, boolean)}.
     */
    TextView stepNumber() {
        TextView circle = text("", 19, 700, "onSurface", 1);
        circle.setGravity(Gravity.CENTER);
        circle.setMinWidth(px(NUMBER_DP));
        circle.setPadding(px(6), 0, px(6), 0);
        circle.setIncludeFontPadding(false);
        // KS's typeface can draw wider than Android measures it, as on the pills, so a shadow that shows nothing keeps the
        // last digit from being cut off at the measured edge.
        circle.setShadowLayer(circle.getTextSize() / 2, 0, 0, Color.TRANSPARENT);
        return circle;
    }

    /**
     * Teal for the step at hand, found at a glance from across the kitchen, and grey for any other. White on KS's teal is
     * 4.37:1, enough for large bold digits only, so they are 19 sp at weight 700, as in the filled buttons.
     */
    void stepNumber(TextView circle, boolean atHand) {
        circle.setBackground(round(theme.color(atHand ? "primary" : "surfaceContainerHighest"), 100));
        circle.setTextColor(theme.color(atHand ? "onPrimary" : "onSurface"));
    }

    /** A step's own time, which its words do not name, as a chip that starts its timer. */
    TextView timerChip(StepText.Run timer, Runnable start) {
        TextView chip = text(timer.text, 16, 600, "onSurface", 1);
        chip.setBackground(ripple(theme.color("primaryContainer"), 100));
        chip.setPadding(px(14), px(8), px(14), px(8));
        chip.setMinHeight(px(40));
        chip.setGravity(Gravity.CENTER_VERTICAL);
        before(chip, "mdi:timer-outline", "onSurface", 6);
        onTap(chip, start);
        return chip;
    }

    /** A line for the note that the amounts in the words are for other servings than the cook chose, which is worth seeing from the stove. */
    TextView fixedNote() {
        TextView note = text("", 16, 400, "onSurfaceVariant", 2);
        note.setGravity(Gravity.CENTER_VERTICAL);
        before(note, "mdi:information-outline", "onSurfaceVariant", 8);
        note.setVisibility(View.GONE);
        return note;
    }

    /** Puts a small icon before a text. */
    private void before(TextView text, String name, String role, int gapDp) {
        Drawable icon = icon(name, role);
        if (icon == null) return;
        icon.setBounds(0, 0, px(20), px(20));
        text.setCompoundDrawablesRelative(icon, null, null, null);
        text.setCompoundDrawablePadding(px(gapDp));
    }

    /**
     * Runs action when a press lets go, or from a moment on while it is held, so nobody has to tap fast. Not at the touch
     * itself: a finger starting a drag on a plus or minus in a list only means to move the list.
     */
    void repeating(View view, Runnable action) {
        // TalkBack, Switch Access and a keyboard send a click, not a touch, so a click takes one step. A finger never
        // reaches this listener: the touch listener below takes every event, ACTION_UP included, and it must keep
        // returning true, or a tap would step twice.
        view.setOnClickListener(clicked -> guard(action));
        view.setClickable(true);
        final Handler handler = new Handler(Looper.getMainLooper());
        final boolean[] ran = new boolean[1];
        final Runnable[] again = new Runnable[1];
        again[0] = () -> guard(() -> {
            // A view taken away under the finger may never hear that the finger left.
            if (!view.isPressed() || !view.isAttachedToWindow()) return;
            ran[0] = true;
            // Held on purpose, so the list around it no longer takes this for a scroll.
            if (view.getParent() != null) view.getParent().requestDisallowInterceptTouchEvent(true);
            guard(action);
            handler.postDelayed(again[0], REPEAT_EVERY_MS);
        });
        view.setOnTouchListener((touched, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    ran[0] = false;
                    touched.setPressed(true);
                    handler.postDelayed(again[0], REPEAT_AFTER_MS);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (touched.isPressed() && !near(touched, event)) {
                        // A finger that slid off has changed its mind.
                        touched.setPressed(false);
                        handler.removeCallbacks(again[0]);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    boolean tap = touched.isPressed() && !ran[0];
                    touched.setPressed(false);
                    handler.removeCallbacks(again[0]);
                    if (tap) guard(action);
                    // True, so the click listener above does not run as well.
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    touched.setPressed(false);
                    handler.removeCallbacks(again[0]);
                    return true;
                default:
                    return true;
            }
        });
    }

    /**
     * Tells TalkBack that a line to tick off is ticked or not. Sighted cooks see the filled circle and the line through
     * the words, which a screen reader cannot read.
     */
    static void ticked(View view, boolean ticked) {
        view.setAccessibilityDelegate(ticked ? TICKED : UNTICKED);
    }

    /** A check box's state for a view that draws its own. It holds no view, so one of each serves them all. */
    private static final class Ticked extends View.AccessibilityDelegate {
        private final boolean ticked;

        Ticked(boolean ticked) {
            this.ticked = ticked;
        }

        @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(host, info);
            info.setClassName(CheckBox.class.getName());
            info.setCheckable(true);
            info.setChecked(ticked);
        }
    }

    private boolean near(View view, MotionEvent event) {
        int slide = px(SLIDE_DP);
        return event.getX() >= -slide && event.getX() <= view.getWidth() + slide && event.getY() >= -slide && event.getY() <= view.getHeight() + slide;
    }

    /** A background that ripples on touch, filled with color unless it is transparent. */
    Drawable ripple(int color, float radiusDp) {
        int on = theme.color("onSurface");
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        mask.setCornerRadius(px(radiusDp));
        GradientDrawable fill = null;
        if (color != Color.TRANSPARENT) {
            fill = new GradientDrawable();
            fill.setColor(color);
            fill.setCornerRadius(px(radiusDp));
        }
        return new RippleDrawable(ColorStateList.valueOf(Color.argb(31, Color.red(on), Color.green(on), Color.blue(on))), fill, mask);
    }

    /**
     * KS's text field, as its input decoration draws one: white in the light theme and its tonal fill in the dark one, with
     * a hairline in outlineVariant in both. The search field is no card, and this sets it apart from the rows around it.
     */
    Drawable field() {
        int on = theme.color("onSurface");
        GradientDrawable fill = round(theme.color(theme.isDark() ? "surfaceContainerHigh" : "surfaceContainerLowest"), theme.radiusControl());
        fill.setStroke(Math.max(1, px(1)), theme.color("outlineVariant"));
        GradientDrawable mask = round(Color.WHITE, theme.radiusControl());
        return new RippleDrawable(ColorStateList.valueOf(Color.argb(31, Color.red(on), Color.green(on), Color.blue(on))), fill, mask);
    }

    GradientDrawable round(int color, float radiusDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(px(radiusDp));
        return shape;
    }

    /** A view whose picture is clipped to rounded corners, with a quiet icon until the picture comes, or if none does. */
    ImageView picture(float radiusDp) {
        ImageView picture = new ImageView(context);
        picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Drawable fork = icon("mdi:silverware-fork-knife", "onSurfaceVariant");
        Drawable shape = round(theme.color("surfaceContainerHighest"), radiusDp);
        if (fork == null) {
            picture.setBackground(shape);
        } else {
            LayerDrawable layers = new LayerDrawable(new Drawable[] {shape, fork});
            layers.setLayerGravity(1, Gravity.CENTER);
            layers.setLayerSize(1, px(28), px(28));
            picture.setBackground(layers);
        }
        picture.setClipToOutline(true);
        return picture;
    }

    /** The WCAG 2 contrast ratio of two solid colors. */
    static double contrast(int one, int other) {
        double a = luminance(one);
        double b = luminance(other);
        return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
    }

    private static double luminance(int color) {
        return 0.2126 * channel(Color.red(color)) + 0.7152 * channel(Color.green(color)) + 0.0722 * channel(Color.blue(color));
    }

    private static double channel(int value) {
        double c = value / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    Drawable icon(String name, String role) {
        try {
            return theme.icon(name, role);
        } catch (LinkageError olderHost) {
            return null;
        }
    }

    LinearLayout.LayoutParams wide() {
        return new LinearLayout.LayoutParams(MATCH, WRAP);
    }

    LinearLayout.LayoutParams wide(int topDp) {
        LinearLayout.LayoutParams params = wide();
        params.topMargin = px(topDp);
        return params;
    }

    LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(WRAP, WRAP);
    }

    LinearLayout.LayoutParams after(int startDp) {
        LinearLayout.LayoutParams params = wrap();
        params.setMarginStart(px(startDp));
        return params;
    }

    LinearLayout.LayoutParams fill(float weight) {
        return new LinearLayout.LayoutParams(0, WRAP, weight);
    }
}

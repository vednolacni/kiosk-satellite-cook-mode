// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What the main view shows of the timers: a strip of running ones above the page, a sheet to start and change them, and
 * the card of a ringing one over everything. Each second only the numbers change, so nothing moves under a finger.
 */
final class TimerViews {
    private static final int[] PRESET_MINUTES = {1, 2, 3, 5, 8, 10, 15, 20, 30, 45, 60, 90};
    private static final int SHEET_WIDTH_DP = 560;
    /** The widest a name on the alarm gets before it takes another line. */
    private static final int ALARM_WORDS_DP = 480;
    /** Enough of another recipe's name to tell it apart, so the step and the clock beside it keep their room. */
    private static final int FROM_WIDTH_DP = 96;

    private final Parts parts;
    private final Ui.Actions actions;
    private final Runnable underFinger;
    private Strings strings;

    private final HorizontalScrollView strip;
    private final LinearLayout stripRow;
    private final List<TextView> stripTimes = new ArrayList<>();
    private String stripKey = "";

    private final FrameLayout sheet;
    private final LinearLayout sheetRows;
    private final List<TextView> sheetTimes = new ArrayList<>();
    private String sheetKey = "";

    private final FrameLayout alarm;
    private final TextView alarmLabels;
    private List<Timers.Timer> latest = new ArrayList<>();

    TimerViews(Parts parts, Ui.Actions actions, Strings strings, Runnable underFinger) {
        this.parts = parts;
        this.actions = actions;
        this.strings = strings;
        this.underFinger = underFinger;

        strip = new HorizontalScrollView(parts.context());
        strip.setHorizontalScrollBarEnabled(false);
        stripRow = parts.row();
        stripRow.setPadding(parts.px(16), parts.px(8), parts.px(16), parts.px(4));
        strip.addView(stripRow, new FrameLayout.LayoutParams(Parts.WRAP, Parts.WRAP));
        strip.setVisibility(View.GONE);

        // The sheet.
        sheet = new FrameLayout(parts.context());
        sheet.setBackgroundColor(Color.argb(140, 0, 0, 0));
        sheet.setVisibility(View.GONE);
        Parts.onTap(sheet, this::closeSheet);
        LinearLayout card = parts.column();
        card.setBackground(parts.theme().card());
        card.setPadding(parts.px(20), parts.px(14), parts.px(20), parts.px(20));
        card.setClickable(true);
        LinearLayout header = parts.row();
        header.addView(parts.text(strings.timers, 22, 700, "onSurface", 1), parts.fill(1));
        header.addView(parts.iconButton("mdi:close", strings.close, "onSurface", 48, this::closeSheet));
        card.addView(header, parts.wide());
        sheetRows = parts.column();
        card.addView(sheetRows, parts.wide());
        card.addView(parts.text(strings.newTimer, 16, 700, "onSurface", 1), parts.wide(18));
        FlowLayout presets = new FlowLayout(parts.context(), parts.px(8));
        for (int minutes : PRESET_MINUTES) presets.addView(preset(minutes));
        card.addView(presets, parts.wide(10));
        ScrollView scroll = new ScrollView(parts.context());
        scroll.addView(card, new ScrollView.LayoutParams(Parts.MATCH, Parts.WRAP));
        int widest = Math.min(parts.px(SHEET_WIDTH_DP), parts.context().getResources().getDisplayMetrics().widthPixels - parts.px(32));
        FrameLayout.LayoutParams scrollAt = new FrameLayout.LayoutParams(widest, Parts.WRAP, Gravity.CENTER);
        int margin = parts.px(16);
        scrollAt.setMargins(margin, margin, margin, margin);
        sheet.addView(scroll, scrollAt);

        // The alarm. A touch anywhere on it stops the sound, whatever a cook has on their hands.
        alarm = new FrameLayout(parts.context());
        alarm.setBackgroundColor(Color.argb(190, 0, 0, 0));
        alarm.setVisibility(View.GONE);
        Parts.onTap(alarm, actions::stopAlarm);
        LinearLayout ringing = parts.column();
        ringing.setBackground(parts.theme().card());
        ringing.setGravity(Gravity.CENTER_HORIZONTAL);
        ringing.setPadding(parts.px(32), parts.px(28), parts.px(32), parts.px(28));
        ImageView bell = new ImageView(parts.context());
        bell.setImageDrawable(parts.icon("mdi:bell-ring", "error"));
        ringing.addView(bell, new LinearLayout.LayoutParams(parts.px(56), parts.px(56)));
        // The words are as wide as they need, and the card grows with them. Told to be as wide as the card, they would have
        // only the buttons' width, which is too little for French, and a long name's second line would not show.
        TextView title = parts.text(strings.timeIsUp, 34, 700, "onSurface", 2);
        title.setGravity(Gravity.CENTER);
        ringing.addView(title, below(10));
        alarmLabels = parts.text("", 20, 400, "onSurfaceVariant", 4);
        alarmLabels.setGravity(Gravity.CENTER);
        alarmLabels.setMaxWidth(parts.px(ALARM_WORDS_DP));
        ringing.addView(alarmLabels, below(6));
        LinearLayout buttons = parts.row();
        TextView more = parts.pill("+" + strings.duration(1), false, this::oneMoreMinute);
        more.setMinHeight(parts.px(72));
        buttons.addView(more, parts.wrap());
        TextView stop = parts.pill(strings.stop, "mdi:bell-off", true, actions::stopAlarm);
        parts.theme().styleText(stop, 22, 700, "onPrimary");
        stop.setMinHeight(parts.px(72));
        stop.setMinWidth(parts.px(180));
        buttons.addView(stop, parts.after(12));
        ringing.addView(buttons, below(22));
        FrameLayout.LayoutParams ringingAt = new FrameLayout.LayoutParams(Parts.WRAP, Parts.WRAP, Gravity.CENTER);
        ringingAt.setMargins(margin, margin, margin, margin);
        alarm.addView(ringing, ringingAt);
    }

    View strip() {
        return strip;
    }

    View sheet() {
        return sheet;
    }

    View alarm() {
        return alarm;
    }

    void openSheet() {
        sheet.setVisibility(View.VISIBLE);
        underFinger.run();
    }

    private void closeSheet() {
        sheet.setVisibility(View.GONE);
        underFinger.run();
    }

    /** Show the timers as they stand now. Runs each second while any exists. */
    void show(List<Timers.Timer> timers) {
        latest = timers;
        boolean stripWas = strip.getVisibility() == View.VISIBLE;
        boolean alarmWas = alarm.getVisibility() == View.VISIBLE;
        showStrip(timers);
        boolean rowsMoved = showSheet(timers);
        showAlarm(timers);
        // An alarm that comes up starts no wait of its own. It takes the first touch, wherever it lands, once a wait already running has ended.
        if (alarm.getVisibility() == View.VISIBLE) return;
        boolean stripMoved = stripWas != (strip.getVisibility() == View.VISIBLE);
        if (alarmWas || stripMoved || (rowsMoved && sheet.getVisibility() == View.VISIBLE)) underFinger.run();
    }

    // The strip.

    private void showStrip(List<Timers.Timer> timers) {
        strip.setVisibility(timers.isEmpty() ? View.GONE : View.VISIBLE);
        String key = key(timers);
        if (!key.equals(stripKey)) {
            stripKey = key;
            stripRow.removeAllViews();
            stripTimes.clear();
            for (int i = 0; i < timers.size(); i++) {
                Timers.Timer timer = timers.get(i);
                LinearLayout pill = parts.row();
                boolean rings = timer.state == Timers.State.RINGING;
                pill.setBackground(parts.ripple(parts.theme().color(rings ? "surfaceContainerHighest" : "surfaceContainerHigh"), 100));
                pill.setPadding(parts.px(14), parts.px(6), parts.px(14), parts.px(6));
                pill.setMinimumHeight(parts.px(44));
                if (!timer.from.isEmpty()) {
                    // The recipe is cut short before the step is, and the clock never.
                    TextView from = parts.text(timer.from, 14, 700, "onSurfaceVariant", 1);
                    from.setMaxWidth(parts.px(FROM_WIDTH_DP));
                    pill.addView(from, parts.wrap());
                }
                TextView label = parts.text(timer.label, 14, 500, "onSurfaceVariant", 1);
                label.setMaxWidth(parts.px(200));
                pill.addView(label, timer.from.isEmpty() ? parts.wrap() : parts.after(6));
                boolean paused = timer.state == Timers.State.PAUSED;
                // Read from the stove, so large. At this size a ringing time in error is large text and passes 3:1.
                TextView time = parts.text("", 28, 700, rings ? "error" : paused ? "onSurfaceVariant" : "onSurface", 1);
                time.setFontFeatureSettings("tnum");
                if (paused) {
                    // A dimmer time alone looked running from across the kitchen, and a cook who thinks it runs gets no ring.
                    Drawable mark = parts.icon("mdi:pause", "onSurfaceVariant");
                    if (mark != null) mark.setBounds(0, 0, parts.px(18), parts.px(18));
                    time.setCompoundDrawablesRelative(mark, null, null, null);
                    time.setCompoundDrawablePadding(parts.px(4));
                }
                pill.addView(time, parts.after(10));
                Parts.onTap(pill, this::openSheet);
                stripRow.addView(pill, i == 0 ? parts.wrap() : parts.after(8));
                stripTimes.add(time);
            }
        }
        tick(stripTimes, timers);
    }

    // The sheet.

    /** In the order they started, which time left does not change, so a second press lands on the same timer. True if rows moved. */
    private boolean showSheet(List<Timers.Timer> timers) {
        List<Timers.Timer> rows = new ArrayList<>(timers);
        Collections.sort(rows, (a, b) -> Integer.compare(a.id, b.id));
        String key = key(rows);
        boolean changed = !key.equals(sheetKey);
        if (changed) {
            sheetKey = key;
            sheetRows.removeAllViews();
            sheetTimes.clear();
            for (Timers.Timer timer : rows) sheetRows.addView(sheetRow(timer), parts.wide(10));
        }
        tick(sheetTimes, rows);
        return changed;
    }

    private View sheetRow(Timers.Timer timer) {
        LinearLayout row = parts.row();
        LinearLayout words = parts.column();
        // Another recipe's timer says which on a line of its own, so its step keeps both of its lines.
        if (!timer.from.isEmpty()) words.addView(parts.text(timer.from, 14, 700, "onSurfaceVariant", 1), parts.wide());
        words.addView(parts.text(timer.label, 14, 500, "onSurfaceVariant", 2), parts.wide());
        boolean paused = timer.state == Timers.State.PAUSED;
        TextView time = parts.text("", 30, 700, paused ? "onSurfaceVariant" : "onSurface", 1);
        time.setFontFeatureSettings("tnum");
        words.addView(time, parts.wide());
        // The play button names what it does, not what the timer is doing, so the state is said in words too.
        if (paused) words.addView(parts.text(strings.paused, 13, 500, "onSurfaceVariant", 1), parts.wide());
        row.addView(words, parts.fill(1));
        if (timer.state != Timers.State.RINGING) {
            row.addView(change("−", -60, timer.id), parts.wrap());
            row.addView(change("+", 60, timer.id), parts.after(8));
            row.addView(parts.iconButton(paused ? "mdi:play" : "mdi:pause", paused ? strings.resume : strings.pause, "onSurface", 48, () -> {
                if (paused) actions.resumeTimer(timer.id);
                else actions.pauseTimer(timer.id);
            }), gap(8));
        }
        // Deleting a timer cannot be undone, so it sits further off than the rest, with its own glyph rather than the
        // sheet's close: a wet finger meant for pause should not drop a long braise.
        row.addView(parts.iconButton("mdi:delete-outline", strings.cancel, "error", 48, () -> actions.cancelTimer(timer.id)), gap(16));
        sheetTimes.add(time);
        return row;
    }

    /**
     * The round button that takes a minute off or adds one. The clock beside it shows that these are minutes, and "+1 min"
     * would not fit the circle, so only a screen reader hears the unit.
     */
    private TextView change(String sign, int seconds, int id) {
        TextView button = parts.text(sign + "1", 16, 700, "onSurface", 1);
        button.setContentDescription(sign + strings.duration(1));
        button.setGravity(Gravity.CENTER);
        button.setBackground(parts.ripple(parts.theme().color("surfaceContainerHighest"), 100));
        button.setMinWidth(parts.px(48));
        button.setMinHeight(parts.px(48));
        parts.repeating(button, () -> actions.addToTimer(id, seconds));
        return button;
    }

    private TextView preset(int minutes) {
        TextView chip = parts.text(strings.duration(minutes), 16, 600, "onSurface", 1);
        chip.setGravity(Gravity.CENTER);
        chip.setBackground(parts.ripple(parts.theme().color("surfaceContainerHighest"), 100));
        chip.setPadding(parts.px(16), parts.px(10), parts.px(16), parts.px(10));
        chip.setMinHeight(parts.px(48));
        chip.setMinWidth(parts.px(84));
        Parts.onTap(chip, () -> {
            actions.startTimer(strings.duration(minutes), minutes * 60);
            closeSheet();
        });
        return chip;
    }

    // The alarm.

    private void showAlarm(List<Timers.Timer> timers) {
        StringBuilder labels = new StringBuilder();
        for (Timers.Timer timer : timers) {
            if (timer.state != Timers.State.RINGING) continue;
            if (labels.length() > 0) labels.append('\n');
            labels.append(timer.shown());
        }
        alarm.setVisibility(labels.length() > 0 ? View.VISIBLE : View.GONE);
        alarmLabels.setText(labels);
    }

    private void oneMoreMinute() {
        for (Timers.Timer timer : latest) if (timer.state == Timers.State.RINGING) actions.addToTimer(timer.id, 60);
    }

    // Shared.

    /** The timers in order with their states and whose they are, which opening another recipe changes. The numbers change without it. */
    private static String key(List<Timers.Timer> timers) {
        StringBuilder key = new StringBuilder();
        for (Timers.Timer timer : timers) key.append(timer.id).append(timer.state.ordinal()).append(timer.from).append(',');
        return key.toString();
    }

    private static void tick(List<TextView> times, List<Timers.Timer> timers) {
        for (int i = 0; i < times.size() && i < timers.size(); i++) {
            times.get(i).setText(timers.get(i).state == Timers.State.RINGING ? "0:00" : Durations.clock(timers.get(i).left));
        }
    }

    /** As large as it needs, topDp below the one before it. */
    private LinearLayout.LayoutParams below(int topDp) {
        LinearLayout.LayoutParams at = parts.wrap();
        at.topMargin = parts.px(topDp);
        return at;
    }

    /** A 48 dp button startDp after the one before it. */
    private LinearLayout.LayoutParams gap(int startDp) {
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(parts.px(48), parts.px(48));
        at.setMarginStart(parts.px(startDp));
        return at;
    }
}

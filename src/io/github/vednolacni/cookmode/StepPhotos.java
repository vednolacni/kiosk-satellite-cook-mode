// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * A step's words with its own photos: beside the words where the room is wide and under them where it is tall, as
 * PhotoGrid has it. Every photo is shown whole, since what a crop would lose may be what the step is about, and several
 * share the room in a grid. There is nothing to tap: a floury hand has the swipes and Next, which work over a photo too.
 * A page with no photo is the words alone, in all the room, as it was before steps had photos.
 */
final class StepPhotos extends ViewGroup {
    /** No page shows more photos than this. More would each be too small to tell anything from the stove. */
    static final int MOST = 6;
    private static final int BESIDE_GAP_DP = 24;
    private static final int UNDER_GAP_DP = 12;
    private static final int BETWEEN_DP = 8;

    private final Parts parts;
    private final Images images;
    private final Function<String, Map<String, String>> headers;
    private final View words;
    private final List<ImageView> photos = new ArrayList<>();
    private List<String> shown = Collections.emptyList();
    /** Where the words go, as left, top, right and bottom, from the last measuring. */
    private int[] wordsAt = {0, 0, 0, 0};
    /** Where each photo goes, likewise. */
    private final int[][] at = new int[MOST][];
    /** How wide each photo has to be read for its room. */
    private final int[] wanted = new int[MOST];
    /** How wide each photo was last asked for, or 0 for one not asked for yet. */
    private final int[] asked = new int[MOST];
    private boolean asking;

    /** words is the view with the step's words, which this lays out with the photos. */
    StepPhotos(Parts parts, Images images, Function<String, Map<String, String>> headers, View words) {
        super(parts.context());
        this.parts = parts;
        this.images = images;
        this.headers = headers;
        this.words = words;
        addView(words, new LayoutParams(Parts.MATCH, Parts.MATCH));
    }

    /** Show the photos at these addresses, the first few of them when there are more than a page can show. */
    void show(List<String> addresses) {
        List<String> next = addresses.size() > MOST ? addresses.subList(0, MOST) : addresses;
        if (next.equals(shown)) return;
        shown = new ArrayList<>(next);
        while (photos.size() > shown.size()) removeView(photos.remove(photos.size() - 1));
        while (photos.size() < shown.size()) {
            ImageView photo = parts.picture(parts.theme().radiusRow());
            // Nothing to do with one, and no words to say what it shows.
            photo.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            photos.add(photo);
            addView(photo, new LayoutParams(Parts.WRAP, Parts.WRAP));
        }
        for (int i = 0; i < photos.size(); i++) {
            // The last page's photo goes at once, and is not put back when it comes late.
            images.load(photos.get(i), null, headers, 0);
            asked[i] = 0;
        }
        requestLayout();
    }

    boolean hasPhotos() {
        return !shown.isEmpty();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int height = MeasureSpec.getSize(heightSpec);
        setMeasuredDimension(width, height);
        boolean worded = words.getVisibility() != GONE;
        boolean fromRight = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        int count = photos.size();
        int[] text = {0, 0, width, height};
        int[] room = {0, 0, width, height};
        if (worded && count > 0) {
            int besideGap = parts.px(BESIDE_GAP_DP);
            int underGap = parts.px(UNDER_GAP_DP);
            if (PhotoGrid.beside(width, height, besideGap, underGap)) {
                int photoWidth = PhotoGrid.besideWidth(width, besideGap);
                int textWidth = Math.max(0, width - besideGap - photoWidth);
                text = fromRight ? new int[] {width - textWidth, 0, width, height} : new int[] {0, 0, textWidth, height};
                room = fromRight ? new int[] {0, 0, photoWidth, height} : new int[] {width - photoWidth, 0, width, height};
            } else {
                int photoHeight = PhotoGrid.underHeight(height, underGap);
                text = new int[] {0, 0, width, Math.max(0, height - underGap - photoHeight)};
                room = new int[] {0, height - photoHeight, width, height};
            }
        }
        wordsAt = text;
        if (worded) words.measure(exactly(text[2] - text[0]), exactly(text[3] - text[1]));
        int roomWidth = room[2] - room[0];
        int roomHeight = room[3] - room[1];
        int gap = parts.px(BETWEEN_DP);
        int columns = PhotoGrid.columns(count, roomWidth, roomHeight, gap);
        for (int i = 0; i < count; i++) {
            int[] cell = PhotoGrid.cell(i, count, columns, roomWidth, roomHeight, gap);
            // As wide as its room, or as a wide photo would be in a low one. Read larger, it would only take memory.
            wanted[i] = Math.min(cell[2] - cell[0], (cell[3] - cell[1]) * 2);
            // Until it comes, and if it never does, the photo's whole room shows the sign that a picture belongs there.
            Drawable picture = photos.get(i).getDrawable();
            int[] fitted = picture == null ? cell : PhotoGrid.fit(cell, picture.getIntrinsicWidth(), picture.getIntrinsicHeight());
            // Where reading goes from right to left, the first photo is the one on the right.
            if (fromRight) fitted = PhotoGrid.mirrored(fitted, roomWidth);
            at[i] = new int[] {room[0] + fitted[0], room[1] + fitted[1], room[0] + fitted[2], room[1] + fitted[3]};
            photos.get(i).measure(exactly(fitted[2] - fitted[0]), exactly(fitted[3] - fitted[1]));
        }
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        if (words.getVisibility() != GONE) words.layout(wordsAt[0], wordsAt[1], wordsAt[2], wordsAt[3]);
        boolean wants = false;
        for (int i = 0; i < photos.size(); i++) {
            if (at[i] == null) continue;
            photos.get(i).layout(at[i][0], at[i][1], at[i][2], at[i][3]);
            wants |= missing(i);
        }
        if (wants && !asking) {
            asking = true;
            // Not from within the layout: a picture that is here already goes into its view at once, which asks for another.
            post(() -> Parts.guard(this::ask));
        }
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        // What was posted may never run now. The next layout posts it again.
        asking = false;
    }

    /** Whether a photo is not asked for yet, or was asked for much smaller than its room is now. */
    private boolean missing(int index) {
        return wanted[index] > 0 && (asked[index] == 0 || wanted[index] > asked[index] * 5 / 4);
    }

    private void ask() {
        asking = false;
        // The page may have gone since this was posted, and the panel with it, which let its pictures go from memory.
        // Nothing shows a photo then, and asking would bring them back. A page that is shown again is laid out again.
        if (!isAttachedToWindow()) return;
        boolean first = true;
        for (int i = 0; i < photos.size(); i++) {
            if (!missing(i)) continue;
            if (first) images.newest();
            first = false;
            asked[i] = wanted[i];
            ImageView photo = photos.get(i);
            // Read larger for a room that grew, such as when the ingredients close. The smaller one stays until then.
            Drawable smaller = photo.getDrawable();
            images.load(photo, shown.get(i), headers, wanted[i]);
            if (smaller != null && photo.getDrawable() == null) photo.setImageDrawable(smaller);
        }
    }

    private static int exactly(int size) {
        return MeasureSpec.makeMeasureSpec(Math.max(0, size), MeasureSpec.EXACTLY);
    }
}

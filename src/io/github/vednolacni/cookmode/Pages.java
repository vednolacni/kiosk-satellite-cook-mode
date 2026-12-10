// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The cooking view's pages: one per step, except that a long step becomes one page per paragraph. Recipes imported
 * from the web often hold the whole method in a single step, which is useless at two metres. The decision to split is
 * made once at the recipe's own servings, and splitting itself looks only at paragraph and line breaks, which do not
 * depend on the servings, so the pages stay the same when they change. A step's own pictures go to the page whose
 * words they stand among, and they never change how a step is split.
 */
final class Pages {
    /** Shorter steps stay whole, whatever their paragraphs. */
    static final int LONG_STEP = 280;

    /** One page: part of step number step, counted from 0. */
    static final class Page {
        final int step;
        final int part;
        final int parts;
        /** The step's pictures that go with this page's words, as addresses. Mostly none. */
        final List<String> pictures;

        Page(int step, int part, int parts) {
            this(step, part, parts, Collections.<String>emptyList());
        }

        Page(int step, int part, int parts, List<String> pictures) {
            this.step = step;
            this.part = part;
            this.parts = parts;
            this.pictures = Collections.unmodifiableList(new ArrayList<>(pictures));
        }
    }

    private Pages() {}

    static List<Page> of(Recipe recipe, boolean split) {
        List<Page> pages = new ArrayList<>();
        for (int step = 0; step < recipe.steps.size(); step++) {
            Recipe.Step one = recipe.steps.get(step);
            String marked = Instructions.marked(one, 1, false);
            String plain = PlainText.withoutPictures(marked);
            List<String> parts = split ? parts(plain) : Collections.singletonList(plain);
            List<List<String>> pictures = pictures(marked, parts, one.pictures);
            for (int part = 0; part < parts.size(); part++) pages.add(new Page(step, part, parts.size(), pictures.get(part)));
        }
        return pages;
    }

    /**
     * Which part shows which of a step's pictures: marked is the step's text with a Recipe.PICTURE where each one
     * stood, and parts are its words as the pages have them. A mark among words goes with those words. A mark on a
     * line of its own goes with the words before it, as a photo of what was just done, or with the first words when
     * none come before. Marks and parts are matched by counting letters, which no cutting into parts changes.
     */
    static List<List<String>> pictures(String marked, List<String> parts, List<String> addresses) {
        List<List<String>> byPart = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) byPart.add(new ArrayList<String>());
        if (parts.isEmpty() || addresses.isEmpty() || marked.indexOf(Recipe.PICTURE) < 0) return byPart;
        // The number of the last letter in each part, counted through all of them.
        int[] ends = new int[parts.size()];
        int counted = 0;
        for (int i = 0; i < ends.length; i++) {
            counted += letters(parts.get(i));
            ends[i] = counted;
        }
        int before = 0;
        int next = 0;
        for (String line : marked.split("\\n", -1)) {
            int own = letters(line);
            int marks = 0;
            for (int i = 0; i < line.length(); i++) if (line.charAt(i) == Recipe.PICTURE) marks++;
            // Among words, the part with the line's first letter. Alone, the part with the last letter before the line.
            int part = marks == 0 ? 0 : part(ends, own > 0 ? before + 1 : before);
            for (int i = 0; i < marks; i++, next++) if (next < addresses.size()) byPart.get(part).add(addresses.get(next));
            before += own;
        }
        return byPart;
    }

    /** The part that holds the letter of this number, counted from 1. What comes before every letter is with the first part. */
    private static int part(int[] ends, int letter) {
        for (int i = 0; i < ends.length; i++) if (letter <= ends[i]) return i;
        return ends.length - 1;
    }

    /** What is left of a text whichever way it is trimmed and cut: all but the marks, spaces, line breaks and other control characters. */
    private static int letters(String text) {
        int letters = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c > ' ' && c != Recipe.PICTURE) letters++;
        }
        return letters;
    }

    /** The text of one page for these servings. */
    static String text(Recipe recipe, Page page, double factor, boolean decimalComma) {
        String whole = Instructions.render(recipe.steps.get(page.step), factor, decimalComma);
        if (page.parts <= 1) return whole;
        List<String> parts = cut(whole);
        return page.part < parts.size() ? parts.get(page.part) : whole;
    }

    /** A step's text cut at paragraphs, or at lines when it has none, or whole when it is short. */
    static List<String> parts(String text) {
        return text.length() < LONG_STEP ? Collections.singletonList(text) : cut(text);
    }

    private static List<String> cut(String text) {
        List<String> parts = pieces(text.split("\\n\\s*\\n"));
        if (parts.size() < 2) parts = pieces(text.split("\\n"));
        return parts.size() < 2 ? Collections.singletonList(text) : parts;
    }

    private static List<String> pieces(String[] raw) {
        List<String> pieces = new ArrayList<>();
        for (String piece : raw) {
            String trimmed = piece.trim();
            if (!trimmed.isEmpty()) pieces.add(trimmed);
        }
        return pieces;
    }
}

// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import java.util.*;

/** Json, Amounts, Durations, PlainText and the rest of the pure helpers every other part relies on. */
public final class TextTest {
    public static void main(String[] args) {
        json();
        amounts();
        durations();
        frenchDurations();
        germanDurations();
        spokenDurations();
        plainText();
        stepText();
        hints();
        frenchHints();
        settings();
        pictures();
        stepPictures();
        exif();
        System.out.println("TextTest passed");
    }

    /**
     * A step's own pictures: marked where they stood, taken out of what is read, given to the page whose words they stand
     * among, and laid out whole in the room they have.
     */
    static void stepPictures() {
        String mark = String.valueOf(Recipe.PICTURE);
        String tag = "<img src=\"/api/media/recipes/5d4e3f2a-1b0c-4d9e-8f7a-6b5c4d3e2f1a/assets/testo.jpg\" height=\"100%\" width=\"100%\"/>";
        // The words are what they were when a picture in them was only markup to take out.
        for (String written : new String[] {"Popeci meso.@", "Popeci meso. @", "Popeci meso.\n\n@\n\nDodaj čebulo.", "@\nPopeci meso.", "Popeci @ meso.",
            "- prvo @\n- drugo", "@", "Popeci meso.\n@\nDodaj čebulo.", "@@\n\n**Popeci** meso.@", "# Testo\n\n@\n\n\n\nZamesi."}) {
            String before = PlainText.fromMarkdown(written.replace("@", tag));
            String after = PlainText.withoutPictures(PlainText.fromMarkdown(written.replace("@", mark)));
            assert before.equals(after) && after.indexOf(Recipe.PICTURE) < 0 : written + " -> " + after;
        }
        assert "".equals(PlainText.withoutPictures(null)) && "a  b".equals(PlainText.withoutPictures("a  b")) && "a b".equals(PlainText.withoutPictures("a " + mark + " b"));

        // Among words a picture goes with those words. On a line of its own it goes with the words before it.
        List<String> two = Arrays.asList("a", "b");
        List<String> none = Collections.emptyList();
        List<String> parts = Arrays.asList("Prvi odstavek.", "Drugi odstavek.", "Tretji odstavek.");
        assert Pages.pictures("Prvi odstavek." + mark + "\n\nDrugi odstavek.\n\n" + mark + "\n\nTretji odstavek.", parts, two)
            .equals(Arrays.asList(Collections.singletonList("a"), Collections.singletonList("b"), none));
        assert Pages.pictures("Prvi odstavek.\n\n" + mark + " Drugi odstavek.\n\nTretji " + mark + " odstavek.", parts, two)
            .equals(Arrays.asList(none, Collections.singletonList("a"), Collections.singletonList("b")));
        // Before all the words it goes with the first of them, and after all of them with the last.
        assert Pages.pictures(mark + "\n\nPrvi odstavek.\n\nDrugi odstavek.\n\nTretji odstavek.\n" + mark, parts, two)
            .equals(Arrays.asList(Collections.singletonList("a"), none, Collections.singletonList("b")));
        // A step that is not split has them all, and so has one that is only its pictures.
        assert Pages.pictures("Prvi." + mark + "\n\n" + mark, Collections.singletonList("Prvi."), two).equals(Collections.singletonList(two));
        assert Pages.pictures(mark + "\n\n" + mark, Collections.singletonList(""), two).equals(Collections.singletonList(two));
        // Only what has both a mark and an address.
        assert Pages.pictures("Prvi." + mark + mark + mark, Collections.singletonList("Prvi."), two).equals(Collections.singletonList(two));
        assert Pages.pictures("Prvi." + mark, Collections.singletonList("Prvi."), two).equals(Collections.singletonList(Collections.singletonList("a")));
        assert Pages.pictures("Prvi.", Collections.singletonList("Prvi."), two).equals(Collections.singletonList(none));

        // Through a recipe: the pages are cut as they were without pictures, and each has its own.
        String paragraph = "Stir the pot slowly and keep the heat low, so that nothing sticks to the bottom of the pan at all.";
        String written = paragraph + " One." + mark + "\n\n" + paragraph + " Two.\n\n" + mark + "\n\n" + paragraph + " Three.";
        List<Recipe.Ingredient> nothing = Collections.emptyList();
        Recipe.Step step = new Recipe.Step("", written, Recipe.Format.MARKDOWN, nothing, 0, two);
        Recipe.Step bare = new Recipe.Step("", written.replace(mark, ""), Recipe.Format.MARKDOWN, nothing, 0);
        Recipe.Step shown = new Recipe.Step("", mark, Recipe.Format.MARKDOWN, nothing, 0, Collections.singletonList("c"));
        Recipe recipe = new Recipe("1", "R", "", "", 4, "", 0, 0, "", "", Arrays.asList(step, shown));
        Recipe without = new Recipe("1", "R", "", "", 4, "", 0, 0, "", "", Arrays.asList(bare, plain("", 0)));
        assert step.pictures.equals(two) && bare.pictures.isEmpty();
        assert Instructions.render(step, 1, false).equals(Instructions.render(bare, 1, false)) && Instructions.marked(step, 1, false).indexOf(Recipe.PICTURE) > 0;
        assert !Instructions.hasFixedNumbers(step) && "".equals(Instructions.render(shown, 1, false));
        List<Pages.Page> pages = Pages.of(recipe, true);
        assert pages.size() == 4 && Pages.of(without, true).size() == 4 : pages.size();
        for (int i = 0; i < pages.size(); i++) {
            String words = Pages.text(recipe, pages.get(i), 2, true);
            assert words.equals(Pages.texts(recipe, pages, 2, true).get(i)) : "The page with every step says the same";
            assert words.equals(Pages.text(without, Pages.of(without, true).get(i), 2, true)) && words.indexOf(Recipe.PICTURE) < 0 : words;
        }
        // A short step has all its paragraphs on one page.
        Recipe brief = new Recipe("1", "R", "", "", 4, "", 0, 0, "", "", Arrays.asList(plain("Mix it.\n\nLet it rest.", 0), plain("Bake.", 0)));
        assert Pages.texts(brief, Pages.of(brief, true), 1, false).equals(Arrays.asList("Mix it.\n\nLet it rest.", "Bake."));
        assert pages.get(0).pictures.equals(Collections.singletonList("a")) && pages.get(1).pictures.equals(Collections.singletonList("b"))
            && pages.get(2).pictures.isEmpty() && pages.get(3).pictures.equals(Collections.singletonList("c"));
        List<Pages.Page> whole = Pages.of(recipe, false);
        assert whole.size() == 2 && whole.get(0).pictures.equals(two) && whole.get(1).pictures.equals(Collections.singletonList("c"));
        assert new Pages.Page(0, 0, 1).pictures.isEmpty();
        // No hint and no timer is read out of a mark.
        assert Hints.of(recipe, Strings.ENGLISH).size() == Hints.of(without, Strings.ENGLISH).size();

        // Beside the words on a tablet lying down, also with the ingredients open, and under them on one standing up.
        assert PhotoGrid.beside(1168, 516, 24, 12) && PhotoGrid.beside(796, 516, 24, 12) && !PhotoGrid.beside(688, 950, 24, 12) && !PhotoGrid.beside(700, 650, 24, 12);
        assert PhotoGrid.besideWidth(1168, 24) == 520 && PhotoGrid.underHeight(950, 12) == 469 && PhotoGrid.besideWidth(10, 24) == 0;
        // One photo has the room. Two stand side by side in a wide room and one over the other in a tall one.
        assert PhotoGrid.columns(1, 520, 516, 8) == 1 && PhotoGrid.columns(2, 1000, 400, 8) == 2 && PhotoGrid.columns(2, 400, 1000, 8) == 1;
        assert PhotoGrid.columns(4, 800, 600, 8) == 2 && PhotoGrid.columns(6, 1200, 500, 8) == 3 && PhotoGrid.columns(0, 800, 600, 8) == 1;
        assert Arrays.equals(PhotoGrid.cell(0, 1, 1, 520, 516, 8), new int[] {0, 0, 520, 516});
        assert Arrays.equals(PhotoGrid.cell(1, 2, 2, 1000, 400, 8), new int[] {504, 0, 1000, 400});
        // Three in two columns: the last stands in the middle of its row.
        assert Arrays.equals(PhotoGrid.cell(2, 3, 2, 1000, 408, 8), new int[] {252, 208, 748, 408});
        // Whole, as large as the room lets it, in the middle: a lying photo, a standing one, and one not here yet.
        assert Arrays.equals(PhotoGrid.fit(new int[] {0, 0, 520, 516}, 4000, 3000), new int[] {0, 63, 520, 453});
        assert Arrays.equals(PhotoGrid.fit(new int[] {100, 0, 620, 516}, 3000, 4000), new int[] {166, 0, 553, 516});
        assert Arrays.equals(PhotoGrid.fit(new int[] {0, 0, 520, 516}, 0, 0), new int[] {0, 0, 520, 516});
        int[] sliver = PhotoGrid.fit(new int[] {0, 0, 520, 516}, 10000, 1);
        assert sliver[2] - sliver[0] == 520 && sliver[3] - sliver[1] == 1;
        // Among all the steps photos start where the words do: one that is wide, one not here yet, and a standing one beside a lying one.
        assert places(new int[][] {{640, 400}}, 1, 665, 280).equals("0,0,448,280");
        assert places(new int[][] {{0, 0}}, 1, 665, 280).equals("0,0,373,280");
        assert places(new int[][] {{3000, 4000}, {4000, 3000}}, 2, 665, 280).equals("0,0,210,280 220,0,593,280");
        // Two too wide for the room together are lower, and the row under a low one comes up to it.
        assert places(new int[][] {{4000, 3000}, {4000, 3000}}, 2, 400, 280).equals("0,0,195,146 205,0,400,146");
        assert places(new int[][] {{1600, 400}, {1600, 400}, {0, 0}}, 2, 410, 310).equals("0,0,200,50 210,0,410,50 0,60,200,210");
        assert places(new int[][] {{10000, 1}}, 1, 500, 210).equals("0,0,500,1") && places(new int[0][], 1, 500, 210).isEmpty();
        // Where reading goes from right to left, the first of two in a row stands where the second did, and one in the middle stays there.
        assert Arrays.equals(PhotoGrid.mirrored(PhotoGrid.cell(0, 2, 2, 1000, 400, 8), 1000), PhotoGrid.cell(1, 2, 2, 1000, 400, 8));
        assert Arrays.equals(PhotoGrid.mirrored(PhotoGrid.cell(1, 2, 2, 1000, 400, 8), 1000), PhotoGrid.cell(0, 2, 2, 1000, 400, 8));
        assert Arrays.equals(PhotoGrid.mirrored(new int[] {252, 208, 748, 408}, 1000), new int[] {252, 208, 748, 408});
    }

    /** The way up a photo was taken, as a phone writes it into the file. */
    static void exif() {
        for (int orientation = 1; orientation <= 8; orientation++) {
            assert Exif.orientation(jpeg(orientation, true, false, 3)) == orientation && Exif.orientation(jpeg(orientation, false, true, 3)) == orientation : orientation;
        }
        // Nonsense is no orientation, and neither is a number of another kind.
        assert Exif.orientation(jpeg(0, true, false, 3)) == 1 && Exif.orientation(jpeg(9, false, false, 3)) == 1 && Exif.orientation(jpeg(6, true, false, 4)) == 1;
        // No Exif data, another kind of picture, nothing at all.
        byte[] plain = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 4, 'J', 'F', (byte) 0xFF, (byte) 0xDA, 0, 2, 1, 2, 3};
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0, 0, 0, 13};
        assert Exif.orientation(plain) == 1 && Exif.orientation(png) == 1 && Exif.orientation(null) == 1 && Exif.orientation(new byte[0]) == 1;
        // A file cut short anywhere, or with any byte wrong, is read without harm.
        byte[] whole = jpeg(6, false, true, 3);
        for (int length = 0; length < whole.length; length++) {
            int cut = Exif.orientation(Arrays.copyOf(whole, length));
            assert cut == 1 || cut == 6 : length;
        }
        for (int at = 0; at < whole.length; at++) {
            for (int value : new int[] {0, 1, 0x7F, 0xE1, 0xFF}) {
                byte[] wrong = whole.clone();
                wrong[at] = (byte) value;
                int read = Exif.orientation(wrong);
                assert read >= 1 && read <= 8 : at;
            }
        }
    }

    /**
     * The start of a JPEG whose Exif data names an orientation as a number of the given TIFF type, in either byte order,
     * after a JFIF segment and an XMP one under the same marker when padded.
     */
    static byte[] jpeg(int orientation, boolean little, boolean padded, int type) {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        out.write(0xFF);
        out.write(0xD8);
        if (padded) {
            byte[] jfif = {(byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F', 0, 1, 1, 0, 0, 1, 0, 1, 0, 0};
            out.write(jfif, 0, jfif.length);
            byte[] xmp = "http://ns.adobe.com/xap/1.0/\0<x/>".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
            out.write(0xFF);
            out.write(0xFF);
            out.write(0xE1);
            out.write((xmp.length + 2) >> 8);
            out.write((xmp.length + 2) & 0xFF);
            out.write(xmp, 0, xmp.length);
        }
        java.io.ByteArrayOutputStream tiff = new java.io.ByteArrayOutputStream();
        tiff.write(little ? 'I' : 'M');
        tiff.write(little ? 'I' : 'M');
        number(tiff, 42, 2, little);
        number(tiff, 8, 4, little);
        // Two entries: the picture's width, then the way up it is.
        number(tiff, 2, 2, little);
        number(tiff, 0x0100, 2, little);
        number(tiff, 4, 2, little);
        number(tiff, 1, 4, little);
        number(tiff, 4000, 4, little);
        number(tiff, 0x0112, 2, little);
        number(tiff, type, 2, little);
        number(tiff, 1, 4, little);
        number(tiff, orientation, 2, little);
        number(tiff, 0, 2, little);
        number(tiff, 0, 4, little);
        byte[] data = tiff.toByteArray();
        out.write(0xFF);
        out.write(0xE1);
        out.write((data.length + 8) >> 8);
        out.write((data.length + 8) & 0xFF);
        byte[] name = {'E', 'x', 'i', 'f', 0, 0};
        out.write(name, 0, name.length);
        out.write(data, 0, data.length);
        byte[] rest = {(byte) 0xFF, (byte) 0xDA, 0, 2, 1, 2, 3, (byte) 0xFF, (byte) 0xD9};
        out.write(rest, 0, rest.length);
        return out.toByteArray();
    }

    static void number(java.io.ByteArrayOutputStream out, int value, int bytes, boolean little) {
        for (int i = 0; i < bytes; i++) out.write((value >> (8 * (little ? i : bytes - 1 - i))) & 0xFF);
    }

    /** The pictures of a page go in the order of the page, and whatever was asked for last goes before all of that. */
    static void pictures() {
        List<String> ran = new ArrayList<>();
        java.util.concurrent.PriorityBlockingQueue<Runnable> queue = new java.util.concurrent.PriorityBlockingQueue<>();
        String[][] asked = {{"plan1", "plan2", "cell1", "cell2"}, {"found1", "found2"}, {"recipe"}};
        long order = 0;
        for (int batch = 0; batch < asked.length; batch++) {
            for (String name : asked[batch]) queue.add(new Fetch(batch, order++, () -> ran.add(name)));
        }
        while (!queue.isEmpty()) queue.remove().run();
        assert ran.equals(Arrays.asList("recipe", "found1", "found2", "plan1", "plan2", "cell1", "cell2")) : ran;
    }

    /** The waits the first page warns of in these words. */
    static List<String> waits(String text) {
        List<String> words = new ArrayList<>();
        for (Hints.Hint hint : Hints.of(new Recipe("1", "R", "", "", 4, "", 0, 0, "", "", Collections.singletonList(plain(text, 0))), Strings.ENGLISH)) {
            if ("mdi:timer-sand".equals(hint.icon)) words.add(hint.text);
        }
        return words;
    }

    static Recipe.Step plain(String text, int seconds) {
        return new Recipe.Step("", text, Recipe.Format.PLAIN, Collections.<Recipe.Ingredient>emptyList(), seconds);
    }

    /** What French says is a timer, and the many things that look like one and are not. */
    static void frenchDurations() {
        String[][] timers = {
            {"Laisser mijoter 10 à 15 minutes.", "600", "10 à 15 minutes"},
            {"Cuire de 10 à 15 min à feu doux.", "600", "10 à 15 min"},
            {"Cuire 10-15 mn.", "600", "10-15 mn"},
            {"Cuire entre 10 et 15 minutes.", "600", "entre 10 et 15 minutes"},
            {"Cuire 10 ou 15 minutes.", "600", "10 ou 15 minutes"},
            {"Pétrir 5 mn puis laisser lever 1 h.", "300,3600", ""},
            {"Laisser reposer 1 h 30.", "5400", "1 h 30"},
            {"Laisser reposer 1h30 au frais.", "5400", "1h30"},
            {"Cuire 1 heure 30 minutes.", "5400", "1 heure 30 minutes"},
            {"Cuire 1 heure et 30 minutes au four.", "5400", "1 heure et 30 minutes"},
            {"Cuire 1 heure et demie.", "5400", "1 heure et demie"},
            {"Cuire 2 h et demie au four.", "9000", "2 h et demie"},
            {"Cuire 1 heure et demi.", "5400", "1 heure et demi"},
            {"Cuire 1 heure et quart.", "4500", "1 heure et quart"},
            {"Cuire 1 minute et demie.", "90", "1 minute et demie"},
            {"Cuire 1 h 30 à 180 °C.", "5400", "1 h 30"},
            {"Cuire 1 h 30 à 180.", "5400", "1 h 30"},
            {"Cuire 1 h 15 à 1 h 30.", "4500", "1 h 15"},
            {"Cuire 1 h 30 à 2 h.", "5400", "1 h 30"},
            {"Laisser lever de 2 h à 3 h.", "7200", "2 h"},
            {"Laisser reposer 1 heure et 1/2.", "5400", "1 heure et 1/2"},
            {"Cuire 10 minutes à feu doux avant 20 h.", "600", "10 minutes"},
            {"Laisser reposer après 2 heures de repos.", "7200", "2 heures"},
            {"Cuire 2 h 15 de plus.", "8100", "2 h 15"},
            {"Laisser reposer une demi-heure.", "1800", "une demi-heure"},
            {"Laisser reposer une demi heure.", "1800", "une demi heure"},
            {"Laisser reposer un quart d’heure.", "900", "un quart d’heure"},
            {"Laisser reposer un quart d'heure.", "900", "un quart d'heure"},
            {"Laisser reposer trois quarts d’heure.", "2700", "trois quarts d’heure"},
            {"Laisser reposer une heure.", "3600", "une heure"},
            {"Laisser reposer une heure et demie.", "5400", "une heure et demie"},
            {"Laisser reposer 1/2 heure.", "1800", "1/2 heure"},
            {"Laisser reposer 1,5 heure.", "5400", "1,5 heure"},
            {"Cuire 30 secondes.", "30", "30 secondes"},
            {"Cuire une minute et demie.", "90", "une minute et demie"},
            {"Cuire 20 minutes, puis 5 minutes de plus.", "1200,300", ""},
            {"Cuire 10 min. Retirer 10 min avant la fin.", "600,600", ""},
            {"Mariner 12 heures.", "43200", "12 heures"},
            {"Laisser reposer 10\u00A0minutes.", "600", "10 minutes"},
            {"Laisser reposer 1\u202Fh\u202F30.", "5400", ""},
            // Between two times, each with its unit, only the lower end is timed, as in a range.
            {"Cuire entre 1 h 15 et 1 h 30.", "4500", "1 h 15"},
            {"Cuire entre 1h15 et 1h30.", "4500", "1h15"},
            {"Cuire entre 1 h et 1 h 30.", "3600", "1 h"},
            {"Cuire entre 45 minutes et 1 heure.", "2700", "45 minutes"},
            {"Cuire entre une demi-heure et une heure.", "1800", "une demi-heure"},
            {"Cuire entre 1 heure et une heure et demie.", "3600", "1 heure"},
            {"Laisser lever entre 2 h et 3 h.", "7200", "2 h"},
            {"Cuire entre 1 et 2 h 30.", "3600", "entre 1 et 2 h 30"},
            {"Cuire entre 1 et 1 h 30.", "3600", "entre 1 et 1 h 30"},
            {"Cuire entre 1 et 2h30.", "3600", "entre 1 et 2h30"},
            {"Cuire entre 1 et 2 heures et demie.", "3600", "entre 1 et 2 heures et demie"},
            {"Cuire 1 ou 2 h 30.", "3600", "1 ou 2 h 30"},
            {"Cuire 1 h 30 et servir.", "5400", "1 h 30"},
            {"Cuire 1 h 15 ou 1 h 30.", "4500,5400", ""},
            // What only follows an "entre" that measures nothing, or comes after the range, is still a timer.
            {"Placer entre deux feuilles et laisser 1 h au frais.", "3600", "1 h"},
            {"Cuire entre 5 et 10 minutes et 1 heure au four.", "300,3600", "entre 5 et 10 minutes"},
            {"Cuire 20 minutes et 1 heure de repos.", "1200,3600", ""},
        };
        for (String[] one : timers) {
            List<Durations.Found> found = Durations.find(one[0]);
            List<String> seconds = new ArrayList<>();
            for (Durations.Found each : found) seconds.add(String.valueOf(each.seconds));
            assert String.join(",", seconds).equals(one[1]) : one[0] + " " + seconds;
            if (!one[2].isEmpty()) assert found.get(0).text.equals(one[2]) : one[0] + " " + found.get(0).text;
        }
        // A part of what follows is not hours or minutes of this: the half litre, the quarter litre, the 30 g.
        assert seconds("Cuire 1 heure et demi-litre de lait.").equals(Arrays.asList(3600));
        assert seconds("Cuire 1 heure et un quart de litre de lait.").equals(Arrays.asList(3600));
        assert seconds("Cuire 10 minutes et demi-litre d'eau.").equals(Arrays.asList(600));
        assert seconds("Cuire 1 h 30 g de sucre.").equals(Arrays.asList(3600));
        assert seconds("Laisser reposer trois quarts de litre.").isEmpty() && seconds("Ajouter un quart de litre d'eau.").isEmpty() && seconds("Ajouter une demi-tasse de lait.").isEmpty();
        // The times of day, which say when and not for how long.
        for (String clock : new String[] {"Servir à 20 h.", "Servir à 20h30.", "Servir à 20 h 30.", "Rendez-vous vers 19 h 30.", "Servir jusqu’à 20 h.", "Réveil à 6 heures du matin.", "Dîner à 19 h 30 du soir.",
            "Se lever à 8 h précises.", "Le dîner doit être prêt pour 20 h.", "Commencer avant 18 h et servir après 20 h.", "Servir de 12 h à 14 h.", "Ouvert de 8 h à 12 h.", "Servir entre 12 h et 14 h.", "Servir entre 12 h 30 et 14 h.", "Servir entre 23 h et 1 h.", "Servir entre 22 h 30 et 1 h.", "Ouvert de 8 h 30 à 12 h.", "Rendez-vous à une heure.", "Rendez-vous à une heure et demie.", "Rendez-vous vers une heure.", "Il est une heure du matin.", "Dès 7 h.", "Servir à 20:30."}) {
            assert seconds(clock).isEmpty() : clock + " " + seconds(clock);
        }
        // A limit is not the time to cook for: a timer at its end would ring after the food is done.
        for (String limit : new String[] {"Cuire moins d’une heure.", "Cuire moins de 10 minutes.", "Cuire jusqu’à 10 minutes.", "Cuire pas plus d'une heure.", "Cuire 10 minutes maximum.", "Cuire 10 minutes au plus.", "Cuire au maximum 10 minutes.", "Cuire sans dépasser 10 minutes.", "Cuire 1 heure au maximum.",
            "Cuire 1 heure et 30 minutes maximum.", "Laisser mariner une heure maximum.", "Cuire 1 h 30 max.", "Cuire 1 h 30 maximum.", "Cuire 1h30 maximum.", "Cuire 1 heure et demie au plus.", "Cuire 1 heure et quart maximum.",
            "Cuire une heure et demie au maximum.", "Laisser reposer une demi-heure au plus.",
            // "max" and "maximum" are the same words in English, and a limit there too.
            "Simmer 10 minutes max.", "Simmer 10 minutes maximum.", "Rest half an hour max.", "Bake 1 hour and 30 minutes max."}) {
            assert seconds(limit).isEmpty() : limit + " " + seconds(limit);
        }
        // Temperatures, amounts and counts, and a letter that starts the next word.
        for (String other : new String[] {"Four à 180 °C, th. 6.", "Préchauffer le four à 200 degrés.", "Ajouter 100 g de farine et 2 œufs.", "Cuire 2 pommes de terre.", "Ajouter 2 s’il en faut.", "Ajouter 2 s'il en faut.",
            "Mariner 2 jours.", "Mettre 5 m’en dessous.", "Mélanger 3 s’il reste de la crème.", "Prendre 4 à 5 pommes.", "Mélanger 3 à 4 fois.", "Peler 2 à 3 carottes de 20 cm.", "Prendre 2 boîtes à 400 g.", "Recette pour 4 personnes, 30 de large."}) {
            assert seconds(other).isEmpty() : other + " " + seconds(other);
        }
        // Numbers that are spelled out, which this does not read, stay text.
        assert seconds("Laisser reposer deux heures.").isEmpty() && seconds("Cuire dix minutes.").isEmpty() && seconds("Laisser reposer quelques minutes.").isEmpty() && seconds("Cuire une trentaine de minutes.").isEmpty();
        // The other languages still work in a French recipe, and French in theirs: nothing is chosen.
        assert seconds("Cuire 25 minutes, kuhaj 10–15 min, 1 Std. 30 Min., pol ure, 10 à 15 minutes et half an hour.").equals(Arrays.asList(1500, 600, 5400, 1800, 600, 1800)) : seconds("Cuire 25 minutes, kuhaj 10–15 min, 1 Std. 30 Min., pol ure, 10 à 15 minutes et half an hour.");
        assert seconds("Bake 25 minutes at 180 °C.").equals(Arrays.asList(1500)) && seconds("Peci 1 uro in 30 minut.").equals(Arrays.asList(5400)) && seconds("Backen: 1 Stunde und 30 Minuten.").equals(Arrays.asList(5400));
        assert seconds("Bake at 7 h and 2 Stück à 400 g.").isEmpty() && seconds("1 hour and half a litre").equals(Arrays.asList(3600));
    }

    static void frenchHints() {
        Strings french = Strings.FRENCH;
        List<String> words = new ArrayList<>();
        for (Hints.Hint hint : Hints.of(new Recipe("1", "Pain", "", "", 4, "", 0, 0, "", "", Arrays.asList(
            plain("Laisser la pâte toute la nuit au frais.", 0),
            plain("Laisser lever 2 heures. Cuire 40 minutes à 220 °C, puis à 180 degrés.", 0))), french)) words.add(hint.text);
        assert words.equals(Arrays.asList("Pendant la nuit", "2 h", "220 °C", "180 °C")) : words;
        assert temperatures("Préchauffer le four de 180 à 200 °C.").equals(Arrays.asList("180 °C", "200 °C"));
        for (String night : new String[] {"Laisser mariner toute la nuit.", "Laisser reposer une nuit au frais.", "Laisser gonfler pendant la nuit.", "Laisser lever pendant toute la nuit."}) assert night(night) : night;
        for (String not : new String[] {"Servir à la nuit tombée.", "Aucune nuit n'y suffirait."}) assert !night(not) : not;
        // A pan turned by 180 degrees is no oven.
        assert temperatures("Tourner la poêle de 180 degrés.").isEmpty() && temperatures("Faire pivoter le plat de 180°.").isEmpty() && temperatures("Retourner de 180 degrés.").isEmpty();
        assert temperatures("Préchauffer le four à 180 degrés.").equals(Arrays.asList("180 °C")) && temperatures("Tourner le four à 200 °C.").equals(Arrays.asList("200 °C"));
        assert temperatures("Préchauffer le four à 180\u00A0°C.").equals(Arrays.asList("180 °C")) && temperatures("Préchauffer le four à 180\u202F°C.").equals(Arrays.asList("180 °C"));
        assert temperatures("Tourner le thermostat sur 200 °C.").equals(Arrays.asList("200 °C"));
        assert night("Laisser reposer jusqu’au lendemain.") && !night("Pendant ce temps, aucune nuit ne suffit.");
        assert temperatures("Four th. 6, 3 oeufs, 12 cm de large.").isEmpty();
    }

    /** The rows PhotoGrid puts photos of these sizes in, 10 apart, as left, top, right and bottom. */
    private static String places(int[][] sizes, int columns, int width, int height) {
        StringBuilder text = new StringBuilder();
        for (int[] place : PhotoGrid.inRows(sizes, columns, width, height, 10)) {
            if (text.length() > 0) text.append(' ');
            text.append(place[0]).append(',').append(place[1]).append(',').append(place[2]).append(',').append(place[3]);
        }
        return text.toString();
    }

    private static boolean night(String text) {
        return Hints.scan(new Recipe("1", "R", "", "", 4, "", 0, 0, "", "", Collections.singletonList(plain(text, 0)))).overnight;
    }

    private static List<String> temperatures(String text) {
        List<String> words = new ArrayList<>();
        for (Hints.Hint hint : Hints.of(new Recipe("1", "R", "", "", 4, "", 0, 0, "", "", Collections.singletonList(plain(text, 0))), Strings.FRENCH)) {
            if ("mdi:thermometer".equals(hint.icon)) words.add(hint.text);
        }
        return words;
    }

    static void hints() {
        Recipe recipe = new Recipe("1", "Bread", "", "", 4, "", 0, 0, "", "", Arrays.asList(
            plain("Leave the dough overnight in the fridge.", 0),
            plain("Prove for 2 hours, then for 3 hours more. Bake 40 min at 220 °C, then at 180°.", 0),
            plain("Rest.", 90 * 60),
            plain("A 500 g loaf. Serve at 20 °C with 100 friends.", 0)));
        Hints.prepare(recipe);
        assert recipe.hints != null && recipe.hints.overnight;
        List<Hints.Hint> hints = Hints.of(recipe, Strings.ENGLISH);
        List<String> words = new ArrayList<>();
        for (Hints.Hint hint : hints) words.add(hint.text);
        assert words.equals(Arrays.asList("Overnight", "3 h", "2 h", "220 °C", "180 °C")) : words;
        assert "mdi:weather-night".equals(hints.get(0).icon) && "mdi:timer-sand".equals(hints.get(1).icon) && "mdi:thermometer".equals(hints.get(3).icon);
        assert Hints.of(new Recipe("2", "Soup", "", "", 4, "", 0, 0, "", "", Collections.singletonList(plain("Boil for 10 minutes.", 0))), Strings.SLOVENIAN).isEmpty();
        List<Hints.Hint> slovenian = Hints.of(new Recipe("3", "Kruh", "", "", 4, "", 0, 0, "", "", Collections.singletonList(plain("Testo pusti čez noč in peci v pečici na 200 stopinjah, ali pri 350F.", 0))), Strings.SLOVENIAN);
        assert "Čez noč".equals(slovenian.get(0).text) && "200 °F".equals(slovenian.get(1).text) && "350 °F".equals(slovenian.get(2).text) : slovenian.get(1).text;

        // Numbers in the words stay as written. Times and temperatures are meant to, and scaled amounts do change.
        assert Instructions.hasFixedNumbers(plain("Add 200 g flour.", 0));
        assert Instructions.hasFixedNumbers(plain("Add ½ cup of milk.", 0));
        assert !Instructions.hasFixedNumbers(plain("Bake 40 min at 220 °C until golden.", 0));
        assert !Instructions.hasFixedNumbers(plain("Mix well.", 0));
        assert !Instructions.hasFixedNumbers(new Recipe.Step("", "<p>Add <scalable-number v-bind:number=\"200.0\"></scalable-number> g and simmer 10–15 min.</p>", Recipe.Format.TANDOOR_HTML, Collections.<Recipe.Ingredient>emptyList(), 0));
        assert Instructions.hasFixedNumbers(new Recipe.Step("", "<p>Add <scalable-number v-bind:number=\"200.0\"></scalable-number> g and 2 eggs.</p>", Recipe.Format.TANDOOR_HTML, Collections.<Recipe.Ingredient>emptyList(), 0));
        assert !Instructions.hasFixedNumbers(new Recipe.Step("", "<p><plural-name singular=\"egg\" plural=\"eggs\" v-bind:amount=\"3\"></plural-name></p>", Recipe.Format.TANDOOR_HTML, Collections.<Recipe.Ingredient>emptyList(), 0));
        for (String text : new String[] {"Mleko segrej na 40 °C.", "Peci na 180-200 °C.", "Peci pri 180/160 °C.", "Pri 180 st. pečemo.", "Kuhaj 1/2 ure.", "Peci 3/4 ure na 200 stopinjah."}) {
            assert !Instructions.hasFixedNumbers(plain(text, 0)) : text;
        }

        // A lone letter takes a number an oven can be at. The same letter after a small number is an amount, which stays as written.
        assert ovens("Preheat to 180c/160c fan.").equals(Arrays.asList("180 °C", "160 °C"));
        assert ovens("Preheat to 350f.").equals(Collections.singletonList("350 °F"));
        assert ovens("Preheat to 180C.").equals(Collections.singletonList("180 °C"));
        assert !Instructions.hasFixedNumbers(plain("Preheat to 180c/160c fan.", 0));
        assert Instructions.hasFixedNumbers(plain("Add 2 C flour.", 0));
        assert Instructions.hasFixedNumbers(plain("3 St. Eier", 0));
        // A turned pan is no oven, but the oven can be turned down.
        assert ovens("Pečico segrej na 220 °C. Pekač obrni za 180°. Nato znižaj na 160 °C.").equals(Arrays.asList("220 °C", "160 °C"));
        assert ovens("Bake at 425°F. Rotate the pan 180 degrees halfway.").equals(Collections.singletonList("425 °F"));
        assert ovens("Nach der Hälfte der Backzeit das Blech um 180 Grad drehen.").isEmpty();
        assert ovens("Turn the oven down to 180 degrees.").equals(Collections.singletonList("180 °C"));
        assert ovens("Obrni pečico na 180°.").equals(Collections.singletonList("180 °C"));
        // A range in words keeps both ends.
        assert ovens("Pečemo na 180 do 200 °C.").equals(Arrays.asList("180 °C", "200 °C"));
        assert ovens("Bake at 180 to 200 °C.").equals(Arrays.asList("180 °C", "200 °C"));
        assert ovens("Bei 180 bis 200 °C backen.").equals(Arrays.asList("180 °C", "200 °C"));
        assert !Instructions.hasFixedNumbers(plain("Pečemo na 180 do 200 °C.", 0));
        // An oven's number is no wait of days, and a pan is no oven only while it is the pan being turned.
        assert waits("Peci pri 180 uro in pol.").equals(Collections.singletonList("1 h 30 min")) : waits("Peci pri 180 uro in pol.");
        assert waits("Peci na 200 ½ ure.").isEmpty() && waits("Bei 180 ½ Std. backen.").isEmpty();
        assert waits("Marinate 48 hr.").equals(Collections.singletonList("48 h")) && waits("Fermentiraj 168 ur.").equals(Collections.singletonList("168 h"));
        assert waits("Pusti stati 48 ur 30 min.").equals(Collections.singletonList("48 h 30 min")) : waits("Pusti stati 48 ur 30 min.");
        assert ovens("Bake, turning once, 200 °C for 30 min.").equals(Collections.singletonList("200 °C"));
        assert ovens("Roast turnips, 200 °C for 20 min.").equals(Collections.singletonList("200 °C"));
        assert ovens("Turn on the oven, 180 °C.").equals(Collections.singletonList("180 °C"));
        assert ovens("Obrni pekač in peci 180 °C še 20 minut.").equals(Collections.singletonList("180 °C"));
        assert ovens("Zavrti gumb do 200 °C.").equals(Collections.singletonList("200 °C"));
        assert ovens("Turn oven to 200 °C / 180 °C fan.").equals(Arrays.asList("200 °C", "180 °C"));
        assert ovens("Bake at 425°F for 20 min, turning the pan 180 degrees halfway.").equals(Collections.singletonList("425 °F"));
        assert ovens("Halfway through, turn the baking sheet around 180 degrees.").isEmpty();
        // A wait no timer runs is still worth knowing about.
        assert Hints.of(new Recipe("4", "Meso", "", "", 4, "", 0, 0, "", "", Collections.singletonList(plain("Meso mariniraj 48 ur.", 0))), Strings.ENGLISH).get(0).text.equals("48 h");
        assert seconds("Meso mariniraj 48 ur.").isEmpty();

        // Each temperature has its own scale. An explicit one always wins.
        assert ovens("Preheat the oven to 350 degrees F.").equals(Collections.singletonList("350 °F"));
        assert ovens("Preheat the oven to 350 degrees Fahrenheit.").equals(Collections.singletonList("350 °F"));
        assert ovens("Pečico segrej na 180 °C (350 °F).").equals(Arrays.asList("180 °C", "350 °F"));
        assert ovens("Peci na 180-200 °C.").equals(Arrays.asList("180 °C", "200 °C"));
        assert ovens("Peci pri 180/160 °C.").equals(Arrays.asList("180 °C", "160 °C"));
        assert ovens("Pri 180 st. pečemo.").equals(Collections.singletonList("180 °C"));
        assert ovens("Bake at 200° for 10 minutes, covered at 180° c.").equals(Arrays.asList("200 °C", "180 °C")) : ovens("Bake at 200° for 10 minutes, covered at 180° c.");
        assert ovens("Bake at 180° covered.").equals(Collections.singletonList("180 °C"));
        assert ovens("Bake at 400 degrees for an hour.").equals(Collections.singletonList("400 °F"));
        assert ovens("Mleko segrej na 40 °C.").isEmpty();
    }

    static List<String> ovens(String words) {
        List<String> found = new ArrayList<>();
        for (Hints.Hint hint : Hints.of(new Recipe("9", "x", "", "", 4, "", 0, 0, "", "", Collections.singletonList(plain(words, 0))), Strings.ENGLISH)) {
            if ("mdi:thermometer".equals(hint.icon)) found.add(hint.text);
        }
        return found;
    }

    static void settings() {
        Map<String, Object> values = new HashMap<>();
        values.put("apiToken", "  Bearer tda_abc ");
        values.put("textSize", "Extra large");
        values.put("alarmTone", "Beeps");
        values.put("alarmStream", "Media");
        values.put("ringMinutes", 50.0);
        values.put("swipeSteps", false);
        values.put("dockOnTop", false);
        values.put("showPlan", false);
        values.put("kioskNode", "esphome.ks-kitchen_announce");
        Settings settings = new Settings(values);
        assert "tda_abc".equals(settings.apiToken) && settings.textSize == 34 && settings.textMost == 56;
        assert settings.tone == Settings.Tone.BEEPS && settings.mediaStream && settings.ringMinutes == 10 && !settings.swipeSteps && !settings.dockOnTop && !settings.showPlan;
        assert "ks_kitchen".equals(settings.kioskNode);
        Settings defaults = new Settings(new HashMap<String, Object>());
        assert defaults.apiToken.isEmpty() && defaults.textSize == 28 && defaults.textMost == 44 && defaults.tone == Settings.Tone.ALARM && !defaults.mediaStream && defaults.ringMinutes == 3 && defaults.swipeSteps && defaults.dockOnTop && defaults.showPlan;
        // A line break pasted along with the token would end up in the header's error, and so in the status.
        values.put("apiToken", " tda_\nabc\r\n");
        assert "tda_abc".equals(new Settings(values).apiToken);
        // The words are read by position, so the last ones show that every language kept their order.
        assert "Delete".equals(Strings.ENGLISH.erase) && "More servings".equals(Strings.ENGLISH.moreServings) && "Start timer 5 min".equals(String.format(Strings.ENGLISH.startTimer, "5 min"));
        assert "Izbriši".equals(Strings.SLOVENIAN.erase) && "Manj porcij".equals(Strings.SLOVENIAN.fewerServings) && "Zaženi časovnik %s".equals(Strings.SLOVENIAN.startTimer);
        assert "Back to the recipes".equals(Strings.ENGLISH.backToRecipes) && "Nazaj na recepte".equals(Strings.SLOVENIAN.backToRecipes) && "Retour aux recettes".equals(Strings.FRENCH.backToRecipes) && "Zurück zu den Rezepten".equals(Strings.GERMAN.backToRecipes);
        assert "Löschen".equals(Strings.GERMAN.erase) && "Weniger Portionen".equals(Strings.GERMAN.fewerServings) && "Timer %s starten".equals(Strings.GERMAN.startTimer);
        // The last of them is still followed by the meal slots, which a Norish names from the end of the list.
        assert "Dessert".equals(Strings.of("English", Settings.App.MEALIE).slot("dessert")) && "Prigrizek".equals(Strings.of("Slovenščina", Settings.App.NORISH).slot("Snack")) && "Petit-déjeuner".equals(Strings.of("Français", Settings.App.NORISH).slot("Breakfast"));
        assert "1 porcijo".equals(Strings.SLOVENIAN.servingsFor(1, "")) && "2 porciji".equals(Strings.SLOVENIAN.servingsFor(2, "")) && "1 serving".equals(Strings.ENGLISH.servingsFor(1, ""));
        assert "ks_a".equals(Settings.node("KS_A_announce")) && "dedo_babi".equals(Settings.slug("Dedo&babi")) && "".equals(Settings.slug("  "));
        // Only letters, digits and underscores make a node; anything else is read as none, and the node is worked out.
        assert "".equals(Settings.node("ks kitchen")) && "".equals(Settings.node("ks_kitchen.x")) && "".equals(Settings.node("ključ")) && "".equals(Settings.node(""));
        // KS knows fewer accents than Android does.
        assert "otro_ka_soba".equals(Settings.ksSlug("Otroška soba")) && "kuhinja_iri".equals(Settings.ksSlug("Kuhinja Žiri")) && "letna_kuhinja".equals(Settings.ksSlug("Letna Kuhinja"));
        assert "caffe_gross".equals(Settings.ksSlug("Caffè Groß")) && "dedo_babi".equals(Settings.ksSlug("Dedo&babi")) && "".equals(Settings.ksSlug("  "));
    }

    static void stepText() {
        List<StepText.Run> runs = StepText.runs("Brown the chicken for about 4 to 5 minutes per side. Rest 10 min.");
        assert runs.size() == 5 : runs.size();
        assert "Brown the chicken for about ".equals(runs.get(0).text) && !runs.get(0).timer();
        assert "4 to 5 minutes".equals(runs.get(1).text) && runs.get(1).seconds == 240;
        assert " per side. Rest ".equals(runs.get(2).text);
        // The full stop after the last duration stays with the sentence, not the chip.
        assert "Kuhaj ".equals(StepText.runs("Kuhaj 1 Std. 30 Min.").get(0).text) && "1 Std. 30 Min".equals(StepText.runs("Kuhaj 1 Std. 30 Min.").get(1).text);
        assert "10 min".equals(runs.get(3).text) && runs.get(3).seconds == 600 && ".".equals(runs.get(4).text);
        assert StepText.runs("Mix well.").size() == 1 && StepText.runs("").isEmpty() && StepText.runs(null).isEmpty();
        // The runs always add up to the text.
        StringBuilder joined = new StringBuilder();
        for (StepText.Run run : StepText.runs("Kuhaj 10–15 min. Nato 5 minut počivaj.")) joined.append(run.text);
        assert "Kuhaj 10–15 min. Nato 5 minut počivaj.".equals(joined.toString()) : joined;

        // A step's own time comes first. The same duration in its text is not offered twice.
        Recipe.Step step = new Recipe.Step("", "Bake 25 minutes, then rest 5 min.", Recipe.Format.PLAIN, Collections.<Recipe.Ingredient>emptyList(), 25 * 60);
        List<StepText.Run> timers = StepText.timers(step, step.text, "min");
        assert timers.size() == 2 && timers.get(0).seconds == 1500 && "25 min".equals(timers.get(0).text) && timers.get(1).seconds == 300;
        Recipe recipe = new Recipe("1", "Pasta", "", "", 4, "", 20, 10, "", "", Collections.singletonList(step));
        assert StepText.readyAt(1000, recipe) == 1000 + 30 * 60_000L;
        Recipe quick = new Recipe("2", "Salad", "", "", 2, "", 0, 0, "", "", Collections.<Recipe.Step>emptyList());
        assert StepText.readyAt(1000, quick) == -1;
    }

    static void json() {
        Object value = Json.parse(" {\"a\": [1, 2.5, -3e2, true, false, null], \"b\": {\"c\": \"x\\ny \\u017e \\\"q\\\"\"}, \"d\": \"\"} ");
        Map<String, Object> object = Json.object(value);
        List<Object> list = Json.list(object.get("a"));
        assert list.size() == 6 && list.get(0).equals(1.0) && list.get(1).equals(2.5) && list.get(2).equals(-300.0);
        assert Boolean.TRUE.equals(list.get(3)) && Boolean.FALSE.equals(list.get(4)) && list.get(5) == null;
        assert "x\ny ž \"q\"".equals(Json.path(value, "b", "c"));
        assert Json.path(value, "b", "missing") == null && Json.path(value, "a", "x") == null;
        assert Json.object("not an object").isEmpty() && Json.list(null).isEmpty();
        assert "12".equals(Json.text(12.0)) && "1.5".equals(Json.text(1.5)) && "".equals(Json.text(null));
        assert Json.integer(7.0, -1) == 7 && Json.integer("x", -1) == -1 && Json.number("2,5", 0) == 2.5;
        // Order is kept, and writing reads back to the same value.
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("recipe", 12);
        out.put("servings", 2.5);
        out.put("note", "Tab\tand \"quote\"\n");
        out.put("list", Arrays.asList(1, null, true));
        String written = Json.write(out);
        assert "{\"recipe\":12,\"servings\":2.5,\"note\":\"Tab\\tand \\\"quote\\\"\\n\",\"list\":[1,null,true]}".equals(written) : written;
        assert Json.object(Json.parse(written)).get("note").equals("Tab\tand \"quote\"\n");
        assert Json.list(Json.parse("[]")).isEmpty() && Json.object(Json.parse("{}")).isEmpty();
        for (String bad : new String[] {"", "{", "[1,]", "{\"a\" 1}", "tru", "01x", "\"open", "[1] 2", "{\"a\":1,}"}) {
            boolean refused = false;
            try {
                Json.parse(bad);
            } catch (IllegalArgumentException expected) {
                refused = true;
            }
            assert refused : bad;
        }
        // Deep nesting is refused instead of overflowing the stack.
        StringBuilder deep = new StringBuilder();
        for (int i = 0; i < 100; i++) deep.append('[');
        boolean refused = false;
        try {
            Json.parse(deep.toString());
        } catch (IllegalArgumentException expected) {
            refused = true;
        }
        assert refused;
    }

    static void amounts() {
        assert "½".equals(Amounts.format(0.5)) && "1½".equals(Amounts.format(1.5)) && "⅓".equals(Amounts.format(1.0 / 3));
        assert "2¾".equals(Amounts.format(2.75)) && "2".equals(Amounts.format(2)) && "1".equals(Amounts.format(0.99));
        assert "0.1".equals(Amounts.format(0.1)) && "12.3".equals(Amounts.format(12.25)) && "438".equals(Amounts.format(437.5));
        assert "".equals(Amounts.format(0)) && "".equals(Amounts.format(-1)) && "".equals(Amounts.format(Double.NaN));
        assert "2½".equals(Amounts.format(2.5, true)) && "12,3".equals(Amounts.format(12.25, true)) && "0,1".equals(Amounts.format(0.1, true));
        assert Amounts.scale(200, 4, 2) == 100 && Amounts.scale(1, 0, 3) == 1;
        assert "4".equals(Amounts.servings(4)) && "1½".equals(Amounts.servings(1.5));
        // ½ teaspoon for 4 is 0.625 for 5, and 1½ for 4 is 0.375 for 1: eighths, not 0,63 and 0,38.
        assert "⅝".equals(Amounts.format(0.625)) && "1⅜".equals(Amounts.format(1.375)) && "⅜".equals(Amounts.format(0.375, true)) : Amounts.format(0.625);
        assert "⅓".equals(Amounts.format(0.34)) && "⅔".equals(Amounts.format(0.66)) && "0.6".equals(Amounts.format(0.6));
        // A little of something is not nothing.
        assert "0.02".equals(Amounts.format(0.02)) && "0.016".equals(Amounts.format(0.015625)) && "0,01".equals(Amounts.format(0.01, true)) : Amounts.format(0.015625);

        // A line with no food says what it has, and never two amounts.
        assert "Sol in poper".equals(new Recipe.Ingredient(false, Double.NaN, "", "", "", "", "Sol in poper", "").line(1, Language.ENGLISH));
        assert "400 g presejana".equals(new Recipe.Ingredient(false, 200, "g", "", "", "", "presejana", "").line(2, Language.ENGLISH));
        assert "400 g moke".equals(new Recipe.Ingredient(false, 200, "g", "", "", "", "", "200 g moke").line(2, Language.ENGLISH));
        assert "400 g moka".equals(new Recipe.Ingredient(false, 200, "g", "", "", "", "", "moka").line(2, Language.ENGLISH));
        assert "4 žlici sladkorja".equals(new Recipe.Ingredient(false, 2, "žlica", "žlici", "", "", "", "2 žlici sladkorja").line(2, Language.ENGLISH));
        assert "3 cups flour".equals(new Recipe.Ingredient(false, 1.5, "cup", "cups", "", "", "", "1½ cups flour").line(2, Language.ENGLISH));
        assert "sol po okusu".equals(new Recipe.Ingredient(false, Double.NaN, "", "", "", "", "", "sol po okusu").line(1, Language.ENGLISH));
        // However the line says its amount, it says one, and that one scales.
        assert "4 žlice sladkorja".equals(new Recipe.Ingredient(false, 2, "žlica", "žlice", "", "", "", "2 do 3 žlice sladkorja").line(2, Language.ENGLISH));
        assert "2 žlice sladkorja".equals(new Recipe.Ingredient(false, 2, "žlica", "žlice", "", "", "", "2 žlici sladkorja").line(1, Language.ENGLISH));
        assert "10 žlice sladkorja".equals(new Recipe.Ingredient(false, 5, "žlica", "žlice", "", "", "", "5 žlic sladkorja").line(2, Language.ENGLISH));
        assert "400 g moke".equals(new Recipe.Ingredient(false, 200, "g", "", "", "", "", "ca. 200 g moke").line(2, Language.ENGLISH));
        assert "2 cups flour".equals(new Recipe.Ingredient(false, 1, "cup", "cups", "", "", "", "1–2 cups flour").line(2, Language.ENGLISH));
        assert "3 cups flour".equals(new Recipe.Ingredient(false, 1.5, "cup", "cups", "", "", "", "1 and 1/2 cups flour").line(2, Language.ENGLISH));
        assert "1 skodelica moke".equals(new Recipe.Ingredient(false, 0.5, "skodelica", "", "", "", "", "pol skodelice moke").line(2, Language.ENGLISH));
        assert "4 žl sladkorja".equals(new Recipe.Ingredient(false, 2, "žl", "", "", "", "", "2 žl. sladkorja").line(2, Language.ENGLISH));
        assert "400 g presejane moke".equals(new Recipe.Ingredient(false, 200, "g", "", "", "", "", "200 g, presejane moke").line(2, Language.ENGLISH));
        assert "4 (200 g) jogurta".equals(new Recipe.Ingredient(false, 2, "", "", "", "", "", "2 (200 g) jogurta").line(2, Language.ENGLISH));
        assert "2 cups (240 ml) milk".equals(new Recipe.Ingredient(false, 1, "cup", "cups", "", "", "", "1 cup (240 ml) milk").line(2, Language.ENGLISH));
        assert "po okusu".equals(new Recipe.Ingredient(false, Double.NaN, "", "", "", "", "po okusu", "sol po okusu").line(1, Language.ENGLISH));
    }

    static void durations() {
        assert seconds("Bake for 25 minutes.").equals(Collections.singletonList(1500));
        assert seconds("Kuhaj 10–15 min, nato pusti stati 5 minut.").equals(Arrays.asList(600, 300));
        assert seconds("Peci 1 uro in 30 minut na 180 stopinjah.").equals(Collections.singletonList(5400));
        assert seconds("1 Std. 30 Min. ruhen lassen").equals(Collections.singletonList(5400));
        assert seconds("Simmer 1 h 15 min").equals(Collections.singletonList(4500));
        assert seconds("Počivaj ½ ure").equals(Collections.singletonList(1800));
        assert seconds("Pusti 1,5 ure").equals(Collections.singletonList(5400));
        assert seconds("Stir for 30 sec").equals(Collections.singletonList(30));
        // Not durations: temperatures, sizes, minced meat, words ending in units.
        assert seconds("350 °F, 2 cm slices, 500 g minced meat, 3 sl spoons").isEmpty();
        assert seconds("Add 2 eggs and 10 m").equals(Collections.singletonList(600));
        assert seconds("Rest for 2 days").isEmpty() && seconds(null).isEmpty();
        Durations.Found found = Durations.find("Kuhaj 10–15 min.").get(0);
        assert "10–15 min".equals(found.text) : found.text;
        assert "1 Std. 30 Min".equals(Durations.find("1 Std. 30 Min. ruhen").get(0).text);

        // Fractions, written any way.
        assert seconds("Kuhaj 1/2 ure.").equals(Collections.singletonList(1800));
        assert seconds("Peci 3/4 ure.").equals(Collections.singletonList(2700));
        assert seconds("Peci 3⁄4 ure.").equals(Collections.singletonList(2700));
        assert seconds("Bake 1 1/2 hours.").equals(Collections.singletonList(5400));
        assert seconds("Pusti 1 ½ ure.").equals(Collections.singletonList(5400));
        assert seconds("Pusti 1½ ure.").equals(Collections.singletonList(5400));
        assert seconds("Kuhaj 1/0 ure.").isEmpty();
        // A time on the clock is no length of time.
        assert seconds("2:15 h").isEmpty() && seconds("ob 18.30 h").isEmpty() && seconds("Ob 18 h postrezi.").isEmpty() && seconds("Serve at 7 h").isEmpty();
        assert seconds("Peci 2.5 h").equals(Collections.singletonList(9000));
        // Two durations stay two, across a sentence, a line or a word between them.
        assert seconds("Peci 30 minut. 10 minut pred koncem dodaj sir.").equals(Arrays.asList(1800, 600));
        assert seconds("Bake for 30 minutes. 10 minutes before the end add the cheese.").equals(Arrays.asList(1800, 600));
        assert seconds("Kuhaj 5 minut in 2 minuti počivaj.").equals(Arrays.asList(300, 120));
        assert seconds("Peci 40 min\n10 min pred koncem dodaj.").equals(Arrays.asList(2400, 600));
        assert seconds("Kuhaj 1 uro. 10 minut pred koncem dodaj.").equals(Arrays.asList(3600, 600));
        // Slovenian's other forms, and the ways of saying half an hour.
        assert seconds("Počivaj 1 uro in pol.").equals(Collections.singletonList(5400));
        assert seconds("Peci 2 uri in pol.").equals(Collections.singletonList(9000));
        assert seconds("Peci 1 uro in polovico.").equals(Collections.singletonList(3600));
        assert seconds("po 10 minutah").equals(Collections.singletonList(600)) && seconds("po 2 urah").equals(Collections.singletonList(7200)) && seconds("čez 30 sekundah").equals(Collections.singletonList(30));
        assert seconds("Pusti pol ure.").equals(Collections.singletonList(1800)) && seconds("Pusti četrt ure.").equals(Collections.singletonList(900));
        assert seconds("Pusti tri četrt ure.").equals(Collections.singletonList(2700)) && seconds("Pusti uro in pol.").equals(Collections.singletonList(5400));
        assert seconds("Pusti eno uro in pol.").equals(Collections.singletonList(5400)) && seconds("Pusti eno uro.").equals(Collections.singletonList(3600));
        assert seconds("Rest for half an hour.").equals(Collections.singletonList(1800)) && seconds("Rest for an hour and a half.").equals(Collections.singletonList(5400)) && seconds("Rest for an hour.").equals(Collections.singletonList(3600));
        assert seconds("Eine halbe Stunde ruhen, dann eine Viertelstunde.").equals(Arrays.asList(1800, 900));
        assert seconds("1h30").equals(Collections.singletonList(5400)) && seconds("1h30min").equals(Collections.singletonList(5400));
        // S and h are also Slovenian's "with" and "to".
        assert seconds("Razdeli na 4 s pomočjo žlice.").isEmpty() && seconds("Stepi 2 s sladkorjem").isEmpty();
        assert seconds("Peci 1 h pri 200 °C").equals(Collections.singletonList(3600)) && seconds("mešaj 30 s pri nizki hitrosti").equals(Collections.singletonList(30));
        assert seconds("Na 4\n\nS kuhalnico premešaj.").isEmpty() && seconds("Vzemi 2 M jajci.").isEmpty();
        // Part of something longer: a phrase does not time itself alone.
        for (String text : new String[] {"Bake for ½ an hour.", "Bake for 1/2 an hour.", "Rest for ¼ of an hour.", "Peci 2 in pol ure.", "Peci dve in pol ure."}) {
            assert seconds(text).isEmpty() : text + " " + seconds(text);
        }
        assert seconds("Simmer three-quarters of an hour.").equals(Collections.singletonList(2700));
        assert seconds("Stir for half a minute.").equals(Collections.singletonList(30));
        assert seconds("Peci 3 četrt ure.").equals(Collections.singletonList(2700));
        // Not when the words before it have nothing to do with it.
        assert seconds("Peci na 180 pol ure.").equals(Collections.singletonList(1800));
        assert seconds("Bake at 350 an hour.").equals(Collections.singletonList(3600));
        assert seconds("Zmešaj in pol ure počivaj.").equals(Collections.singletonList(1800));
        assert seconds("Peci 30 min in pol ure počivaj.").equals(Arrays.asList(1800, 1800));
        // An oven's number before a range word is no range, and "200,30" is two things with the space left out.
        assert seconds("Peci pri 180 do 25 min.").equals(Collections.singletonList(1500));
        assert seconds("Peci na 200 - 30 min.").equals(Collections.singletonList(1800));
        assert seconds("Bake at 350 - 45 minutes.").equals(Collections.singletonList(2700));
        assert seconds("Bei 180 bis 40 Min. backen.").equals(Collections.singletonList(2400));
        assert seconds("Pizza 250-10 min").equals(Collections.singletonList(600));
        assert seconds("Mikrovalovka 800 - 3 min").equals(Collections.singletonList(180));
        assert seconds("Peci na 200,30 min.").isEmpty() && seconds("Bake at 350,45 min.").isEmpty();
        assert "25 min".equals(Durations.find("Peci pri 180 do 25 min.").get(0).text);
        assert seconds("Peci 180 °C - 30 min").equals(Collections.singletonList(1800));
        assert seconds("Peci pri 180 stopinjah do 25 min.").equals(Collections.singletonList(1500));
        assert seconds("Kuhaj 10-15 min").equals(Collections.singletonList(600)) && seconds("Peci 1-2 uri.").equals(Collections.singletonList(3600));
        assert seconds("Bake for 1 to 1 1/2 hours.").equals(Collections.singletonList(3600));
        assert seconds("Korak 2 - 10 min").equals(Collections.singletonList(120));
        // A slash between two whole numbers is a choice, not a fraction, and not a fraction with its digits split.
        assert seconds("Kuhaj 10/15 min, nato odcedi.").equals(Collections.singletonList(600));
        assert seconds("Cook 20/25 minutes").equals(Collections.singletonList(1200));
        assert seconds("Peci 45/50 min").equals(Collections.singletonList(2700));
        assert seconds("Peci 30/40 min.").equals(Collections.singletonList(1800));
        assert seconds("Kuhaj 5/6 minut").equals(Collections.singletonList(300));
        assert seconds("Namakaj 12/24 ur.").equals(Collections.singletonList(12 * 3600));
        assert seconds("Namakaj 6/8 ur.").equals(Collections.singletonList(6 * 3600));
        assert seconds("Peci 180/30 min").isEmpty() && seconds("Peci 350/30 min").isEmpty();
        assert seconds("Peci 1 2/9 ure").isEmpty() && seconds("Kuhaj 1/5 ure").isEmpty();
        assert seconds("Kuhaj 2/3 ure.").equals(Collections.singletonList(2400)) && seconds("Bake 11/2 hours.").equals(Collections.singletonList(5400));
        assert seconds("Kuhaj 1\u20441 ure.").isEmpty() && seconds("Kuhaj 11\u20442 ure.").equals(Collections.singletonList(5400));
        // A time counted back from the end is a timer of its own, and half of what is measured is no half hour.
        assert seconds("Peci 2 h. 30 min pred koncem dodaj sir.").equals(Arrays.asList(7200, 1800));
        assert seconds("Bake for 2 hrs. 30 minutes before the end, add cheese.").equals(Arrays.asList(7200, 1800));
        assert seconds("Backe 2 Std. 30 Min. vor Ende den Käse dazugeben.").equals(Arrays.asList(7200, 1800));
        assert seconds("Bake 1 hour and 10 minutes before the end.").equals(Arrays.asList(3600, 600));
        assert seconds("1 h 10 min pred koncem").equals(Collections.singletonList(4200));
        assert seconds("Bake for 1 hr. 15 min.").equals(Collections.singletonList(4500));
        assert seconds("Kuhaj 1 uro in pol litra juhe prilij.").equals(Collections.singletonList(3600));
        assert seconds("Peci 2 uri in pol skodelice vode prilij.").equals(Collections.singletonList(7200));
        assert seconds("Kuhaj 1 uro in pol ure počivaj.").equals(Arrays.asList(3600, 1800));
        assert seconds("Kuhaj uro in pol litra juhe prilij.").equals(Collections.singletonList(3600));
        assert seconds("Kuhaj eno uro in pol litra juhe prilij.").equals(Collections.singletonList(3600));
        assert seconds("Kuhaj 1 uro in pol.").equals(Collections.singletonList(5400));
        assert seconds("Kuhaj 1 uro in pol na nizkem ognju.").equals(Collections.singletonList(5400));
        assert seconds("Pusti uro in pol počivati.").equals(Collections.singletonList(5400));
        assert seconds("Rest for an hour and a half before baking.").equals(Collections.singletonList(5400));
        // One duration, however it is written.
        assert seconds("Bake 1-1/2 hours.").equals(Collections.singletonList(5400));
        assert seconds("Bake 2-1/2 hours.").equals(Collections.singletonList(9000));
        assert seconds("Peci 2-½ uri.").equals(Collections.singletonList(9000));
        assert seconds("Backe 1-1/2 Stunden.").equals(Collections.singletonList(5400));
        assert seconds("Bake 1-1/2 to 2 hours.").equals(Collections.singletonList(5400));
        assert seconds("Cook for 1 and 1/2 hours.").equals(Collections.singletonList(5400));
        assert seconds("Kuhaj 2 in 1/2 uri.").equals(Collections.singletonList(9000));
        assert seconds("Segrej na 180 in 1/2 ure peci.").equals(Collections.singletonList(1800));
        assert seconds("Kuhaj 1 h 30 na nizkem ognju.").equals(Collections.singletonList(5400));
        assert seconds("Čas: 1 h 30").equals(Collections.singletonList(5400));
        assert seconds("Cook for 1 hr 30.\nThen stir.").equals(Collections.singletonList(5400));
        assert seconds("Peci 1 h 30 °C").equals(Collections.singletonList(3600)) && seconds("Peci 1 h 180 °C").equals(Collections.singletonList(3600)) && seconds("Peci 1 h 30 g sira dodaj").equals(Collections.singletonList(3600));
        assert seconds("Backe 1 Std. 15.").equals(Collections.singletonList(3600));
        assert seconds("Peci 1.30 h.").isEmpty() && seconds("Peci 2.15 Std.").isEmpty();
        assert seconds("Peci 1.25 h").equals(Collections.singletonList(4500)) && seconds("Kuhaj 1,5 h").equals(Collections.singletonList(5400));
        assert seconds("Kuhaj 1 minuto in pol.").equals(Collections.singletonList(90));
        assert "1 h 30".equals(Durations.find("Kuhaj 1 h 30 na nizkem ognju.").get(0).text);
        // A small number before a word may close what comes before it. A fraction alone cannot take a plural, so there it is whole.
        for (String text : new String[] {"Testo razdeli na 8 in ½ ure pusti vzhajati.", "Razreži na 4 in 1/2 ure mariniraj.", "Razreži na 4-6 in ½ ure pusti.", "Oblikuj 10 do 12 in ½ ure pusti vzhajati.", "Mleko segrej na 40 in 1/2 ure pusti.", "Korak 3 - ½ ure počivaj."}) {
            assert seconds(text).isEmpty() : text + " " + seconds(text);
        }
        assert seconds("Bake 1 - 1/2 hours.").equals(Collections.singletonList(5400)) && seconds("Peci 2 - ½ uri.").equals(Collections.singletonList(9000));
        // "Before" after a length is mostly what comes next. Only a named end makes that a time of its own.
        assert seconds("Chill for 1 hour and 30 minutes before serving.").equals(Collections.singletonList(5400));
        assert seconds("Pusti vzhajati 1 uro in 15 minut. Pred peko premaži z jajcem.").equals(Collections.singletonList(4500));
        assert seconds("Pusti počivati 1 uro in 30 minut pred peko.").equals(Collections.singletonList(5400));
        assert seconds("Den Teig 1 Stunde und 30 Minuten vor dem Backen ruhen lassen.").equals(Collections.singletonList(5400));
        assert seconds("Cook for 1 minute and 30 seconds before adding the garlic.").equals(Collections.singletonList(90));
        assert seconds("Rest 1 hr. 30 min. Before baking, brush with egg.").equals(Collections.singletonList(5400));
        assert seconds("Bake 1 hour and 10 min. before the end, add cheese.").equals(Arrays.asList(3600, 600));
        // What follows "in pol" says whether it is half of the hour.
        assert seconds("Testo naj 1 uro in pol počiva.").equals(Collections.singletonList(5400));
        assert seconds("1 uro in pol pustite vzhajati.").equals(Collections.singletonList(5400));
        assert seconds("2 uri in pol kuhajte na nizkem ognju.").equals(Collections.singletonList(9000));
        assert seconds("Pusti vzhajati 1 uro in pol oziroma dokler se volumen ne podvoji.").equals(Collections.singletonList(5400));
        assert seconds("Peci 1 uro in pol za boljši okus.").equals(Collections.singletonList(5400));
        assert seconds("Uro in pol pecite pri 180 °C.").equals(Collections.singletonList(5400));
        assert seconds("Kuhaj 1 uro in pol l vode prilij.").equals(Collections.singletonList(3600));
        assert seconds("Kuhaj 2 uri in pol kg krompirja dodaj.").equals(Collections.singletonList(7200));
        assert seconds("Kuhaj uro in pol dl smetane prilij.").equals(Collections.singletonList(3600));
        assert seconds("Kuhaj 10 min in pol dl smetane dodaj.").equals(Collections.singletonList(600));
        assert seconds("Cook 10 minutes and a half cup of water.").equals(Collections.singletonList(600));
        assert seconds("Simmer 10 minutes and a half hour rest.").equals(Arrays.asList(600, 1800));
        // Bare minutes before a range only if it is a range of minutes.
        assert seconds("Vzhajaj 2 uri 25 do 28 °C.").equals(Collections.singletonList(7200));
        assert seconds("Suši 5 ur 50 do 60 stopinj.").equals(Collections.singletonList(18000));
        assert seconds("Po 2 urah 50 do 60 g sladkorja dodaj.").equals(Collections.singletonList(7200));
        assert seconds("Peci 1 h 30 do zlate barve.").equals(Collections.singletonList(5400));
        assert seconds("Peci 1 uro 15 do 20 minut.").equals(Collections.singletonList(4500));
        assert seconds("Peci 1 uro 50 do 60 min.").equals(Collections.singletonList(6600));
        // A number that long is no duration.
        assert seconds("1234567 min").isEmpty();
        // Digits a double cannot be parsed from are just text, also where the regular expressions would take them.
        assert seconds("٣ min").isEmpty() && seconds("５ min").isEmpty();
        assert "0:45".equals(Durations.clock(45)) && "12:00".equals(Durations.clock(720)) && "1:05:00".equals(Durations.clock(3900));
    }

    static List<Integer> seconds(String text) {
        List<Integer> seconds = new ArrayList<>();
        for (Durations.Found found : Durations.find(text)) seconds.add(found.seconds);
        return seconds;
    }

    /** The same with the times that are no timers. */
    static List<Integer> said(String text) {
        List<Integer> seconds = new ArrayList<>();
        for (Durations.Found found : Durations.said(text)) seconds.add(found.seconds);
        return seconds;
    }

    /** Times as a recipe told in sentences has them: a choice, a limit, a number in words, an hour with no number. */
    static void spokenDurations() {
        // A choice of two times, and a range whose ends each name their unit, time the lower end in every language.
        assert seconds("Cook between 10 and 15 minutes.").equals(Collections.singletonList(600)) && seconds("Cook for 10 or 15 minutes.").equals(Collections.singletonList(600));
        assert seconds("Kuhaj med 10 in 15 minut.").equals(Collections.singletonList(600)) && seconds("Kuhaj med 10 in 15 minutami.").equals(Collections.singletonList(600)) && seconds("Kuhaj 10 ali 15 minut.").equals(Collections.singletonList(600));
        assert seconds("Zwischen 10 und 15 Minuten kochen.").equals(Collections.singletonList(600)) && seconds("10 oder 15 Minuten kochen.").equals(Collections.singletonList(600));
        assert "between 10 and 15 minutes".equals(Durations.find("Cook between 10 and 15 minutes.").get(0).text);
        assert seconds("Bake for 45 minutes to 1 hour.").equals(Collections.singletonList(2700)) && seconds("Boil 30 seconds to 1 minute.").equals(Collections.singletonList(30));
        assert seconds("Peci 45 minut do 1 ure.").equals(Collections.singletonList(2700)) && seconds("45 Minuten bis 1 Stunde backen.").equals(Collections.singletonList(2700));
        assert seconds("Cuire 30 secondes à 1 minute de chaque côté.").equals(Collections.singletonList(30)) && seconds("Cuire 10 minutes à 180 degrés.").equals(Collections.singletonList(600));
        assert seconds("Let rest for half an hour to an hour.").equals(Collections.singletonList(1800)) && seconds("Cook an hour to an hour and a half.").equals(Collections.singletonList(3600));
        assert seconds("Cook 1 hour 15 minutes to 1 hour 30 minutes.").equals(Collections.singletonList(4500));
        assert seconds("Rest between 30 minutes and 1 hour.").equals(Collections.singletonList(1800)) && seconds("Počivaj med 30 minutami in 1 uro.").equals(Collections.singletonList(1800));
        assert seconds("Zwischen 45 Minuten und 1 Stunde ruhen.").equals(Collections.singletonList(2700));
        // After "between" the joining word starts the upper end, unless that end comes after it.
        assert seconds("Rest between 1 hour and 90 minutes.").equals(Collections.singletonList(3600));
        assert seconds("Rest between 1 hour and 30 minutes and 2 hours.").equals(Collections.singletonList(5400));
        // The shorter end is the one to time also when it comes second, unless it is counted back from the end.
        assert seconds("Rest between 1 hour and 30 minutes.").equals(Collections.singletonList(1800)) && seconds("Reduce the time from 1 hour to 30 minutes.").equals(Collections.singletonList(1800));
        assert said("Rest for 1 hour to 30 minutes.").equals(Arrays.asList(3600, 1800)) && seconds("Rest for 1 hour to 30 minutes.").equals(Collections.singletonList(1800));
        assert seconds("Peci 1 uro do 10 minut pred koncem, nato odkrij.").equals(Arrays.asList(3600, 600)) && seconds("Cook 10 minutes to 10 minutes.").equals(Collections.singletonList(600));
        // A dash makes a range only from one unit up to the next. Between two times of one unit it may part two things, so both stay to tap.
        assert seconds("Bake 30 minutes - 1 hour.").equals(Collections.singletonList(1800)) && seconds("Bake 30 min–1 h.").equals(Collections.singletonList(1800));
        assert seconds("Sear 10 minutes - 30 minutes in the oven.").equals(Arrays.asList(600, 1800)) && seconds("Peci 30 minut – 10 minut počivaj.").equals(Arrays.asList(1800, 600));
        assert seconds("Bake for 10 minutes – 15 minutes.").equals(Arrays.asList(600, 900));
        // Two whole times with "or" between them stay two, and so do two that only stand in one sentence.
        assert seconds("Cook 10 minutes or 15 minutes.").equals(Arrays.asList(600, 900)) && seconds("Cook for an hour or 30 minutes.").equals(Arrays.asList(3600, 1800));
        assert seconds("Cook 5 minutes to soften, 10 minutes to brown.").equals(Arrays.asList(300, 600));

        // A limit offers no timer, before the time as after it.
        for (String text : new String[] {"Cook for up to 10 minutes.", "Cook for no more than 10 minutes.", "Cook not longer than 3 minutes.", "Cook for at most 10 minutes.", "Cook for less than 10 minutes.",
            "Fry for under a minute.", "Cook for max 10 minutes.", "Cook for a maximum of 10 minutes.", "Cook 10 minutes at most.", "Can be made up to an hour ahead.", "Cook up to 10 or 15 minutes.",
            "Cook up to 1 hour 30 minutes.", "Bake an hour and 20 minutes max.", "Kuhaj največ 10 minut.", "Kuhaj največ do 10 minut.", "Kuhaj ne več kot 10 minut.", "Kuhaj manj kot 10 minut.", "Kuhaj max. 10 minut.",
            "Kuhaj 10 minut največ.", "Kuhaj največ uro.", "Kuhaj največ pet minut.", "Höchstens 10 Minuten kochen.", "Maximal 10 Minuten kochen.", "Bis zu 10 Minuten kochen.", "Nicht länger als 10 Minuten kochen.",
            "Weniger als eine Stunde ruhen lassen.", "10 Minuten höchstens.", "Cuire maximum 10 minutes."}) {
            assert seconds(text).isEmpty() : text + " " + seconds(text);
        }
        // The least time is one to wait for, and so is the time that a limit follows.
        assert seconds("Cook for at least 10 minutes.").equals(Collections.singletonList(600)) && seconds("Kuhaj vsaj 10 minut.").equals(Collections.singletonList(600)) && seconds("Cook for more than 10 minutes.").equals(Collections.singletonList(600));
        assert seconds("Cook at least 10 minutes and up to 20 minutes.").equals(Collections.singletonList(600)) && seconds("Kuhaj 10 minut, največ 15.").equals(Collections.singletonList(600));
        // The words of a limit elsewhere in the sentence limit nothing, and Slovenian's "do" before a lone time stays a time.
        assert seconds("Bring up to a boil and cook 5 minutes.").equals(Collections.singletonList(300)) && seconds("Keep under the broiler 5 minutes.").equals(Collections.singletonList(300));
        assert seconds("Unter Rühren 10 Minuten kochen.").equals(Collections.singletonList(600)) && seconds("Soup takes 10 minutes; max heat for 2 minutes.").equals(Arrays.asList(600, 120));
        assert seconds("Kuhaj do 10 minut.").equals(Collections.singletonList(600));
        // After a time, the words that also count what comes next limit it only as the last thing said.
        assert seconds("Bake for 20 minutes at most altitudes.").equals(Collections.singletonList(1200)) && seconds("Cook 10 minutes at most per side.").equals(Collections.singletonList(600));
        assert seconds("Kuhaj 10 minut največ dvakrat.").equals(Collections.singletonList(600));
        // A limit before a choice holds for both of its times, whichever comes first.
        assert seconds("Cook up to 15 or 10 minutes.").isEmpty() && seconds("Cook 15 or 10 minutes.").equals(Collections.singletonList(600));
        // "On max" is a setting of the blender or the hob.
        assert seconds("Blend on max 30 seconds.").equals(Collections.singletonList(30)) && seconds("Auf max. 2 Minuten erhitzen.").equals(Collections.singletonList(120)) && seconds("Segrej na max 2 minuti.").equals(Collections.singletonList(120));
        // A limit and an upper end are still said, and their numbers are no amounts that stay as written.
        assert said("Cook for up to 10 minutes.").equals(Collections.singletonList(600)) && said("Bake for 45 minutes to 1 hour.").equals(Arrays.asList(2700, 3600));
        assert said("Cook up to 1 hour 30 minutes.").equals(Collections.singletonList(5400)) && said("Cuire entre 45 minutes et 1 heure.").equals(Arrays.asList(2700, 3600));
        assert !Instructions.hasFixedNumbers(plain("Cook for up to 10 minutes.", 0)) && !Instructions.hasFixedNumbers(plain("Bake for 45 minutes to 1 hour.", 0));
        assert !Instructions.hasFixedNumbers(plain("Cuire entre 45 minutes et 1 heure.", 0)) && Instructions.hasFixedNumbers(plain("Bake for 45 minutes to 1 hour with 2 eggs.", 0));
        // The lower end is also the wait to plan for.
        assert waits("Marinate for 2 hours to 4 hours.").equals(Collections.singletonList("2 h")) : waits("Marinate for 2 hours to 4 hours.");
        assert waits("Marinate for up to 4 hours.").isEmpty() && waits("Marinate for two hours.").equals(Collections.singletonList("2 h"));

        // Numbers in words, in English, Slovenian and German.
        assert seconds("Fry for five minutes.").equals(Collections.singletonList(300)) && seconds("Leave for two hours.").equals(Collections.singletonList(7200)) && seconds("FIVE MINUTES").equals(Collections.singletonList(300));
        assert seconds("Bake for twenty-five minutes.").equals(Collections.singletonList(1500)) && seconds("Bake for twenty five minutes.").equals(Collections.singletonList(1500)) && seconds("Bake for thirty-one minutes.").equals(Collections.singletonList(1860));
        assert seconds("Cook for five to ten minutes.").equals(Collections.singletonList(300)) && seconds("Cook for one to two minutes.").equals(Collections.singletonList(60)) && seconds("Bake for forty-five to fifty minutes.").equals(Collections.singletonList(2700));
        assert seconds("Cook one or two minutes.").equals(Collections.singletonList(60)) && seconds("Cook between five and ten minutes.").equals(Collections.singletonList(300));
        assert seconds("Roast for two hours and thirty minutes.").equals(Collections.singletonList(9000)) && seconds("Roast for 2 hours and thirty minutes.").equals(Collections.singletonList(9000));
        assert seconds("Praži pet minut.").equals(Collections.singletonList(300)) && seconds("Pusti počivati dve uri.").equals(Collections.singletonList(7200)) && seconds("Kuhaj tri ure.").equals(Collections.singletonList(10800));
        assert seconds("Kuhaj petinštirideset minut.").equals(Collections.singletonList(2700)) && seconds("Kuhaj 20 do petindvajset minut.").equals(Collections.singletonList(1200));
        assert seconds("Kuhaj pet do deset minut.").equals(Collections.singletonList(300)) && seconds("Kuhaj eno do dve minuti.").equals(Collections.singletonList(60)) && seconds("Kuhaj pet ali šest minut.").equals(Collections.singletonList(300));
        assert seconds("Kuhaj dve uri in pol.").equals(Collections.singletonList(9000)) && seconds("Kuhaj dve uri in trideset minut.").equals(Collections.singletonList(9000)) && seconds("Kuhaj eno uro in petnajst minut.").equals(Collections.singletonList(4500));
        assert seconds("Po petih minutah obrni.").equals(Collections.singletonList(300)) && seconds("Po dveh urah odkrij.").equals(Collections.singletonList(7200)) && seconds("Štiri minute mešaj.").equals(Collections.singletonList(240));
        assert seconds("Fünf Minuten kochen.").equals(Collections.singletonList(300)) && seconds("Fünfundzwanzig Minuten backen.").equals(Collections.singletonList(1500)) && seconds("Zweieinhalb Stunden kochen.").equals(Collections.singletonList(9000));
        assert seconds("Ein bis zwei Minuten braten.").equals(Collections.singletonList(60)) && seconds("Nach einer Stunde wenden.").equals(Collections.singletonList(3600)) && seconds("Nach einer halben Stunde wenden.").equals(Collections.singletonList(1800));
        assert seconds("Zwei Stunden und dreißig Minuten schmoren.").equals(Collections.singletonList(9000)) && seconds("Drei Minuten kochen, dann acht geben.").equals(Collections.singletonList(180));
        assert "pet minut".equals(Durations.find("Praži pet minut.").get(0).text) && "twenty-five minutes".equals(Durations.find("Bake for twenty-five minutes.").get(0).text);
        // "2 and a half hours" takes a plural, as "1 and 1/2" does.
        assert seconds("Simmer for 2 and a half hours.").equals(Collections.singletonList(9000)) && seconds("Cook for one and a half hours.").equals(Collections.singletonList(5400)) && seconds("Cook for two and a half minutes.").equals(Collections.singletonList(150));
        assert seconds("Simmer for one and a half to two hours.").equals(Collections.singletonList(5400)) && seconds("Simmer for two to two and a half hours.").equals(Collections.singletonList(7200));
        assert seconds("Wait 1 and a half hour.").isEmpty();
        // No number of its own: the end of a longer one, a word before a lone letter, a word that only looks like one, or none.
        for (String text : new String[] {"Bake for fourty-five minutes.", "Bake for one hundred and twenty minutes.", "Bake for a hundred twenty minutes.", "Wait ten s.", "Wait five m and stir.", "Add the tens of minutes.",
            "Use a five-minute rest.", "Divide the dough in two. Minutes later, shape it.", "Cook for a quarter of one hour.", "Cook for a couple of minutes.", "Kuhaj nekaj minut.", "Cook fıve minutes.", "Cook twenty-fıve minutes."}) {
            assert seconds(text).isEmpty() : text + " " + seconds(text);
        }
        assert seconds("Roast 1 hour. Ten minutes before the end, baste.").equals(Arrays.asList(3600, 600));
        // Past a full stop a number in words starts a sentence. Digits after a short form go on with it: "1 Std. 30 Min."
        assert seconds("Roast 1 hr. Ten minutes later, turn.").equals(Arrays.asList(3600, 600)) && seconds("Roast 1 hr. 10 min.").equals(Collections.singletonList(4200));

        // An hour or a minute in words goes on as a number and its unit do.
        assert seconds("Bake for an hour and 20 minutes.").equals(Collections.singletonList(4800)) && seconds("Bake for one hour and 20 minutes.").equals(Collections.singletonList(4800));
        assert seconds("Peci eno uro in 20 minut.").equals(Collections.singletonList(4800)) && seconds("Eine Stunde und 20 Minuten backen.").equals(Collections.singletonList(4800)) && seconds("Cuire une heure et 20 minutes.").equals(Collections.singletonList(4800));
        assert seconds("Rest for an hour and a quarter.").equals(Collections.singletonList(4500)) && seconds("Bake for 1 hour and a quarter.").equals(Collections.singletonList(4500)) && seconds("Roast for an hour and a quarter until tender.").equals(Collections.singletonList(4500));
        assert seconds("Kuhaj 1 uro in četrt.").equals(Collections.singletonList(4500)) && seconds("Cook for a minute and a half.").equals(Collections.singletonList(90));
        assert seconds("Bake an hour and 10 minutes before the end.").equals(Arrays.asList(3600, 600));
        assert "an hour and 20 minutes".equals(Durations.find("Bake for an hour and 20 minutes.").get(0).text);
        // A quarter or a half of what is measured is none of the hour's.
        assert seconds("Simmer 1 hour and a quarter cup of stock add.").equals(Collections.singletonList(3600)) && seconds("Simmer an hour and a half cup of stock add.").equals(Collections.singletonList(3600));
        assert seconds("Simmer 1 hour and a half cup of stock add.").equals(Collections.singletonList(3600)) && seconds("Simmer an hour and a quarter of the stock add.").equals(Collections.singletonList(3600));
        assert seconds("Kuhaj uro in četrt litra vode dolij.").equals(Collections.singletonList(3600)) && seconds("Kuhaj uro in četrt ure počivaj.").equals(Arrays.asList(3600, 900));
        // Slovenian's hour and minute with no number.
        assert seconds("Peci uro in 20 minut.").equals(Collections.singletonList(4800)) && seconds("Kuhaj uro in četrt.").equals(Collections.singletonList(4500)) && seconds("Kuhaj minuto in pol.").equals(Collections.singletonList(90));
        assert seconds("Peci dobro uro.").equals(Collections.singletonList(3600)) && seconds("Pusti počivati uro ali dve.").equals(Collections.singletonList(3600)) && seconds("Kuhaj minuto ali dve.").equals(Collections.singletonList(60));
        assert seconds("Peci 2 uri in uro počivaj.").equals(Arrays.asList(7200, 3600)) && seconds("Peci uro, 20 minut pokrito.").equals(Arrays.asList(3600, 1200));
        assert seconds("Kuhaj uro in 10 minut pred koncem dodaj sir.").equals(Arrays.asList(3600, 600));
        // The clock is no hour, a speed is no minute, and neither is the end of another word.
        assert seconds("Kuhinjsko uro nastavi na 10 minut.").equals(Collections.singletonList(600)) && seconds("Nastavimo uro na 5 minut.").equals(Collections.singletonList(300));
        assert seconds("Poglej na uro in počakaj 5 minut.").equals(Collections.singletonList(300)) && seconds("Mešaj s 120 obrati na minuto.").isEmpty();
        assert seconds("Vklopi uro in peci 20 minut.").equals(Collections.singletonList(1200)) && seconds("Sproži uro.").isEmpty() && seconds("Poglej uro.").isEmpty();
        assert seconds("Nastavi si uro na 10 minut.").equals(Collections.singletonList(600)) && seconds("Uro nastavimo na 15 minut.").equals(Collections.singletonList(900)) && seconds("Meri z uro.").isEmpty();
        assert seconds("Navito rulado uro hladi.").equals(Collections.singletonList(3600)) && seconds("Kuhaj uro, nastavi pečico.").equals(Collections.singletonList(3600));
        assert seconds("Naredi kuro in 5 minut počakaj.").equals(Collections.singletonList(300));
        // A number with a long run of spaces in it is read in one pass.
        StringBuilder spaces = new StringBuilder("Peci 1");
        for (int i = 0; i < 200_000; i++) spaces.append(' ');
        long began = System.nanoTime();
        assert seconds(spaces + "½ ure.").equals(Collections.singletonList(5400)) && seconds(spaces + " and a half hours.").equals(Collections.singletonList(5400));
        assert System.nanoTime() - began < 5_000_000_000L : "slow: " + (System.nanoTime() - began) / 1_000_000 + " ms";
    }

    /** German number words, compound durations, and phrases that must not start a timer. */
    static void germanDurations() {
        assert seconds("Fünfundvierzig Minuten köcheln.").equals(Collections.singletonList(2700));
        assert seconds("Eineinhalb Stunden ruhen lassen.").equals(Collections.singletonList(5400));
        assert seconds("Anderthalb Stunden ruhen lassen.").equals(Collections.singletonList(5400));
        assert seconds("Dreiviertelstunde ziehen lassen.").equals(Collections.singletonList(2700));
        assert seconds("1 Std. 30 Min. schmoren.").equals(Collections.singletonList(5400));
        assert seconds("45 Minuten bis 1 Stunde backen.").equals(Collections.singletonList(2700));
        assert said("45 Minuten bis 1 Stunde backen.").equals(Arrays.asList(2700, 3600));
        assert seconds("Nicht länger als 10 Minuten kochen.").isEmpty();
        assert seconds("Um 18 Uhr servieren.").isEmpty();
        assert seconds("10 Minuten höchstens.").isEmpty();
    }

    static void plainText() {
        String markdown = "# Testo\r\n\r\nZmešaj **moko** in _sol_ v [skledi](https://x.y/z).\n\n\n- jajca\n* mleko\n\n![slika](https://x.y/a.jpg)<br>Pusti `10 min` počivati.\n\n---\nsnake_case_word ostane.";
        String plain = PlainText.fromMarkdown(markdown);
        assert plain.equals("Testo\n\nZmešaj moko in sol v skledi.\n\n• jajca\n• mleko\n\nPusti 10 min počivati.\n\nsnake_case_word ostane.") : plain;
        assert "Testo. Zmešaj moko in sol v skledi. jajca. mleko. Pusti 10 min počivati. snake_case_word ostane.".equals(PlainText.forSpeech(plain)) : PlainText.forSpeech(plain);
        assert "".equals(PlainText.fromMarkdown(null)) && "a < b & c".equals(PlainText.fromMarkdown("a &lt; b &amp; c"));
        // Only tags and comments go. A < before a number is text, as Markdown has it.
        assert "Rest until the core is <60 °C, then sear at >200 °C.".equals(PlainText.fromMarkdown("Rest until the core is <60 °C, then sear at >200 °C."));
        assert "bold and blue".equals(PlainText.fromMarkdown("<b>bold</b> and <span style=\"color: blue\">blue</span>"));
        assert "a b".equals(PlainText.fromMarkdown("a <!-- a note --> b")) && "x <= y".equals(PlainText.fromMarkdown("x <= y"));
    }
}

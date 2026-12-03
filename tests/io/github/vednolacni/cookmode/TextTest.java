// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import java.util.*;

/** Json, Amounts, Durations and PlainText: the pure helpers every other part relies on. */
public final class TextTest {
    public static void main(String[] args) {
        json();
        amounts();
        durations();
        frenchDurations();
        plainText();
        stepText();
        hints();
        frenchHints();
        settings();
        pictures();
        System.out.println("TextTest passed");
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
            "Se lever à 8 h précises.", "Le dîner doit être prêt pour 20 h.", "Commencer avant 18 h et servir après 20 h.", "Servir de 12 h à 14 h.", "Ouvert de 8 h à 12 h.", "Rendez-vous à une heure.", "Rendez-vous à une heure et demie.", "Rendez-vous vers une heure.", "Il est une heure du matin.", "Dès 7 h.", "Servir à 20:30."}) {
            assert seconds(clock).isEmpty() : clock + " " + seconds(clock);
        }
        // A limit is not the time to cook for: a timer at its end would ring after the food is done.
        for (String limit : new String[] {"Cuire moins d’une heure.", "Cuire moins de 10 minutes.", "Cuire jusqu’à 10 minutes.", "Cuire pas plus d'une heure.", "Cuire 10 minutes maximum.", "Cuire 10 minutes au plus.", "Cuire au maximum 10 minutes.", "Cuire sans dépasser 10 minutes.", "Cuire 1 heure au maximum."}) {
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
        values.put("kioskNode", "esphome.ks-kitchen_announce");
        Settings settings = new Settings(values);
        assert "tda_abc".equals(settings.apiToken) && settings.textSize == 34 && settings.textMost == 56;
        assert settings.tone == Settings.Tone.BEEPS && settings.mediaStream && settings.ringMinutes == 10 && !settings.swipeSteps && !settings.dockOnTop;
        assert "ks_kitchen".equals(settings.kioskNode);
        Settings defaults = new Settings(new HashMap<String, Object>());
        assert defaults.apiToken.isEmpty() && defaults.textSize == 28 && defaults.textMost == 44 && defaults.tone == Settings.Tone.ALARM && !defaults.mediaStream && defaults.ringMinutes == 3 && defaults.swipeSteps && defaults.dockOnTop;
        // A line break pasted along with the token would end up in the header's error, and so in the status.
        values.put("apiToken", " tda_\nabc\r\n");
        assert "tda_abc".equals(new Settings(values).apiToken);
        // The words are read by position, so the last ones show that both languages kept their order.
        assert "Delete".equals(Strings.ENGLISH.erase) && "More servings".equals(Strings.ENGLISH.moreServings) && "Start timer 5 min".equals(String.format(Strings.ENGLISH.startTimer, "5 min"));
        assert "Izbriši".equals(Strings.SLOVENIAN.erase) && "Manj porcij".equals(Strings.SLOVENIAN.fewerServings) && "Zaženi časovnik %s".equals(Strings.SLOVENIAN.startTimer);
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
        assert seconds("Kuhaj uro in pol litra juhe prilij.").isEmpty();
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
        assert seconds("Kuhaj uro in pol dl smetane prilij.").isEmpty();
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

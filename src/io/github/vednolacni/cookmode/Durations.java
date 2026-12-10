// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the durations a step's text mentions, such as "bake for 25 minutes", "kuhaj 10–15 min", "pol ure", "1½ ure",
 * "five minutes" or "1 Std. 30 Min.", so each one can become a timer. Knows English, Slovenian, German and French, all
 * at once, whatever language the plugin speaks. A wrong length burns food, so what is unclear, such as a clock time,
 * is left as plain text, and so is a time that only sets a limit.
 */
final class Durations {
    /** One duration in the text. A range such as 10–15 min times its lower end, the first moment to check. */
    static final class Found {
        final int start;
        final int end;
        final int seconds;
        /** The words as written, such as "10–15 min". */
        final String text;
        /**
         * False for a time that is said and is no timer, since it would ring after the food is done: the limit of "up to 10
         * minutes" and the upper end of "45 minutes to 1 hour".
         */
        final boolean timer;

        Found(int start, int end, int seconds, String text) {
            this(start, end, seconds, text, true);
        }

        Found(int start, int end, int seconds, String text, boolean timer) {
            this.start = start;
            this.end = end;
            this.seconds = seconds;
            this.text = text;
            this.timer = timer;
        }

        Found untimed() {
            return new Found(start, end, seconds, text, false);
        }
    }

    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    // Plain ASCII digits: on Android \d also matches digits that parseDouble cannot read. With a limit, so a text of
    // nothing but digits does not cost a pass over the rest of it for each one.
    private static final String WHOLE = "[0-9]{1,6}";
    private static final String GLYPHS = "½¼¾⅓⅔";
    /** What may stand between a whole number and its fraction: 1-1/2 and 1 and 1/2. */
    private static final String JOIN = "[ \\t]*[-–][ \\t]*|[ \\t]+(?:and|in|und|et)[ \\t]+";

    /**
     * Numbers spelled out, as a recipe told in sentences has them: "five minutes", "pet minut", "fünf Minuten". English,
     * Slovenian and German. French ones are not read yet.
     */
    private static final Map<String, Double> SPELLED = new LinkedHashMap<>();
    private static final String ENGLISH_ONES = "one|two|three|four|five|six|seven|eight|nine";
    private static final String ENGLISH_TENS = "twenty|thirty|forty|fifty|sixty|seventy|eighty|ninety";
    private static final String SLOVENIAN_ONES = "ena|dva|tri|štiri|pet|šest|sedem|osem|devet";
    private static final String SLOVENIAN_TEENS = "deset|enajst|dvanajst|trinajst|štirinajst|petnajst|šestnajst|sedemnajst|osemnajst|devetnajst";
    private static final String SLOVENIAN_TENS = "dvajset|trideset|štirideset|petdeset|šestdeset|sedemdeset|osemdeset|devetdeset";
    private static final String GERMAN_ONES = "ein|zwei|drei|vier|fünf|sechs|sieben|acht|neun";
    private static final String GERMAN_TENS = "zwanzig|dreißig|vierzig|fünfzig|sechzig|siebzig|achtzig|neunzig";
    static {
        counted(1, 1, ENGLISH_ONES + "|ten|eleven|twelve|thirteen|fourteen|fifteen|sixteen|seventeen|eighteen|nineteen");
        counted(20, 10, ENGLISH_TENS);
        counted(1, 1, SLOVENIAN_ONES + "|" + SLOVENIAN_TEENS);
        counted(20, 10, SLOVENIAN_TENS);
        // An hour and a minute are feminine, and after "po" or "v" the number takes another form: "po petih minutah".
        for (String one : new String[] {"eno", "ene", "eni"}) SPELLED.put(one, 1.0);
        for (String two : new String[] {"dve", "dveh", "dvema"}) SPELLED.put(two, 2.0);
        SPELLED.put("treh", 3.0);
        SPELLED.put("štirih", 4.0);
        for (String word : ("pet|šest|sedem|osem|devet|" + SLOVENIAN_TEENS + "|" + SLOVENIAN_TENS).split("\\|")) {
            SPELLED.put(word.equals("sedem") ? "sedmih" : word.equals("osem") ? "osmih" : word + "ih", SPELLED.get(word));
        }
        counted(1, 1, GERMAN_ONES + "|zehn|elf|zwölf|dreizehn|vierzehn|fünfzehn|sechzehn|siebzehn|achtzehn|neunzehn");
        counted(20, 10, GERMAN_TENS);
        for (String one : new String[] {"eine", "einer"}) SPELLED.put(one, 1.0);
        SPELLED.put("dreissig", 30.0);
        SPELLED.put("anderthalb", 1.5);
        SPELLED.put("eineinhalb", 1.5);
        SPELLED.put("zweieinhalb", 2.5);
        SPELLED.put("dreieinhalb", 3.5);
        SPELLED.put("viereinhalb", 4.5);
    }
    /** "twenty-five", "petindvajset" and "fünfundzwanzig", whose two parts add up. */
    private static final Pattern COMPOUND_PARTS = Pattern.compile(compounds("("), FLAGS);
    /**
     * A compound stands before its parts, or "twenty-five" would read as a range from twenty to five. Never the start of a
     * longer word. The many words are tried only where a letter stands, which keeps a long text of anything else quick.
     */
    private static final String WORD = "(?=\\p{L})(?:" + compounds("(?:") + "|" + String.join("|", SPELLED.keySet()) + ")(?!\\p{L})";
    /** "2 and a half hours" and "two and a half hours". Like "1 and 1/2", only a plural can follow it. */
    private static final String AND_A_HALF_MORE = "[ \\t]+and[ \\t]+a[ \\t]+half(?!\\p{L})";
    // What stands before it is short, so a number with a long run of spaces in it costs one pass and not one for each space.
    private static final Pattern HALVED = Pattern.compile("(" + WHOLE + "|" + WORD + ")" + AND_A_HALF_MORE, FLAGS);
    // A longer number before a word or a hyphen is something else: "Segrej na 180 in 1/2 ure peci."
    private static final String NUMBER = "(?:" + WHOLE + "[ \\t]*|[0-9]{1,2}(?:" + JOIN + "))?(?:[" + GLYPHS + "]|" + WHOLE + "[/⁄]" + WHOLE + ")|" + WHOLE + "(?:[.,]" + WHOLE + ")?"
        + "|" + WHOLE + AND_A_HALF_MORE + "|" + WORD + "(?:" + AND_A_HALF_MORE + ")?";
    // The whole part of a written fraction needs something after it, or 10/15 would read as 1 and 0/15.
    private static final Pattern NUMBER_PARTS = Pattern.compile("(?:(" + WHOLE + ")(?:[ \\t]+|" + JOIN + "))?(" + WHOLE + ")[/⁄](" + WHOLE + ")|(?:(" + WHOLE + ")(?:[ \\t]*|" + JOIN + "))?([" + GLYPHS + "])", FLAGS);
    /** The fractions anyone writes for a time. Any other pair is two numbers. */
    private static final Set<String> FRACTIONS = new HashSet<>(Arrays.asList("1/2", "1/3", "2/3", "1/4", "3/4"));

    /** A small number before a word or a spaced hyphen may close what comes before it: "Razreži na 4 in ½ ure mariniraj." */
    private static final Pattern JOINED_LOOSELY = Pattern.compile("[0-9]{1,2}(?:[ \\t]+(?:and|in|und|et)[ \\t]+|[ \\t]+[-–][ \\t]*|[ \\t]*[-–][ \\t]+).+", FLAGS);
    /** Forms of a unit that a fraction alone cannot take, so the number before it belongs to it. */
    private static final Set<String> ONLY_AFTER_MANY = new HashSet<>(Arrays.asList("uri", "ur", "urah", "urami", "hours", "hrs", "stunden", "minuti", "minut", "minutah", "minutami", "minutes", "mins", "minuten", "seconds", "secs", "sekundi", "sekund", "sekundah", "sekundami", "sekunden", "heures", "secondes"));
    private static final String[] HOUR_WORDS = {"hr", "hrs", "hour", "hours", "ura", "uro", "uri", "ure", "ur", "urah", "urami", "std", "stunde", "stunden", "heure", "heures"};
    private static final String[] MINUTE_WORDS = {"min", "mins", "minute", "minutes", "minuta", "minuto", "minuti", "minut", "minutah", "minutami", "minuten", "mn"};
    private static final String[] SECOND_WORDS = {"sec", "secs", "second", "seconds", "sek", "sekunda", "sekundo", "sekundi", "sekunde", "sekund", "sekundah", "sekundami", "sekunden", "seconde", "secondes"};
    /** Short forms, which may carry a full stop inside a longer duration such as "1 Std. 30 Min.". */
    private static final Set<String> ABBREVIATIONS = new HashSet<>(Arrays.asList("h", "hr", "hrs", "std", "min", "mins", "mn", "m", "sec", "secs", "sek", "s"));
    // A single letter counts only in lower case: S at the start of a sentence or an egg's size M is no unit.
    private static final String HOURS = "(?-i:h)|" + String.join("|", HOUR_WORDS);
    private static final String MINUTES = "(?-i:m)|" + String.join("|", MINUTE_WORDS);
    private static final String SECONDS = "(?-i:s)|" + String.join("|", SECOND_WORDS);

    /** A number or a range and its unit. Not after a slash or a colon, which would make it the end of 1/2 or 2:15. */
    private static final Pattern DURATION = Pattern.compile(
        "(?<![\\p{L}\\p{N}.,/⁄:])(" + NUMBER + ")(?:[ \\t]*(?:-|–|—|to|do|bis|à)[ \\t]*(" + NUMBER + "))?[ \\t]*(" + HOURS + "|" + MINUTES + "|" + SECONDS + ")(?!\\p{L})", FLAGS);
    /** A shorter part on the same line, as in "1 uro in 30 minut". A full stop or a joining word before it is checked apart. */
    private static final Pattern SECOND_PART = Pattern.compile("(\\.)?[ \\t]*(?:(and|in|und|et)[ \\t]+)?(" + WHOLE + "|" + WORD + ")[ \\t]*(" + MINUTES + "|" + SECONDS + ")(?!\\p{L})", FLAGS);
    /**
     * "Peci 2 h. 30 min pred koncem dodaj sir": a time counted back from the end is a timer of its own. After a joining word
     * only a named end splits it, since "1 hour and 30 minutes before serving" is one length. Past a full stop a new sentence
     * in capitals says nothing about the time before it.
     */
    private static final String AFTER_A_TIME = "(?:[ \\t]+|\\.[ \\t]+(?=(?-i:[a-z])))";
    private static final Pattern FROM_THE_END = Pattern.compile(AFTER_A_TIME + "(?:pred|before|prior|vor|avant)(?!\\p{L})", FLAGS);
    private static final Pattern BEFORE_THE_END = Pattern.compile(AFTER_A_TIME + "(?:pred[ \\t]+(?:koncem|iztekom|zaključkom)|before[ \\t]+(?:the[ \\t]+)?(?:end|finish)|prior[ \\t]+to[ \\t]+the[ \\t]+end|avant[ \\t]+la[ \\t]+fin|vor[ \\t]+(?:dem[ \\t]+)?(?:Ende|Schluss|Ablauf))(?!\\p{L})", FLAGS);
    /**
     * Half of the next word, not of the hour: "1 uro in pol litra juhe prilij". What is measured stands in the genitive, in
     * -a or -e, or is cut short. Words that end the same way and measure nothing are listed. Any other verb gives the shorter
     * time, which rings early and shows what it counted.
     */
    private static final String NOT_A_NOUN = "(?![ \\t]+(?:(?!(?:na|da|pa|za|če|ne|se|je|še|že|ga|vse|dlje|kasneje|pozneje|oziroma|počiva|vzhaja|kuha|peče|vre|krčka|ostane|miruje|marinira|\\p{L}+(?:ite|jte))(?!\\p{L}))\\p{L}*[ae]|l|dl|cl|ml|kg|dag|g|žl|kom)(?!\\p{L}))";
    /** The same in English, where what is measured is named: "1 hour and a quarter cup of stock". */
    private static final String NOT_A_MEASURE = "(?![ \\t]+(?:cups?|teaspoons?|tsp|tablespoons?|tbsp|pounds?|lbs?|ounces?|oz|sticks?|pints?|quarts?|gallons?|lit(?:er|re)s?|kilos?|kg|grams?|g|ml|dl|cl|l|of[ \\t]+(?:a|an|the))(?!\\p{L}))";
    /** Half a minute only as the last thing said: "10 minutes and a half cup of water" is ten minutes. */
    private static final Pattern CLAUSE_ENDS = Pattern.compile("[ \\t]*(?:[.,;:!?)]|\\r?\\n|$)");
    private static final Pattern AND_A_HALF = Pattern.compile("[ \\t]+(?:in[ \\t]+pol" + NOT_A_NOUN + "|and[ \\t]+a[ \\t]+half" + NOT_A_MEASURE + "|et[ \\t]+(?:1/2|½)(?![0-9/⁄])|et[ \\t]+demie(?![\\p{L}-])|et[ \\t]+demi(?=[ \\t]*(?:[.,;:!?)]|\\r?\\n|$)))(?!\\p{L})", FLAGS);
    /**
     * "1 heure et quart", "1 uro in četrt" and "1 hour and a quarter" are an hour and a quarter. Only hours take it, and
     * "quart de litre", "quart d'heure", "četrt litra" or "a quarter cup" is something else.
     */
    private static final Pattern AND_A_QUARTER = Pattern.compile("[ \\t]+(?:et[ \\t]+quart(?![\\p{L}-])(?![ \\t]+d(?:e|['’]))|in[ \\t]+četrt(?!\\p{L})" + NOT_A_NOUN + "|and[ \\t]+a[ \\t]+quarter(?!\\p{L})" + NOT_A_MEASURE + ")", FLAGS);
    /** The minutes of 1h30, which name no unit of their own. */
    private static final Pattern GLUED_MINUTES = Pattern.compile("([0-9]{1,2})(?![\\p{L}0-9])");
    /** The minutes of "1 h 30", only where nothing else can be meant: not "1 h 30 g sira", "1 h 30 °C" or a numbered list after a full stop. */
    private static final Pattern BARE_MINUTES = Pattern.compile("[ \\t]+([0-5][0-9])(?=[ \\t]*(?:[.,;:!?)](?![0-9])|\\r?\\n|$)|[ \\t]+(?:pri|na|v|do(?![ \\t]*[0-9]++[ \\t]*+(?!min))|at|on|over|bei|auf|im|à|au|aux|en|sur|dans|de|d['’]|avant|puis|pour|environ|et|ou|maximum|max)(?!\\p{L}))", FLAGS);
    /** "ob 18 h" and "at 7 h" say when, not how long. */
    private static final Pattern CLOCK_BEFORE = Pattern.compile("(?:^|[^\\p{L}])(?:ob|at|um|à|vers|dès)[ \\t]+$", FLAGS);
    /**
     * "up to 10 minutes", "največ 10 minut", "höchstens 10 Minuten" and "moins d'une heure" give a limit, and a timer for it
     * would ring after the food is done. Slovenian's "do 25 min" stays a time, as it also ends "pri 180 do 25 min".
     */
    private static final Pattern LIMIT_BEFORE = Pattern.compile("(?<!\\p{L})(?:"
        + "moins[ \\t]+d(?:e[ \\t]+|['’])|pas[ \\t]+plus[ \\t]+d(?:e[ \\t]+|['’])|jusqu['’]à[ \\t]+|au[ \\t]+(?:maximum|plus)[ \\t]+|sans[ \\t]+dépasser[ \\t]+"
        + "|(?:up[ \\t]+to|(?:no|not)[ \\t]+(?:more|longer)[ \\t]+than|at[ \\t]+(?:the[ \\t]+)?most|(?:less|fewer)[ \\t]+than|under|(?:a[ \\t]+)?maximum[ \\t]+of|maximum|max\\.?)[ \\t]+"
        + "|(?:največ(?:[ \\t]+do)?|najdlje|ne[ \\t]+(?:več|dlje)[ \\t]+(?:kot|od)|manj[ \\t]+(?:kot|od)|maksimalno|maks\\.?)[ \\t]+"
        + "|(?:höchstens|maximal|bis[ \\t]+zu|nicht[ \\t]+(?:länger|mehr)[ \\t]+als|weniger[ \\t]+als|unter)[ \\t]+"
        + ")$", FLAGS);
    /** "Blend on max 30 seconds" names a setting of the blender or the hob, and no limit. */
    private static final Pattern SETTING_BEFORE = Pattern.compile("(?<!\\p{L})(?:on|auf|na)[ \\t]+(?:maximum|max\\.?)[ \\t]+$", FLAGS);
    /** How far back a limit's words reach: "nicht länger als " is the longest. */
    private static final int LIMIT_REACH = 24;
    /**
     * "10 minutes maximum", "10 minutes at most" and "10 minutes au plus" say the same after the time. The words that also
     * count what comes next do so only as the last thing said: "20 minutes at most altitudes", "10 minut največ dvakrat".
     */
    private static final Pattern LIMIT_AFTER = Pattern.compile("[ \\t]*(?:maximum|max\\.?|au[ \\t]+(?:plus|maximum)|(?:at[ \\t]+(?:the[ \\t]+)?most|največ|höchstens)(?=[ \\t]*(?:[.,;:!?)]|\\r?\\n|$)))(?!\\p{L})", FLAGS);
    /** Hours of the afternoon and evening after avant, après and pour are a time of day: "prêt pour 20 h". */
    private static final Pattern LATE_CLOCK_BEFORE = Pattern.compile("(?:^|[^\\p{L}])(?:pour|avant|après)[ \\t]+$", FLAGS);
    /** "de 12 h à 14 h" and "entre 12 h et 14 h" open and close, when they are not hours of waiting: from 7 on it is a clock. */
    private static final Pattern CLOCK_SPAN = Pattern.compile("(?:[ \\t]*[0-5][0-9])?[ \\t]+(?:à|et)[ \\t]+[0-9]{1,2}(?:[ \\t]*h|[ \\t]+heures?)(?!\\p{L})", FLAGS);
    private static final Pattern DE_BEFORE = Pattern.compile("(?:^|[^\\p{L}])(?:de|entre)[ \\t]+$", FLAGS);
    /** The hour that closes "entre 12 h et 14 h" or "entre 23 h et 1 h", when the opening one is a clock. */
    private static final Pattern CLOCK_SPAN_BEFORE = Pattern.compile("(?:^|[^\\p{L}])entre[ \\t]+([0-9]{1,2})(?:[ \\t]*h|[ \\t]+heures?)(?:[ \\t]*[0-5][0-9])?[ \\t]+et[ \\t]+$", FLAGS);
    /** The words that open a choice of two times, that join its ends and that stand between two of them: "between 10 and 15 minutes", "10 ali 15 minut". */
    private static final String BETWEEN = "entre|between|med|zwischen";
    private static final String AND = "et|and|in|und";
    private static final String OR = "ou|or|ali|oder";
    /** "entre 1 h 15 et 1 h 30", "between 45 minutes and 1 hour": each end is a time of its own, and like a range only the lower one is timed. */
    private static final Pattern ENTRE_BEFORE = Pattern.compile("(?:^|[^\\p{L}])(?:" + BETWEEN + ")[ \\t]+$", FLAGS);
    private static final Pattern ET_BETWEEN = Pattern.compile("[ \\t]+(?:" + AND + ")[ \\t]+", FLAGS);
    /** "45 minutes to 1 hour" and "30 sekund do 1 minute": a range whose ends each name their unit. */
    private static final Pattern RANGE_WORD = Pattern.compile("[ \\t]+(?:to|do|bis|à)[ \\t]+", FLAGS);
    /** "45 min – 1 h" is one too. Between two times of one unit a dash mostly parts two things: "Sear 10 minutes - 30 minutes in the oven". */
    private static final Pattern RANGE_DASH = Pattern.compile("[ \\t]*[-–—][ \\t]*");
    /** How far back the word that opens "zwischen 45 Minuten und 1 Stunde" reaches, with the space after it and what stands before it. */
    private static final int BETWEEN_REACH = 12;
    /** The end of "a hundred and twenty minutes" is not its number. */
    private static final Pattern HUNDRED_BEFORE = Pattern.compile("(?<!\\p{L})(?:hundred(?:[ \\t]+and)?|sto|hundert)[ \\t]+$", FLAGS);
    /**
     * "kuhinjsko uro nastavi na 10 minut", "nastavi si uro", "vklopi uro", "meri z uro" and "poglej na uro" name the clock, not
     * an hour, and "na minuto" is a speed.
     */
    private static final String CLOCK_VERBS = "(?:nastav|navij|navit|naravna|vklop|vključ|sproži|pogle|zažen|požen)\\p{L}*";
    private static final Pattern CLOCK_NAMED_BEFORE = Pattern.compile("(?<!\\p{L})(?:na|z|s|kuhinjsko|" + CLOCK_VERBS + "(?:[ \\t]+(?:si|še))?)[ \\t]+$", FLAGS);
    /** How far back that reaches: the longest of the verbs, "si" and the spaces between them. */
    private static final int CLOCK_REACH = 32;
    /** "Uro nastavimo na 15 minut" says the same with the verb after it. */
    private static final Pattern CLOCK_NAMED_AFTER = Pattern.compile("[ \\t]+(?:si[ \\t]+)?" + CLOCK_VERBS + "(?!\\p{L})", FLAGS);
    /** "à 8 heures du matin" says when. */
    private static final Pattern CLOCK_AFTER = Pattern.compile("[ \\t]*(?:du[ \\t]+(?:matin|soir)|de[ \\t]+l['’]après-midi|de[ \\t]+la[ \\t]+nuit|pile|tapantes?|précises?)(?!\\p{L})", FLAGS);
    /** "entre 10 et 15 minutes", "between 10 and 15 minutes" and "10 ali 15 minut" name a choice, which times its lower end like a range. */
    private static final Pattern CHOICE_BEFORE = Pattern.compile("(?<![\\p{L}\\p{N}.,/⁄:])(?:(?:" + BETWEEN + ")[ \\t]+(" + NUMBER + ")[ \\t]+(?:" + AND + ")|(" + NUMBER + ")[ \\t]+(?:" + OR + "))[ \\t]+$", FLAGS);
    /** "18.30 h" is half past six in the evening, and "1.30 h" may be a clock's way of writing an hour and a half, or not. */
    private static final Pattern CLOCK_TIME = Pattern.compile("(?:[4-9]|[1-2][0-9])\\.[0-9]{2}|[0-3][.,](?:15|30|45)");
    /** A lone letter before an apostrophe starts a word: "Ajouter 2 s’il en faut", "mettre 5 m’en". */
    private static final Pattern ELIDED = Pattern.compile("['’]");
    /** In Slovenian "s" is also the word for "with": "razdeli na 4 s pomočjo žlice", "stepi 2 s sladkorjem". */
    private static final Pattern WITH_SOMETHING = Pattern.compile("[ \\t]+\\p{L}*(?:om|em|jo|ami|mi)(?!\\p{L})", FLAGS);

    private static final Map<String, Integer> PHRASES = new LinkedHashMap<>();
    static {
        // Longest first, so "an hour and a half" is not read as "an hour".
        PHRASES.put("three-quarters of an hour", 2700);
        PHRASES.put("three quarters of an hour", 2700);
        PHRASES.put("a quarter of an hour", 900);
        PHRASES.put("quarter of an hour", 900);
        PHRASES.put("an hour and a half", 5400);
        PHRASES.put("half an hour", 1800);
        PHRASES.put("half a minute", 30);
        PHRASES.put("half hour", 1800);
        PHRASES.put("one minute", 60);
        PHRASES.put("one hour", 3600);
        PHRASES.put("a minute", 60);
        PHRASES.put("an hour", 3600);
        PHRASES.put("tri četrt ure", 2700);
        PHRASES.put("tričetrt ure", 2700);
        PHRASES.put("3 četrt ure", 2700);
        PHRASES.put("poldrugo uro", 5400);
        PHRASES.put("uro in pol", 5400);
        PHRASES.put("četrt ure", 900);
        PHRASES.put("eno uro in pol", 5400);
        PHRASES.put("eno minuto", 60);
        PHRASES.put("pol minute", 30);
        PHRASES.put("pol ure", 1800);
        PHRASES.put("eno uro", 3600);
        // An hour and a minute with no number, as in "peci uro in 20 minut" and "še minuto ali dve".
        PHRASES.put("minuto", 60);
        PHRASES.put("uro", 3600);
        PHRASES.put("dreiviertelstunde", 2700);
        PHRASES.put("eineinhalb stunden", 5400);
        PHRASES.put("anderthalb stunden", 5400);
        PHRASES.put("viertelstunde", 900);
        PHRASES.put("halben stunde", 1800);
        PHRASES.put("halbe stunde", 1800);
        PHRASES.put("eine stunde", 3600);
        PHRASES.put("eine minute", 60);
        PHRASES.put("trois quarts d'heure", 2700);
        PHRASES.put("3 quarts d'heure", 2700);
        PHRASES.put("un quart d'heure", 900);
        PHRASES.put("quart d'heure", 900);
        PHRASES.put("une heure et demie", 5400);
        PHRASES.put("une heure et quart", 4500);
        PHRASES.put("une minute et demie", 90);
        PHRASES.put("une demi-heure", 1800);
        PHRASES.put("une demi heure", 1800);
        PHRASES.put("demi-heure", 1800);
        PHRASES.put("une demi-minute", 30);
        PHRASES.put("une minute", 60);
        PHRASES.put("une heure", 3600);
    }
    /** The French phrases an hour long or more, which may also be a time of day: "à une heure et demie". */
    private static final Set<String> FRENCH_HOURS = new HashSet<>(Arrays.asList("une heure et demie", "une heure et quart", "une heure"));
    /** One hour or one minute and nothing more, which may go on as a number and its unit do: "an hour and 20 minutes", "uro in četrt". */
    private static final Set<String> ONE_UNIT = new HashSet<>(Arrays.asList("one minute", "one hour", "a minute", "an hour", "eno minuto", "eno uro", "minuto", "uro", "eine stunde", "eine minute", "une minute", "une heure"));
    /** The hour and the minute with no number before them. */
    private static final Set<String> BARE = new HashSet<>(Arrays.asList("minuto", "uro"));
    private static final Pattern PHRASE = phrasePattern();
    /**
     * A phrase is part of something longer: "½ an hour" is no hour, and "dve in pol ure" is no half hour. What the table
     * does not hold gets no chip, like anything else unclear. A bare number before it counts for nothing: "Peci na 180 pol ure."
     */
    private static final Pattern LONGER_BEFORE = Pattern.compile(
        "(?:[" + GLYPHS + "]|[0-9][/⁄][0-9]{1,2}|(?<!\\p{L})(?:half|quarters?|thirds?|demie?|quarts?|tiers)"
            + "|(?:(?<![0-9.,/⁄])[0-9]{1,2}|(?<!\\p{L})(?:one|two|three|four|five|six|ena|eno|dve|dva|tri|štiri|pet|šest|un|une|deux|trois|quatre|cinq|sept|huit|neuf|dix))[ \\t]+(?:and|in|und|et)(?:[ \\t]+a)?)"
            + "(?:[ \\t]+of)?[ \\t]*$", FLAGS);

    /** Timers longer than a day are a recipe's resting or proofing note, not a timer. */
    private static final int MAX_SECONDS = 24 * 60 * 60;

    private Durations() {}

    private static Pattern phrasePattern() {
        StringBuilder names = new StringBuilder();
        for (String phrase : PHRASES.keySet()) {
            if (names.length() > 0) names.append('|');
            names.append(phrase.replace(" ", "[ \\t]+").replace("'", "['’]"));
            if (phrase.endsWith(" pol")) names.append(NOT_A_NOUN);
            if (phrase.endsWith(" and a half")) names.append(NOT_A_MEASURE);
        }
        return Pattern.compile("(?<![\\p{L}\\p{N}])(?:" + names + ")(?!\\p{L})", FLAGS);
    }

    private static void counted(int from, int step, String words) {
        int value = from;
        for (String word : words.split("\\|")) {
            SPELLED.put(word, (double) value);
            value += step;
        }
    }

    /** The compound numbers of the three languages, with each part in a group that opens as said. */
    private static String compounds(String open) {
        return open + ENGLISH_TENS + ")[- ]" + open + ENGLISH_ONES + ")"
            + "|" + open + SLOVENIAN_ONES + ")in" + open + SLOVENIAN_TENS + ")(?:ih)?"
            + "|" + open + GERMAN_ONES + ")und" + open + GERMAN_TENS + "|dreissig)";
    }

    /** The durations to offer a timer for. */
    static List<Found> find(String text) {
        return find(text, MAX_SECONDS);
    }

    /** The same for what can use a longer wait than a timer runs. */
    static List<Found> find(String original, int most) {
        List<Found> timers = new ArrayList<>();
        for (Found one : said(original, most)) {
            if (one.timer) timers.add(one);
        }
        return timers;
    }

    /** Every duration the text says, also a limit and the upper end of a range, which are no timers. This tells a time from an amount. */
    static List<Found> said(String text) {
        return said(text, MAX_SECONDS);
    }

    /** The same for what can use a longer wait than a timer runs. */
    static List<Found> said(String original, int most) {
        List<Found> found = new ArrayList<>();
        if (original == null || original.isEmpty()) return found;
        // French sets a no-break space between a number and its unit. Each stands for one space, so places stay the same.
        String text = original.replace('\u00A0', ' ').replace('\u202F', ' ').replace('\u2009', ' ');
        Matcher matcher = DURATION.matcher(text);
        while (matcher.find()) {
            Found one = numbered(text, matcher, most);
            if (one != null) found.add(one);
        }
        Matcher phrase = PHRASE.matcher(text);
        while (phrase.find()) {
            Found one = phrased(text, phrase, most);
            if (one != null) found.add(one);
        }
        // A number and its unit come before a phrase that starts in the same place, as "eno uro" is both.
        Collections.sort(found, (a, b) -> Integer.compare(a.start, b.start));
        List<Found> apart = new ArrayList<>();
        int end = 0;
        boolean between = false;
        Found last = null;
        for (Found one : found) {
            if (one.start < end) continue;
            // The upper end of "entre 1 h 15 et 1 h 30" or of "45 minutes to 1 hour" rings too late, so it is no timer. A range
            // written with a dash goes from one unit up to the next.
            String gap = text.substring(end, one.start);
            boolean rises = last != null && one.seconds > last.seconds;
            boolean nextUnit = rises && (last.seconds < 60 && one.seconds >= 60 || last.seconds < 3600 && one.seconds >= 3600);
            boolean worded = last != null && (between && ET_BETWEEN.matcher(gap).matches() || RANGE_WORD.matcher(gap).matches());
            // The shorter end may come second, as in "between 1 hour and 30 minutes" or "from 1 hour to 30 minutes", unless it
            // is counted back from the end: "1 uro do 10 minut pred koncem".
            boolean falls = worded && one.seconds < last.seconds && lookingAt(FROM_THE_END, text, one.end) == null;
            boolean upper = worded && one.seconds >= last.seconds || nextUnit && RANGE_DASH.matcher(gap).matches();
            between = !upper && !falls && ENTRE_BEFORE.matcher(text.substring(Math.max(0, one.start - BETWEEN_REACH), one.start)).find();
            if (falls) apart.set(apart.size() - 1, last.untimed());
            end = one.end;
            last = one;
            apart.add(upper ? one.untimed() : one);
        }
        return apart;
    }

    /** A duration in words alone, such as "half an hour" or "uro in pol", and what it goes on with. */
    private static Found phrased(String text, Matcher phrase, int most) {
        int start = phrase.start();
        if (LONGER_BEFORE.matcher(text.substring(Math.max(0, start - 24), start)).find()) return null;
        String key = phrase.group().toLowerCase(Locale.ROOT).replaceAll("[ \\t]+", " ").replace('’', '\'');
        Integer seconds = PHRASES.get(key);
        if (seconds == null) return null;
        if (FRENCH_HOURS.contains(key) && (CLOCK_BEFORE.matcher(text.substring(Math.max(0, start - 8), start)).find() || lookingAt(CLOCK_AFTER, text, phrase.end()) != null)) return null;
        if (BARE.contains(key) && (CLOCK_NAMED_BEFORE.matcher(text.substring(Math.max(0, start - CLOCK_REACH), start)).find() || lookingAt(CLOCK_NAMED_AFTER, text, phrase.end()) != null)) return null;
        boolean limit = limited(text, start) || lookingAt(LIMIT_AFTER, text, phrase.end()) != null;
        int end = phrase.end();
        double total = seconds;
        if (ONE_UNIT.contains(key)) {
            boolean between = ENTRE_BEFORE.matcher(text.substring(Math.max(0, start - BETWEEN_REACH), start)).find();
            Rest rest = rest(text, end, seconds, null, between);
            if (rest != null) {
                total += rest.seconds;
                end = rest.end;
                limit |= lookingAt(LIMIT_AFTER, text, end) != null;
            }
        }
        if (total > most) return null;
        return new Found(start, end, (int) Math.round(total), text.substring(start, end), !limit);
    }

    /** What a duration goes on with after its first unit. */
    private static final class Rest {
        final double seconds;
        final int end;

        Rest(double seconds, int end) {
            this.seconds = seconds;
            this.end = end;
        }
    }

    /**
     * The rest of a duration: the 30 of "1 h 30", the half of "2 uri in pol", the minutes of "an hour and 20 minutes". unit is
     * the unit as written, or null after a phrase such as "an hour", which takes no bare minutes. After "between" a joining
     * word starts the upper end, as in "between 1 hour and 90 minutes", unless that end comes after it: "between 1 hour and
     * 30 minutes and 2 hours".
     */
    private static Rest rest(String text, int end, int first, String unit, boolean between) {
        Matcher glued = "h".equals(unit) ? lookingAt(GLUED_MINUTES, text, end) : null;
        Matcher half = first >= 60 ? lookingAt(AND_A_HALF, text, end) : null;
        Matcher quarter = first == 3600 ? lookingAt(AND_A_QUARTER, text, end) : null;
        if (first == 60 && half != null && lookingAt(CLAUSE_ENDS, text, half.end()) == null) half = null;
        Matcher second = lookingAt(SECOND_PART, text, end);
        Matcher bare = first == 3600 && unit != null ? lookingAt(BARE_MINUTES, text, end) : null;
        boolean joined = second != null && second.group(1) == null && second.group(2) != null;
        boolean ownTime = second != null && (second.group(1) != null && lookingAt(FROM_THE_END, text, second.end()) != null || joined && lookingAt(BEFORE_THE_END, text, second.end()) != null || joined && between && lookingAt(ET_BETWEEN, text, second.end()) == null);
        if (glued != null) return new Rest(Integer.parseInt(glued.group(1)) * 60, glued.end());
        if (half != null) return new Rest(first / 2.0, half.end());
        if (quarter != null) return new Rest(900, quarter.end());
        // Only a smaller unit belongs to the first, and past a full stop only digits after a short form:
        // "Peci 30 minut. 10 minut pred koncem dodaj sir." is two timers, and so is "Roast 1 hr. Ten minutes later, turn."
        boolean inWords = second != null && Character.isLetter(second.group(3).charAt(0));
        if (second != null && !ownTime && unit(second.group(4)) < first && (second.group(1) == null || !inWords && unit != null && ABBREVIATIONS.contains(unit.toLowerCase(Locale.ROOT)))) {
            double more = value(second.group(3));
            boolean lone = inWords && second.group(4).length() == 1;
            if (!Double.isNaN(more) && !lone) return new Rest(more * unit(second.group(4)), second.end());
        }
        if (bare != null) return new Rest(Integer.parseInt(bare.group(1)) * 60, bare.end(1));
        return null;
    }

    private static Found numbered(String text, Matcher matcher, int most) {
        String number = matcher.group(1);
        String upper = matcher.group(2);
        String unit = matcher.group(3);
        int start = matcher.start();
        // A larger number first makes no range. "Peci pri 180 do 25 min" is at 180 degrees, up to 25 minutes.
        if (upper != null && value(upper) <= value(number)) {
            number = upper;
            upper = null;
            start = matcher.start(2);
        }
        int first = unit(unit);
        int end = matcher.end();
        boolean loose = JOINED_LOOSELY.matcher(matcher.group(1)).matches() || matcher.group(2) != null && JOINED_LOOSELY.matcher(matcher.group(2)).matches();
        boolean halved = HALVED.matcher(matcher.group(1)).matches() || matcher.group(2) != null && HALVED.matcher(matcher.group(2)).matches();
        if ((loose || halved) && !ONLY_AFTER_MANY.contains(unit.toLowerCase(Locale.ROOT))) return null;
        // After a number in words a lone letter is no unit, and the end of "forty-five" or of "a hundred and twenty" is not the number.
        boolean spelled = Character.isLetter(number.charAt(0));
        if ((spelled || upper != null && Character.isLetter(upper.charAt(0))) && unit.length() == 1) return null;
        if (spelled && start > 0 && "-–—".indexOf(text.charAt(start - 1)) >= 0) return null;
        if (spelled && HUNDRED_BEFORE.matcher(text.substring(Math.max(0, start - 16), start)).find()) return null;
        if (first == 3600 && CLOCK_TIME.matcher(number).matches()) return null;
        if (first == 3600 && CLOCK_BEFORE.matcher(text.substring(Math.max(0, start - 8), start)).find()) return null;
        if (first == 3600 && lookingAt(CLOCK_AFTER, text, end) != null) return null;
        boolean limit = limited(text, start) || lookingAt(LIMIT_AFTER, text, end) != null;
        if (first == 3600 && unit.equalsIgnoreCase("h") && value(number) >= 13 && value(number) <= 23 && LATE_CLOCK_BEFORE.matcher(text.substring(Math.max(0, start - 8), start)).find()) return null;
        Matcher opening = first == 3600 && upper == null ? CLOCK_SPAN_BEFORE.matcher(text.substring(Math.max(0, start - 24), start)) : null;
        if (opening != null && opening.find() && Integer.parseInt(opening.group(1)) >= 7) return null;
        if (first == 3600 && upper == null && value(number) >= 7 && DE_BEFORE.matcher(text.substring(Math.max(0, start - 8), start)).find() && lookingAt(CLOCK_SPAN, text, end) != null) return null;
        if (unit.length() == 1 && end < text.length() && ELIDED.matcher(text.substring(end, end + 1)).matches()) return null;
        if (end < text.length() && Character.isDigit(text.charAt(end)) && !unit.equals("h")) return null;
        if (unit.equals("s") && lookingAt(WITH_SOMETHING, text, end) != null) return null;
        double value = value(number);
        if (Double.isNaN(value)) return null;
        // "eno uro" is also a phrase, and like one it may be part of something longer.
        if (spelled && value == 1 && upper == null && LONGER_BEFORE.matcher(text.substring(Math.max(0, start - 24), start)).find()) return null;
        boolean between = upper == null && ENTRE_BEFORE.matcher(text.substring(Math.max(0, start - BETWEEN_REACH), start)).find();
        // "entre 10 et 15 minutes" and "10 or 15 minutes" time 10, as "10 à 15 minutes" does, and never 15.
        boolean chosen = false;
        Matcher choice = upper == null ? CHOICE_BEFORE.matcher(text.substring(Math.max(0, start - 40), start)) : null;
        if (choice != null && choice.find()) {
            String other = choice.group(1) != null ? choice.group(1) : choice.group(2);
            double lower = value(other);
            if (Double.isNaN(lower)) return null;
            if (Character.isLetter(other.charAt(0)) && unit.length() == 1) return null;
            // A limit before the choice holds for both of its times, whichever comes first: "up to 15 or 10 minutes".
            int from = Math.max(0, start - 40) + choice.start();
            limit |= limited(text, from);
            if (lower <= value) {
                value = lower;
                start = from;
                chosen = true;
            }
        }
        // "Peci na 200,30 min" is a temperature and a time with the space left out, not 200 and a bit minutes.
        if (first < 3600 && value >= 100 && (number.indexOf('.') >= 0 || number.indexOf(',') >= 0)) return null;
        double seconds = value * first;
        // A range times its lower end alone.
        Rest rest = upper == null ? rest(text, end, first, unit, between) : null;
        if (rest != null) {
            seconds += rest.seconds;
            end = rest.end;
        }
        // "entre 1 et 2 h 30" times the 1 alone: the 30 belongs to the upper end.
        if (chosen) seconds = value * first;
        // The limit may come after the whole of it: "1 heure et 30 minutes maximum", "1 h 30 max".
        limit |= lookingAt(LIMIT_AFTER, text, end) != null;
        // Past a day only a whole number before a plural counts: "48 ur", not an oven's "180 uro in pol".
        if (seconds > MAX_SECONDS && (value != Math.floor(value) || !(unit.equalsIgnoreCase("h") || unit.equalsIgnoreCase("hr") || unit.equalsIgnoreCase("std") || ONLY_AFTER_MANY.contains(unit.toLowerCase(Locale.ROOT))))) return null;
        if (seconds > most) return null;
        int total = (int) Math.round(seconds);
        if (total <= 0) return null;
        return new Found(start, end, total, text.substring(start, end).trim(), !limit);
    }

    /** Whether the words before a time that starts here make it a limit. */
    private static boolean limited(String text, int start) {
        String before = text.substring(Math.max(0, start - LIMIT_REACH), start);
        return LIMIT_BEFORE.matcher(before).find() && !SETTING_BEFORE.matcher(before).find();
    }

    private static Matcher lookingAt(Pattern pattern, String text, int from) {
        Matcher matcher = pattern.matcher(text);
        matcher.region(from, text.length());
        // The lookbehind and start checks of the patterns must see what comes before the region.
        matcher.useTransparentBounds(true);
        matcher.useAnchoringBounds(false);
        return matcher.lookingAt() ? matcher : null;
    }

    /** A duration as a timer shows it: 45 s, 12:00, 1:05:00. */
    static String clock(int seconds) {
        int hours = seconds / 3600;
        int minutes = seconds / 60 % 60;
        int rest = seconds % 60;
        if (hours > 0) return String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, rest);
        return String.format(Locale.ROOT, "%d:%02d", minutes, rest);
    }

    /** The value of a number spelled out, such as "five", "twenty-five" or "petindvajset", or NaN. */
    private static double spelled(String number) {
        String word = number.toLowerCase(Locale.ROOT);
        Double known = SPELLED.get(word);
        if (known != null) return known;
        Matcher parts = COMPOUND_PARTS.matcher(word);
        if (!parts.matches()) return Double.NaN;
        for (int group = 1; group < parts.groupCount(); group += 2) {
            if (parts.group(group) == null) continue;
            // Letters that only fold onto these ones match the pattern and are in no table.
            Double one = SPELLED.get(parts.group(group));
            Double other = SPELLED.get(parts.group(group + 1));
            return one == null || other == null ? Double.NaN : one + other;
        }
        return Double.NaN;
    }

    /** The number's value, or NaN when it has none, as with 1/0. */
    private static double value(String number) {
        Matcher halved = HALVED.matcher(number);
        if (halved.matches()) return value(halved.group(1)) + 0.5;
        if (Character.isLetter(number.charAt(0))) return spelled(number);
        Matcher parts = NUMBER_PARTS.matcher(number);
        try {
            if (!parts.matches()) return Double.parseDouble(number.replace(',', '.'));
            if (parts.group(5) != null) return (parts.group(4) == null ? 0 : Double.parseDouble(parts.group(4))) + glyph(parts.group(5));
            String upper = parts.group(2);
            double top = Double.parseDouble(upper);
            double below = Double.parseDouble(parts.group(3));
            double whole = parts.group(1) == null ? 0 : Double.parseDouble(parts.group(1));
            if (FRACTIONS.contains(upper + "/" + parts.group(3))) return whole + top / below;
            if (parts.group(1) != null) return Double.NaN;
            // A slash between two whole numbers is a choice, and like a range it times the first moment to check: 10/15 min.
            if (top > 1 && top < below) return top;
            // 1<sup>1</sup>&frasl;<sub>2</sub> comes out as 11⁄2.
            boolean lostItsSpace = upper.length() == 2 && FRACTIONS.contains(upper.charAt(1) + "/" + parts.group(3));
            return lostItsSpace ? (upper.charAt(0) - '0') + (upper.charAt(1) - '0') / below : Double.NaN;
        } catch (NumberFormatException unreadable) {
            return Double.NaN;
        }
    }

    private static double glyph(String glyph) {
        switch (glyph) {
            case "½": return 0.5;
            case "¼": return 0.25;
            case "¾": return 0.75;
            case "⅓": return 1.0 / 3;
            default: return 2.0 / 3;
        }
    }

    private static int unit(String unit) {
        String lower = unit.toLowerCase(Locale.ROOT);
        if (lower.equals("h") || Arrays.asList(HOUR_WORDS).contains(lower)) return 3600;
        if (lower.equals("m") || Arrays.asList(MINUTE_WORDS).contains(lower)) return 60;
        return 1;
    }
}

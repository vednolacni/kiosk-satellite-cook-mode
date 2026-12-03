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
 * Finds the durations a step's text mentions, such as "bake for 25 minutes", "kuhaj 10–15 min", "pol ure", "1½ ure" or
 * "1 Std. 30 Min.", so each one can become a timer. Knows English, Slovenian, German and French, all at once, whatever
 * language the plugin speaks. A wrong length burns food, so
 * what is unclear, such as a clock time, is left as plain text.
 */
final class Durations {
    /** One duration in the text. A range such as 10–15 min times its lower end, the first moment to check. */
    static final class Found {
        final int start;
        final int end;
        final int seconds;
        /** The words as written, such as "10–15 min". */
        final String text;

        Found(int start, int end, int seconds, String text) {
            this.start = start;
            this.end = end;
            this.seconds = seconds;
            this.text = text;
        }
    }

    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    // Plain ASCII digits: on Android \d also matches digits that parseDouble cannot read. With a limit, so a text of
    // nothing but digits does not cost a pass over the rest of it for each one.
    private static final String WHOLE = "[0-9]{1,6}";
    private static final String GLYPHS = "½¼¾⅓⅔";
    /** What may stand between a whole number and its fraction: 1-1/2 and 1 and 1/2. */
    private static final String JOIN = "[ \\t]*[-–][ \\t]*|[ \\t]+(?:and|in|und|et)[ \\t]+";
    // A longer number before a word or a hyphen is something else: "Segrej na 180 in 1/2 ure peci."
    private static final String NUMBER = "(?:" + WHOLE + "[ \\t]*|[0-9]{1,2}(?:" + JOIN + "))?(?:[" + GLYPHS + "]|" + WHOLE + "[/⁄]" + WHOLE + ")|" + WHOLE + "(?:[.,]" + WHOLE + ")?";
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
    private static final Pattern SECOND_PART = Pattern.compile("(\\.)?[ \\t]*(?:(and|in|und|et)[ \\t]+)?(" + WHOLE + ")[ \\t]*(" + MINUTES + "|" + SECONDS + ")(?!\\p{L})", FLAGS);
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
    /** Half a minute only as the last thing said: "10 minutes and a half cup of water" is ten minutes. */
    private static final Pattern CLAUSE_ENDS = Pattern.compile("[ \\t]*(?:[.,;:!?)]|\\r?\\n|$)");
    private static final Pattern AND_A_HALF = Pattern.compile("[ \\t]+(?:in[ \\t]+pol" + NOT_A_NOUN + "|and[ \\t]+a[ \\t]+half|et[ \\t]+(?:1/2|½)(?![0-9/⁄])|et[ \\t]+demie(?![\\p{L}-])|et[ \\t]+demi(?=[ \\t]*(?:[.,;:!?)]|\\r?\\n|$)))(?!\\p{L})", FLAGS);
    /** "1 heure et quart" is an hour and a quarter. Only hours take it, and "quart de litre" or "quart d'heure" is something else. */
    private static final Pattern AND_A_QUARTER = Pattern.compile("[ \\t]+et[ \\t]+quart(?![\\p{L}-])(?![ \\t]+d(?:e|['’]))", FLAGS);
    /** The minutes of 1h30, which name no unit of their own. */
    private static final Pattern GLUED_MINUTES = Pattern.compile("([0-9]{1,2})(?![\\p{L}0-9])");
    /** The minutes of "1 h 30", only where nothing else can be meant: not "1 h 30 g sira", "1 h 30 °C" or a numbered list after a full stop. */
    private static final Pattern BARE_MINUTES = Pattern.compile("[ \\t]+([0-5][0-9])(?=[ \\t]*(?:[.,;:!?)](?![0-9])|\\r?\\n|$)|[ \\t]+(?:pri|na|v|do(?![ \\t]*[0-9]++[ \\t]*+(?!min))|at|on|over|bei|auf|im|à|au|aux|en|sur|dans|de|d['’]|avant|puis|pour|environ)(?!\\p{L}))", FLAGS);
    /** "ob 18 h" and "at 7 h" say when, not how long. */
    private static final Pattern CLOCK_BEFORE = Pattern.compile("(?:^|[^\\p{L}])(?:ob|at|um|à|vers|dès)[ \\t]+$", FLAGS);
    /** "moins d'une heure" and "jusqu'à 10 minutes" give a limit, and a timer for it would ring after the food is done. */
    private static final Pattern LIMIT_BEFORE = Pattern.compile("(?<!\\p{L})(?:moins[ \\t]+d(?:e[ \\t]+|['’])|pas[ \\t]+plus[ \\t]+d(?:e[ \\t]+|['’])|jusqu['’]à[ \\t]+|au[ \\t]+(?:maximum|plus)[ \\t]+|sans[ \\t]+dépasser[ \\t]+)$", FLAGS);
    /** "10 minutes maximum" and "10 minutes au plus" say the same after the time. */
    private static final Pattern LIMIT_AFTER = Pattern.compile("[ \\t]*(?:maximum|max\\.?|au[ \\t]+(?:plus|maximum))(?!\\p{L})", FLAGS);
    /** Hours of the afternoon and evening after avant, après and pour are a time of day: "prêt pour 20 h". */
    private static final Pattern LATE_CLOCK_BEFORE = Pattern.compile("(?:^|[^\\p{L}])(?:pour|avant|après)[ \\t]+$", FLAGS);
    /** "de 12 h à 14 h" opens and closes, when it is not hours of waiting: from 7 on it is a clock. */
    private static final Pattern CLOCK_SPAN = Pattern.compile("[ \\t]+à[ \\t]+[0-9]{1,2}(?:[ \\t]*h|[ \\t]+heures?)(?!\\p{L})", FLAGS);
    private static final Pattern DE_BEFORE = Pattern.compile("(?:^|[^\\p{L}])(?:de|entre)[ \\t]+$", FLAGS);
    /** "à 8 heures du matin" says when. */
    private static final Pattern CLOCK_AFTER = Pattern.compile("[ \\t]*(?:du[ \\t]+(?:matin|soir)|de[ \\t]+l['’]après-midi|de[ \\t]+la[ \\t]+nuit|pile|tapantes?|précises?)(?!\\p{L})", FLAGS);
    /** "entre 10 et 15 minutes" and "10 ou 15 minutes" name a choice, which times its lower end like a range. */
    private static final Pattern CHOICE_BEFORE = Pattern.compile("(?<![\\p{L}\\p{N}.,/⁄:])(?:entre[ \\t]+(" + NUMBER + ")[ \\t]+et|(" + NUMBER + ")[ \\t]+ou)[ \\t]+$", FLAGS);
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
        PHRASES.put("dreiviertelstunde", 2700);
        PHRASES.put("eineinhalb stunden", 5400);
        PHRASES.put("anderthalb stunden", 5400);
        PHRASES.put("viertelstunde", 900);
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
        }
        return Pattern.compile("(?<![\\p{L}\\p{N}])(?:" + names + ")(?!\\p{L})", FLAGS);
    }

    static List<Found> find(String text) {
        return find(text, MAX_SECONDS);
    }

    /** The same for what can use a longer wait than a timer runs. */
    static List<Found> find(String original, int most) {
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
            if (LONGER_BEFORE.matcher(text.substring(Math.max(0, phrase.start() - 24), phrase.start())).find()) continue;
            String key = phrase.group().toLowerCase(Locale.ROOT).replaceAll("[ \\t]+", " ").replace('’', '\'');
            Integer seconds = PHRASES.get(key);
            if (LIMIT_BEFORE.matcher(text.substring(Math.max(0, phrase.start() - 20), phrase.start())).find()) continue;
            if (FRENCH_HOURS.contains(key) && (CLOCK_BEFORE.matcher(text.substring(Math.max(0, phrase.start() - 8), phrase.start())).find() || lookingAt(CLOCK_AFTER, text, phrase.end()) != null)) continue;
            if (seconds != null) found.add(new Found(phrase.start(), phrase.end(), seconds, phrase.group()));
        }
        Collections.sort(found, (a, b) -> Integer.compare(a.start, b.start));
        List<Found> apart = new ArrayList<>();
        int end = 0;
        for (Found one : found) {
            if (one.start < end) continue;
            apart.add(one);
            end = one.end;
        }
        return apart;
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
        if (loose && !ONLY_AFTER_MANY.contains(unit.toLowerCase(Locale.ROOT))) return null;
        if (first == 3600 && CLOCK_TIME.matcher(number).matches()) return null;
        if (first == 3600 && CLOCK_BEFORE.matcher(text.substring(Math.max(0, start - 8), start)).find()) return null;
        if (first == 3600 && lookingAt(CLOCK_AFTER, text, end) != null) return null;
        if (LIMIT_BEFORE.matcher(text.substring(Math.max(0, start - 20), start)).find() || lookingAt(LIMIT_AFTER, text, end) != null) return null;
        if (first == 3600 && unit.equalsIgnoreCase("h") && value(number) >= 13 && value(number) <= 23 && LATE_CLOCK_BEFORE.matcher(text.substring(Math.max(0, start - 8), start)).find()) return null;
        if (first == 3600 && upper == null && value(number) >= 7 && DE_BEFORE.matcher(text.substring(Math.max(0, start - 8), start)).find() && lookingAt(CLOCK_SPAN, text, end) != null) return null;
        if (unit.length() == 1 && end < text.length() && ELIDED.matcher(text.substring(end, end + 1)).matches()) return null;
        if (end < text.length() && Character.isDigit(text.charAt(end)) && !unit.equals("h")) return null;
        if (unit.equals("s") && lookingAt(WITH_SOMETHING, text, end) != null) return null;
        double value = value(number);
        if (Double.isNaN(value)) return null;
        // "entre 10 et 15 minutes" times 10, as "10 à 15 minutes" does, and never 15.
        Matcher choice = upper == null ? CHOICE_BEFORE.matcher(text.substring(Math.max(0, start - 40), start)) : null;
        if (choice != null && choice.find()) {
            double lower = value(choice.group(1) != null ? choice.group(1) : choice.group(2));
            if (Double.isNaN(lower)) return null;
            if (lower < value) {
                value = lower;
                start = Math.max(0, start - 40) + choice.start();
            }
        }
        // "Peci na 200,30 min" is a temperature and a time with the space left out, not 200 and a bit minutes.
        if (first < 3600 && value >= 100 && (number.indexOf('.') >= 0 || number.indexOf(',') >= 0)) return null;
        double seconds = value * first;
        // A range times its lower end alone.
        if (upper == null) {
            Matcher glued = unit.equals("h") ? lookingAt(GLUED_MINUTES, text, end) : null;
            Matcher half = first >= 60 ? lookingAt(AND_A_HALF, text, end) : null;
            Matcher quarter = first == 3600 ? lookingAt(AND_A_QUARTER, text, end) : null;
            if (first == 60 && half != null && lookingAt(CLAUSE_ENDS, text, half.end()) == null) half = null;
            Matcher second = lookingAt(SECOND_PART, text, end);
            Matcher bare = first == 3600 ? lookingAt(BARE_MINUTES, text, end) : null;
            boolean ownTime = second != null && (second.group(1) != null && lookingAt(FROM_THE_END, text, second.end()) != null || second.group(1) == null && second.group(2) != null && lookingAt(BEFORE_THE_END, text, second.end()) != null);
            if (glued != null) {
                seconds += Integer.parseInt(glued.group(1)) * 60;
                end = glued.end();
            } else if (half != null) {
                seconds += first / 2.0;
                end = half.end();
            } else if (quarter != null) {
                seconds += 900;
                end = quarter.end();
            } else if (second != null && !ownTime && unit(second.group(4)) < first && (second.group(1) == null || ABBREVIATIONS.contains(unit.toLowerCase(Locale.ROOT)))) {
                // Only a smaller unit belongs to the first, and past a full stop only after a short form:
                // "Peci 30 minut. 10 minut pred koncem dodaj sir." is two timers.
                seconds += Integer.parseInt(second.group(3)) * unit(second.group(4));
                end = second.end();
            } else if (bare != null) {
                seconds += Integer.parseInt(bare.group(1)) * 60;
                end = bare.end(1);
            }
        }
        // Past a day only a whole number before a plural counts: "48 ur", not an oven's "180 uro in pol".
        if (seconds > MAX_SECONDS && (value != Math.floor(value) || !(unit.equalsIgnoreCase("h") || unit.equalsIgnoreCase("hr") || unit.equalsIgnoreCase("std") || ONLY_AFTER_MANY.contains(unit.toLowerCase(Locale.ROOT))))) return null;
        if (seconds > most) return null;
        int total = (int) Math.round(seconds);
        if (total <= 0) return null;
        return new Found(start, end, total, text.substring(start, end).trim());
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

    /** The number's value, or NaN when it has none, as with 1/0. */
    private static double value(String number) {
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

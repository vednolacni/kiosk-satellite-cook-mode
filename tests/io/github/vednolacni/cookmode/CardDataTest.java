// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** What the cards on a native dashboard read, and that it always fits in what Kiosk Satellite keeps. */
public final class CardDataTest {
    static final LocalDate TODAY = LocalDate.of(2026, 11, 1);
    static final Strings WORDS = Strings.ENGLISH;

    public static void main(String[] args) {
        clipping();
        words();
        pictures();
        plan();
        cooking();
        timers();
        limits();
        System.out.println("CardDataTest passed");
    }

    /** What the cards say themselves is there in each of the panel's languages, and in that language. */
    static void words() {
        Map<String, Object> english = CardData.words(Strings.ENGLISH);
        assert english.keySet().equals(new HashSet<>(Arrays.asList("cooking", "idle", "timers", "no_timers", "time_up", "paused", "stop", "minute"))) : english;
        for (Strings strings : Arrays.asList(Strings.ENGLISH, Strings.SLOVENIAN, Strings.FRENCH, Strings.GERMAN)) {
            Map<String, Object> words = CardData.words(strings);
            assert words.keySet().equals(english.keySet()) : words;
            for (Map.Entry<String, Object> word : words.entrySet()) {
                assert word.getValue() instanceof String && !((String) word.getValue()).trim().isEmpty() : word;
                // A minute is written the same in all of them. Every other word is the language's own.
                boolean same = strings == Strings.ENGLISH || word.getKey().equals("minute");
                assert same == word.getValue().equals(english.get(word.getKey())) : word;
            }
            assert "+1 min".equals(words.get("minute")) && strings.stop.equals(words.get("stop")) && strings.noTimers.equals(words.get("no_timers")) : words;
        }
    }

    static void clipping() {
        assert "".equals(CardData.clip(null, 10)) && "Soup".equals(CardData.clip("Soup", 4));
        // Cut text ends in an ellipsis, counts it, and loses the space before it.
        assert "Tomato…".equals(CardData.clip("Tomato soup", 7)) && "Tomato…".equals(CardData.clip("Tomato soup", 8)) : CardData.clip("Tomato soup", 8);
        // Never inside a character that takes two places, such as an emoji.
        String pan = "ab\uD83C\uDF73cd";
        assert "ab…".equals(CardData.clip(pan, 4)) && "ab\uD83C\uDF73…".equals(CardData.clip(pan, 5)) : CardData.clip(pan, 4);
        // Never longer than asked for, down to no room at all, and with no half of a character left at the cut.
        assert "…".equals(CardData.clip("abc", 1)) && "".equals(CardData.clip("abc", 0)) && "".equals(CardData.clip("abc", -3));
        for (String text : Arrays.asList("abc", pan, "\uD83C\uDF73\uD83C\uDF73\uD83C\uDF73", "a b c d", "")) {
            for (int most = 0; most <= text.length() + 1; most++) {
                String cut = CardData.clip(text, most);
                assert cut.length() <= most : text + " in " + most + " is " + cut;
                for (int i = 0; i < cut.length(); i++) {
                    if (Character.isHighSurrogate(cut.charAt(i))) assert i + 1 < cut.length() && Character.isLowSurrogate(cut.charAt(i + 1)) : text + " in " + most;
                    if (Character.isLowSurrogate(cut.charAt(i))) assert i > 0 && Character.isHighSurrogate(cut.charAt(i - 1)) : text + " in " + most;
                }
            }
        }
    }

    static void pictures() {
        for (String address : Arrays.asList("http://tandoor.local:8080/media/a.jpg", "https://example.org/a.jpg?size=2", "http://[::1]:8080/a.jpg", "https://user@example.org/a.jpg", "https://user:word@example.org:8443/a.jpg",
            "https://example.org/a@b.jpg", "https://example.org", "http://192.168.1.5/a.jpg")) {
            assert CardData.picture(address) : address;
        }
        // KS reads anything else as a path on Home Assistant, which this plugin has no business with.
        for (String other : Arrays.asList("/media/a.jpg", "media/a.jpg", "asset:a.jpg", "file:///a.jpg", "HTTP://example.org/a.jpg", "", "http://example.org/a b.jpg", "http://example.org/a\n.jpg")) {
            assert !CardData.picture(other) : other;
        }
        // An address with no host is none, whatever stands where the host would.
        for (String other : Arrays.asList("http://", "https://", "https:///media/a.jpg", "https://?size=2", "http://#a", "https://:8080/a.jpg", "https://user@/a.jpg", "https://user@",
            "https://user:word@:8443/a.jpg", "https://@/a.jpg", "https://a@b@/a.jpg")) {
            assert !CardData.picture(other) : other;
        }
        assert !CardData.picture(null);
        StringBuilder longAddress = new StringBuilder("https://example.org/");
        while (longAddress.length() <= CardData.PICTURE_MOST) longAddress.append('a');
        assert !CardData.picture(longAddress.toString()) && CardData.picture(longAddress.substring(0, CardData.PICTURE_MOST));
    }

    static RecipeSource.Planned meal(String id, int day, String slot, String title, String image, int minutes) {
        return new RecipeSource.Planned(id, TODAY.plusDays(day), slot, 720, 0, "7", title, "", 2, image, minutes);
    }

    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> days(Map<String, Object> plan) {
        return (List<Map<String, Object>>) plan.get("days");
    }

    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> meals(Map<String, Object> day) {
        return (List<Map<String, Object>>) day.get("meals");
    }

    static void plan() {
        // Nothing planned: today alone, saying what is in the way.
        Map<String, Object> empty = CardData.plan(Collections.<RecipeSource.Planned>emptyList(), TODAY, WORDS, "Nothing planned today.", url -> true);
        assert days(empty).size() == 1 && "Today".equals(days(empty).get(0).get("label")) && "Nothing planned today.".equals(days(empty).get(0).get("note")) : empty;
        assert meals(days(empty).get(0)).isEmpty() && Integer.valueOf(0).equals(days(empty).get(0).get("offset"));

        // Yesterday is over, and a day past what a card can ask for is left out. A day with no meals of its own does not show.
        List<RecipeSource.Planned> plan = new ArrayList<>();
        plan.add(meal("0", -1, "Dinner", "Stew", "", 0));
        plan.add(meal("1", 2, "Lunch", "Pancakes", "https://example.org/p.jpg", 30));
        plan.add(meal("2", 2, "", "Leftovers", "", 0));
        plan.add(meal("3", CardData.DAYS_MOST - 1, "Dinner", "Soup", "", 150));
        plan.add(meal("4", CardData.DAYS_MOST, "Dinner", "Roast", "", 0));
        Map<String, Object> read = CardData.plan(plan, TODAY, WORDS, "Nothing planned today.", url -> true);
        assert days(read).size() == 3 : read;
        assert meals(days(read).get(0)).isEmpty() && "Nothing planned today.".equals(days(read).get(0).get("note"));
        Map<String, Object> later = days(read).get(1);
        assert Integer.valueOf(2).equals(later.get("offset")) && "".equals(later.get("note")) && meals(later).size() == 2 : later;
        assert WORDS.day(TODAY.plusDays(2), TODAY).equals(later.get("label")) : later.get("label");
        Map<String, Object> pancakes = meals(later).get(0);
        assert "Pancakes".equals(pancakes.get("title")) && "Lunch".equals(pancakes.get("slot")) && "30 min".equals(pancakes.get("time")) && "1".equals(pancakes.get("id")) : pancakes;
        assert "https://example.org/p.jpg".equals(pancakes.get("image")) && !pancakes.containsKey("color") : pancakes;
        assert "".equals(meals(later).get(1).get("slot")) && "".equals(meals(later).get(1).get("time")) && !meals(later).get(1).containsKey("image");
        assert Integer.valueOf(CardData.DAYS_MOST - 1).equals(days(read).get(2).get("offset")) && "2 h 30 min".equals(meals(days(read).get(2)).get(0).get("time"));
        // With meals today, the day has no note. A picture nobody may load without a key stays out.
        Map<String, Object> busy = CardData.plan(Collections.singletonList(meal("1", 0, "Lunch", "Pancakes", "https://example.org/p.jpg", 30)), TODAY, WORDS, "Nothing planned today.", url -> false);
        assert "".equals(days(busy).get(0).get("note")) && !meals(days(busy).get(0)).get(0).containsKey("image") : busy;

        // In whatever order the meals come, a day is one part of the card, with its meals in the order they came.
        List<RecipeSource.Planned> mixed = Arrays.asList(meal("1", 1, "Lunch", "Curry", "", 0), meal("2", 0, "Dinner", "Soup", "", 0), null, meal("3", 1, "Dinner", "Stew", "", 0), meal("4", 0, "Lunch", "Salad", "", 0));
        Map<String, Object> sorted = CardData.plan(mixed, TODAY, WORDS, "Nothing planned today.", url -> true);
        assert days(sorted).size() == 2 && "Today".equals(days(sorted).get(0).get("label")) && "".equals(days(sorted).get(0).get("note")) && Integer.valueOf(1).equals(days(sorted).get(1).get("offset")) : sorted;
        assert "Soup".equals(meals(days(sorted).get(0)).get(0).get("title")) && "Salad".equals(meals(days(sorted).get(0)).get(1).get("title")) && meals(days(sorted).get(0)).size() == 2 : sorted;
        assert "Curry".equals(meals(days(sorted).get(1)).get(0).get("title")) && "Stew".equals(meals(days(sorted).get(1)).get(1).get("title")) && meals(days(sorted).get(1)).size() == 2 : sorted;

        // A slot's color is the server's, without what it says of transparency. One with none takes the card's own.
        RecipeSource.Planned colored = new RecipeSource.Planned("1", TODAY, "Lunch", 720, 0x80FF8800, "7", "Pancakes", "", 2, "", 0);
        assert "#ff8800".equals(meals(days(CardData.plan(Collections.singletonList(colored), TODAY, WORDS, "", url -> true)).get(0)).get(0).get("color"));
        // An id that is not plain enough to be a part of a link is left out, and its row opens the panel only.
        for (String id : Arrays.asList("a/b", "a b", "", "-a", "ä", "a?b", "a%2Fb", new String(new char[65]).replace('\0', 'a'))) {
            Map<String, Object> row = meals(days(CardData.plan(Collections.singletonList(meal(id, 0, "", "Soup", "", 0)), TODAY, WORDS, "", url -> true)).get(0)).get(0);
            assert !row.containsKey("id") : id;
        }
        for (String id : Arrays.asList("12", "01HZX3-ab_c", "550e8400-e29b-41d4-a716-446655440000")) {
            Map<String, Object> row = meals(days(CardData.plan(Collections.singletonList(meal(id, 0, "", "Soup", "", 0)), TODAY, WORDS, "", url -> true)).get(0)).get(0);
            assert id.equals(row.get("id")) : id;
        }
    }

    static void cooking() {
        Map<String, Object> idle = CardData.cooking("", 0, 0, "", WORDS);
        assert Boolean.FALSE.equals(idle.get("active")) && idle.size() == 1 && CardData.cooking(null, 3, 4, "Mix.", WORDS).equals(idle) : idle;
        Map<String, Object> busy = CardData.cooking("Pancakes", 2, 5, "Bake.", WORDS);
        assert Boolean.TRUE.equals(busy.get("active")) && "Pancakes".equals(busy.get("recipe")) && "Step 2/5".equals(busy.get("label")) && "Bake.".equals(busy.get("text")) : busy;
        assert Integer.valueOf(2).equals(busy.get("step")) && Integer.valueOf(5).equals(busy.get("steps"));
        // From before a restart only the place is known, not how many steps there are. A recipe with no steps has no place.
        assert "Step 3".equals(CardData.cooking("Pancakes", 3, 0, "", WORDS).get("label")) && "".equals(CardData.cooking("Pancakes", 0, 0, "", WORDS).get("label"));
        assert "Korak 2/5".equals(CardData.cooking("Palačinke", 2, 5, "", Strings.SLOVENIAN).get("label")) : CardData.cooking("Palačinke", 2, 5, "", Strings.SLOVENIAN);
        String longStep = new String(new char[2 * CardData.TEXT_MOST]).replace('\0', 'x');
        assert ((String) CardData.cooking("Pancakes", 1, 1, longStep, WORDS).get("text")).length() == CardData.TEXT_MOST;
    }

    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> rows(Map<String, Object> timers) {
        return (List<Map<String, Object>>) timers.get("list");
    }

    static void timers() {
        Map<String, Object> none = CardData.timers(Collections.<Timers.Timer>emptyList());
        assert rows(none).isEmpty() && Integer.valueOf(0).equals(none.get("count")) && Boolean.FALSE.equals(none.get("running")) && Boolean.FALSE.equals(none.get("ringing")) : none;

        long now = 1_800_000_000_000L;
        Timers timers = new Timers();
        int eggs = timers.start("Eggs", 360, "7", "Pancakes", 0, now);
        int rice = timers.start("Rice", 900, "8", "Curry", 2, now);
        int tea = timers.start("Tea", 60, "", "", -1, now);
        timers.pause(rice, now + 100_000);
        timers.due(now + 60_000);
        // Ringing first, then by what is left. The one from another recipe than the one in hand says whose it is.
        Map<String, Object> data = CardData.timers(timers.list(now + 100_000, "7"));
        assert Integer.valueOf(3).equals(data.get("count")) && Boolean.TRUE.equals(data.get("running")) && Boolean.TRUE.equals(data.get("ringing")) : data;
        Map<String, Object> first = rows(data).get(0);
        assert Integer.valueOf(tea).equals(first.get("id")) && "ringing".equals(first.get("state")) && !first.containsKey("ends") && !first.containsKey("left") : first;
        Map<String, Object> second = rows(data).get(1);
        assert Integer.valueOf(eggs).equals(second.get("id")) && "running".equals(second.get("state")) && Long.valueOf(now + 360_000).equals(second.get("ends")) && "Eggs".equals(second.get("label")) : second;
        assert Integer.valueOf(360).equals(second.get("total")) && !second.containsKey("left");
        Map<String, Object> third = rows(data).get(2);
        assert Integer.valueOf(rice).equals(third.get("id")) && "paused".equals(third.get("state")) && Integer.valueOf(800).equals(third.get("left")) && "Curry · Rice".equals(third.get("label")) : third;
        // The seconds a running timer has left are not in the data, so a second that passes changes nothing.
        assert CardData.timers(timers.list(now + 100_000, "7")).equals(CardData.timers(timers.list(now + 101_000, "7")));
    }

    /** At its largest the data stays far inside the 64 KB Kiosk Satellite keeps for a plugin, counted as it counts. */
    static void limits() {
        String title = new String(new char[400]).replace('\0', 'T');
        String address = "https://example.org/" + new String(new char[CardData.PICTURE_MOST - 20]).replace('\0', 'p');
        List<RecipeSource.Planned> plan = new ArrayList<>();
        for (int day = 0; day < 30; day++) {
            for (int i = 0; i < 20; i++) plan.add(new RecipeSource.Planned(day + "-" + i, TODAY.plusDays(day), title, 720, 0xFF112233, "7", title, "", 2, address, 600));
        }
        Map<String, Object> full = CardData.plan(plan, TODAY, WORDS, title + title, url -> true);
        int pictured = 0;
        int rows = 0;
        for (Map<String, Object> day : days(full)) {
            assert meals(day).size() <= CardData.MEALS_MOST && ((Integer) day.get("offset")) < CardData.DAYS_MOST : day.get("offset");
            // A plan that ends early ends with a day that has meals: no later day comes as a heading alone.
            assert !meals(day).isEmpty() : day.get("offset");
            for (Map<String, Object> row : meals(day)) {
                rows++;
                if (row.containsKey("image")) pictured++;
                assert ((String) row.get("title")).length() == CardData.TITLE_MOST && ((String) row.get("slot")).length() == CardData.SLOT_MOST : row;
            }
        }
        // The first meals keep their pictures, the later ones go without, and past that the plan ends early.
        assert pictured > 0 && pictured < rows && rows < CardData.DAYS_MOST * CardData.MEALS_MOST : pictured + " of " + rows;
        int planSize = CardData.size(full);
        assert planSize > CardData.PICTURES_UNTIL && planSize < CardData.PLAN_MOST + 3_000 : planSize;
        // The same plan with its days mixed up makes the same days and takes no more room.
        List<RecipeSource.Planned> mixed = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            for (int day = 29; day >= 0; day--) mixed.add(plan.get(day * 20 + i));
        }
        assert CardData.plan(mixed, TODAY, WORDS, title + title, url -> true).equals(full);
        // Without pictures the whole of what a card can show fits.
        Map<String, Object> plain = CardData.plan(plan, TODAY, WORDS, "", url -> false);
        int plainRows = 0;
        for (Map<String, Object> day : days(plain)) plainRows += meals(day).size();
        assert plainRows == CardData.DAYS_MOST * CardData.MEALS_MOST : plainRows;

        Timers timers = new Timers();
        for (int i = 0; i < Timers.MAX; i++) timers.start(title, 100_000 + i, "8", title, 3, 0);
        Map<String, Object> allTimers = CardData.timers(timers.list(0, "7"));
        Map<String, Object> cooking = CardData.cooking(title, 99, 99, new String(new char[5_000]).replace('\0', 's'), WORDS);
        int all = planSize + CardData.size(allTimers) + CardData.size(cooking) + CardData.size(CardData.words(Strings.SLOVENIAN));
        assert all < 50_000 : all;
        // The same count as the one kept beside the fake Kiosk Satellite, which was written from KS's own rules.
        for (Object value : Arrays.asList(full, plain, allTimers, cooking, CardData.words(WORDS))) {
            assert CardData.size(value) == CookTest.Host.cardSize(value, 0) : value;
        }
        // A card lists fifty rows at most.
        assert CardData.MEALS_MOST <= 50 && CardData.DAYS_MOST <= 50 && Timers.MAX <= 50;
    }
}

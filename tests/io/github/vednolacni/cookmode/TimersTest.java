// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.*;
import me.jxl.kiosk.plugins.PluginHost;

/** Timers and Awake: the clock arithmetic of kitchen timers and the screensaver beats. */
public final class TimersTest {
    /** A clock the test moves by hand. */
    static final class TestClock extends Clock {
        Instant now = Instant.parse("2026-10-30T16:00:00Z");
        @Override public ZoneId getZone() { return ZoneId.of("Europe/Ljubljana"); }
        @Override public Clock withZone(ZoneId zone) { throw new UnsupportedOperationException(); }
        @Override public Instant instant() { return now; }
        void seconds(long seconds) { now = now.plusSeconds(seconds); }
    }

    /** Posted main thread tasks, run by hand. */
    static final class Main implements Awake.Scheduler {
        final Map<Runnable, Long> tasks = new LinkedHashMap<>();
        public void post(Runnable task, long delayMs) { assert delayMs > 0; tasks.put(task, delayMs); }
        public void cancel(Runnable task) { tasks.remove(task); }
        long only() { assert tasks.size() == 1 : tasks; return tasks.values().iterator().next(); }
        void runOnly() { Runnable task = tasks.keySet().iterator().next(); tasks.remove(task); task.run(); }
    }

    static final class Host implements PluginHost {
        final List<String> commands = new ArrayList<>();
        public void executeCommand(String command, Map<String, Object> arguments, CommandCallback callback) { assert arguments.isEmpty() && callback != null; commands.add(command); }
        public void showWindow(String title, String message, String buttonLabel) {}
        public void hideWindow() {}
        public void log(String message) {}
    }

    public static void main(String[] args) {
        timers();
        belled();
        clockAgain();
        savedBells();
        awake();
        System.out.println("TimersTest passed");
    }

    static void timers() {
        TestClock clock = new TestClock();
        Timers timers = new Timers();
        long now = clock.millis();
        int pasta = timers.start("Pasta", 600, "12", "", 2, now);
        int sauce = timers.start("Sauce", 90, "12", "", 3, now);
        assert pasta > 0 && sauce > pasta && timers.any() && !timers.ringing();
        assert timers.start("Nothing", 0, "", "", -1, now) == 0;
        assert timers.nextDue() == now + 90_000;
        List<Timers.Timer> list = timers.list(now);
        assert list.get(0).id == sauce && list.get(0).left == 90 && list.get(1).left == 600 && "12".equals(list.get(1).recipe) && list.get(1).step == 2;
        // Left rounds up: half a second before the end still shows one second.
        assert timers.list(now + 89_500).get(0).left == 1;

        // Pause holds the time left, resume carries on from it.
        assert timers.pause(pasta, now + 60_000) && !timers.pause(pasta, now + 60_000);
        assert timers.list(now + 500_000).get(1).left == 540 && timers.list(now + 500_000).get(1).state == Timers.State.PAUSED;
        assert timers.resume(pasta, now + 100_000) && timers.nextDue() == now + 90_000;

        // The sauce rings first, once, and stays first in the list.
        assert timers.due(now + 89_000).isEmpty();
        List<Timers.Timer> rang = timers.due(now + 90_000);
        assert rang.size() == 1 && rang.get(0).id == sauce && rang.get(0).state == Timers.State.RINGING;
        assert timers.due(now + 91_000).isEmpty() && timers.ringing();
        assert timers.list(now + 91_000).get(0).id == sauce && timers.list(now + 91_000).get(0).left == 0;
        assert !timers.add(sauce, -60, now + 91_000) && timers.ringing();
        assert timers.list(now + 91_000).get(0).value == now + 90_000;

        // Adding time moves the end, taking more than is left rings at once.
        assert timers.add(pasta, 60, now + 100_000) && timers.nextDue() == now + 100_000 + 540_000 + 60_000;
        assert timers.add(pasta, -10_000, now + 100_000) && timers.nextDue() == now + 100_000;
        assert timers.due(now + 100_000).size() == 1;
        assert timers.dismissRinging() == 2 && !timers.any() && timers.nextDue() == -1;

        // One more minute: a ringing timer starts again and stops ringing.
        int again = timers.start("Again", 30, "", "", -1, now);
        timers.due(now + 30_000);
        assert timers.ringing() && timers.add(again, 60, now + 40_000);
        assert !timers.ringing() && timers.nextDue() == now + 100_000 && timers.list(now + 40_000).get(0).left == 60;
        assert timers.cancel(again) && !timers.any();

        // A timer comes back after a restart, running to its end or paused with what was left.
        Timers restored = new Timers();
        int running = restored.restore("Sauce", 600, false, now + 300_000, "7", "Soup", 2);
        int paused = restored.restore("Rest", 120, true, 60_000, "7", "Soup", 2);
        assert running > 0 && paused > 0 && restored.nextDue() == now + 300_000;
        assert restored.list(now).get(0).state == Timers.State.PAUSED && restored.list(now).get(0).left == 60 && restored.list(now).get(0).value == 60_000;
        assert restored.list(now).get(1).left == 300 && restored.list(now).get(1).value == now + 300_000 && "7".equals(restored.list(now).get(1).recipe);
        // Its recipe's name shows only while another recipe is open, and the label itself never changes.
        assert restored.list(now, "7").get(1).from.isEmpty() && "Sauce".equals(restored.list(now, "7").get(1).shown());
        assert "Soup".equals(restored.list(now, "8").get(1).from) && "Soup · Sauce".equals(restored.list(now, "8").get(1).shown());
        assert "Sauce".equals(restored.list(now, "8").get(1).label) && restored.list(now).get(1).from.isEmpty();

        // What is saved fits a setting, however long the labels. Labels shorten first, then the furthest timers go.
        List<Snapshot.SavedTimer> many = new ArrayList<>();
        for (int i = 0; i < Timers.MAX; i++) many.add(new Snapshot.SavedTimer("Korak " + i + " · dolgo besedilo z žemljami in še več besedila, ki ne konča kmalu", 600, i == 2, now + i * 1000L, "1234567", i));
        String encoded = new Snapshot("Kuhinja pri dedku in babici", now, "1234567", "Goveji golaž z njokci, kot ga kuha babica že petdeset let", 4.5, 3, now, many).encode();
        assert encoded.length() <= Snapshot.MAX_LENGTH : encoded.length();
        Snapshot decoded = Snapshot.decode(encoded);
        assert decoded != null && "Kuhinja pri dedku in babici".equals(decoded.device) && decoded.savedAt == now && "1234567".equals(decoded.recipe) && decoded.servings == 4.5 && decoded.page == 3;
        assert decoded.name.length() == 40 && decoded.name.startsWith("Goveji golaž") : decoded.name;
        assert !decoded.timers.isEmpty() && decoded.timers.get(0).value == now && decoded.timers.get(0).label.startsWith("Korak 0") && !decoded.timers.get(0).paused;
        Snapshot few = Snapshot.decode(new Snapshot("K", now, "", "", 0, 0, 0, Collections.singletonList(new Snapshot.SavedTimer("Žemlje", 60, true, 5000, "", -1))).encode());
        assert few.recipe.isEmpty() && few.timers.size() == 1 && "Žemlje".equals(few.timers.get(0).label) && few.timers.get(0).paused && few.timers.get(0).value == 5000 && few.timers.get(0).step == -1;

        // At most MAX timers, and cancel removes one.
        for (int i = 0; i < Timers.MAX; i++) assert timers.start("T" + i, 60, "", "", -1, now) > 0;
        assert timers.start("One too many", 60, "", "", -1, now) == 0;
        int first = timers.list(now).get(0).id;
        assert timers.cancel(first) && !timers.cancel(first) && timers.list(now).size() == Timers.MAX - 1;
        timers.clear();
        assert !timers.any();
    }

    /** The timers that the kiosk rings, and the ones that were started there. */
    static void belled() {
        long now = 1_793_500_000_000L;
        Timers timers = new Timers();
        int pasta = timers.start("Pasta", 600, "12", "Soup", 2, now);
        assert !timers.get(pasta, now).belled && !timers.get(pasta, now).foreign && timers.get(99, now) == null;
        // The kiosk's word on the time counts. The length stays the one of the step.
        timers.set(pasta, true, now + 610_000, 611);
        Timers.Timer one = timers.get(pasta, now);
        assert one.belled && one.total == 600 && one.left == 610 && one.value == now + 610_000 && one.recipe.equals("12") && one.step == 2;
        // The kiosk is to ring it, and has five seconds for that. Then it rings here.
        assert timers.nextDue() == now + 615_000 && timers.due(now + 614_999).isEmpty() && timers.get(pasta, now + 614_999).left == 0;
        List<Timers.Timer> rang = timers.due(now + 615_000);
        assert rang.size() == 1 && !rang.get(0).belled && timers.ringsHere() && timers.sounds();
        // Silenced it stays on show, until it is stopped or the kiosk rings it after all.
        assert timers.hush() && !timers.sounds() && timers.ringsHere() && timers.ringing() && !timers.hush();
        assert !timers.ring(pasta, now + 616_000) && timers.get(pasta, now).belled && !timers.ringsHere() && timers.get(pasta, now).value == now + 615_000;
        timers.keep(pasta);
        assert !timers.sounds() && timers.ringsHere() : "Still silenced";
        assert timers.add(pasta, 60, now + 620_000) && timers.nextDue() == now + 680_000 && !timers.get(pasta, now).belled;
        assert !timers.ringing() && !timers.ringsHere() && !timers.sounds();
        assert timers.due(now + 680_000).size() == 1 && timers.sounds() : "A new ring is to be heard";
        // Silenced, given one more minute, and then it is the kiosk that begins. When that has nothing more to do with it, it is heard.
        timers.hush();
        timers.add(pasta, 60, now + 690_000);
        assert timers.ring(pasta, now + 750_000) && !timers.sounds();
        timers.keep(pasta);
        assert timers.sounds();
        // From the kiosk's ring to one more minute here, which it does not know of. Nobody waits for it then.
        timers.ring(pasta, now + 751_000);
        assert timers.add(pasta, 60, now + 760_000) && timers.nextDue() == now + 820_000;
        assert timers.cancel(pasta);

        // One that the kiosk rings makes no sound here, and hushing is not for it.
        int rice = timers.start("Rice", 60, "", "", -1, now);
        assert timers.ring(rice, now + 60_100) && !timers.ring(rice, now + 60_200) && timers.ringing() && !timers.ringsHere() && !timers.sounds() && !timers.hush();
        assert timers.due(now + 90_000).isEmpty() && timers.get(rice, now).value == now + 60_100;
        timers.keep(rice);
        assert timers.sounds() && timers.cancel(rice);

        // One from the kiosk has its length from there, does not take a place from the ones here, and is its own once kept.
        int tea = timers.follow("Tea", "");
        timers.set(tea, false, 90_000, 120);
        one = timers.get(tea, now);
        assert one.foreign && one.belled && one.state == Timers.State.PAUSED && one.left == 90 && one.total == 120 && one.from.isEmpty() && one.step == -1;
        for (int i = 0; i < Timers.MAX; i++) assert timers.room() && timers.start("T" + i, 600, "", "", -1, now) > 0;
        assert !timers.room() && timers.start("One too many", 60, "", "", -1, now) == 0;
        timers.keep(tea);
        assert !timers.get(tea, now).foreign && !timers.get(tea, now).belled && timers.list(now).size() == Timers.MAX + 1;
        assert timers.resume(tea, now) && timers.nextDue() == now + 90_000;
        // One from another kiosk says so.
        int away = timers.follow("Laundry", "Bedroom");
        timers.set(away, true, now + 5_000, 10);
        assert "Bedroom · Laundry".equals(timers.get(away, now).shown());
        timers.clear();

        // What was there before a restart comes back, also when more had come together than can be started here.
        for (int i = 0; i < Timers.MAX + 2; i++) assert timers.restore("T" + i, 600, true, 60_000, "", "", -1) > 0;
        assert timers.list(now).size() == Timers.MAX + 2;
        timers.clear();

        // The kiosk's came back first. The one that was saved takes its place, with its own name, length and step.
        int standIn = timers.follow("Pasta", "");
        timers.set(standIn, false, 45_000, 60);
        int saved = timers.restore("Pasta for two", 600, false, now + 30_000, "12", "Soup", 3);
        timers.replace(standIn, saved);
        one = timers.get(saved, now);
        assert timers.get(standIn, now) == null && one.label.equals("Pasta for two") && one.total == 600 && one.step == 3 && one.belled && !one.foreign && one.state == Timers.State.PAUSED && one.value == 45_000;
        standIn = timers.follow("Rice", "");
        timers.ring(standIn, now + 1);
        saved = timers.restore("Rice", 600, false, now + 30_000, "", "", -1);
        timers.replace(standIn, saved);
        assert timers.get(saved, now).state == Timers.State.RINGING && timers.get(saved, now).value == now + 1 && timers.get(saved, now).belled;
        timers.replace(98, saved);
        timers.replace(saved, 99);
        assert timers.get(saved, now) != null;
        // Silenced as the stand-in, it is silent.
        standIn = timers.follow("Tea", "");
        timers.set(standIn, true, now - 10_000, 60);
        timers.due(now);
        assert timers.sounds() && timers.hush();
        saved = timers.restore("Tea", 60, false, now - 9_000, "", "", -1);
        timers.replace(standIn, saved);
        assert timers.ringsHere() && !timers.sounds() && timers.cancel(saved);
        // Nothing comes of one that is gone.
        timers.set(99, true, now, 1);
        timers.keep(99);
        assert !timers.ring(99, now) && timers.list(now).size() == 2;

        // The clock is set back while one rings. After a restart that must still have been a while ago, and never lie ahead.
        timers.clear();
        int eggs = timers.start("Eggs", 10, "", "", -1, now);
        timers.steady(now, 1_000, 1_800_000);
        timers.due(now + 10_000);
        assert !timers.takeMoved() && timers.steady(now - 3_600_000, 12_000, 1_800_000) == 0;
        assert timers.takeMoved() && timers.get(eggs, now).value == now - 3_600_000 && timers.get(eggs, now).state == Timers.State.RINGING;
        // One that the kiosk rings goes by the steady clock like any other.
        int milk = timers.start("Milk", 60, "", "", -1, now);
        timers.set(milk, true, now + 58_000, 60);
        timers.steady(now, 1_000, 1_800_000);
        timers.steady(now + 7_200_000, 11_000, 1_800_000);
        assert timers.get(milk, now + 7_200_000).left == 48 : timers.get(milk, now + 7_200_000).left;
        // So does one from before a restart, once the kiosk has told of it: it is not over because the clock says so.
        for (boolean first : new boolean[] {false, true}) {
            timers.clear();
            int back = timers.restore("Rice", 600, false, now + 100_000, "", "", -1);
            if (first) {
                standIn = timers.follow("Rice", "");
                timers.set(standIn, true, now + 70_000, 600);
                timers.steady(now, 1_000, 1_800_000);
                timers.replace(standIn, back);
            } else {
                timers.steady(now, 1_000, 1_800_000);
                timers.set(back, true, now + 70_000, 600);
                timers.steady(now, 1_000, 1_800_000);
            }
            assert timers.get(back, now).value == now + 70_000;
            assert timers.steady(now + 7_200_000, 11_000, 1_800_000) == 0 && timers.get(back, now + 7_200_000).left == 60;
        }
    }

    /** What to know the kiosk's timers by is saved with ours, as long as there is room. */
    /** What was paused, given more time or put right once counts on from there, also when the clock is set another time. */
    static void clockAgain() {
        long now = 1_793_500_000_000L;
        long late = 1_800_000;
        Timers timers = new Timers();
        int pasta = timers.start("Pasta", 600, "", "", -1, now);
        timers.steady(now, 1_000, late);
        assert timers.pause(pasta, now + 10_000);
        timers.steady(now + 70_000, 71_000, late);
        assert timers.resume(pasta, now + 70_000);
        timers.steady(now + 70_000, 71_000, late);
        assert timers.get(pasta, now + 70_000).left == 590 : "The minute it was paused for does not count";
        // Saved on a clock that did not know the time yet.
        timers.clear();
        int rice = timers.restore("Rice", 600, false, 1_600_000_500_000L, "", "", -1);
        timers.steady(1_600_000_000_000L, 1_000, late);
        timers.steady(now, 2_000, late);
        assert timers.get(rice, now).left == 499;
        timers.steady(now + 1_200_000, 3_000, late);
        assert timers.get(rice, now + 1_200_000).left == 498;
        // Saved on one that did, and an hour behind after the restart.
        timers.clear();
        int tea = timers.restore("Tea", 600, false, now + 500_000, "", "", -1);
        timers.steady(now - 3_600_000, 1_000, late);
        timers.steady(now, 2_000, late);
        assert timers.get(tea, now).left == 500;
        timers.steady(now + 1_200_000, 3_000, late);
        assert timers.get(tea, now + 1_200_000).left == 499;
        // Rang after the restart, and got one more minute.
        timers.clear();
        int eggs = timers.restore("Eggs", 600, false, now + 1_000, "", "", -1);
        timers.steady(now, 1_000, late);
        assert timers.due(now + 2_000).size() == 1 && timers.add(eggs, 60, now + 2_000);
        timers.steady(now + 2_000, 3_000, late);
        timers.steady(now + 1_203_000, 4_000, late);
        assert timers.get(eggs, now + 1_203_000).left == 59;
    }

    static void savedBells() {
        long now = 1_793_500_000_000L;
        List<Snapshot.SavedTimer> some = Arrays.asList(new Snapshot.SavedTimer("Pasta", 600, false, now, "7", 2, "0A1B2C3D"),
            new Snapshot.SavedTimer("Rice", 600, true, 5_000, "7", 3), new Snapshot.SavedTimer("Tea", 60, false, now, "", -1, "+ZZZZZZZZ"));
        Snapshot decoded = Snapshot.decode(new Snapshot("Kitchen", now, "7", "Soup", 4, 1, now, some).encode());
        assert decoded.recipe.equals("7") && decoded.started == now && decoded.timers.get(1).recipe.equals("7") && decoded.timers.get(2).recipe.isEmpty();
        assert decoded.timers.size() == 3 && decoded.timers.get(0).bell.equals("0A1B2C3D") && decoded.timers.get(1).bell.isEmpty() && decoded.timers.get(2).bell.equals("+ZZZZZZZZ");
        assert !new Snapshot("Kitchen", now, "7", "Soup", 4, 1, now, some.subList(1, 2)).encode().contains("\"\"") : "Without one there is nothing to save";
        // With long labels and long ids a recipe of another timer goes first, then the kiosk's ids with the furthest timers.
        for (int count = 1; count <= 8; count++) {
            List<Snapshot.SavedTimer> many = new ArrayList<>();
            for (int i = 0; i < count; i++) many.add(new Snapshot.SavedTimer("Korak " + i + " · dolgo besedilo, ki ne konča kmalu", 36_000, i % 2 == 0, now + i, "0f8fad5b-d9cb-469f-a165-70867728950" + i, 12, "+0A1B2C3" + i));
            String text = new Snapshot("Kuhinja pri babici", now, "0f8fad5b-d9cb-469f-a165-708677289500", "Goveji golaž z njokci, kot ga kuha babica", 4.5, 3, now, many).encode();
            decoded = Snapshot.decode(text);
            assert text.length() <= Snapshot.MAX_LENGTH && decoded.timers.size() >= Math.min(count, 5) : count + ": " + decoded.timers.size() + " of them in " + text.length();
            for (int i = 0; i < decoded.timers.size(); i++) {
                Snapshot.SavedTimer timer = decoded.timers.get(i);
                assert timer.value == now + i && timer.label.startsWith("Korak " + i) && timer.total == 36_000;
                assert timer.recipe.equals(many.get(i).recipe) || (count > 2 && i > 0 && timer.recipe.isEmpty()) : count + ": " + timer.recipe;
                assert timer.bell.equals("+0A1B2C3" + i) || (count > 5 && timer.bell.isEmpty()) : count + ": " + timer.bell;
                assert timer.bell.isEmpty() || decoded.timers.size() == count : "A timer is worth more than the kiosk's id of another";
            }
        }
    }

    static void awake() {
        TestClock clock = new TestClock();
        Main main = new Main();
        Host host = new Host();
        Object lock = new Object();
        Awake awake = new Awake(lock, clock, main);
        awake.start(host);
        awake.countdown(clock.instant().plusSeconds(60).toString());
        assert main.tasks.isEmpty();

        // Holding wakes the screen and beats every 30 seconds until KS names a deadline.
        awake.hold(true);
        assert host.commands.equals(Collections.singletonList("stopScreensaver")) && main.only() == Awake.BEAT_MS;
        awake.hold(true);
        assert host.commands.size() == 1;
        // A deadline moves the beat to 15 seconds before it, or halfway when it is near, and never to right now.
        awake.countdown(clock.instant().plusSeconds(60).toString());
        assert main.only() == 45_000L;
        awake.countdown(clock.instant().plusSeconds(20).toString());
        assert main.only() == 10_000L;
        awake.countdown(clock.instant().plusSeconds(1).toString());
        assert main.only() == 1_000L;
        awake.countdown(null);
        assert main.only() == Awake.BEAT_MS;
        main.runOnly();
        assert host.commands.get(1).equals("postponeScreensaver") && main.only() == Awake.BEAT_MS;

        // Release stops the beats. A late beat does nothing.
        awake.hold(false);
        assert main.tasks.isEmpty() && !awake.held();
        awake.hold(true);
        Runnable beat = main.tasks.keySet().iterator().next();
        awake.stop();
        beat.run();
        assert main.tasks.isEmpty() && host.commands.size() == 3 && host.commands.get(2).equals("stopScreensaver");
        // A screensaver starting at the deadline came from a late beat, and goes once. One a person started stays.
        Host late = new Host();
        Awake held = new Awake(lock, clock, main);
        held.start(late);
        held.hold(true);
        held.countdown(clock.instant().plusSeconds(600).toString());
        late.commands.clear();
        held.screensaver(true);
        assert late.commands.isEmpty() : "Far from the deadline someone asked for it";
        held.screensaver(false);
        held.countdown(clock.instant().plusSeconds(5).toString());
        held.screensaver(true);
        assert late.commands.equals(Collections.singletonList("postponeScreensaver"));
        held.screensaver(false);
        held.screensaver(true);
        assert late.commands.size() == 1 : "Not twice within two minutes";
        held.stop();

        assert Awake.epoch("2026-10-30T16:00:20Z") == clock.millis() + 20_000 && Awake.epoch("soon") == -1 && Awake.epoch(5) == -1;
    }
}

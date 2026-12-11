// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import java.util.*;

/** KioskFollower against a stand-in for the kiosk: which timer is whose, and every way a start can fall back to an own one. */
public final class KioskTimersTest {
    /** A kiosk the test answers by hand. */
    static final class FakeKiosk implements KioskTimers {
        boolean older;
        boolean subscribed;
        final List<Reply> reads = new ArrayList<>();
        final List<String[]> starts = new ArrayList<>();
        final List<Started> answers = new ArrayList<>();
        final List<String> controls = new ArrayList<>();
        public boolean subscribe() { if (older) return false; subscribed = true; return true; }
        public void unsubscribe() { subscribed = false; }
        public void read(Reply reply) { reads.add(reply); }
        public void start(String name, int seconds, Started started) { starts.add(new String[] {name, String.valueOf(seconds)}); answers.add(started); }
        public void control(String id, String action) { controls.add(id + " " + action); }
        public void setRemaining(String id, int seconds) { controls.add(id + " set " + seconds); }
    }

    static final TimersTest.TestClock clock = new TimersTest.TestClock();
    static FakeKiosk kiosk;
    static KioskFollower follower;
    static int changes;

    static void fresh() {
        kiosk = new FakeKiosk();
        changes = 0;
        follower = new KioskFollower(kiosk, clock, () -> changes++);
    }

    static Map<String, Object> timer(String id, String name, int duration, int remaining, String state, long endsAt, boolean canEdit, String origin) {
        Map<String, Object> timer = new LinkedHashMap<>();
        timer.put("id", id);
        timer.put("name", name);
        timer.put("duration", (double) duration);
        timer.put("remaining", (double) remaining);
        timer.put("active", "running".equals(state));
        timer.put("finished", "ringing".equals(state));
        timer.put("origin", origin);
        timer.put("canEdit", canEdit);
        timer.put("endsAt", endsAt < 0 ? null : (Object) (double) endsAt);
        return timer;
    }

    static Map<String, Object> running(String id, String name, int seconds) {
        return timer(id, name, seconds, seconds, "running", clock.millis() + seconds * 1000L, true, "");
    }

    @SafeVarargs
    static Map<String, Object> state(boolean canStart, Map<String, Object>... timers) {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("canStart", canStart);
        state.put("now", (double) clock.millis());
        state.put("timers", new ArrayList<Object>(Arrays.asList(timers)));
        return state;
    }

    /** A follower that has read an empty kiosk, which can start timers. */
    static void ready() {
        fresh();
        assert follower.follow();
        kiosk.reads.get(0).onResult(true, state(true));
    }

    static KioskFollower.Start start(String label, int seconds, int step) {
        return new KioskFollower.Start(label, seconds, "7", "Pancakes", step, clock.millis());
    }

    public static void main(String[] args) {
        old();
        reading();
        matching();
        failing();
        accepted();
        late();
        controls();
        ringing();
        restoring();
        saving();
        System.out.println("KioskTimersTest passed");
    }

    /** A kiosk that rejects the subscription is too old: nothing is asked of it. */
    static void old() {
        fresh();
        kiosk.older = true;
        assert !follower.follow() && !follower.following() && kiosk.reads.isEmpty() && !follower.canTake(60);
    }

    /** Nothing starts on the kiosk until it has said so, and not past its limits. */
    static void reading() {
        fresh();
        assert follower.follow() && kiosk.subscribed && kiosk.reads.size() == 1 && !follower.canTake(60);
        kiosk.reads.get(0).onResult(true, state(true, running("a", "Tea", 240)));
        assert changes == 1 && follower.canTake(60) && follower.canTake(1) && follower.canTake(KioskFollower.MAX_SECONDS);
        assert !follower.canTake(0) && !follower.canTake(KioskFollower.MAX_SECONDS + 1) : "The kiosk takes no more than a day less a second";
        assert follower.timers().size() == 1 && follower.timers().get(0).left(clock.millis()) == 240 && follower.timers().get(0).left(clock.millis() + 239_500) == 1;
        // Timers off on the kiosk, or no Voice Satellite: its own timers do it.
        follower.event(state(false));
        assert !follower.canTake(60) && follower.timers().isEmpty();
        follower.event(state(true));
        assert follower.canTake(60);

        // An event is newer than a read that was on its way, and a read after another option change is stale.
        fresh();
        follower.follow();
        follower.event(state(true, running("b", "Soup", 60)));
        kiosk.reads.get(0).onResult(true, state(true));
        assert follower.timers().size() == 1 && "b".equals(follower.timers().get(0).id) && changes == 0;
        // A failed read leaves the plugin on its own timers until an event says more.
        fresh();
        follower.follow();
        kiosk.reads.get(0).onResult(false, null);
        assert !follower.canTake(60);
        follower.unfollow();
        assert !kiosk.subscribed && !follower.canTake(60);
        follower.follow();
        kiosk.reads.get(0).onResult(true, state(true));
        assert !follower.canTake(60) : "The answer to the first read belongs to an earlier time";
        kiosk.reads.get(1).onResult(true, state(true));
        assert follower.canTake(60);
    }

    /** The new timer is the one with an id not seen before, the name and the length asked for. */
    static void matching() {
        // One timer was there already, with the same name and length: it is not the one asked for.
        fresh();
        follower.follow();
        kiosk.reads.get(0).onResult(true, state(true, running("old", "Step 1 · 5 min", 300)));
        KioskFollower.Start tap = start("Step 1 · 5 min", 300, 0);
        follower.start(tap);
        assert kiosk.starts.size() == 1 && "Step 1 · 5 min".equals(kiosk.starts.get(0)[0]) && "300".equals(kiosk.starts.get(0)[1]);
        kiosk.answers.get(0).onResult(true);
        follower.event(state(true, running("old", "Step 1 · 5 min", 300), running("new", "Step 1 · 5 min", 300), running("shared", "Pasta", 600)));
        assert follower.link("old") == null && follower.link("shared") == null;
        assert follower.link("new") != null && follower.link("new").step == 0 && "7".equals(follower.link("new").recipe) && "Pancakes".equals(follower.link("new").recipeName);
        assert follower.started() == 1 && follower.nextDue() == -1 : "Accepted, so it waits for nothing but its timer";
        // A timer of another length or name is not it, even if it is new.
        ready();
        follower.start(start("Sauce", 120, 1));
        follower.event(state(true, running("x", "Sauce", 121), running("y", "Sauce again", 120)));
        assert follower.link("x") == null && follower.link("y") == null && follower.started() == 1;
        follower.event(state(true, running("x", "Sauce", 121), running("y", "Sauce again", 120), running("z", "Sauce", 120)));
        assert follower.link("z") != null && follower.link("z").step == 1;

        // Two alike: the oldest start gets the first to show up, the other the next.
        ready();
        follower.start(start("Rest", 60, 1));
        follower.start(new KioskFollower.Start("Rest", 60, "8", "Soup", 2, clock.millis()));
        follower.event(state(true, running("p", "Rest", 60)));
        assert "7".equals(follower.link("p").recipe) && follower.started() == 2;
        follower.event(state(true, running("p", "Rest", 60), running("q", "Rest", 60)));
        assert "8".equals(follower.link("q").recipe) && "7".equals(follower.link("p").recipe) && follower.started() == 2;

        // The name is cut to what the kiosk keeps, and the kiosk's cut name matches.
        ready();
        String long50 = "Step 12 · simmer the tomato sauce until it thickens";
        assert long50.length() > KioskFollower.NAME_LENGTH;
        follower.start(start(long50, 90, 11));
        String sent = kiosk.starts.get(0)[0];
        assert sent.length() == KioskFollower.NAME_LENGTH && long50.startsWith(sent);
        follower.event(state(true, running("n", sent, 90)));
        assert follower.link("n") != null;

        // The length asked for stays with the link, though the kiosk starts its own over when the time is changed.
        follower.start(start("Rest", 120, 3));
        follower.event(state(true, running("n", sent, 90), running("c", "Rest", 120)));
        follower.event(state(true, running("n", sent, 90), timer("c", "Rest", 180, 180, "running", clock.millis() + 180_000, true, "")));
        assert follower.link("c").seconds == 120;

        // A timer another kiosk shares is not the one asked for, though it has the same name and length.
        ready();
        follower.start(start("Rest", 60, 1));
        follower.event(state(true, timer("far", "Rest", 60, 60, "running", clock.millis() + 60_000, true, "Hallway")));
        assert follower.link("far") == null && follower.started() == 1;
        follower.event(state(true, timer("far", "Rest", 60, 60, "running", clock.millis() + 60_000, true, "Hallway"), running("near", "Rest", 60)));
        assert follower.link("near") != null && follower.started() == 1;

        // A timer that is gone loses its link, and an id that comes back is a new one.
        follower.event(state(true));
        assert follower.link("n") == null && follower.started() == 0;
    }

    /** One tap, one timer: a start that fails waits for its timer before an own one takes over, and counts from the tap. */
    static void failing() {
        ready();
        long tap = clock.millis();
        KioskFollower.Start start = start("Step 1 · 5 min", 300, 0);
        follower.start(start);
        assert follower.asked("7", 0, 300) && !follower.asked("7", 1, 300) && follower.due().isEmpty();
        clock.seconds(1);
        kiosk.answers.get(0).onResult(false);
        assert changes == 2 : "Cook Mode is told, to plan the wait";
        long wake = follower.nextDue();
        assert wake == clock.millis() + KioskFollower.FALLBACK_WAIT_MS;
        clock.seconds(KioskFollower.FALLBACK_WAIT_MS / 1000 - 1);
        assert follower.due().isEmpty() && follower.asked("7", 0, 300);
        clock.seconds(1);
        List<KioskFollower.Start> own = follower.due();
        assert own.size() == 1 && own.get(0) == start && own.get(0).at == tap : "It counts from the tap";
        assert follower.due().isEmpty() && follower.nextDue() == -1 && !follower.asked("7", 0, 300);

        // The timer shows up during the wait, so no own one is made.
        ready();
        follower.start(start("Soup", 600, 2));
        kiosk.answers.get(0).onResult(false);
        clock.seconds(2);
        follower.event(state(true, running("s", "Soup", 600)));
        assert follower.link("s") != null;
        clock.seconds(60);
        assert follower.due().isEmpty() && follower.nextDue() == -1;
        // The answer coming after the timer did changes nothing.
        kiosk.answers.get(0).onResult(false);
        assert follower.due().isEmpty();

        // A start nobody answered gives up after the command's time and the wait.
        ready();
        follower.start(start("Lost", 60, 0));
        clock.seconds((KioskFollower.COMMAND_TIMEOUT_MS + KioskFollower.FALLBACK_WAIT_MS) / 1000 - 1);
        assert follower.due().isEmpty();
        clock.seconds(1);
        assert follower.due().size() == 1;

        // Stopping to follow hands back the starts that failed, and only those.
        ready();
        follower.start(start("Failed", 60, 0));
        follower.start(start("Silent", 70, 0));
        follower.start(start("Fine", 80, 0));
        kiosk.answers.get(0).onResult(false);
        kiosk.answers.get(2).onResult(true);
        List<KioskFollower.Start> back = follower.unfollow();
        assert back.size() == 1 && "Failed".equals(back.get(0).label) && follower.nextDue() == -1 && follower.timers().isEmpty();
    }

    /** A start the kiosk accepted never turns into an own timer. */
    static void accepted() {
        ready();
        follower.start(start("Tea", 240, -1));
        kiosk.answers.get(0).onResult(true);
        clock.seconds(30);
        assert follower.due().isEmpty() && follower.started() == 1;
        // A slow Home Assistant: the timer shows after the wait that a failure would have had.
        follower.event(state(true, running("t", "Tea", 240)));
        assert follower.link("t") != null && follower.started() == 1;
        // One that never shows is let go after a while, and still makes no own timer.
        ready();
        follower.start(start("Ghost", 240, -1));
        kiosk.answers.get(0).onResult(true);
        clock.seconds(KioskFollower.ACCEPTED_KEEP_MS / 1000);
        assert follower.due().isEmpty() && follower.nextDue() == -1 && follower.started() == 0;
        follower.event(state(true, running("g", "Ghost", 240)));
        assert follower.link("g") == null : "It is no longer waited for";
    }

    /** The kiosk's timer comes after the plugin gave up and made its own: the kiosk's wins, and the own one is named to be dropped. */
    static void late() {
        ready();
        KioskFollower.Start start = start("Step 1 · 5 min", 300, 0);
        follower.start(start);
        kiosk.answers.get(0).onResult(false);
        clock.seconds(KioskFollower.FALLBACK_WAIT_MS / 1000);
        List<KioskFollower.Start> own = follower.due();
        assert own.size() == 1;
        follower.fellBack(own.get(0), 41);
        clock.seconds(10);
        follower.event(state(true, running("late", "Step 1 · 5 min", 300)));
        List<KioskFollower.Fallen> extra = follower.takeLate();
        assert extra.size() == 1 && extra.get(0).ownId == 41 && extra.get(0).start == start && follower.takeLate().isEmpty();
        assert follower.link("late") != null && follower.link("late").step == 0 && "7".equals(follower.link("late").recipe);
        // Once only: another timer like it is not that tap's.
        follower.event(state(true, running("late", "Step 1 · 5 min", 300), running("other", "Step 1 · 5 min", 300)));
        assert follower.link("other") == null && follower.takeLate().isEmpty();

        // It never comes: the own timer is left alone, and the memory of it is let go.
        ready();
        follower.start(start("Soup", 600, 2));
        kiosk.answers.get(0).onResult(false);
        clock.seconds(KioskFollower.FALLBACK_WAIT_MS / 1000);
        follower.fellBack(follower.due().get(0), 42);
        clock.seconds(KioskFollower.ACCEPTED_KEEP_MS / 1000);
        follower.event(state(true, running("s", "Soup", 600)));
        assert follower.takeLate().isEmpty() && follower.link("s") == null : "Too late to tell";
        // A name or length that differs, or another kiosk's timer, is not it either.
        ready();
        follower.start(start("Soup", 600, 2));
        kiosk.answers.get(0).onResult(false);
        clock.seconds(KioskFollower.FALLBACK_WAIT_MS / 1000);
        follower.fellBack(follower.due().get(0), 43);
        follower.event(state(true, running("a", "Soup", 601), running("b", "Soups", 600), timer("c", "Soup", 600, 600, "running", clock.millis() + 600_000, true, "Hallway")));
        assert follower.takeLate().isEmpty() && follower.link("a") == null && follower.link("b") == null && follower.link("c") == null;

        // A second identical tap is not taken for the first. The kiosk's first timer goes to the tap still waiting for it,
        // and the one that comes after is the late one of the tap that gave up.
        ready();
        follower.start(start("Rest", 60, 1));
        kiosk.answers.get(0).onResult(false);
        clock.seconds(KioskFollower.FALLBACK_WAIT_MS / 1000);
        follower.fellBack(follower.due().get(0), 44);
        follower.start(new KioskFollower.Start("Rest", 60, "7", "Pancakes", 5, clock.millis()));
        kiosk.answers.get(1).onResult(true);
        follower.event(state(true, running("one", "Rest", 60)));
        assert follower.link("one").step == 5 && follower.takeLate().isEmpty() : "The tap still waiting comes first";
        follower.event(state(true, running("one", "Rest", 60), running("two", "Rest", 60)));
        List<KioskFollower.Fallen> second = follower.takeLate();
        assert second.size() == 1 && second.get(0).ownId == 44 && follower.link("two").step == 1;

        // A running timer sent without an end has what it had left, and not a time in 1970.
        ready();
        Map<String, Object> noEnd = timer("m", "Mute", 120, 90, "running", -1, true, "");
        follower.event(state(true, noEnd));
        assert follower.timers().get(0).endsAt == clock.millis() + 90_000 && follower.timers().get(0).left(clock.millis()) == 90;
    }

    static void controls() {
        ready();
        follower.event(state(true,
            timer("r", "Running", 300, 300, "running", clock.millis() + 300_000, true, ""),
            timer("p", "Paused", 300, 100, "paused", -1, true, ""),
            timer("b", "Bell", 300, 0, "ringing", -1, true, ""),
            timer("s", "Shared", 300, 300, "running", clock.millis() + 300_000, false, "Hallway")));
        follower.pause("r");
        follower.pause("p");
        follower.resume("r");
        follower.resume("p");
        follower.cancel("s");
        follower.cancel("missing");
        assert kiosk.controls.equals(Arrays.asList("r pause", "p resume", "s cancel")) : kiosk.controls;
        kiosk.controls.clear();
        follower.dismissRinging();
        assert kiosk.controls.equals(Collections.singletonList("b dismiss")) : kiosk.controls;

        // A minute more or less from what is left, within what the kiosk takes, and only where it can be changed.
        kiosk.controls.clear();
        clock.seconds(100);
        follower.add("r", 60);
        follower.add("r", -60);
        follower.add("p", 60);
        follower.add("p", -60);
        follower.add("s", 60);
        assert kiosk.controls.equals(Arrays.asList("r set 260", "r set 140", "p set 160", "p set 40")) : kiosk.controls;
        kiosk.controls.clear();
        follower.add("p", -300);
        follower.add("b", 60);
        follower.add("b", -60);
        assert kiosk.controls.equals(Arrays.asList("p set 1", "b set 60")) : kiosk.controls;
        follower.event(state(true, timer("l", "Long", 86380, 86380, "running", clock.millis() + 86_380_000L, true, "")));
        kiosk.controls.clear();
        follower.add("l", 60);
        assert kiosk.controls.equals(Collections.singletonList("l set " + KioskFollower.MAX_SECONDS)) : kiosk.controls;
    }

    /** Which timers began to ring since the last look: not those that rang before, nor those found already ringing at the start. */
    static void ringing() {
        fresh();
        follower.follow();
        kiosk.reads.get(0).onResult(true, state(true, timer("old", "Old", 60, 0, "ringing", -1, true, "")));
        assert follower.ringing() && follower.takeRang() == 0;
        follower.event(state(true, timer("old", "Old", 60, 0, "ringing", -1, true, ""), running("a", "A", 60)));
        assert follower.takeRang() == 0;
        follower.event(state(true, timer("old", "Old", 60, 0, "ringing", -1, true, ""), timer("a", "A", 60, 0, "ringing", -1, true, "")));
        assert follower.takeRang() == 1 && follower.takeRang() == 0;
        follower.event(state(true, timer("a", "A", 60, 0, "ringing", -1, true, "")));
        assert follower.takeRang() == 0 && follower.ringing();
        follower.event(state(true, running("a", "A", 60)));
        assert !follower.ringing();
    }

    /** Links from a saved session stay only for the timers the kiosk still has. */
    static void restoring() {
        Map<String, KioskFollower.Link> saved = new LinkedHashMap<>();
        saved.put("here", new KioskFollower.Link("7", "Pancakes", 1, 0));
        saved.put("gone", new KioskFollower.Link("7", "Pancakes", 2, 0));
        // Before the kiosk has said anything.
        fresh();
        follower.follow();
        follower.restore(saved);
        assert follower.link("here") == null && follower.links().size() == 2 : "What is saved meanwhile must not lose them";
        kiosk.reads.get(0).onResult(true, state(true, running("here", "Sauce", 100), running("other", "Tea", 100)));
        assert follower.links().keySet().equals(Collections.singleton("here")) && follower.link("here").step == 1;
        assert follower.link("here").seconds == 100 : "The length comes from the kiosk, since the session holds none";
        // After.
        fresh();
        follower.follow();
        kiosk.reads.get(0).onResult(true, state(true, running("here", "Sauce", 100)));
        follower.restore(saved);
        assert follower.links().keySet().equals(Collections.singleton("here"));
        // Not following: nothing is kept.
        fresh();
        follower.restore(saved);
        assert follower.links().isEmpty();
    }

    /** What is saved for a kiosk timer holds no times, and an older session still reads. */
    static void saving() {
        long now = clock.millis();
        List<Snapshot.SavedTimer> timers = new ArrayList<>();
        timers.add(new Snapshot.SavedTimer("Sauce", 600, false, now + 5000, "7", 1));
        timers.add(new Snapshot.SavedTimer("", 0, false, 0, "7", 2, "7f1c-0042"));
        Snapshot decoded = Snapshot.decode(new Snapshot("K", now, "7", "Pancakes", 4, 1, now, timers).encode());
        assert decoded.timers.size() == 2 && decoded.timers.get(0).kioskId.isEmpty() && decoded.timers.get(0).value == now + 5000;
        Snapshot.SavedTimer kept = decoded.timers.get(1);
        assert "7f1c-0042".equals(kept.kioskId) && "7".equals(kept.recipe) && kept.step == 2 && kept.total == 0 && kept.value == 0;
        // A session written before the kiosk's timers has six numbers to a timer.
        Snapshot before = Snapshot.decode("{\"v\":1,\"d\":\"K\",\"t\":5,\"m\":[[\"Tea\",60,0,99,\"\",-1]]}");
        assert before.timers.size() == 1 && before.timers.get(0).kioskId.isEmpty() && "Tea".equals(before.timers.get(0).label);
        // Several kiosk timers of one long recipe id still fit.
        List<Snapshot.SavedTimer> many = new ArrayList<>();
        String recipe = "0b0e9a2c-5a4f-4b0e-9d1e-3f1d2c4b5a69";
        for (int i = 0; i < Timers.MAX; i++) many.add(new Snapshot.SavedTimer("", 0, false, 0, recipe, i, "kiosk-timer-" + i));
        String text = new Snapshot("K", now, recipe, "Pancakes", 4, 1, now, many).encode();
        assert text.length() <= Snapshot.MAX_LENGTH && Snapshot.decode(text).timers.size() == Timers.MAX : text.length();
    }
}

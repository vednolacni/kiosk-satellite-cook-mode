// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import java.time.*;
import java.util.*;

/**
 * The timers that the kiosk rings, end to end: the controller against a kiosk and a Home Assistant that are played here,
 * on a clock that runs. They answer late, go away and forget, as the real ones do. How they behave is written from Kiosk
 * Satellite's plugin documentation and from what it and Home Assistant were seen to do.
 */
public final class KioskTimersTest {
    private static final CookTest.TestClock clock = CookTest.clock;

    // Time.

    private static final class Later implements Comparable<Later> {
        final long at;
        final int order;
        final Runnable run;
        Later(long at, int order, Runnable run) { this.at = at; this.order = order; this.run = run; }
        public int compareTo(Later other) { return at != other.at ? Long.compare(at, other.at) : Integer.compare(order, other.order); }
    }

    /** What is to come, in order. It all runs on one thread, so a test is the same every time. */
    private static final PriorityQueue<Later> later = new PriorityQueue<>();
    private static int orders;
    /** Milliseconds on the clock nobody can set. */
    private static long steady;

    private static Later in(long millis, Runnable run) {
        Later task = new Later(steady + millis, orders++, run);
        later.add(task);
        return task;
    }

    private static void move(long to) {
        clock.now = clock.now.plusMillis(to - steady);
        steady = to;
    }

    /** Let this many milliseconds go by, with everything that happens in them. */
    private static void pass(long millis) {
        long until = steady + millis;
        while (!later.isEmpty() && later.peek().at <= until) {
            Later next = later.poll();
            move(next.at);
            next.run.run();
            net.runAll();
            check();
        }
        move(until);
        check();
    }

    private static void seconds(long seconds) {
        pass(seconds * 1000);
    }

    // The tablet.

    /** The screen and the sound of Cook Mode, whose main thread runs on the same clock. */
    private static final class Screen extends CookTest.FakeUi {
        private final Map<Runnable, Later> posted = new IdentityHashMap<>();
        private long second;
        private int posts;
        @Override public long elapsed() { return steady; }
        @Override public void post(Runnable task, long delayMs) {
            assert delayMs > 0 && !posted.containsKey(task) : "Posted twice";
            if (steady - second >= 1000) {
                second = steady;
                posts = 0;
            }
            assert ++posts < 500 : "Something is due all the time, and keeps the tablet busy";
            posted.put(task, in(delayMs, () -> {
                posted.remove(task);
                task.run();
            }));
        }
        @Override public void cancel(Runnable task) {
            Later waiting = posted.remove(task);
            if (waiting != null) later.remove(waiting);
        }
    }

    /** One of the timers that Home Assistant holds for the kiosk. It counts on its own clock. */
    private static final class Held {
        String id;
        String name;
        int created;
        int total;
        boolean runs = true;
        long end;
        long left;
        Later finish;
        long left() { return runs ? end - steady : left; }
    }

    /** What the kiosk last heard of a timer. A shared one is another kiosk's, and carries its name. */
    private static final class Heard {
        final String id;
        String name;
        int duration;
        int seconds;
        boolean runs = true;
        long at;
        String origin = "";
        boolean finished;
        Heard(String id) { this.id = id; }
        int remaining() { return Math.max(0, seconds - (runs ? (int) (Math.max(0, clock.millis() - at) / 1000) : 0)); }
        long left() { return runs ? at + seconds * 1000L - clock.millis() : seconds * 1000L; }
    }

    /** Kiosk Satellite with its Voice Satellite, and the Home Assistant behind it. */
    private static final class Kiosk extends CookTest.Host {
        Random random = new Random(1);
        /** How long something takes from the kiosk to Home Assistant or back. */
        int fastest = 20;
        int slowest = 120;
        int slowestEver;
        /** How much longer Home Assistant takes before it does something. */
        int thinks;
        private long lastOut;
        private long lastIn;
        boolean homeUp = true;
        /** Counts the connections. What is on its way when one drops is lost. */
        private int connection;
        boolean satellite = true;
        boolean timersOn = true;
        /** Whether the names come along: Show timers as Pills can leave them out. */
        boolean names = true;
        boolean roundsUp = true;
        /** Too busy to tell its timers. */
        boolean mute;
        /** How long it takes to tell them when it is asked. */
        int tells = 5;
        /** Home Assistant before 2026.12 has no list to change a timer in, and a change can miss. */
        boolean deaf;
        final Map<String, Held> home = new LinkedHashMap<>();
        final Map<String, Heard> timers = new LinkedHashMap<>();
        final Map<String, String> ringing = new LinkedHashMap<>();
        final Map<String, Heard> shared = new LinkedHashMap<>();
        /** Ended at Home Assistant while the kiosk was away. */
        private final Map<String, String> endedMeanwhile = new LinkedHashMap<>();
        private int ids;
        /** Counts what Home Assistant told of its timers. */
        private int events;
        /** The commands about timers, as they came. */
        final List<String> asked = new ArrayList<>();
        /** Counts the sessions of the plugin. What the last one waited for never comes. */
        int session;
        private int pending;
        private long second;
        private int inSecond;
        int refused;
        private List<Object> told;
        private Map<String, Object> waiting;
        String watch;
        /** Asked for, and KS has not answered yet. */
        private String watching;
        /** KS keeps the key of a subscription that Home Assistant ended until the plugin gives it back. */
        private String watchKey;
        int watchesAsked;

        @Override long now() { return steady; }

        boolean rings() {
            for (Heard each : shared.values()) if (each.finished) return true;
            return !ringing.isEmpty();
        }

        private void toHome(Runnable run) {
            if (!homeUp) return;
            slowestEver = Math.max(slowestEver, slowest);
            lastOut = Math.max(lastOut + 1, steady + thinks + fastest + random.nextInt(slowest - fastest + 1));
            int now = connection;
            in(lastOut - steady, () -> {
                if (now == connection) run.run();
            });
        }

        private void fromHome(Runnable run) {
            if (!homeUp) return;
            slowestEver = Math.max(slowestEver, slowest);
            lastIn = Math.max(lastIn + 1, steady + fastest + random.nextInt(slowest - fastest + 1));
            int now = connection;
            in(lastIn - steady, () -> {
                if (now == connection) run.run();
            });
        }

        // Home Assistant.

        Held create(String name, int seconds) {
            Held timer = new Held();
            // The first part is the time, the same for all of a moment. Only the end is random.
            timer.id = "01KD0000AB" + String.format("%016X", random.nextLong());
            timer.name = name;
            timer.created = seconds;
            timer.total = seconds;
            timer.end = steady + seconds * 1000L;
            home.put(timer.id, timer);
            schedule(timer);
            tell(timer);
            return timer;
        }

        private void schedule(Held timer) {
            if (timer.finish != null) later.remove(timer.finish);
            timer.finish = timer.runs ? in(Math.max(0, timer.end - steady), () -> finished(timer)) : null;
        }

        private void finished(Held timer) {
            if (timer.finish != null) later.remove(timer.finish);
            home.remove(timer.id);
            if (homeUp) fromHome(() -> ring(timer.id, timer.name));
            else endedMeanwhile.put(timer.id, timer.name);
        }

        /** Home Assistant counts in whole seconds. */
        private int seconds(Held timer) {
            return (int) ((timer.left() + (roundsUp ? 999 : 0)) / 1000);
        }

        /** It tells the kiosk how a timer stands. */
        private void tell(Held timer) {
            int seconds = seconds(timer);
            int total = timer.total;
            boolean runs = timer.runs;
            fromHome(() -> hear(timer.id, timer.name, total, seconds, runs));
        }

        void pause(Held timer) {
            if (!timer.runs) return;
            timer.left = timer.end - steady;
            timer.runs = false;
            schedule(timer);
            tell(timer);
        }

        void resume(Held timer) {
            if (timer.runs) return;
            timer.end = steady + timer.left;
            timer.runs = true;
            schedule(timer);
            tell(timer);
        }

        void add(Held timer, int seconds) {
            long left = timer.left() + seconds * 1000L;
            if (left <= 0) {
                finished(timer);
                return;
            }
            if (timer.runs) timer.end = steady + left;
            else timer.left = left;
            timer.total = Math.max(timer.total, (int) ((left + 999) / 1000));
            schedule(timer);
            tell(timer);
        }

        void cancel(Held timer) {
            if (timer.finish != null) later.remove(timer.finish);
            home.remove(timer.id);
            fromHome(() -> forget(timer.id));
        }

        /** A change the kiosk sends. When Home Assistant does not know the timer, the kiosk asks for its list, and drops it too. */
        private void change(String id, java.util.function.Consumer<Held> change) {
            toHome(() -> {
                Held timer = home.get(id);
                if (deaf) return;
                if (timer != null) change.accept(timer);
                else fromHome(() -> toHome(() -> fromHome(() -> {
                    if (timers.remove(id) != null) changed();
                })));
            });
        }

        Held byName(String name) {
            for (Held timer : home.values()) if (timer.name.equals(name)) return timer;
            return null;
        }

        /** The connection drops. The timers go on at Home Assistant, unless it is Home Assistant that stops. */
        void goes(boolean restarts) {
            homeUp = false;
            connection++;
            if (restarts) forgets();
            watched("disconnected");
        }

        /** It has none of the timers any more, as after a restart, or when the kiosk's entry there was loaded again. */
        void forgets() {
            for (Held timer : home.values()) if (timer.finish != null) later.remove(timer.finish);
            home.clear();
        }

        /** It is back, and after a while the kiosk compares its timers with the ones Home Assistant has. */
        void comes(long compares) {
            homeUp = true;
            watched("resubscribed");
            Map<String, String> ended = new LinkedHashMap<>(endedMeanwhile);
            endedMeanwhile.clear();
            for (Map.Entry<String, String> each : ended.entrySet()) fromHome(() -> ring(each.getKey(), each.getValue()));
            int with = connection;
            in(compares, () -> {
                if (with == connection) compare();
            });
        }

        void compare() {
            int before = events;
            toHome(() -> {
                Map<String, Heard> listed = new LinkedHashMap<>();
                for (Held held : home.values()) {
                    Heard one = new Heard(held.id);
                    one.name = held.name;
                    one.duration = held.total;
                    one.seconds = seconds(held);
                    one.runs = held.runs;
                    listed.put(one.id, one);
                }
                fromHome(() -> {
                    // What was told meanwhile is newer than the list.
                    if (events != before) in(5_000, this::compare);
                    else compare(listed);
                });
            });
        }

        private void compare(Map<String, Heard> listed) {
            for (Heard one : listed.values()) {
                Heard mine = timers.get(one.id);
                if (ringing.containsKey(one.id) || (mine != null && mine.runs == one.runs && Math.abs(mine.remaining() - one.seconds) <= 2)) continue;
                hear(one.id, one.name, one.duration, one.seconds, one.runs);
            }
            for (Heard mine : new ArrayList<>(timers.values())) {
                if (listed.containsKey(mine.id)) continue;
                long left = mine.left();
                if (mine.runs && left <= 2_000 && left >= -15 * 60_000L) ring(mine.id, mine.name);
                else forget(mine.id);
            }
        }

        // The kiosk.

        private void hear(String id, String name, int total, int seconds, boolean runs) {
            events++;
            if (!timersOn || !satellite) return;
            Heard timer = timers.get(id);
            if (timer == null) timers.put(id, timer = new Heard(id));
            timer.name = name;
            timer.duration = Math.max(total, seconds);
            timer.seconds = seconds;
            timer.runs = runs;
            timer.at = clock.millis();
            changed();
        }

        private void ring(String id, String name) {
            events++;
            timers.remove(id);
            if (!timersOn || !satellite || ringing.containsKey(id)) return;
            ringing.put(id, name);
            changed();
        }

        private void forget(String id) {
            events++;
            timers.remove(id);
            ringing.remove(id);
            changed();
        }

        /** A tap on Dismiss, or the end of Dismiss after: all that ring go. */
        void dismiss() {
            ringing.clear();
            changed();
        }

        /** Enable timers in the kiosk's settings. */
        void timersOn(boolean on) {
            timersOn = on;
            if (on) return;
            timers.clear();
            ringing.clear();
            shared.clear();
            changed();
        }

        /** The app stops, and with it everything it knew. */
        void stops() {
            goes(false);
            timers.clear();
            ringing.clear();
            shared.clear();
            changed();
            session++;
        }

        // Another kiosk shares its timers with this one.

        Heard share(String name, int seconds) {
            Heard timer = new Heard("shared:bed/01KE" + ids++);
            timer.name = name;
            timer.duration = seconds;
            timer.seconds = seconds;
            timer.at = clock.millis();
            timer.origin = "Bedroom";
            shared.put(timer.id, timer);
            changed();
            return timer;
        }

        private void sharedChange(Heard timer, String action, int seconds) {
            in(200, () -> {
                if (!shared.containsKey(timer.id) || deaf) return;
                if (timer.finished || "cancel".equals(action)) {
                    shared.remove(timer.id);
                } else {
                    timer.seconds = seconds > 0 ? seconds : timer.remaining();
                    timer.at = clock.millis();
                    if ("pause".equals(action)) timer.runs = false;
                    if ("resume".equals(action)) timer.runs = true;
                }
                changed();
            });
        }

        // The plugin's side of it.

        private Map<String, Object> state() {
            List<Object> rows = new ArrayList<>();
            for (Map.Entry<String, String> each : ringing.entrySet()) rows.add(row(each.getKey(), each.getValue(), 0, 0, false, true, "", null));
            for (Heard each : shared.values()) if (each.finished) rows.add(row(each.id, each.name, 0, 0, false, true, each.origin, null));
            for (Map<String, Heard> all : Arrays.asList(timers, shared)) {
                for (Heard each : all.values()) {
                    if (!each.finished) rows.add(row(each.id, each.name, each.remaining(), each.duration, each.runs, false, each.origin, each.runs ? each.at + each.seconds * 1000L : null));
                }
            }
            Map<String, Object> state = new HashMap<>();
            state.put("canStart", timersOn && satellite);
            state.put("now", clock.millis());
            state.put("timers", rows);
            return state;
        }

        private Map<String, Object> row(String id, String name, int remaining, int duration, boolean active, boolean finished, String origin, Long endsAt) {
            Map<String, Object> row = new HashMap<>();
            row.put("id", id);
            row.put("name", names ? name : "");
            row.put("remaining", remaining);
            row.put("duration", duration);
            row.put("active", active);
            row.put("finished", finished);
            row.put("origin", origin);
            row.put("canEdit", !finished && (!origin.isEmpty() || (timersOn && satellite)));
            row.put("endsAt", endsAt);
            return row;
        }

        /** The kiosk tells its plugins, a moment later and only when more than the running time has changed. */
        @SuppressWarnings("unchecked")
        void changed() {
            Map<String, Object> state = state();
            List<Object> signature = new ArrayList<>(Collections.singletonList(state.get("canStart")));
            for (Object each : (List<Object>) state.get("timers")) {
                Map<String, Object> row = new HashMap<>((Map<String, Object>) each);
                if (row.get("endsAt") != null) row.remove("remaining");
                signature.add(row);
            }
            if (signature.equals(told)) return;
            told = signature;
            if (!subscriptions.contains("timers.state")) return;
            boolean posted = waiting != null;
            waiting = state;
            if (posted) return;
            int now = session;
            in(100, () -> {
                if (now != session) return;
                Map<String, Object> event = waiting;
                waiting = null;
                if (subscriptions.contains("timers.state")) cook.onEvent("ks.timers.state", event);
            });
        }

        private void watched(String type) {
            String key = watch;
            if (key == null) return;
            int now = session;
            in(10, () -> {
                if (now == session && key.equals(watch)) cook.onEvent("ks.ha.subscription." + key, Collections.<String, Object>singletonMap("type", type));
            });
        }

        void endWatch() {
            String key = watch;
            watch = null;
            if (key != null) cook.onEvent("ks.ha.subscription." + key, Collections.<String, Object>singletonMap("type", "ended"));
        }

        /** One answer, and no later than KS waits for one. Until the plugin has it, it counts among the eight that may wait. */
        private final class Answer {
            private CommandCallback callback;
            private final int asked = session;
            Answer(CommandCallback callback, long most) {
                this.callback = callback;
                if (steady - second >= 1000) {
                    second = steady;
                    inSecond = 0;
                }
                if (pending >= 8 || inSecond >= 20) {
                    refused++;
                    throw new IllegalStateException(pending >= 8 ? "At most 8 KS commands may be pending" : "At most 20 KS commands per second");
                }
                pending++;
                inSecond++;
                in(most, () -> give(false, null, "KS command failed or timed out"));
            }
            boolean given() { return callback == null; }
            void give(boolean ok, Object data, String error) {
                CommandCallback to = callback;
                callback = null;
                if (to == null || asked != session) return;
                to.onResult(ok, data, error);
                pending--;
            }
            void soon(boolean ok, Object data, String error) {
                in(5, () -> give(ok, data, error));
            }
        }

        @Override public void executeCommand(String command, Map<String, Object> arguments, CommandCallback callback) {
            if ("getTimers".equals(command)) {
                assert arguments.isEmpty();
                Answer answer = new Answer(callback, 8_000);
                asked.add(command);
                Map<String, Object> state = state();
                if (mute) answer.soon(false, null, "KS command failed or timed out");
                else in(tells, () -> answer.give(true, state, null));
            } else if ("startTimer".equals(command)) {
                String seconds = (String) arguments.get("seconds");
                String name = (String) arguments.get("name");
                assert seconds.matches("[1-9][0-9]{0,4}") && Integer.parseInt(seconds) <= 86_399 : seconds;
                assert arguments.size() == (name == null ? 1 : 2) && (name == null || (!name.trim().isEmpty() && name.equals(name.trim()) && name.length() <= 40)) : arguments;
                Answer answer = new Answer(callback, 8_000);
                asked.add("start " + seconds + " " + name);
                if (!timersOn) answer.soon(false, null, "timers are off on this kiosk");
                else if (!satellite) answer.soon(false, null, "Voice Satellite is off");
                else toHome(() -> {
                    create(name == null ? "" : name, Integer.parseInt(seconds));
                    fromHome(() -> answer.give(true, null, null));
                });
            } else if ("controlTimer".equals(command) || "setTimerRemaining".equals(command)) {
                String id = (String) arguments.get("id");
                String action = (String) arguments.get("action");
                String seconds = (String) arguments.get("seconds");
                assert arguments.size() == 2 && ("controlTimer".equals(command) ? Arrays.asList("pause", "resume", "cancel", "dismiss").contains(action) : seconds.matches("[1-9][0-9]{0,4}"));
                Answer answer = new Answer(callback, 8_000);
                asked.add((action == null ? "set " + seconds : action) + " " + nameOf(id));
                Heard timer = timers.containsKey(id) ? timers.get(id) : shared.get(id);
                if (timer == null && !ringing.containsKey(id)) {
                    answer.soon(false, null, "no such timer");
                } else if (seconds != null && (timer == null || timer.finished || (timer.origin.isEmpty() && !satellite))) {
                    answer.soon(false, null, "this timer cannot be changed");
                } else {
                    answer.soon(true, null, null);
                    if (ringing.containsKey(id)) {
                        // Any of them ends the ring, and with it every timer of this kiosk that rings.
                        dismiss();
                    } else if (!timer.origin.isEmpty()) {
                        if (timer.finished) for (Heard each : new ArrayList<>(shared.values())) if (each.finished && each != timer) shared.remove(each.id);
                        if (!"dismiss".equals(action) || timer.finished) sharedChange(timer, action, seconds == null ? 0 : Integer.parseInt(seconds));
                    } else if (seconds != null) {
                        // Home Assistant is told the difference to what the kiosk believes. None is not worth telling.
                        int difference = Integer.parseInt(seconds) - timer.remaining();
                        if (difference != 0) change(id, held -> add(held, difference));
                    } else if ("pause".equals(action) && timer.runs) {
                        change(id, this::pause);
                    } else if ("resume".equals(action) && !timer.runs) {
                        change(id, this::resume);
                    } else if ("cancel".equals(action)) {
                        change(id, this::cancel);
                    }
                }
            } else {
                super.executeCommand(command, arguments, callback);
            }
        }

        private String nameOf(String id) {
            if (timers.containsKey(id)) return timers.get(id).name;
            if (shared.containsKey(id)) return shared.get(id).name;
            return ringing.containsKey(id) ? ringing.get(id) : "?";
        }

        @Override public void unsubscribe(String event) { assert subscriptions.remove(event) : event; }

        @Override public void haSubscribe(String key, Map<String, Object> message, CommandCallback callback) {
            Map<String, Object> asks = new HashMap<>();
            asks.put("type", "subscribe_events");
            asks.put("event_type", "core_config_updated");
            assert key.matches("[A-Za-z0-9_.-]{1,64}") && message.equals(asks) : key + " " + message;
            if (key.equals(watchKey)) throw new IllegalArgumentException("Subscription " + key + " is already active");
            Answer answer = new Answer(callback, 30_000);
            watchesAsked++;
            watching = key;
            watchKey = key;
            if (!homeUp) {
                in(5, () -> watching(answer, key, false));
                return;
            }
            toHome(() -> fromHome(() -> watching(answer, key, true)));
            in(25_000, () -> watching(answer, key, false));
        }

        private void watching(Answer answer, String key, boolean ok) {
            if (answer.given() || !key.equals(watching)) return;
            watching = null;
            if (ok) watch = key;
            else watchKey = null;
            answer.give(ok, null, ok ? null : "timeout");
        }

        @Override public void haUnsubscribe(String key) {
            watching = null;
            watch = null;
            watchKey = null;
        }
    }

    // Cook Mode on it.

    private static Kiosk kiosk;
    private static Screen screen;
    private static CookTest.Net net;
    private static Cook cook;
    private static Map<String, Object> values;

    private static void fresh(boolean on) {
        later.clear();
        steady = 5_000_000;
        clock.now = ZonedDateTime.of(2026, 12, 23, 17, 0, 0, 0, CookTest.ZONE).toInstant();
        kiosk = new Kiosk();
        values = CookTest.settings();
        values.put("kioskTimers", on);
        forgetSeen();
        begin();
        pass(1_000);
    }

    /** A session of the plugin, with what the last one saved. */
    private static void begin() {
        settles = steady + 400;
        kiosk.session++;
        kiosk.pending = 0;
        kiosk.subscriptions.clear();
        kiosk.systemOverlays.clear();
        kiosk.haUnsubscribe("");
        kiosk.waiting = null;
        Map<String, Object> with = new LinkedHashMap<>(values);
        with.putAll(kiosk.saved);
        screen = new Screen();
        net = new CookTest.Net();
        cook = new Cook(screen, clock, net, settings -> new CookTest.Source());
        cook.start(kiosk, with);
        check();
    }

    private static void end() {
        // The kiosk's own are not saved. They are back as soon as it has told of them. Nor is what happened in the last second.
        for (Timers.Timer timer : cook.timers()) {
            if (timer.foreign) moved(timer.label);
            if (timer.foreign || steady - own.getOrDefault(timer.label, 0L) < 1_100) seen.remove(timer.label);
            // A ring that nobody has stopped for half an hour is not taken up again.
            if (timer.state == Timers.State.RINGING && steady - rang.getOrDefault(timer.label, steady) > 1_600_000) ended(timer.label);
        }
        cook.stop();
        for (Later task : screen.posted.values()) later.remove(task);
        for (Later task : screen.posted.values()) assert false : "Still posted after stop";
    }

    private static void set(String key, Object value) {
        values.put(key, value);
        cook.configure(new LinkedHashMap<>(values));
        check();
    }

    // What must hold at every moment, whatever happens.

    /** Timers that someone ended, by name. Only those may go from the list. */
    private static final Set<String> ended = new HashSet<>();
    /** Timers that someone changed at the kiosk or by voice, and when. Only those may move. */
    private static final Map<String, Long> moved = new HashMap<>();
    /** Timers the kiosk has heard of since the clock was last set. Before that is ever done, it does not matter. */
    private static final Set<String> trusted = new HashSet<>();
    private static boolean clockSet;
    /** Timers that were changed here in their last moment, too late for the kiosk. They can go on here alone. */
    private static final Set<String> alone = new HashSet<>();
    /** Since when a timer that was started at the kiosk goes on here alone. */
    private static final Map<String, Long> own = new HashMap<>();
    /** Since when a timer rings. */
    private static final Map<String, Long> rang = new HashMap<>();
    /** Timers silenced here on purpose. */
    private static final Set<String> hushed = new HashSet<>();
    /** How each timer stood last: when it ends on the steady clock, what a paused one has left, or -1 when it rings. */
    private static final Map<String, long[]> seen = new LinkedHashMap<>();
    /** Two alike cannot be told apart by name, so the test that has them looks for itself. */
    private static boolean unique;
    private static long overdueSince;
    private static long silentSince;
    /** How long it can take until a change by voice is heard of here: longer when there are restarts in between. */
    private static long heardWithin;
    /** Until then what was up while the plugin was off, or while the clock was set, may still be about to ring. */
    private static long settles;
    /** How long both have rung at once, in milliseconds, and since when. */
    private static long bothRang;
    private static long bothSince;

    private static void forgetSeen() {
        ended.clear();
        moved.clear();
        alone.clear();
        own.clear();
        rang.clear();
        hushed.clear();
        trusted.clear();
        clockSet = false;
        seen.clear();
        unique = true;
        overdueSince = -1;
        silentSince = -1;
        settles = 0;
        heardWithin = 60_000;
        bothRang = 0;
        bothSince = -1;
    }

    private static void check() {
        if (cook == null || kiosk == null || screen == null || screen.shutdown) return;
        boolean wanted = false;
        String overdue = null;
        Set<String> here = new HashSet<>();
        Set<String> twice = new HashSet<>();
        for (Timers.Timer timer : cook.timers()) if (!here.add(timer.label)) twice.add(timer.label);
        for (Timers.Timer timer : cook.timers()) {
            long late = timer.state == Timers.State.RUNNING ? clock.millis() - timer.value : 0;
            if (late > Timers.BELL_MS && steady >= settles) overdue = timer.label + " is " + late + " ms late and nothing rings";
            if (timer.state == Timers.State.RINGING && !hushed.contains(timer.label)) wanted = true;
            // Two of one name cannot be told apart here.
            if (twice.contains(timer.label)) moved(timer.label);
            else if (unique) follow(timer);
        }
        assert kiosk.systemOverlays.containsKey(Cook.DOCK) == !here.isEmpty() : "Over other apps the card is there for as long as a timer is, whoever's it is";
        if (unique) {
            for (String label : new ArrayList<>(seen.keySet())) {
                if (here.contains(label)) continue;
                assert ended.contains(label) : label + " is gone though nobody ended it";
                seen.remove(label);
            }
        }
        // One can turn up that is long over, and rings a moment later.
        if (overdue == null) overdueSince = -1;
        else if (overdueSince < 0) overdueSince = steady;
        else assert steady - overdueSince <= 50 : overdue;
        boolean heard = screen.alarm || kiosk.rings();
        if (!wanted || heard) silentSince = -1;
        else if (silentSince < 0) silentSince = steady;
        else assert steady - silentSince <= 400 : "A timer rings that nobody hears";
        // One that rings only here may do so while the kiosk rings another.
        boolean own = false;
        for (Timers.Timer timer : cook.timers()) own |= timer.state == Timers.State.RINGING && !timer.belled && !kiosk.ringing.containsValue(timer.label);
        boolean both = screen.alarm && kiosk.rings() && !own;
        if (both && bothSince < 0) bothSince = steady;
        if (!both && bothSince >= 0) {
            bothRang = Math.max(bothRang, steady - bothSince);
            bothSince = -1;
        }
    }

    private static void follow(Timers.Timer timer) {
        if (timer.state != Timers.State.RINGING) rang.remove(timer.label);
        else rang.putIfAbsent(timer.label, steady);
        if (timer.foreign) own.put(timer.label, Long.MAX_VALUE / 2);
        else if (own.getOrDefault(timer.label, 0L) > steady) own.put(timer.label, steady);
        boolean runs = timer.state == Timers.State.RUNNING;
        boolean rings = timer.state == Timers.State.RINGING;
        long[] now = {timer.state.ordinal(), rings ? 0 : runs ? timer.value - clock.millis() + steady : timer.value};
        long[] was = seen.put(timer.label, now);
        // KS counts on the tablet's clock too. When that is set, KS takes its running timers for over or for just begun, and
        // until Home Assistant tells of them again, a plugin that starts anew knows no better.
        if (was == null && clockSet && !trusted.contains(timer.label)) moved.put(timer.label, Long.MAX_VALUE);
        if (was == null || ended.contains(timer.label) || steady - moved.getOrDefault(timer.label, Long.MIN_VALUE / 2) < heardWithin) return;
        // After a restart one that rang begins again in a moment.
        if (steady < settles && was[0] == Timers.State.RINGING.ordinal()) return;
        // The kiosk counts from when it hears, so with a slow Home Assistant it is off by that much.
        long off = KioskTimers.SAME_MS + 100 + kiosk.slowestEver;
        if (rings) {
            // Paused in its last two seconds, it can be too late.
            assert was[0] != Timers.State.PAUSED.ordinal() || was[1] <= KioskTimers.SOON_MS : timer.label + " rings though it was paused";
            assert was[0] != Timers.State.RUNNING.ordinal() || steady >= was[1] - off : timer.label + " rings " + (was[1] - steady) + " ms early";
        } else {
            assert was[0] == now[0] : timer.label + " went from " + was[0] + " to " + now[0];
            // One that is due here and waits for the kiosk's ring goes by that one again.
            long stood = runs ? Math.max(was[1], steady) : was[1];
            assert Math.abs(stood - now[1]) <= off || Math.abs(was[1] - now[1]) <= off : timer.label + " moved by " + (now[1] - was[1]) + " ms";
        }
    }

    /** Something was done here to these timers, so they stand as they do now. */
    private static void done(String... labels) {
        seen.keySet().removeAll(Arrays.asList(labels));
        hushed.removeAll(Arrays.asList(labels));
        check();
    }

    private static void ended(String label) {
        ended.add(label);
    }

    private static void moved(String label) {
        moved.put(label, steady);
    }

    private static int ringing() {
        int ringing = 0;
        for (Timers.Timer timer : cook.timers()) if (timer.state == Timers.State.RINGING) ringing++;
        return ringing;
    }

    private static Timers.Timer timer(String label) {
        for (Timers.Timer timer : cook.timers()) if (timer.label.equals(label)) return timer;
        return null;
    }

    private static int id(String label) {
        return timer(label).id;
    }

    /** The kiosk's running or paused timer of this name. */
    private static Heard there(String name) {
        for (Heard timer : kiosk.timers.values()) if (timer.name.equals(name)) return timer;
        for (Heard timer : kiosk.shared.values()) if (timer.name.equals(name)) return timer;
        return null;
    }

    private static void start(String label, int seconds) {
        cook.startTimer(label, seconds);
        check();
    }

    private static void cancel(String label) {
        ended(label);
        cook.cancelTimer(id(label));
        check();
    }

    private static void stop() {
        for (Timers.Timer timer : cook.timers()) if (timer.state == Timers.State.RINGING) ended(timer.label);
        cook.stopAlarm();
        check();
    }

    private static void changes(Timers.Timer timer) {
        if (timer.state == Timers.State.RUNNING && timer.value - clock.millis() < KioskTimers.SOON_MS) alone.add(timer.label);
    }

    private static void add(String label, int seconds) {
        changes(timer(label));
        cook.addToTimer(id(label), seconds);
        // Taken to next to nothing before the kiosk had it, it rings here at once.
        if (timer(label).left <= 1) alone.add(label);
        done(label);
    }

    private static void pause(String label) {
        changes(timer(label));
        cook.pauseTimer(id(label));
        done(label);
    }

    private static void resume(String label) {
        cook.resumeTimer(id(label));
        done(label);
    }

    /** A clap, a gesture or a tile in Quick Controls. One that comes at once after the same one is its echo. */
    private static void command(String name) {
        cook.execute(name, Collections.<String>emptyList());
    }

    /** Whether both show this timer, in the same state and with the same time left. */
    private static boolean same(String label) {
        for (Timers.Timer timer : cook.timers()) if (timer.label.equals(label) && same(timer, there(label))) return true;
        return false;
    }

    private static boolean same(Timers.Timer here, Heard there) {
        String label = here.label;
        if (there == null) return here.state == Timers.State.RINGING && here.belled && kiosk.ringing.containsValue(label);
        if (there.finished) return here.state == Timers.State.RINGING && here.belled;
        if (here.state != (there.runs ? Timers.State.RUNNING : Timers.State.PAUSED)) return false;
        long left = here.state == Timers.State.RUNNING ? here.value - clock.millis() : here.value;
        return Math.abs(left - there.left()) <= 1_000;
    }

    private static int triggers() {
        return Collections.frequency(kiosk.triggers, "timerDone");
    }

    private static void asked(String... commands) {
        assert kiosk.asked.equals(Arrays.asList(commands)) : kiosk.asked;
        kiosk.asked.clear();
    }

    /** Both sides as they stand, for when something is not as it should be. */
    private static String where() {
        StringBuilder where = new StringBuilder("After " + (steady - 5_000_000) / 1000.0 + " s\n here:");
        for (Timers.Timer timer : cook.timers()) where.append(' ').append(timer.label).append(' ').append(timer.state).append(' ').append(timer.left).append(timer.foreign ? " foreign" : "").append(timer.belled ? " belled;" : ";");
        where.append(screen.alarm ? " alarm" : " silent").append("\n kiosk:");
        for (Map<String, Heard> all : Arrays.asList(kiosk.timers, kiosk.shared)) for (Heard timer : all.values()) where.append(' ').append(timer.name).append(timer.finished ? " rings" : timer.runs ? " runs " : " paused ").append(timer.remaining()).append(';');
        where.append(" ringing ").append(kiosk.ringing.values()).append("\n Home Assistant ").append(kiosk.homeUp ? "up:" : "away:");
        for (Held timer : kiosk.home.values()) where.append(' ').append(timer.name).append(timer.runs ? " runs " : " paused ").append(timer.left() / 1000.0).append(';');
        return where.append("\n asked ").append(kiosk.asked).toString();
    }

    public static void main(String[] args) {
        try {
            all();
        } catch (AssertionError | RuntimeException failed) {
            System.out.println(where());
            throw failed;
        }
        System.out.println("KioskTimersTest passed");
    }

    private static void all() {
        off();
        oneRing();
        stoppedThere();
        byVoice();
        changes();
        onItsWay();
        names();
        neverComes();
        slowHome();
        turnedOnLater();
        homeAway();
        homeRestarts();
        cancelledThere();
        restarts();
        changedBeforeItIsBack();
        severalRing();
        clap();
        stopWord();
        shared();
        switchedOffAndOn();
        alike();
        clockSet();
        lateForTheKiosk();
        notTaken();
        tooMany();
        firstRead();
        saved();
        crossing();
        together();
        keptTogether();
        ringsOn();
        overBefore();
        faster();
        cancelledAtItsEnd();
        neverHad();
        watched();
        goneWithTheClock();
        anything();
    }

    /** With the setting off, which is how it comes, the kiosk hears of no timer and is asked nothing about its own. */
    private static void off() {
        fresh(false);
        values.remove("kioskTimers");
        cook.configure(new LinkedHashMap<>(values));
        kiosk.create("Tea", 120);
        start("Pasta", 60);
        seconds(30);
        add("Pasta", 60);
        pause("Pasta");
        resume("Pasta");
        assert timer("Tea") == null && !kiosk.subscriptions.contains("timers.state") && kiosk.watchesAsked == 0;
        cook.onEvent("ks.timers.state", kiosk.state());
        cook.onEvent("ks.ha.subscription.kiosk-timers", Collections.<String, Object>singletonMap("type", "ended"));
        assert timer("Tea") == null && cook.timers().size() == 1;
        seconds(91);
        assert screen.alarm && triggers() == 1 : "Rings here, and without waiting for anyone";
        stop();
        asked();
    }

    /** A timer started here is one of the kiosk's too, which rings it. */
    private static void oneRing() {
        fresh(true);
        asked("getTimers");
        start("Pasta", 600);
        assert timer("Pasta").state == Timers.State.RUNNING && timer("Pasta").left == 600 : "It runs from the tap on";
        seconds(1);
        asked("start 600 Pasta");
        assert same("Pasta") && !timer("Pasta").foreign && timer("Pasta").total == 600;
        assert kiosk.watch != null;
        seconds(601);
        Timers.Timer ringing = timer("Pasta");
        assert ringing.state == Timers.State.RINGING && ringing.belled && kiosk.rings() && !screen.alarm : "One alarm, and it is the kiosk's";
        assert triggers() == 1 && Boolean.TRUE.equals(kiosk.entities.get("timer_ringing")) && kiosk.count("stopScreensaver") > 0;
        seconds(60);
        assert !screen.alarm && kiosk.rings() && screen.alarmStarts == 0;
        stop();
        assert cook.timers().isEmpty() && !kiosk.rings();
        seconds(120);
        asked("dismiss Pasta");
        assert triggers() == 1 && kiosk.home.isEmpty() && kiosk.watch == null && kiosk.watchesAsked == 1 && kiosk.refused == 0;
    }

    /** The ring is stopped at the kiosk, and the timer goes here too. */
    private static void stoppedThere() {
        fresh(true);
        start("Pasta", 60);
        seconds(62);
        assert kiosk.rings();
        ended("Pasta");
        kiosk.dismiss();
        pass(200);
        assert cook.timers().isEmpty() && Boolean.FALSE.equals(kiosk.entities.get("timer_ringing"));
        seconds(60);
        asked("getTimers", "start 60 Pasta");
    }

    /** What was started by voice or on the kiosk's own screen is in the list, and can be changed here. */
    private static void byVoice() {
        fresh(true);
        kiosk.create("Tea", 300);
        kiosk.create("", 600);
        kiosk.create("", 95);
        seconds(1);
        Timers.Timer tea = timer("Tea");
        assert tea.foreign && tea.belled && tea.total == 300 && tea.from.isEmpty() && tea.recipe.isEmpty() && tea.step == -1;
        assert timer("10 min") != null && timer("1:35") != null : "One without a name goes by its length";
        kiosk.asked.clear();
        pause("Tea");
        seconds(2);
        assert same("Tea") && !there("Tea").runs;
        resume("Tea");
        add("Tea", 60);
        seconds(4);
        assert same("Tea") && there("Tea").runs && timer("Tea").total == 359 : timer("Tea").total;
        // More is left than it was started with.
        moved("Tea");
        there("Tea").seconds = 900;
        kiosk.changed();
        seconds(1);
        assert timer("Tea").left > 800 && timer("Tea").total >= timer("Tea").left;
        cancel("Tea");
        seconds(1);
        assert there("Tea") == null && kiosk.timers.size() == 2;
        // They do not take the room of the ones started here.
        for (int i = 0; i < Timers.MAX; i++) start("Own " + i, 900 + i);
        assert cook.timers().size() == Timers.MAX + 2;
        start("One more", 100);
        assert timer("One more") == null && screen.model.banner != null;
        cancel("Own 3");
        assert screen.model.banner == null : "Again room for one, whatever the kiosk has";
        seconds(100);
        assert timer("1:35").state == Timers.State.RINGING && !screen.alarm;
        assert triggers() == 1;
        // Another minute for it is a new timer, of the same name.
        cook.addToTimer(id("1:35"), 60);
        done("1:35");
        assert !timer("1:35").foreign && timer("1:35").left == 60;
        seconds(2);
        assert same("1:35") && !kiosk.rings();
    }

    /** What is changed here is changed at the kiosk, once and to the same second. */
    private static void changes() {
        for (boolean roundsUp : new boolean[] {true, false}) {
            fresh(true);
            kiosk.roundsUp = roundsUp;
            start("Pasta", 600);
            seconds(5);
            kiosk.asked.clear();
            pause("Pasta");
            seconds(3);
            assert same("Pasta") && !there("Pasta").runs;
            asked("pause Pasta");
            seconds(60);
            resume("Pasta");
            seconds(3);
            assert same("Pasta") && there("Pasta").runs;
            asked("resume Pasta");
            // A held plus is one change.
            for (int i = 0; i < 12; i++) {
                add("Pasta", 60);
                pass(180);
            }
            seconds(3);
            assert kiosk.asked.size() == 1 && same("Pasta") : kiosk.asked;
            kiosk.asked.clear();
            assert timer("Pasta").left > 1290 && timer("Pasta").left < 1320 && timer("Pasta").total == 600 : timer("Pasta").left;
            // Two changes at once are sent one after the other.
            add("Pasta", -120);
            pause("Pasta");
            seconds(4);
            assert same("Pasta") && kiosk.asked.size() == 2 && kiosk.asked.get(0).equals("pause Pasta") : kiosk.asked;
            kiosk.asked.clear();
            // Of there and back again the kiosk hears nothing.
            resume("Pasta");
            pass(200);
            pause("Pasta");
            seconds(3);
            assert same("Pasta");
            asked();
            // And changed there, it changes here.
            moved("Pasta");
            kiosk.resume(kiosk.byName("Pasta"));
            seconds(1);
            assert same("Pasta") && timer("Pasta").state == Timers.State.RUNNING;
            moved("Pasta");
            kiosk.add(kiosk.byName("Pasta"), 300);
            seconds(1);
            assert same("Pasta") && timer("Pasta").left > 1450;
            asked();
            // Taken to nothing it rings, there.
            for (int i = 0; i < 30; i++) add("Pasta", -60);
            seconds(6);
            assert timer("Pasta").state == Timers.State.RINGING && kiosk.rings() && !screen.alarm;
            stop();
            seconds(100);
            assert !kiosk.rings() && kiosk.home.isEmpty() && kiosk.timers.isEmpty();
        }
    }

    /** It takes a moment until the kiosk has the timer, and much can be done in it. */
    private static void onItsWay() {
        fresh(true);
        kiosk.fastest = 400;
        kiosk.slowest = 500;
        start("Pasta", 600);
        pass(300);
        cancel("Pasta");
        seconds(5);
        assert kiosk.home.isEmpty() && kiosk.timers.isEmpty() && cook.timers().isEmpty() : "Cancelled before the kiosk had it";
        start("Rice", 600);
        pass(300);
        pause("Rice");
        seconds(5);
        assert same("Rice") && !there("Rice").runs;
        start("Eggs", 600);
        pass(300);
        add("Eggs", 180);
        seconds(5);
        assert same("Eggs") && timer("Eggs").left > 770;
        // Stopped and started again under the same name and length: the first one goes, whichever of the two comes first.
        cancel("Eggs");
        seconds(5);
        kiosk.asked.clear();
        ended.clear();
        start("Eggs", 60);
        pass(100);
        cancel("Eggs");
        ended.clear();
        start("Eggs", 60);
        seconds(5);
        assert kiosk.home.size() == 2 && same("Eggs") : kiosk.home.size();
        assert kiosk.asked.size() == 3 : kiosk.asked;
        // The first was lost on the way. The one that comes is the one that is wanted.
        fresh(true);
        kiosk.goes(false);
        start("Eggs", 60);
        pass(100);
        cancel("Eggs");
        ended.clear();
        kiosk.comes(1_000);
        start("Eggs", 60);
        seconds(3);
        assert kiosk.home.size() == 1 && same("Eggs");
    }

    /** The kiosk takes forty characters for a name, and none for one that is not told. */
    private static void names() {
        String forty = "Korak 12 · 1 ura in 30 minut pri 180 °C.";
        assert forty.length() == 40;
        assert KioskTimers.name(forty).equals(forty) && KioskTimers.name(forty + " Nato še malo").equals(forty) && KioskTimers.name("  Tea ").equals("Tea");
        assert KioskTimers.name(forty.substring(0, 39) + "\uD83C\uDF5D").equals(forty.substring(0, 39)) : "No half of a sign";
        assert KioskTimers.name(forty.substring(0, 38) + "\uD83C\uDF5D!").equals(forty.substring(0, 38) + "\uD83C\uDF5D");
        assert KioskTimers.name(forty.substring(0, 39) + " x").length() == 39 : "KS trims a name, and what comes back must be the same";
        fresh(true);
        String label = forty + " Nato še malo";
        start(label, 5400);
        seconds(3);
        assert kiosk.home.size() == 1 && kiosk.timers.size() == 1 && cook.timers().size() == 1 && timer(label).belled : "The same timer, though its name is shorter there";
        fresh(true);
        kiosk.names = false;
        start("Pasta", 600);
        seconds(1);
        assert cook.timers().size() == 1 && timer("Pasta").belled : "Told without its name";
        fresh(true);
        start("Tea", 86_400);
        seconds(3);
        asked("getTimers");
        assert timer("Tea") != null && kiosk.home.isEmpty() : "Longer than KS takes";
    }

    /** A kiosk that cannot start one says so, and the timer runs and rings here. */
    private static void neverComes() {
        fresh(true);
        kiosk.satellite = false;
        start("Pasta", 60);
        seconds(61);
        assert screen.alarm && !kiosk.rings() && triggers() == 1 && kiosk.asked.contains("start 60 Pasta");
        stop();
        kiosk.asked.clear();
        kiosk.timersOn(false);
        seconds(1);
        start("Pasta", 60);
        seconds(59);
        ended.clear();
        assert !screen.alarm;
        seconds(2);
        assert screen.alarm && triggers() == 2;
        asked("getTimers");
        // KS is asked whether it can by now, and has no time to answer. That says nothing about the timers it has.
        fresh(true);
        kiosk.create("Tea", 600);
        seconds(1);
        kiosk.satellite = false;
        kiosk.changed();
        seconds(1);
        kiosk.mute = true;
        start("Pasta", 60);
        seconds(3);
        assert timer("Tea").belled && timer("Pasta").state == Timers.State.RUNNING;
        // Refused for sure, it is not waited for: one of the same name by voice is another.
        fresh(true);
        kiosk.satellite = false;
        start("Pasta", 600);
        seconds(1);
        kiosk.satellite = true;
        unique = false;
        kiosk.create("Pasta", 600);
        seconds(1);
        assert cook.timers().size() == 2;
        // Nor is one that KS did not even take.
        fresh(true);
        kiosk.pending = 8;
        start("Rice", 600);
        kiosk.pending = 0;
        assert kiosk.refused == 1;
        seconds(1);
        unique = false;
        kiosk.create("Rice", 600);
        seconds(1);
        assert cook.timers().size() == 2;
        // Lost on the way it is waited for, and after a minute no more.
        fresh(true);
        kiosk.goes(false);
        start("Eggs", 600);
        seconds(61);
        kiosk.comes(1_000);
        unique = false;
        kiosk.create("Eggs", 600);
        seconds(1);
        assert cook.timers().size() == 2;
    }

    /** Home Assistant answers after KS has given up, and starts it nevertheless. */
    private static void slowHome() {
        fresh(true);
        kiosk.fastest = 11_000;
        kiosk.slowest = 11_000;
        start("Pasta", 600);
        seconds(24);
        kiosk.fastest = 50;
        kiosk.slowest = 100;
        seconds(20);
        assert kiosk.home.size() == 1 && cook.timers().size() == 1 && same("Pasta") : "The same timer, and at the time of the tap";
        assert timer("Pasta").left >= 554 && timer("Pasta").left <= 557 : timer("Pasta").left;
        // One that does not come within a minute is not waited for.
        kiosk.goes(false);
        start("Rice", 600);
        seconds(70);
        kiosk.comes(1_000);
        unique = false;
        kiosk.create("Rice", 600);
        seconds(3);
        int rice = 0;
        for (Timers.Timer timer : cook.timers()) if (timer.label.equals("Rice")) rice++;
        assert rice == 2;
    }

    /** KS does not tell when Voice Satellite is turned on, so with the next timer it is asked. */
    private static void turnedOnLater() {
        fresh(false);
        kiosk.satellite = false;
        set("kioskTimers", true);
        seconds(1);
        kiosk.satellite = true;
        kiosk.asked.clear();
        start("Pasta", 60);
        seconds(2);
        asked("getTimers", "start 60 Pasta");
        assert same("Pasta");
        start("Rice", 90);
        seconds(2);
        asked("start 90 Rice");
        assert same("Rice");
    }

    /** Home Assistant is away when the time is up. It rings here, and once the kiosk comes to it there. */
    private static void homeAway() {
        fresh(true);
        start("Pasta", 60);
        seconds(10);
        kiosk.goes(false);
        seconds(54);
        assert timer("Pasta").state == Timers.State.RUNNING && timer("Pasta").left == 0 && !screen.alarm : "The kiosk may only be slow";
        seconds(2);
        assert screen.alarm && triggers() == 1 && !kiosk.rings();
        seconds(30);
        kiosk.comes(5_000);
        seconds(1);
        assert kiosk.rings() && !screen.alarm && timer("Pasta").belled && triggers() == 1 : "One alarm and one end, whoever rings";
        stop();
        seconds(60);
        assert !kiosk.rings() && cook.timers().isEmpty();
        // Stopped here before that, the kiosk does not begin.
        start("Rice", 60);
        seconds(10);
        kiosk.goes(false);
        seconds(60);
        assert screen.alarm;
        stop();
        seconds(20);
        kiosk.comes(5_000);
        seconds(1);
        assert !kiosk.rings() && !screen.alarm && cook.timers().isEmpty();
        // Changed here meanwhile, it is changed there later. Until then it would be lost, and the kiosk first sees what is new.
        start("Eggs", 600);
        start("Soup", 700);
        seconds(2);
        kiosk.goes(false);
        seconds(1);
        kiosk.asked.clear();
        add("Eggs", 60);
        seconds(5);
        cancel("Soup");
        seconds(55);
        assert !kiosk.asked.isEmpty() && !kiosk.asked.contains("set 658 Eggs") && kiosk.asked.get(0).equals("cancel Soup") : kiosk.asked;
        for (String each : kiosk.asked) assert each.equals("cancel Soup") : kiosk.asked;
        kiosk.asked.clear();
        kiosk.comes(5_000);
        seconds(7);
        assert !kiosk.asked.toString().contains("Eggs") : kiosk.asked;
        seconds(5);
        assert same("Eggs") && timer("Eggs").left > 580;
        seconds(60);
        assert kiosk.home.size() == 1;
        // Cancelled here meanwhile, it goes there soon after that is possible.
        kiosk.goes(false);
        seconds(1);
        cancel("Eggs");
        seconds(300);
        assert kiosk.home.size() == 1;
        kiosk.comes(5_000);
        seconds(61);
        assert kiosk.home.isEmpty() && !kiosk.rings();
        // Whatever the kiosk makes of its timers while it cannot ask, here they go on.
        start("Milk", 600);
        seconds(2);
        kiosk.goes(false);
        seconds(1);
        kiosk.timers.clear();
        kiosk.changed();
        seconds(1);
        assert timer("Milk").state == Timers.State.RUNNING && !timer("Milk").belled;
    }

    /** Home Assistant forgets its timers in a restart, and the kiosk drops them minutes later. Here they go on. */
    private static void homeRestarts() {
        for (int meanwhile : new int[] {5, 300, 530}) {
            fresh(true);
            start("Pasta", 1200);
            start("Rice", 100);
            pause("Rice");
            kiosk.create("Tea", 900);
            seconds(700);
            kiosk.goes(true);
            seconds(40);
            kiosk.comes(meanwhile * 1000L);
            seconds(meanwhile + 2);
            assert kiosk.timers.isEmpty() || meanwhile > 200;
            for (String each : Arrays.asList("Pasta", "Tea", "Rice")) assert timer(each) != null : each;
            assert timer("Rice").state == Timers.State.PAUSED : timer("Rice").state;
            // Its time was up before the kiosk had looked, so it rang here, and then late there too.
            assert timer("Tea").state == (meanwhile > 200 ? Timers.State.RINGING : Timers.State.RUNNING) && timer("Tea").foreign == meanwhile > 200;
            seconds(600);
            assert timer("Tea").state == Timers.State.RINGING && timer("Pasta").state == Timers.State.RINGING && (screen.alarm || kiosk.rings());
            stop();
            seconds(100);
            assert !screen.alarm && !kiosk.rings() && cook.timers().size() == 1;
        }
        // It restarted while the plugin was off. The kiosk still has the timer for a while, and then drops it.
        fresh(true);
        start("Soup", 1200);
        seconds(10);
        end();
        kiosk.goes(true);
        seconds(20);
        kiosk.comes(60_000);
        begin();
        seconds(5);
        assert timer("Soup").belled;
        seconds(60);
        assert kiosk.timers.isEmpty() && timer("Soup").state == Timers.State.RUNNING && !timer("Soup").belled;
        // It restarts before the kiosk was told to say so.
        fresh(true);
        start("Pasta", 600);
        while (!timer("Pasta").belled) pass(1);
        kiosk.goes(true);
        seconds(2);
        kiosk.comes(1_000);
        seconds(5);
        assert kiosk.timers.isEmpty() && timer("Pasta").state == Timers.State.RUNNING && !timer("Pasta").belled;
        // It forgets them without going away. The kiosk finds out with the next change, and drops the timer.
        fresh(true);
        start("Rice", 120);
        seconds(5);
        kiosk.forgets();
        add("Rice", 60);
        seconds(5);
        assert kiosk.timers.isEmpty() && timer("Rice").state == Timers.State.RUNNING && !timer("Rice").belled;
        seconds(171);
        assert screen.alarm && triggers() == 1;
    }

    /** Someone cancels it at the kiosk or by voice, and it goes here too. */
    private static void cancelledThere() {
        fresh(true);
        start("Pasta", 600);
        kiosk.create("Tea", 600);
        seconds(20);
        ended("Pasta");
        kiosk.cancel(kiosk.byName("Pasta"));
        ended("Tea");
        kiosk.cancel(kiosk.byName("Tea"));
        seconds(1);
        assert cook.timers().isEmpty() && kiosk.watch == null : "Nothing is left that Home Assistant could forget";
        // Long after Home Assistant was away, it counts again.
        start("Rice", 3600);
        seconds(20);
        kiosk.goes(false);
        seconds(5);
        kiosk.comes(1_000);
        seconds(11 * 60);
        ended("Rice");
        kiosk.cancel(kiosk.byName("Rice"));
        seconds(1);
        assert cook.timers().isEmpty();
        // Sooner than that, for one that Home Assistant has told of since.
        start("Soup", 3600);
        seconds(20);
        kiosk.goes(false);
        seconds(5);
        kiosk.comes(1_000);
        seconds(20);
        moved("Soup");
        kiosk.add(kiosk.byName("Soup"), 60);
        seconds(1);
        assert same("Soup");
        ended("Soup");
        kiosk.cancel(kiosk.byName("Soup"));
        seconds(1);
        assert cook.timers().isEmpty();
        // KS ends the watch, and it is asked for again a little later.
        start("Eggs", 3600);
        seconds(20);
        int before = kiosk.watchesAsked;
        kiosk.endWatch();
        seconds(20);
        assert kiosk.watchesAsked == before && kiosk.watch == null;
        seconds(15);
        assert kiosk.watchesAsked == before + 1 && kiosk.watch != null;
        // Nobody saw what went on meanwhile, so for a while one that goes may have been lost.
        start("Milk", 3600);
        seconds(11 * 60);
        ended("Milk");
        kiosk.cancel(kiosk.byName("Milk"));
        seconds(1);
        assert timer("Milk") == null;
        ended("Eggs");
        kiosk.cancel(kiosk.byName("Eggs"));
        seconds(1);
        assert cook.timers().isEmpty();
    }

    /** After a restart the timer from here and the kiosk's are one again, whichever comes first. */
    private static void restarts() {
        // Only the plugin starts anew. The kiosk has its timers at hand.
        fresh(true);
        start("Pasta", 600);
        kiosk.create("Tea", 700);
        seconds(5);
        pause("Pasta");
        seconds(5);
        end();
        seconds(3);
        begin();
        seconds(3);
        assert cook.timers().size() == 2 && same("Pasta") && same("Tea") && timer("Tea").foreign && !timer("Pasta").foreign && timer("Pasta").total == 600;
        // KS says which kiosk this is only after it told its timers.
        resume("Pasta");
        seconds(5);
        end();
        kiosk.deviceFailures = 1;
        seen.clear();
        begin();
        assert cook.timers().isEmpty();
        seconds(3);
        assert cook.timers().size() == 2 && timer("Pasta").foreign : "Not known yet to be from here";
        int[] standIn = {id("Pasta")};
        seconds(60);
        assert cook.timers().size() == 2 && !timer("Pasta").foreign && timer("Pasta").total == 600 && same("Pasta") && id("Pasta") != standIn[0];
        // The whole kiosk starts anew, and has its timers only once Home Assistant has told it.
        end();
        kiosk.stops();
        seconds(20);
        begin();
        seconds(10);
        assert cook.timers().size() == 1 && !timer("Pasta").belled;
        kiosk.comes(1_000);
        seconds(3);
        assert cook.timers().size() == 2 && same("Pasta") && timer("Pasta").belled && same("Tea");
        add("Pasta", 60);
        seconds(3);
        assert same("Pasta");
        // Their time was up while the kiosk was off. The one from here rings here at once, and both there once Home Assistant tells.
        end();
        kiosk.stops();
        seconds(900);
        begin();
        seconds(1);
        assert timer("Pasta").state == Timers.State.RINGING && screen.alarm && cook.timers().size() == 1 && triggers() == 1;
        kiosk.comes(1_000);
        seconds(1);
        assert timer("Pasta").belled && !timer("Pasta").foreign && timer("Tea").state == Timers.State.RINGING && kiosk.rings() && !screen.alarm && cook.timers().size() == 2;
        assert triggers() == 2;
        // A ring that goes on over a restart of the plugin alone.
        fresh(true);
        start("Pasta", 60);
        seconds(65);
        assert kiosk.rings();
        end();
        begin();
        seconds(2);
        assert kiosk.rings() && !screen.alarm && cook.timers().size() == 1 && timer("Pasta").belled && !timer("Pasta").foreign;
        stop();
        seconds(1);
        assert !kiosk.rings() && cook.timers().isEmpty();
    }

    /** After a restart someone is faster than the kiosk. What was done here counts. */
    private static void changedBeforeItIsBack() {
        fresh(true);
        start("Pasta", 600);
        start("Rice", 700);
        start("Eggs", 800);
        seconds(5);
        end();
        kiosk.stops();
        begin();
        seconds(5);
        add("Pasta", 300);
        cancel("Rice");
        pause("Eggs");
        seconds(5);
        assert cook.timers().size() == 2;
        kiosk.comes(1_000);
        seconds(11);
        assert cook.timers().size() == 2 && same("Pasta") && timer("Pasta").left > 870 && same("Eggs") && !there("Eggs").runs;
        assert there("Rice") == null && kiosk.byName("Rice") == null;
        // Only one was changed here, and the other by voice.
        fresh(true);
        start("Pasta", 600);
        start("Rice", 600);
        seconds(5);
        end();
        kiosk.stops();
        kiosk.add(kiosk.byName("Rice"), 200);
        begin();
        seconds(5);
        add("Pasta", 300);
        seconds(2);
        // Another restart, and the kiosk has none of them back yet.
        end();
        begin();
        seconds(2);
        moved("Rice");
        kiosk.comes(1_000);
        seconds(11);
        assert cook.timers().size() == 2 && !timer("Pasta").foreign && !timer("Rice").foreign;
        assert same("Pasta") && timer("Pasta").left > 860 && same("Rice") && timer("Rice").left > 760;
    }

    /** With one ring the kiosk stops them all. The ones that were not meant ring on here. */
    private static void severalRing() {
        fresh(true);
        start("Pasta", 60);
        start("Rice", 62);
        kiosk.create("Tea", 61);
        start("Stock", 3600);
        seconds(66);
        assert kiosk.ringing.size() == 3 && !screen.alarm && triggers() == 3;
        Map<String, Object> before = kiosk.state();
        cancel("Rice");
        pass(1);
        assert !kiosk.rings() && screen.alarm && cook.timers().size() == 3 && triggers() == 3 : "No new end, only another bell";
        // What was on its way from KS before that still has them ringing there.
        cook.onEvent("ks.timers.state", before);
        assert screen.alarm && cook.timers().size() == 3 && triggers() == 3;
        seconds(1);
        assert same("Stock") && timer("Stock").belled && kiosk.home.size() == 1 : "One that runs has nothing to do with it";
        cancel("Stock");
        seconds(30);
        assert cook.timers().size() == 2 && screen.alarm;
        // One more minute for one of them, as a link in a card can ask for.
        cook.addToTimer(id("Pasta"), 60);
        done("Pasta");
        seconds(3);
        assert same("Pasta") && screen.alarm && timer("Tea").state == Timers.State.RINGING;
        stop();
        assert !screen.alarm;
        // And for all that ring, the first dismiss goes for them all.
        kiosk.create("Milk", 56);
        seconds(62);
        assert kiosk.ringing.size() == 2 && !screen.alarm;
        command("addMinute");
        done("Pasta", "Milk");
        seconds(3);
        assert same("Pasta") && same("Milk") && !kiosk.rings() && !screen.alarm && !timer("Milk").foreign;
        assert kiosk.refused == 0;
    }

    /** A clap silences the kiosk too. What ended stays on show, and the next clap takes it away. */
    private static void clap() {
        fresh(true);
        start("Pasta", 60);
        seconds(65);
        hushed.add("Pasta");
        command("nextStep");
        pass(1);
        assert !kiosk.rings() && !screen.alarm && timer("Pasta").state == Timers.State.RINGING;
        seconds(10);
        assert !screen.alarm && timer("Pasta") != null;
        // Another that ends is heard.
        start("Rice", 60);
        seconds(65);
        assert kiosk.rings() && !screen.alarm;
        hushed.add("Rice");
        command("nextStep");
        seconds(3);
        assert !kiosk.rings() && !screen.alarm && cook.timers().size() == 2;
        ended("Pasta");
        ended("Rice");
        command("nextStep");
        pass(1);
        assert cook.timers().isEmpty();
    }

    /** The stop word: KS stops its own by itself, and here it silences the others. */
    private static void stopWord() {
        for (boolean kioskFirst : new boolean[] {true, false}) {
            fresh(true);
            start("Pasta", 60);
            start("Long", 60);
            kiosk.cancel(kiosk.home.isEmpty() ? kiosk.create("x", 5) : kiosk.byName("Long"));
            seconds(65);
            assert timer("Pasta").belled && kiosk.rings();
            ended("Pasta");
            ended("Long");
            kiosk.asked.clear();
            if (kioskFirst) {
                kiosk.dismiss();
                pass(150);
            }
            cook.onEvent("ks.stopword.detected", new HashMap<String, Object>());
            if (!kioskFirst) kiosk.dismiss();
            pass(200);
            assert timer("Pasta") == null && !kiosk.rings();
            asked();
        }
        // One that rings here is silenced, and stays on show.
        fresh(true);
        kiosk.satellite = false;
        start("Pasta", 60);
        seconds(65);
        assert screen.alarm;
        hushed.add("Pasta");
        cook.onEvent("ks.stopword.detected", new HashMap<String, Object>());
        assert !screen.alarm && timer("Pasta").state == Timers.State.RINGING;
    }

    /** Another kiosk's timers, which it shares. They say whose they are, and it has the last word. */
    private static void shared() {
        fresh(true);
        Heard laundry = kiosk.share("Laundry", 600);
        seconds(1);
        assert timer("Laundry").foreign && timer("Laundry").from.equals("Bedroom") && timer("Laundry").shown().equals("Bedroom · Laundry") && same("Laundry");
        assert kiosk.watchesAsked == 0 : "Home Assistant holds none of this kiosk's";
        kiosk.asked.clear();
        add("Laundry", 60);
        pause("Laundry");
        seconds(5);
        assert same("Laundry") && !laundry.runs;
        resume("Laundry");
        seconds(5);
        assert same("Laundry") && laundry.runs;
        // It does not do as asked, so what it says goes.
        kiosk.deaf = true;
        long there = laundry.left();
        cook.addToTimer(id("Laundry"), 300);
        done("Laundry");
        seconds(80);
        assert timer("Laundry").left > 720 : "As it was set here, for as long as the other kiosk may only be slow";
        moved("Laundry");
        seconds(20);
        assert same("Laundry") && Math.abs(laundry.left() - there + 100_000) < 1_000 && kiosk.shared.size() == 1;
        kiosk.deaf = false;
        // Started here with the same name and length, there are two.
        unique = false;
        kiosk.share("Tea", 300);
        start("Tea", 300);
        seconds(1);
        assert cook.timers().size() == 3 && kiosk.home.size() == 1;
        cancel("Tea");
        seconds(2);
        cancel("Tea");
        seconds(2);
        unique = true;
        seen.clear();
        assert cook.timers().size() == 1 && kiosk.home.isEmpty() && kiosk.shared.size() == 1;
        // Its end rings here too, and stopped here it is stopped there.
        laundry.finished = true;
        moved("Laundry");
        kiosk.changed();
        pass(200);
        assert timer("Laundry").state == Timers.State.RINGING && timer("Laundry").belled && !screen.alarm;
        stop();
        seconds(1);
        assert !kiosk.rings() && kiosk.shared.isEmpty() && cook.timers().isEmpty();
        // One's own and another kiosk's ring together. With the one the other does not stop, neither there nor here.
        Heard wash = kiosk.share("Wash", 600);
        start("Rice", 60);
        seconds(62);
        wash.finished = true;
        moved("Wash");
        kiosk.changed();
        pass(200);
        assert ringing() == 2 && kiosk.rings() && !screen.alarm;
        cancel("Rice");
        pass(300);
        assert timer("Wash").state == Timers.State.RINGING && timer("Wash").belled && kiosk.rings() && !screen.alarm;
        ended("Wash");
        kiosk.shared.remove(wash.id);
        kiosk.changed();
        pass(200);
        assert cook.timers().isEmpty() && !screen.alarm : "Stopped where it runs";
        // Gone there, gone here, and nothing rings for it.
        Heard oven = kiosk.share("Oven", 600);
        seconds(1);
        ended("Oven");
        kiosk.shared.remove(oven.id);
        kiosk.changed();
        pass(200);
        assert cook.timers().isEmpty();
    }

    /** Turned off, what was started here stays, the kiosk loses it, and the kiosk keeps its own to itself. */
    private static void switchedOffAndOn() {
        fresh(true);
        start("Pasta", 600);
        start("Rice", 60);
        kiosk.create("Tea", 700);
        seconds(5);
        ended("Tea");
        set("kioskTimers", false);
        assert cook.timers().size() == 2 && timer("Tea") == null && !kiosk.subscriptions.contains("timers.state") && kiosk.watch == null;
        seconds(2);
        assert kiosk.timers.size() == 1 && there("Tea") != null;
        kiosk.asked.clear();
        seconds(55);
        assert screen.alarm && !kiosk.rings() && triggers() == 1;
        stop();
        asked();
        // Turned on again: the kiosk's own are back, and what runs here goes on here.
        ended.clear();
        set("kioskTimers", true);
        seconds(1);
        asked("getTimers");
        assert timer("Tea") != null && !timer("Pasta").belled && kiosk.home.size() == 1;
        // Another setting changes nothing about it.
        set("textSize", "Small");
        seconds(1);
        asked();
        // While both ring.
        kiosk.create("Milk", 30);
        seconds(32);
        assert kiosk.rings() && timer("Milk").state == Timers.State.RINGING;
        ended("Milk");
        ended("Tea");
        set("kioskTimers", false);
        assert !screen.alarm && timer("Milk") == null && kiosk.rings() : "The kiosk's own is the kiosk's to ring";
        // Off and on a few times in a row: KS is asked every time.
        kiosk.dismiss();
        for (int i = 0; i < KioskTimers.READS + 2; i++) {
            ended.clear();
            set("kioskTimers", true);
            pass(100);
            assert timer("Tea") != null;
            ended("Tea");
            set("kioskTimers", false);
            pass(100);
            assert timer("Tea") == null;
        }
        // What KS was asked the time before says nothing any more, however late it answers.
        fresh(true);
        kiosk.create("Tea", 600);
        seconds(2);
        ended("Tea");
        set("kioskTimers", false);
        kiosk.tells = 4_000;
        set("kioskTimers", true);
        seconds(1);
        set("kioskTimers", false);
        kiosk.pause(kiosk.byName("Tea"));
        seconds(1);
        ended.clear();
        set("kioskTimers", true);
        seconds(3);
        assert timer("Tea") == null : "Not from the first answer, in which it still ran";
        seconds(5);
        assert same("Tea") && timer("Tea").state == Timers.State.PAUSED;
        // Turned off in the very moment KS is to be asked again.
        fresh(false);
        kiosk.mute = true;
        set("kioskTimers", true);
        seconds(1);
        asked("getTimers");
        steady += KioskTimers.READ_AGAIN_MS;
        clock.now = clock.now.plusMillis(KioskTimers.READ_AGAIN_MS);
        set("kioskTimers", false);
        asked();
        // The kiosk's timers are turned off there, and on again. Here they go on, and then they are one again.
        fresh(true);
        start("Pasta", 600);
        seconds(5);
        kiosk.timersOn(false);
        seconds(2);
        assert timer("Pasta").state == Timers.State.RUNNING && !timer("Pasta").belled;
        kiosk.timersOn(true);
        kiosk.compare();
        seconds(2);
        assert cook.timers().size() == 1 && same("Pasta") && !timer("Pasta").foreign;
    }

    /** Two of the same name and length are two, and each has its own at the kiosk. */
    private static void alike() {
        fresh(true);
        unique = false;
        start("Tray", 600);
        start("Tray", 600);
        seconds(2);
        assert cook.timers().size() == 2 && kiosk.home.size() == 2;
        for (Timers.Timer timer : cook.timers()) assert timer.belled && !timer.foreign;
        int first = Math.min(cook.timers().get(0).id, cook.timers().get(1).id);
        cook.pauseTimer(first);
        seconds(3);
        int paused = 0;
        for (Heard each : kiosk.timers.values()) if (!each.runs) paused++;
        assert paused == 1;
        cook.cancelTimer(first);
        seconds(2);
        assert kiosk.home.size() == 1 && kiosk.home.values().iterator().next().runs && cook.timers().size() == 1 && cook.timers().get(0).state == Timers.State.RUNNING;
        // On an older Home Assistant the two cannot be told apart, and a change misses. The one here is right.
        kiosk.deaf = true;
        int left = cook.timers().get(0).id;
        cook.addToTimer(left, 600);
        seconds(95);
        assert cook.timers().size() == 1 && !cook.timers().get(0).belled && cook.timers().get(0).left > 1070;
        long before = cook.timers().get(0).value;
        kiosk.deaf = false;
        seconds(70);
        assert kiosk.home.isEmpty() && kiosk.timers.isEmpty() && cook.timers().size() == 1 && cook.timers().get(0).value == before : "It is cancelled there as soon as that works again";
    }

    /** Someone sets the tablet's clock. No timer moves, here or there. */
    private static void clockSet() {
        for (int hours : new int[] {2, -2}) {
            fresh(true);
            start("Pasta", 600);
            seconds(30);
            kiosk.create("Tea", 300);
            seconds(30);
            clock.now = clock.now.plusSeconds(hours * 3600L);
            seconds(1);
            assert timer("Pasta").left >= 536 && timer("Pasta").left <= 540 : timer("Pasta").left;
            kiosk.create("Rice", 300);
            seconds(1);
            assert Math.abs(timer("Pasta").left - 537) <= 2 && Math.abs(timer("Tea").left - 268) <= 2 && Math.abs(timer("Rice").left - 299) <= 2 : "The kiosk still tells the old end of the ones that did not change";
            add("Pasta", 60);
            seconds(30);
            assert Math.abs(kiosk.byName("Pasta").left() - (timer("Pasta").value - clock.millis())) < 2_600 : "It takes the kiosk two goes to get it right";
            seconds(300);
            assert timer("Tea").state == Timers.State.RINGING && kiosk.rings();
            // Told before the clock was set, and heard after.
            fresh(true);
            slow(50);
            start("Eggs", 600);
            seconds(2);
            kiosk.create("Milk", 300);
            pass(60);
            clock.now = clock.now.plusSeconds(hours * 3600L);
            seconds(1);
            assert Math.abs(timer("Milk").left - 299) <= 1 && Math.abs(timer("Eggs").left - 597) <= 1 : timer("Milk").left;
            // What waits here goes by a clock that nobody sets, and so does what the kiosk is told.
            seconds(20);
            kiosk.asked.clear();
            add("Eggs", 60);
            clock.now = clock.now.plusSeconds(-hours * 3600L);
            pass(KioskTimers.QUIET_MS);
            asked("set 637 Eggs");
            pass(900);
            // Cancelled there as the clock is set, it is not taken for one whose time was just up.
            ended("Milk");
            kiosk.timers.remove(there("Milk").id);
            clock.now = clock.now.plusSeconds(hours * 3600L);
            cook.onEvent("ks.timers.state", kiosk.state());
            assert timer("Milk") == null && timer("Eggs").state == Timers.State.RUNNING;
        }
        // Back in time with a restart, KS still tells the old end, but not that more is left than there ever was.
        fresh(true);
        kiosk.create("Tea", 300);
        seconds(60);
        end();
        clock.now = clock.now.plusSeconds(-3600);
        begin();
        seconds(2);
        assert timer("Tea").left <= 300 : timer("Tea").left;
        // Heard only after a while, as when the tablet is busy.
        fresh(true);
        kiosk.subscriptions.remove("timers.state");
        kiosk.create("Rice", 300);
        pass(500);
        Map<String, Object> then = kiosk.state();
        seconds(4);
        cook.onEvent("ks.timers.state", then);
        assert timer("Rice").left >= 295 && timer("Rice").left <= 296 : timer("Rice").left;
    }

    /** The kiosk rings before it has heard that the timer was given more time. It gets that time. */
    private static void lateForTheKiosk() {
        fresh(true);
        start("Pasta", 60);
        seconds(5);
        kiosk.fastest = 1_500;
        kiosk.slowest = 1_500;
        seconds(54);
        add("Pasta", 60);
        seconds(4);
        assert timer("Pasta").state == Timers.State.RUNNING && timer("Pasta").left > 50 && !kiosk.rings() && !screen.alarm && triggers() == 0;
        seconds(10);
        assert same("Pasta") && kiosk.home.size() == 1;
        // The same with another that ends in that moment. It must not fall silent when the first is taken away there.
        for (boolean paused : new boolean[] {false, true}) {
            fresh(true);
            start("Rice", 60);
            start("Pasta", 60);
            start("Eggs", 60);
            seconds(5);
            kiosk.fastest = 3_000;
            kiosk.slowest = 3_000;
            seconds(52);
            if (paused) pause("Pasta");
            else add("Pasta", 60);
            seconds(8);
            assert timer("Rice").state == Timers.State.RINGING && timer("Eggs").state == Timers.State.RINGING && triggers() == 1 : "Two that end at once are one end";
            assert timer("Pasta").state == (paused ? Timers.State.PAUSED : Timers.State.RUNNING) && !kiosk.rings() && screen.alarm;
            seconds(20);
            assert (paused || same("Pasta")) && kiosk.home.size() <= 1 && cook.timers().size() == 3;
        }
        // Cancelled too late for Home Assistant, it begins to ring there with another. That one is still to be heard.
        fresh(true);
        start("Rice", 60);
        start("Pasta", 60);
        seconds(5);
        slow(3_000);
        pass(52_400);
        cancel("Pasta");
        seconds(6);
        assert timer("Pasta") == null && timer("Rice").state == Timers.State.RINGING && screen.alarm && !kiosk.rings() && triggers() == 1;
        seconds(20);
        assert timer("Rice").state == Timers.State.RINGING && screen.alarm;
    }

    /** The kiosk never does as asked. After a few tries the one here goes on by itself, as it is. */
    private static void notTaken() {
        fresh(true);
        start("Pasta", 600);
        seconds(2);
        kiosk.deaf = true;
        kiosk.asked.clear();
        pause("Pasta");
        seconds(40);
        assert timer("Pasta").state == Timers.State.PAUSED && !timer("Pasta").belled;
        assert kiosk.asked.equals(Arrays.asList("pause Pasta", "pause Pasta", "pause Pasta", "cancel Pasta", "cancel Pasta")) : kiosk.asked;
        assert Snapshot.decode((String) kiosk.saved.get("resumeState")).timers.get(0).bell.isEmpty() : "Nothing is to be found again after a restart";
        // It tries to be rid of the kiosk's, less and less often, and not to the end of days once it is gone.
        seconds(600);
        assert kiosk.asked.size() < 18 : kiosk.asked.size();
        assert !kiosk.rings() : "Though its time came there";
        kiosk.deaf = false;
        seconds(130);
        kiosk.asked.clear();
        seconds(600);
        asked();
        // Voice Satellite is turned off: KS refuses at once, and it is not tried for long either.
        fresh(true);
        start("Pasta", 600);
        seconds(2);
        kiosk.satellite = false;
        kiosk.asked.clear();
        add("Pasta", 60);
        seconds(10);
        assert !timer("Pasta").belled && timer("Pasta").left > 640 && kiosk.asked.size() <= 6 : kiosk.asked;
        // Whoever presses again meanwhile gives it as many tries again.
        fresh(true);
        start("Rice", 600);
        seconds(2);
        kiosk.deaf = true;
        kiosk.asked.clear();
        pause("Rice");
        seconds(10);
        add("Rice", 60);
        seconds(30);
        assert Collections.frequency(kiosk.asked, "pause Rice") == 2 + KioskTimers.TRIES : kiosk.asked;
    }

    /** KS has eight commands on their way at most and takes twenty a second. What it refuses is sent again. */
    private static void tooMany() {
        fresh(true);
        for (int i = 0; i < Timers.MAX; i++) start("T" + i, 600 + i);
        for (int i = 0; i < 6; i++) kiosk.create("V" + i, 700 + i);
        seconds(3);
        assert cook.timers().size() == 12 && kiosk.refused == 0;
        for (Timers.Timer timer : cook.timers()) pause(timer.label);
        seconds(10);
        assert kiosk.refused > 0 : "This was meant to be too much at once";
        for (Timers.Timer timer : cook.timers()) assert same(timer.label) && timer.state == Timers.State.PAUSED;
        for (Timers.Timer timer : cook.timers()) cancel(timer.label);
        seconds(10);
        assert cook.timers().isEmpty() && kiosk.home.isEmpty() && kiosk.timers.isEmpty();
        // It takes nothing for a while. That is not a try, and the change is made as soon as it does again.
        fresh(true);
        start("Pasta", 600);
        seconds(5);
        kiosk.pending = 8;
        pause("Pasta");
        seconds(10);
        assert kiosk.refused > KioskTimers.TRIES + 1 && kiosk.refused < 15 : kiosk.refused;
        kiosk.pending = 0;
        seconds(3);
        assert same("Pasta") && !there("Pasta").runs;
    }

    /** At its start KS can be too busy to tell its timers. It is asked again, but not forever. */
    private static void firstRead() {
        fresh(false);
        kiosk.create("Tea", 600);
        seconds(1);
        // Eight are on their way, so KS takes no more.
        kiosk.pending = 8;
        set("kioskTimers", true);
        assert timer("Tea") == null && kiosk.refused == 1;
        kiosk.pending = 0;
        seconds(4);
        assert timer("Tea") == null;
        seconds(2);
        assert timer("Tea") != null;
        kiosk.asked.clear();
        seconds(60);
        asked();
        fresh(false);
        kiosk.pending = 8;
        set("kioskTimers", true);
        start("Rice", 600);
        pause("Rice");
        cancel("Rice");
        assert kiosk.refused == 2 : "Once for the timer, and else only every few seconds";
        seconds(120);
        assert kiosk.refused == KioskTimers.READS + 1;
        kiosk.pending = 0;
        kiosk.create("Tea", 600);
        seconds(1);
        assert timer("Tea") != null : "Its next event tells them too";
        // What KS tells by itself is newer than the answer to the read.
        fresh(false);
        kiosk.create("Tea", 600);
        seconds(1);
        Map<String, Object> older = kiosk.state();
        kiosk.create("Rice", 600);
        seconds(1);
        set("kioskTimers", true);
        cook.onEvent("ks.timers.state", kiosk.state());
        assert timer("Rice") != null;
        List<Later> waiting = new ArrayList<>(later);
        assert !waiting.isEmpty() && older != null;
        kiosk.cancel(kiosk.byName("Tea"));
        ended("Tea");
        seconds(2);
        assert timer("Rice") != null;
    }

    /** What is saved for a restart: the ones from here, with the end of the kiosk's id, and none of the kiosk's own. */
    private static void saved() {
        fresh(true);
        start("Pasta", 600);
        kiosk.create("Tea", 700);
        seconds(10);
        Snapshot saved = Snapshot.decode((String) kiosk.saved.get("resumeState"));
        assert saved.timers.size() == 1 && saved.timers.get(0).label.equals("Pasta");
        String bell = saved.timers.get(0).bell;
        assert bell.length() == 8 && there("Pasta").id.endsWith(bell);
        // Without the setting it is as it always was.
        ended("Tea");
        set("kioskTimers", false);
        seconds(10);
        assert Snapshot.decode((String) kiosk.saved.get("resumeState")).timers.get(0).bell.isEmpty();
        // Only the kiosk's own run, so there is nothing to save.
        fresh(true);
        kiosk.create("Tea", 700);
        seconds(10);
        assert !kiosk.saved.containsKey("resumeState") || "".equals(kiosk.saved.get("resumeState"));
    }

    private static void slow(int most) {
        kiosk.fastest = most;
        kiosk.slowest = most;
    }

    /** What was wanted last counts, however slowly what was wanted before comes about. */
    private static void crossing() {
        // Paused and resumed at once. The kiosk's pauses when the one here has long gone on.
        fresh(true);
        start("Pasta", 600);
        seconds(5);
        slow(5_000);
        pause("Pasta");
        pass(700);
        asked("getTimers", "start 600 Pasta", "pause Pasta");
        resume("Pasta");
        for (int i = 0; i < 100; i++) {
            seconds(1);
            assert timer("Pasta").state == Timers.State.RUNNING;
        }
        slow(100);
        seconds(35);
        assert same("Pasta") && timer("Pasta").left > 454 && timer("Pasta").left < 464 : timer("Pasta").left;
        // Home Assistant that takes this long is given up. The one here goes on alone, and the kiosk's goes.
        fresh(true);
        start("Pasta", 600);
        seconds(5);
        slow(10_000);
        pause("Pasta");
        pass(700);
        resume("Pasta");
        seconds(150);
        assert timer("Pasta").state == Timers.State.RUNNING && !timer("Pasta").belled && kiosk.home.isEmpty() && kiosk.timers.isEmpty();

        // Given more time here and by voice at once. The kiosk then moves by one, by the other and by what brings it back,
        // or it is given up after a few tries.
        fresh(true);
        start("Rice", 600);
        seconds(5);
        slow(4_000);
        moved("Rice");
        kiosk.add(kiosk.byName("Rice"), 300);
        pass(100);
        add("Rice", 60);
        for (int i = 0; i < 60; i++) {
            seconds(1);
            // The one here goes by nothing but its own clock.
            assert Math.abs(timer("Rice").value - clock.millis() + steady - 5_000_000 - 661_000) < 1_000 : timer("Rice").left;
        }
        slow(100);
        seconds(40);
        assert same("Rice") || (kiosk.home.isEmpty() && !timer("Rice").belled);

        // Heard of late, but heard of. What someone changes there after that counts.
        fresh(true);
        start("Soup", 600);
        seconds(5);
        slow(6_000);
        add("Soup", 60);
        pass(700);
        slow(100);
        seconds(8);
        assert same("Soup") && timer("Soup").left > 640;
        kiosk.asked.clear();
        moved("Soup");
        kiosk.add(kiosk.byName("Soup"), 300);
        seconds(1);
        assert same("Soup") && timer("Soup").left > 930;
        seconds(60);
        assert same("Soup") && timer("Soup").left > 870;
        asked();

        // Sent twice, as the first was slow. What someone says after that counts all the same.
        fresh(true);
        start("Tea", 600);
        seconds(5);
        slow(5_000);
        pause("Tea");
        seconds(24);
        assert same("Tea") && Collections.frequency(kiosk.asked, "pause Tea") == 2 : kiosk.asked;
        slow(100);
        moved("Tea");
        kiosk.resume(kiosk.byName("Tea"));
        seconds(1);
        assert timer("Tea").state == Timers.State.RUNNING;
        seconds(60);
        assert same("Tea") && timer("Tea").state == Timers.State.RUNNING && Collections.frequency(kiosk.asked, "pause Tea") == 2;

        // Home Assistant is so busy that less time is sent once more before it has done it the first time, and then does both.
        fresh(true);
        start("Stock", 1200);
        seconds(5);
        kiosk.thinks = 32_000;
        add("Stock", -180);
        seconds(66);
        assert Collections.frequency(kiosk.asked, "set 1015 Stock") + Collections.frequency(kiosk.asked, "set 985 Stock") == 2 : kiosk.asked;
        kiosk.thinks = 0;
        seconds(60);
        assert same("Stock") && Math.abs(timer("Stock").left - 889) <= 1 : timer("Stock").left;

        // The plugin starts anew with a new time on its way, and KS says late or soon which kiosk this is.
        for (int failures : new int[] {0, 1}) {
            fresh(true);
            start("Eggs", 600);
            seconds(5);
            slow(2_000);
            add("Eggs", 60);
            pass(2_500);
            end();
            seconds(1);
            kiosk.deviceFailures = failures;
            // Until then it is only one of the kiosk's here, which moves with what was sent.
            if (failures > 0) {
                seen.clear();
                moved("Eggs");
            }
            begin();
            for (int i = 0; i < 90; i++) {
                seconds(1);
                if (timer("Eggs") == null || timer("Eggs").foreign) assert failures > 0 && i < 60;
                else assert Math.abs(timer("Eggs").value - clock.millis() + steady - 5_000_000 - 661_000) < 4_000 : timer("Eggs").left;
            }
            slow(100);
            seconds(40);
            assert same("Eggs");
            // Less time that is sent once more after the restart adds up to none, and Home Assistant ends a paused one.
            fresh(true);
            start("Milk", 500);
            seconds(5);
            pause("Milk");
            seconds(3);
            slow(failures == 0 ? 2_000 : 8_000);
            for (int i = 0; i < 5; i++) add("Milk", -60);
            pass(2_500);
            end();
            kiosk.deviceFailures = failures;
            if (failures > 0) {
                seen.clear();
                moved("Milk");
            }
            begin();
            boolean rung = false;
            for (int i = 0; i < 600; i++) {
                pass(100);
                rung |= kiosk.rings();
                if (timer("Milk") == null || timer("Milk").foreign) assert failures > 0 && i < 150;
                else assert timer("Milk").state == Timers.State.PAUSED && Math.abs(timer("Milk").left - 195) <= 1 : timer("Milk").left;
            }
            assert !kiosk.rings() && !screen.alarm && triggers() == 0;
            assert Collections.frequency(kiosk.asked, "set 195 Milk") + Collections.frequency(kiosk.asked, "set 196 Milk") == 2 : kiosk.asked;
        }
    }

    /** With one ring the kiosk stops them all, and what comes a moment too late for a timer that has just ended stops them too. */
    private static void together() {
        for (int what = 0; what < 3; what++) {
            fresh(true);
            start("Pasta", 60);
            start("Rice", 70);
            seconds(65);
            assert kiosk.ringing.size() == 1 && !screen.alarm;
            while (kiosk.ringing.size() < 2) pass(1);
            assert timer("Rice").state == Timers.State.RUNNING : "Not told yet";
            if (what == 0) cancel("Rice");
            else if (what == 1) pause("Rice");
            else add("Rice", 60);
            pass(700);
            assert timer("Pasta").state == Timers.State.RINGING && (screen.alarm || kiosk.rings()) : "Nobody stopped this one";
            seconds(30);
            assert timer("Pasta").state == Timers.State.RINGING && (screen.alarm || kiosk.rings());
            assert what == 0 ? timer("Rice") == null : timer("Rice") != null;
            ended("Rice");
            stop();
            assert timer("Pasta") == null && !screen.alarm;
        }
        // The first is stopped here, and with it one that KS had not even told of.
        fresh(true);
        start("Pasta", 60);
        start("Rice", 70);
        seconds(65);
        while (kiosk.ringing.size() < 2) pass(1);
        assert timer("Rice").state == Timers.State.RUNNING;
        cancel("Pasta");
        seconds(3);
        assert !kiosk.rings() && timer("Rice").state == Timers.State.RINGING && screen.alarm;
        // Whoever stops the ring at the kiosk just after another was paused here means it.
        fresh(true);
        start("Pasta", 60);
        start("Rice", 700);
        seconds(62);
        pause("Rice");
        pass(750);
        assert kiosk.asked.contains("pause Rice");
        ended("Pasta");
        kiosk.dismiss();
        seconds(1);
        assert timer("Pasta") == null && !screen.alarm;
    }

    /** Home Assistant lost them all, so they go on here, more of them than can be started. A restart must keep each. */
    private static void keptTogether() {
        fresh(true);
        for (int i = 0; i < Timers.MAX; i++) start("T" + i, 600 + i);
        for (int i = 0; i < 3; i++) kiosk.create("V" + i, 700 + i);
        seconds(5);
        assert cook.timers().size() == 9;
        kiosk.goes(true);
        seconds(20);
        kiosk.comes(1_000);
        seconds(5);
        assert cook.timers().size() == 9 && kiosk.timers.isEmpty();
        end();
        seconds(3);
        begin();
        seconds(3);
        assert cook.timers().size() == 9;
    }

    /** A ring here goes on until someone stops it, whatever the kiosk still believes. */
    private static void ringsOn() {
        // Taken to nothing while the kiosk hears of an earlier change.
        fresh(true);
        slow(6_000);
        start("Pasta", 120);
        seconds(13);
        assert kiosk.asked.get(kiosk.asked.size() - 1).startsWith("set ");
        add("Pasta", -60);
        add("Pasta", -60);
        for (int i = 0; i < 20; i++) {
            seconds(1);
            assert timer("Pasta").state == Timers.State.RINGING && screen.alarm;
        }
        stop();
        slow(100);
        seconds(90);
        assert kiosk.home.isEmpty() && kiosk.timers.isEmpty() && cook.timers().isEmpty();
        // The same with a restart, after which the kiosk still has the old time.
        fresh(true);
        start("Rice", 300);
        seconds(5);
        kiosk.goes(false);
        seconds(1);
        for (int i = 0; i < 5; i++) add("Rice", -60);
        seconds(8);
        assert timer("Rice").state == Timers.State.RINGING && screen.alarm;
        end();
        kiosk.stops();
        seconds(5);
        begin();
        seconds(2);
        kiosk.comes(1_000);
        seconds(10);
        assert there("Rice") != null && timer("Rice").state == Timers.State.RINGING && screen.alarm;
        // Nor does more time at the kiosk end it. Stopped here, the kiosk's goes too.
        seconds(30);
        kiosk.add(kiosk.byName("Rice"), 60);
        seconds(5);
        assert timer("Rice").state == Timers.State.RINGING && screen.alarm;
        stop();
        seconds(1);
        assert kiosk.home.isEmpty() && kiosk.timers.isEmpty();
        // The kiosk's goes, and nobody can tell whether someone wanted that.
        fresh(true);
        start("Soup", 60);
        seconds(5);
        kiosk.goes(false);
        kiosk.add(kiosk.byName("Soup"), 300);
        seconds(65);
        kiosk.comes(1_000);
        seconds(5);
        kiosk.cancel(kiosk.byName("Soup"));
        seconds(5);
        assert kiosk.timers.isEmpty() && timer("Soup").state == Timers.State.RINGING && screen.alarm;
        // Its end was put off while the kiosk was away and nobody here could know. After a restart it still rings.
        fresh(true);
        start("Eggs", 60);
        seconds(5);
        kiosk.goes(false);
        kiosk.add(kiosk.byName("Eggs"), 300);
        seconds(65);
        assert timer("Eggs").state == Timers.State.RINGING && screen.alarm;
        end();
        kiosk.stops();
        begin();
        seconds(2);
        kiosk.comes(1_000);
        seconds(5);
        assert there("Eggs").runs && timer("Eggs").state == Timers.State.RINGING && screen.alarm;
        stop();
        seconds(1);
        assert kiosk.home.isEmpty() && kiosk.timers.isEmpty() && cook.timers().isEmpty();
    }

    /** Over here before the kiosk has it. It must not begin with it then. */
    private static void overBefore() {
        // Silenced, it is still on show.
        fresh(true);
        slow(8_000);
        start("Eggs", 10);
        seconds(11);
        assert screen.alarm;
        hushed.add("Eggs");
        command("nextStep");
        seconds(60);
        assert timer("Eggs").state == Timers.State.RINGING && !screen.alarm && !kiosk.rings() && kiosk.home.isEmpty() && kiosk.timers.isEmpty();
        // With one more minute it is another timer there.
        fresh(true);
        slow(8_000);
        start("Rice", 10);
        seconds(11);
        command("addMinute");
        done("Rice");
        seconds(16);
        slow(100);
        seconds(20);
        assert kiosk.home.size() == 1 && kiosk.timers.size() == 1 && !kiosk.rings() && cook.timers().size() == 1 && same("Rice");
        assert Collections.frequency(kiosk.asked, "start 60 Rice") == 1 && kiosk.asked.size() <= 8 : kiosk.asked;
        // Given one more minute, and then another restart. Nobody knows the kiosk's of before any more, so that one is heard
        // once too often. It does not take the minute away.
        fresh(true);
        start("Soup", 60);
        seconds(5);
        end();
        kiosk.stops();
        begin();
        seconds(58);
        assert screen.alarm;
        command("addMinute");
        done("Soup");
        seconds(5);
        end();
        begin();
        seconds(2);
        unique = false;
        kiosk.comes(1_000);
        seconds(10);
        int minutes = 0;
        for (Timers.Timer timer : cook.timers()) if (!timer.foreign && timer.state == Timers.State.RUNNING && timer.left > 40) minutes++;
        assert minutes == 1 && !screen.alarm;
        // After a restart the kiosk does not have it back yet.
        fresh(true);
        start("Pasta", 60);
        seconds(5);
        end();
        kiosk.stops();
        seconds(20);
        begin();
        seconds(40);
        assert screen.alarm;
        hushed.add("Pasta");
        command("nextStep");
        seconds(5);
        kiosk.comes(1_000);
        seconds(2);
        assert timer("Pasta").state == Timers.State.RINGING && !screen.alarm && !kiosk.rings();
    }

    /** After a restart KS tells its timers before it says which kiosk this is. Whoever changed one last is right. */
    private static void faster() {
        for (int who = 0; who < 3; who++) {
            fresh(true);
            start("Pasta", 600);
            seconds(5);
            if (who < 2) {
                // Here, while Home Assistant was away.
                kiosk.goes(false);
                seconds(1);
                add("Pasta", 60);
                seconds(3);
            }
            end();
            if (who < 2) kiosk.comes(1_000);
            // By voice, while the plugin was off.
            if (who == 2) {
                moved("Pasta");
                kiosk.add(kiosk.byName("Pasta"), 200);
            }
            kiosk.deviceFailures = 1;
            seen.clear();
            begin();
            seconds(3);
            assert cook.timers().size() == 1 && timer("Pasta").foreign;
            // Here again, on what the kiosk had told.
            if (who == 1) add("Pasta", 120);
            seen.clear();
            while (timer("Pasta").foreign) {
                pass(100);
                seen.clear();
            }
            seconds(3);
            long left = 5_000_000 + 1_000 + new int[] {660, 720, 800}[who] * 1000 - steady;
            assert cook.timers().size() == 1 && timer("Pasta").total == 600 && same("Pasta") && Math.abs(timer("Pasta").left - left / 1000) <= 2 : who + ": " + timer("Pasta").left + " and not " + left / 1000;
        }
    }

    /** To KS a cancel of a timer that has just begun to ring stops every ring. Another that rings is not meant by it. */
    private static void cancelledAtItsEnd() {
        fresh(true);
        start("Pasta", 60);
        seconds(1);
        // The kiosk hears of it a second late, and so believes that a second more is left.
        slow(1_000);
        start("Rice", 90);
        seconds(5);
        slow(100);
        seconds(57);
        assert kiosk.rings() && timer("Pasta").state == Timers.State.RINGING;
        // Taken to nothing, it rings there at once, which the kiosk has not said yet.
        add("Rice", -60);
        pass(KioskTimers.QUIET_MS);
        asked("getTimers", "start 60 Pasta", "start 90 Rice", "set 1 Rice");
        while (!kiosk.ringing.containsValue("Rice")) pass(10);
        assert timer("Rice").state == Timers.State.RUNNING;
        cancel("Rice");
        seconds(1);
        assert !kiosk.rings() && screen.alarm && cook.timers().size() == 1 && timer("Pasta").state == Timers.State.RINGING;
        stop();
        seconds(1);
        assert cook.timers().isEmpty() && kiosk.home.isEmpty();
    }

    /** One that the kiosk never had is not taken for any that it has. */
    private static void neverHad() {
        fresh(true);
        kiosk.create("Tea", 900);
        seconds(1);
        kiosk.pending = 8;
        start("Pasta", 600);
        kiosk.pending = 0;
        seconds(3);
        assert !timer("Pasta").belled;
        end();
        kiosk.deviceFailures = 1;
        seen.clear();
        begin();
        seconds(70);
        assert cook.timers().size() == 2 && timer("Tea").foreign && timer("Tea").belled && !timer("Pasta").foreign && !timer("Pasta").belled;
    }

    /** KS says that Home Assistant went only through a subscription, and that can end or fail. */
    private static void watched() {
        // Home Assistant restarted while nobody watched. The kiosk finds out later, and here it goes on.
        fresh(true);
        start("Pasta", 3600);
        seconds(20);
        kiosk.endWatch();
        seconds(5);
        kiosk.forgets();
        seconds(30);
        assert kiosk.watch != null;
        kiosk.compare();
        seconds(5);
        assert kiosk.timers.isEmpty() && timer("Pasta").state == Timers.State.RUNNING && !timer("Pasta").belled;
        // While the kiosk had none, none can have been lost. The next is watched at once, and goes when someone cancels it.
        cancel("Pasta");
        start("Rice", 3600);
        seconds(5);
        kiosk.endWatch();
        seconds(1);
        cancel("Rice");
        seconds(2);
        kiosk.create("Tea", 3600);
        seconds(1);
        assert kiosk.watch != null;
        seconds(20);
        ended("Tea");
        kiosk.cancel(kiosk.byName("Tea"));
        seconds(1);
        assert cook.timers().isEmpty();
        // It ends while Home Assistant is away, and the next try fails. What was changed meanwhile does not wait forever.
        fresh(true);
        start("Pasta", 3600);
        seconds(20);
        kiosk.goes(false);
        pass(100);
        kiosk.endWatch();
        int before = kiosk.watchesAsked;
        seconds(45);
        assert kiosk.watchesAsked == before + 1 && kiosk.watch == null;
        kiosk.comes(1_000);
        seconds(20);
        assert kiosk.watchesAsked == before + 2 && kiosk.watch != null;
        add("Pasta", 60);
        seconds(3);
        assert same("Pasta");
        // KS does not even take it.
        fresh(true);
        kiosk.pending = 8;
        kiosk.create("Tea", 3600);
        seconds(5);
        assert timer("Tea") != null && kiosk.watch == null && kiosk.refused == 1;
        kiosk.pending = 0;
        seconds(20);
        assert kiosk.watch == null;
        seconds(10);
        assert kiosk.watch != null;
    }

    /** By the tablet's clock a timer from before a restart was over long ago. The kiosk still has it, so it is not. */
    private static void goneWithTheClock() {
        for (int what = 0; what < 3; what++) {
            fresh(true);
            start("Pasta", 600);
            seconds(5);
            kiosk.goes(false);
            seconds(1);
            add("Pasta", 60);
            seconds(3);
            end();
            // The whole kiosk starts anew, and does not have it back yet.
            if (what == 2) kiosk.stops();
            begin();
            seconds(3);
            assert timer("Pasta") != null;
            ended("Pasta");
            clock.now = clock.now.plusSeconds(7_200);
            settles = steady + Cook.DUE_CHECK_MS + 1_100;
            seconds(60);
            assert timer("Pasta") == null;
            // KS itself takes it for over, until Home Assistant tells of it again.
            moved("Pasta");
            if (what == 1) {
                // Whoever turns the setting off and on now does not take it from the kiosk.
                set("kioskTimers", false);
                seconds(2);
                assert kiosk.home.size() == 1;
                ended.clear();
                set("kioskTimers", true);
            }
            kiosk.comes(1_000);
            seconds(20);
            assert same("Pasta") && timer("Pasta").foreign && timer("Pasta").left > 490 && timer("Pasta").left < 520 : timer("Pasta").left;
            seconds(580);
            assert kiosk.rings() && timer("Pasta").state == Timers.State.RINGING && !screen.alarm;
            stop();
            seconds(1);
            assert !kiosk.rings() && cook.timers().isEmpty();
        }
    }

    // Whatever someone does, and whatever goes wrong.

    private static final List<String> diary = new ArrayList<>();

    private static void note(String what) {
        diary.add((steady - 5_000_000) / 1000.0 + " " + what);
    }

    private static void anything() {
        int runs = Integer.getInteger("kiosk.runs", 400);
        long first = Long.getLong("kiosk.seed", 1);
        for (long seed = first; seed < first + runs; seed++) {
            for (boolean rough : new boolean[] {false, true}) {
                diary.clear();
                try {
                    run(new Random(seed * 2 + (rough ? 1 : 0)), rough);
                } catch (AssertionError | RuntimeException failed) {
                    for (String line : diary) System.out.println(line);
                    System.out.println("Seed " + seed + (rough ? ", rough" : ", calm"));
                    throw failed;
                }
            }
        }
    }

    private static String pick(Random random, Timers.State... states) {
        List<String> labels = new ArrayList<>();
        for (Timers.Timer timer : cook.timers()) if (states.length == 0 || Arrays.asList(states).contains(timer.state)) labels.add(timer.label);
        return labels.isEmpty() ? null : labels.get(random.nextInt(labels.size()));
    }

    /** An afternoon in the kitchen. In a rough one Home Assistant comes and goes, and so do the kiosk and the settings. */
    private static void run(Random random, boolean rough) {
        fresh(true);
        if (rough) heardWithin = 1_800_000;
        kiosk.random = random;
        kiosk.roundsUp = random.nextBoolean();
        int names = 0;
        boolean trouble = false;
        boolean restarted = false;
        long back = 0;
        long went = 0;
        for (int i = 0; i < 40; i++) {
            pass(random.nextInt(4) == 0 ? random.nextInt(700) : random.nextInt(random.nextInt(5) == 0 ? 400_000 : 20_000));
            int what = random.nextInt(rough ? 28 : 16);
            String label = pick(random);
            Held held = null;
            // Another minute for more than seven that ring is more than KS takes at once, and the rest would ring here.
            if (what < 5 && !rough && cook.timers().size() > 6) continue;
            if (what < 4) {
                label = "T" + names++;
                note("start " + label);
                trusted.add(label);
                start(label, 30 + random.nextInt(600));
            } else if (what == 4) {
                note("voice starts V" + names);
                trusted.add("V" + names);
                if (kiosk.homeUp) kiosk.create("V" + names++, 30 + random.nextInt(600));
            } else if (label == null) {
                continue;
            } else if (what < 7) {
                int presses = 1 + random.nextInt(4);
                int by = random.nextInt(3) == 0 ? -60 : 60;
                for (int press = 0; press < presses && timer(label) != null; press++) {
                    note("add " + by + " to " + label);
                    add(label, by);
                    pass(180);
                }
            } else if (what < 9) {
                Timers.State state = timer(label).state;
                note((state == Timers.State.PAUSED ? "resume " : "pause ") + label);
                if (state == Timers.State.PAUSED) resume(label);
                else if (state == Timers.State.RUNNING) pause(label);
            } else if (what == 9) {
                note("cancel " + label);
                cancel(label);
            } else if (what == 10) {
                note("stop");
                stop();
            } else if (what == 11) {
                note("one more minute");
                boolean ringing = pick(random, Timers.State.RINGING) != null;
                List<Timers.Timer> before = cook.timers();
                for (Timers.Timer timer : before) changes(timer);
                command("addMinute");
                for (Timers.Timer timer : before) if (ringing ? timer.state == Timers.State.RINGING : timer.state == Timers.State.RUNNING) {
                    seen.remove(timer.label);
                    if (!ringing) break;
                }
                pass(1_600);
            } else if (what == 12) {
                // Nobody hears a ring and stops it before the plugin is told, a tenth of a second later.
                while (!rough && kiosk.waiting != null) pass(10);
                note("dismiss at the kiosk");
                for (String name : kiosk.ringing.values()) ended(name);
                kiosk.dismiss();
            } else if (what < 16) {
                // By voice, once all is quiet: two who change the same timer at once cannot both be right.
                pass(rough ? 40_000 : 3_000);
                held = kiosk.homeUp ? kiosk.byName(label) : null;
                // One that goes in its last two seconds has as good as ended, and rings here.
                if (held == null || held.left() < 4_000) continue;
                moved(label);
                if (what == 13) {
                    note("voice cancels " + label);
                    ended(label);
                    kiosk.cancel(held);
                } else if (what == 14) {
                    note("voice adds to " + label);
                    kiosk.add(held, random.nextInt(4) == 0 ? -90 : 120);
                } else {
                    note("voice pauses or resumes " + label);
                    if (held.runs) kiosk.pause(held);
                    else kiosk.resume(held);
                }
                pass(rough ? 0 : 1_000);
            } else if (what < 19) {
                trouble = true;
                if (kiosk.homeUp) {
                    boolean restarts = random.nextBoolean();
                    note(restarts ? "Home Assistant restarts" : "Home Assistant is away");
                    // What was sent last may have come through, and without the watch nobody here knows that no answer will.
                    if (kiosk.watch == null) for (Timers.Timer timer : cook.timers()) moved(timer.label);
                    kiosk.goes(restarts);
                    went = steady;
                } else {
                    // It takes a while to restart.
                    pass(Math.max(0, went + 10_000 - steady));
                    long compares = 1_000 + random.nextInt(530_000);
                    note("Home Assistant is back, compares in " + compares);
                    kiosk.comes(compares);
                    back = steady + compares;
                }
            } else if (what == 19) {
                boolean slow = random.nextBoolean();
                note(slow ? "slow" : "fast");
                trouble = true;
                kiosk.fastest = slow ? 1_000 : 20;
                kiosk.slowest = slow ? 1_000 + random.nextInt(11_000) : 120;
            } else if (what < 22) {
                // What was done is saved a moment later.
                pass(3_000);
                note("the plugin restarts");
                trouble = true;
                restarted = true;
                if (clockSet) seen.keySet().retainAll(trusted);
                end();
                pass(random.nextInt(20_000));
                begin();
            } else if (what < 24) {
                pass(3_000);
                note("the kiosk restarts");
                trouble = true;
                restarted = true;
                if (clockSet) seen.keySet().retainAll(trusted);
                end();
                kiosk.stops();
                pass(random.nextInt(60_000));
                begin();
                pass(random.nextInt(10_000));
                long compares = 2_000 + random.nextInt(60_000);
                kiosk.comes(compares);
                back = steady + compares;
            } else if (what == 24) {
                boolean on = !Boolean.TRUE.equals(values.get("kioskTimers"));
                note("setting " + on);
                trouble = true;
                for (Timers.Timer timer : cook.timers()) if (timer.foreign) ended(timer.label);
                if (clockSet) seen.keySet().retainAll(trusted);
                set("kioskTimers", on);
            } else if (what == 25) {
                note("timers " + (kiosk.timersOn ? "off" : "on") + " at the kiosk");
                trouble = true;
                // Whoever does this hears what rings there, and it stops.
                if (kiosk.timersOn) for (String name : kiosk.ringing.values()) ended(name);
                kiosk.timersOn(!kiosk.timersOn);
                pass(1_000);
            } else if (what == 26) {
                long by = (random.nextInt(9) - 4) * 1800L;
                note("the clock is set by " + by);
                // A timer from before a restart ends at a time on that clock, and may turn out to have ended long ago.
                // And of one that rings, a restart knows only when it began to, on that clock too.
                for (Timers.Timer timer : cook.timers()) if (timer.state == Timers.State.RINGING || (restarted && timer.state == Timers.State.RUNNING)) {
                    ended(timer.label);
                    moved.put(timer.label, Long.MAX_VALUE);
                }
                settles = steady + (restarted ? Cook.DUE_CHECK_MS : 0) + 1_100;
                clockSet = true;
                trusted.clear();
                clock.now = clock.now.plusSeconds(by);
                // So that what this changes is saved before the next restart.
                pass(2_500);
            } else {
                note("the watch ends");
                trouble = true;
                kiosk.endWatch();
            }
            check();
        }
        // In the end all is well again, and both are of one mind.
        note("all is well");
        if (!kiosk.homeUp) {
            pass(Math.max(0, went + 10_000 - steady));
            kiosk.comes(1_000);
            back = steady + 1_000;
        }
        kiosk.fastest = 20;
        kiosk.slowest = 120;
        kiosk.timersOn(true);
        if (Boolean.FALSE.equals(values.get("kioskTimers"))) set("kioskTimers", true);
        pass(Math.max(0, back - steady));
        kiosk.compare();
        seconds(150);
        // Not in the moment between a change there and the word of it.
        while (kiosk.waiting != null) pass(10);
        for (Heard there : kiosk.timers.values()) {
            // Once its clock was set, KS itself is wrong about the time of those from before.
            if (clockSet && !trusted.contains(there.name)) continue;
            boolean here = false;
            // One that Home Assistant had forgotten or was too slow with can ring here, and goes there when it is stopped.
            for (Timers.Timer timer : cook.timers()) here |= timer.label.equals(there.name) && (same(timer, there) || (timer.state == Timers.State.RINGING && (trouble || alone.contains(timer.label))));
            assert here : there.name + " is not the same here";
        }
        for (String name : kiosk.ringing.values()) assert timer(name) != null && timer(name).state == Timers.State.RINGING : name;
        if (trouble) return;
        for (Timers.Timer timer : cook.timers()) assert timer.state == Timers.State.RINGING || there(timer.label) != null || alone.contains(timer.label) : timer.label + " is not at the kiosk";
        assert kiosk.refused == 0 && bothRang < 6_000 : bothRang;
    }
}

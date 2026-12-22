// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import me.jxl.kiosk.plugins.PluginHost;

/**
 * The kiosk's own timers, which voice, its screens and the other kiosks use too, as the bell of the ones here. With the
 * setting on, a timer started here is also started at the kiosk, every timer the kiosk shows is in the list here, and
 * the kiosk does the ringing.
 *
 * <p>A timer here is never only a picture of the kiosk's. It counts by itself from the tap on, and it rings by itself
 * when the kiosk does not: Home Assistant runs the kiosk's timers, and it can be away, have lost them in a restart, or
 * never have taken one. Two alarms are a nuisance and none is a burnt dinner, so where it is not clear what became of
 * the kiosk's timer, the one here goes on.
 *
 * <p>Used under the plugin's lock. KS answers on the plugin's worker, and what has to wait runs on the main thread.
 */
final class KioskTimers {
    private static final String STATE = "timers.state";
    private static final String WATCH = "kiosk-timers";
    /** What KS tells of its timers, as the event comes to the plugin. */
    static final String STATE_EVENT = "ks." + STATE;
    /** What becomes of KS's connection to Home Assistant, as the event comes to the plugin. */
    static final String WATCH_EVENT = "ks.ha.subscription." + WATCH;
    /** The longest timer KS takes, a day less a second. */
    static final int LONGEST = 86_399;
    /** The longest name KS takes for one. It refuses a longer one with the whole timer. */
    static final int NAME_MOST = 40;
    /** How often to ask KS for its timers when it cannot say, and how many times. Its next event tells them too. */
    static final long READ_AGAIN_MS = 5_000L;
    static final int READS = 6;
    /** How long a timer that was asked for can take to come, and a change to come about. A slow Home Assistant still does it after KS has given up. */
    static final long ASK_MS = 60_000L;
    /** How long after a press the kiosk hears of it. A held plus changes the time five times a second. */
    static final long QUIET_MS = 600L;
    /** How long a change can take to come back from Home Assistant, before it is sent again, and how many times it is sent. */
    static final long ANSWER_MS = 8_000L;
    static final int TRIES = 3;
    /**
     * The same for a new time. KS sends Home Assistant the difference to what it last heard, so a second one on the heels
     * of a slow first would add the same minutes twice.
     */
    static final long TIME_ANSWER_MS = 30_000L;
    /** The same when KS said at once that it did not work. */
    static final long REFUSED_MS = 1_000L;
    /** The longest between two tries to be rid of a timer that Home Assistant still has. */
    static final long LEAVE_MOST_MS = 60_000L;
    /** Seconds are rounded on their way through Home Assistant and back, so two times this close are the same. */
    static final long SAME_MS = 2_500L;
    /** A timer this close to its end has as good as ended. */
    static final long SOON_MS = 2_000L;
    /** Within this long after Home Assistant came back, KS finds out which timers it has lost, and drops them. */
    static final long LOST_MS = 10 * 60_000L;
    static final long WATCH_AGAIN_MS = 30_000L;
    /** The clock was set between KS telling and this hearing, when their times are further apart than this. */
    private static final long CLOCK_SET_MS = 5_000L;
    /** Enough of the end of a timer's id, which is random there, to know it by after a restart. */
    private static final int TAIL = 8;
    /** In front of it, when the one here was changed and the kiosk's has not followed yet. */
    private static final String AHEAD = "+";
    /** Only after these is it sure that no timer comes. After any other failure, such as KS's time limit, it still can. */
    private static final Set<String> NEVER = Collections.unmodifiableSet(new HashSet<>(Arrays.asList("Voice Satellite is off", "timers are off on this kiosk")));

    /** One of the kiosk's timers as KS last told it. */
    private static final class Row {
        final String id;
        final String name;
        /** The other kiosk it runs on, or empty. */
        final String origin;
        final boolean active;
        final boolean finished;
        final int remaining;
        final int duration;
        /**
         * When it ends, as KS says it, on the tablet's clock. That can be set, so what was left when KS told is what counts.
         * KS leaves the end as it was when the clock is set back, but never says that more is left than Home Assistant told.
         */
        private final long told;
        private final long leftThen;
        private final long then;
        /** When it ends by the time that it was sent since, of which KS has not told yet. */
        long due = Long.MAX_VALUE;

        /** KS said this at the time theirs, and it is wall now, on the tablet's clock both. On the one nobody can set it is now. */
        Row(Map<String, Object> row, long theirs, long wall, long now) {
            id = Json.text(row.get("id"));
            name = Json.text(row.get("name")).trim();
            origin = Json.text(row.get("origin")).trim();
            finished = Boolean.TRUE.equals(row.get("finished"));
            active = !finished && Boolean.TRUE.equals(row.get("active"));
            remaining = (int) Json.integer(row.get("remaining"), 0);
            duration = (int) Json.integer(row.get("duration"), 0);
            told = Json.integer(row.get("endsAt"), theirs + remaining * 1000L);
            long byEnd = told - (Math.abs(theirs - wall) < CLOCK_SET_MS ? wall : theirs);
            leftThen = active ? Math.min(byEnd, remaining * 1000L) : remaining * 1000L;
            then = now;
        }

        /** KS tells of every timer when one of them changes. This one did not. */
        boolean same(Row before) {
            return active == before.active && finished == before.finished && duration == before.duration && (active ? told == before.told : remaining == before.remaining);
        }

        long left(long now) {
            return active ? Math.max(0, leftThen - (now - then)) : leftThen;
        }

        /** Whether it may ring at the kiosk by now, though KS has not said so. */
        boolean ends(long now) {
            return active && Math.min(left(now), due - now) < SOON_MS;
        }
    }

    /** One of the kiosk's timers, and the one here that it rings for. */
    private static final class Link {
        final String id;
        int timer;
        Row row;
        /** The one here was changed, and the kiosk's is to follow. */
        boolean ahead;
        /** Someone changed the one here since the two are one. */
        boolean touched;
        /** It hears of that no sooner than this, since another press may come, and since the last change is on its way. */
        long quiet;
        long busy;
        int tries;
        /** What was sent last: that it runs or is paused, or, when that is null, what it was to have left and when. */
        Boolean sentRuns;
        long sentLeft;
        long sentAt;
        /** Until when that can still come. Once it was seen to, there is nothing more to wait for. */
        long comes = Long.MIN_VALUE;
        /** Something else was wanted before it came. Until then the kiosk's can still move for it, and the one here does not follow. */
        long echo = Long.MIN_VALUE;
        /** When Home Assistant last showed that it has this timer. */
        long known;

        Link(String id, int timer, long known) {
            this.id = id;
            this.timer = timer;
            this.known = known;
        }

        /** Whether the kiosk's has what was sent last. */
        boolean arrived(long now) {
            if (sentRuns != null) return row.active == sentRuns;
            return Math.abs(row.left(now) - (row.active ? sentLeft - (now - sentAt) : sentLeft)) < SAME_MS;
        }
    }

    /** The kiosk was asked for a timer that has not come yet. */
    private static final class Ask {
        final int timer;
        final String name;
        final int seconds;
        final long until;
        /** Not any more: the one here is over, or started anew. The kiosk's goes as soon as it comes. */
        boolean unwanted;

        Ask(int timer, String name, int seconds, long until) {
            this.timer = timer;
            this.name = name;
            this.seconds = seconds;
            this.until = until;
        }
    }

    /**
     * One of the kiosk's timers that is not there, since before a restart or since Home Assistant went, and can come back.
     * KS reads its timers from Home Assistant only a while after it has started.
     */
    private static final class Missing {
        final int timer;
        /** The end of its id. */
        final String tail;
        /** What became of the one here meanwhile: changed, so the kiosk's is to follow, or over, so the kiosk's goes. */
        boolean ahead;
        boolean unwanted;

        Missing(int timer, String tail, boolean ahead) {
            this.timer = timer;
            this.tail = tail;
            this.ahead = ahead;
        }
    }

    /** One of the kiosk's timers that nobody here wants any more, for as long as KS still has it. */
    private static final class Leaving {
        final Row row;
        boolean finished;
        long again;
        int tries;

        Leaving(Row row, long again) {
            this.row = row;
            finished = row.finished;
            this.again = again;
        }
    }

    private enum Watch { OFF, ASKED, ON }

    private final Object lock;
    private final Clock clock;
    private final Ui ui;
    private final Timers timers;
    private final Runnable steady;
    private final Runnable changed;
    private final Runnable rang;
    private final Runnable tick = this::tick;
    private PluginHost host;
    private Strings strings = Strings.ENGLISH;
    private boolean on;
    /** Counts the times the setting was turned on, so that an answer to what was asked before that is dropped. */
    private int uses;
    /** How many times KS has told its timers. */
    private int heard;
    /** While it does. */
    private boolean telling;
    private int reads;
    private long readAt = Long.MIN_VALUE;
    /** The kiosk can start timers: they are on, and so is Voice Satellite. KS does not tell when that changes, only with the next timer. */
    private boolean canStart;
    /**
     * With one ring KS stops every other of the kiosk, and to it a pause or a cancel of a timer that has just begun to
     * ring is a stop too. Until then, one that was sent at the end of a timer can have done that.
     */
    private long stops = Long.MIN_VALUE;
    /** By the ids of the kiosk's timers. */
    private final Map<String, Link> links = new LinkedHashMap<>();
    private final List<Ask> asks = new ArrayList<>();
    private final List<Missing> missing = new ArrayList<>();
    private final Map<String, Leaving> leaving = new LinkedHashMap<>();
    private Watch watch = Watch.OFF;
    /** Counts the times the connection to Home Assistant was watched, so that an answer about an earlier one is dropped. */
    private int watches;
    private long watchAt = Long.MIN_VALUE;
    private boolean away;
    /** The connection was not watched while the kiosk had timers. */
    private boolean unseen;
    /** When Home Assistant last came back as far as is known. Before a session starts, nothing is. */
    private long back;

    /**
     * The timers here are the ones in the list given. Steady runs before their times are read, and puts them right when the
     * tablet's clock was set. Changed runs after any of them did, and rang after one began to ring.
     */
    KioskTimers(Object lock, Clock clock, Ui ui, Timers timers, Runnable steady, Runnable changed, Runnable rang) {
        this.lock = lock;
        this.clock = clock;
        this.ui = ui;
        this.timers = timers;
        this.steady = steady;
        this.changed = changed;
        this.rang = rang;
    }

    void start(PluginHost host) {
        this.host = host;
    }

    void stop() {
        reset();
        host = null;
    }

    private void reset() {
        ui.cancel(tick);
        on = false;
        heard = 0;
        reads = 0;
        readAt = Long.MIN_VALUE;
        canStart = false;
        stops = Long.MIN_VALUE;
        links.clear();
        asks.clear();
        missing.clear();
        leaving.clear();
        unwatched(false);
        watchAt = Long.MIN_VALUE;
    }

    /** The setting. While it is off, nothing is asked of the kiosk. */
    void use(boolean use, Strings strings) {
        this.strings = strings;
        if (host == null || use == on) return;
        if (use) {
            on = true;
            uses++;
            back = now();
            try {
                host.subscribe(STATE);
            } catch (RuntimeException unknown) {
                // A Kiosk Satellite that does not tell of its timers. Then the ones here do without.
            }
            work();
            return;
        }
        // What was started here goes on here, and the kiosk's of it goes. The kiosk's own leave the list and stay with it.
        for (Link link : new ArrayList<>(links.values())) {
            Timers.Timer timer = timers.get(link.timer, clock.millis());
            if (timer != null && !timer.foreign) continue;
            timers.cancel(link.timer);
            links.remove(link.id);
        }
        for (Link link : new ArrayList<>(links.values())) drop(link);
        // Before KS has told its timers there is nothing to give up, and it would only be asked for them again.
        if (heard > 0) work();
        try {
            host.unsubscribe(STATE);
        } catch (RuntimeException gone) {
            // What still comes is not listened to.
        }
        reset();
    }

    // What is done here goes to the kiosk.

    /** A timer was started here, so one is started at the kiosk. */
    void started(int id, String label, int seconds) {
        if (!on || seconds < 1 || seconds > LONGEST) return;
        if (canStart) {
            ask(id, label, seconds);
            return;
        }
        // Voice Satellite may have been turned on since KS last told.
        read(() -> {
            Timers.Timer timer = timers.get(id, clock.millis());
            if (canStart && timer != null && timer.state == Timers.State.RUNNING && timer.left > 0) ask(id, label, timer.left);
        });
    }

    private void ask(int id, String label, int seconds) {
        Ask ask = new Ask(id, name(label), seconds, now() + ASK_MS);
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("seconds", String.valueOf(seconds));
        if (!ask.name.isEmpty()) arguments.put("name", ask.name);
        asks.add(ask);
        boolean sent = command("startTimer", arguments, (ok, data, error) -> {
            if (!ok && NEVER.contains(error)) asks.remove(ask);
        });
        if (!sent) asks.remove(ask);
    }

    /** A timer was paused, resumed or given another time here. The kiosk's follows. One still on its way does once it is there. */
    void changed(int id) {
        for (Missing one : missing) if (one.timer == id) one.ahead = true;
        Link link = link(id);
        if (link == null) return;
        link.ahead = true;
        link.touched = true;
        link.tries = 0;
        link.quiet = now() + QUIET_MS;
        work();
    }

    /** A timer is over here, or was silenced and is only on show. The kiosk's goes, and with it its ring. */
    void release(int id) {
        if (!on) return;
        for (Ask ask : asks) if (ask.timer == id) ask.unwanted = true;
        for (Missing one : missing) if (one.timer == id) one.unwanted = true;
        Link link = link(id);
        if (link != null) drop(link);
        work();
    }

    /** A timer that rang runs again. The kiosk's cannot, so that one goes and another is started. */
    void again(int id) {
        release(id);
        Timers.Timer timer = timers.get(id, clock.millis());
        if (timer != null && timer.state == Timers.State.RUNNING) started(id, timer.label, timer.left);
    }

    /** A timer is back from before a restart, and with it what was saved to know the kiosk's by that was to ring for it. */
    void restored(int id, String saved) {
        if (!on || saved.isEmpty()) return;
        boolean ahead = saved.startsWith(AHEAD);
        String tail = ahead ? saved.substring(AHEAD.length()) : saved;
        for (Link link : links.values()) {
            if (!link.id.endsWith(tail) || !link.row.origin.isEmpty()) continue;
            // KS was faster, so this one is in the list already, without what only was saved of it. Whoever changed it since
            // meant what they saw.
            if (ahead && !link.touched) {
                timers.cancel(link.timer);
                link.ahead = true;
                link.comes = now() + ASK_MS;
            } else {
                timers.replace(link.timer, id);
            }
            link.timer = id;
            work();
            return;
        }
        missing.add(new Missing(id, tail, ahead));
    }

    /** What to know the kiosk's timer by that rings for this one, after a restart, or an empty string. */
    String tail(int id) {
        Link link = link(id);
        if (link != null) return link.row.origin.isEmpty() ? (link.ahead || now() < link.echo ? AHEAD : "") + end(link.id) : "";
        for (Missing one : missing) if (one.timer == id && !one.unwanted) return (one.ahead ? AHEAD : "") + one.tail;
        return "";
    }

    // What the kiosk tells.

    /** Have KS tell its timers now, and go on from there. What it told of itself meanwhile is newer than the answer. */
    private void read(Runnable then) {
        int before = heard;
        command("getTimers", Collections.<String, Object>emptyMap(), (ok, data, error) -> {
            if (ok && heard == before) told(Json.object(data));
            then.run();
        });
    }

    /** The kiosk's timers as they are now, in an event or as the answer to a read. */
    void told(Map<String, Object> state) {
        if (!on) return;
        steady.run();
        boolean rings;
        telling = true;
        try {
            rings = hear(state);
        } finally {
            telling = false;
        }
        work();
        (rings ? rang : changed).run();
    }

    /** Takes in all that KS says, before anything is done about it. True when a timer has just begun to ring. */
    private boolean hear(Map<String, Object> state) {
        heard++;
        canStart = Boolean.TRUE.equals(state.get("canStart"));
        long wall = clock.millis();
        long theirs = Json.integer(state.get("now"), wall);
        Map<String, Row> rows = new LinkedHashMap<>();
        for (Object each : Json.list(state.get("timers"))) {
            Row row = new Row(Json.object(each), theirs, wall, now());
            if (!row.id.isEmpty()) rows.put(row.id, row);
        }
        for (Link link : new ArrayList<>(links.values())) if (!rows.containsKey(link.id)) gone(link, wall);
        leaving.keySet().retainAll(rows.keySet());
        boolean rings = false;
        for (Row row : rows.values()) {
            Leaving done = leaving.get(row.id);
            if (done != null) {
                // Its time was up before Home Assistant had heard that nobody wants it.
                if (row.finished && !done.finished) {
                    done.finished = true;
                    done.again = now();
                }
                continue;
            }
            Link link = links.get(row.id);
            if (link == null || timers.get(link.timer, wall) == null) link = meet(row, wall);
            if (link != null) rings |= take(link, row, wall);
        }
        return rings;
    }

    /** KS has a timer it did not have before: one from before a restart, the one it was asked for, or one started there. */
    private Link meet(Row row, long wall) {
        int timer = 0;
        boolean ahead = false;
        boolean unwanted = false;
        Missing found = row.origin.isEmpty() ? missed(row) : null;
        Ask ask = found == null && row.origin.isEmpty() ? asked(row) : null;
        if (found != null) {
            missing.remove(found);
            timer = found.timer;
            ahead = found.ahead;
            unwanted = found.unwanted;
        } else if (ask != null) {
            asks.remove(ask);
            timer = ask.timer;
            // It may have started late, or been changed here meanwhile. The one here has counted from the tap on.
            ahead = true;
            unwanted = ask.unwanted;
        }
        if (unwanted) {
            leaving.put(row.id, new Leaving(row, now()));
            return null;
        }
        // It is new here, or gone since the tablet's clock was set, by which it was over.
        if (timers.get(timer, wall) == null) {
            timer = timers.follow(row.name.isEmpty() ? length(row.duration) : row.name, row.origin);
            ahead = false;
        }
        // What KS has when it first tells may be from before a restart of Home Assistant that nobody here saw.
        Link link = new Link(row.id, timer, heard == 1 ? Long.MIN_VALUE : now());
        link.ahead = ahead;
        // What was sent just before a restart can still come.
        if (ahead && found != null) link.comes = now() + ASK_MS;
        links.put(row.id, link);
        return link;
    }

    /** The timer that was missing and is this one. */
    private Missing missed(Row row) {
        for (Missing one : missing) if (row.id.endsWith(one.tail)) return one;
        return null;
    }

    /** The timer KS was asked for that this one is: of that length and that name, unless KS keeps the names to itself. */
    private Ask asked(Row row) {
        Ask found = null;
        asks.removeIf(ask -> now() >= ask.until);
        for (Ask ask : asks) {
            // One that rings already has no length any more, so there the name must say it.
            if (row.finished ? row.name.isEmpty() : row.duration != ask.seconds) continue;
            if (!row.name.equals(ask.name) && !row.name.isEmpty()) continue;
            // Of two alike the first, but rather one that is still wanted.
            if (found == null || found.unwanted) found = ask;
        }
        return found;
    }

    /** What KS says of a timer in the list here. True when it has just begun to ring. */
    private boolean take(Link link, Row row, long wall) {
        Row before = link.row;
        // One that is as it was keeps the time it was first told with. KS works out a new one by the tablet's clock.
        if (before == null || !row.same(before)) link.row = row;
        Timers.Timer timer = timers.get(link.timer, wall);
        if (row.finished) {
            if ((link.ahead || now() < link.echo) && left(timer, wall) > SOON_MS) {
                // It was paused or given more time here, too late for the kiosk, or what was sent twice has ended it there.
                again(link.timer);
                return false;
            }
            return timers.ring(link.timer, wall);
        }
        if (before != null) {
            if (row.same(before)) return false;
            link.known = now();
            if (link.arrived(now())) link.comes = Long.MIN_VALUE;
        }
        link.busy = Long.MIN_VALUE;
        if (now() < link.echo) link.ahead = true;
        // One that rings here does until someone stops it here, whatever the kiosk still believes.
        if (!link.ahead && timer.state != Timers.State.RINGING) follow(link);
        return false;
    }

    /** The one here goes by the kiosk's. */
    private void follow(Link link) {
        long left = link.row.left(now());
        timers.set(link.timer, link.row.active, link.row.active ? clock.millis() + left : left, Math.max(link.row.duration, (int) ((left + 999) / 1000)));
    }

    /** KS has this timer no more: its ring was stopped there, it was cancelled, or Home Assistant lost it. */
    private void gone(Link link, long wall) {
        links.remove(link.id);
        Timers.Timer timer = timers.get(link.timer, wall);
        if (timer == null) return;
        if (timer.state == Timers.State.RINGING) {
            if (timer.belled && now() >= stops) timers.cancel(timer.id);
            else timers.keep(timer.id);
        } else if (link.row.origin.isEmpty() && (link.ahead || lost(link) || left(timer, wall) <= SOON_MS)) {
            // One that was just changed here went because Home Assistant did not know it, not because someone cancelled it.
            timers.keep(timer.id);
            missing.add(new Missing(timer.id, end(link.id), link.ahead));
        } else {
            timers.cancel(timer.id);
        }
    }

    /**
     * Whether a timer that goes now may be one that Home Assistant lost, rather than one that someone cancelled. It holds
     * the kiosk's timers in memory, and KS sees only minutes after a restart that they are gone.
     */
    private boolean lost(Link link) {
        return !canStart || watch != Watch.ON || away || (link.known < back && now() - back < LOST_MS);
    }

    /** What becomes of KS's connection to Home Assistant, by the type of the event. */
    void homeAssistant(Object type) {
        if (watch == Watch.OFF) return;
        if ("disconnected".equals(type)) {
            away = true;
        } else if ("resubscribed".equals(type)) {
            away = false;
            back = now();
            // KS first compares its timers with Home Assistant's, and works a new time out from what it finds.
            for (Link link : links.values()) {
                link.busy = back + ANSWER_MS;
                link.tries = 0;
            }
            if (work()) changed.run();
        } else if ("ended".equals(type)) {
            unwatched(true);
            watchAt = now() + WATCH_AGAIN_MS;
            if (work()) changed.run();
        }
    }

    // What waits.

    private void tick() {
        synchronized (lock) {
            if (host == null || !on) return;
            try {
                if (work()) changed.run();
            } catch (RuntimeException sessionEnded) {
                // KS revokes the host just before stop, and an exception here would end the app.
            }
        }
    }

    /** Does what is due by now and comes back for the rest. True when a timer here is not what it was. */
    private boolean work() {
        // What is known of one timer decides about another, so all of it comes first.
        if (telling) return false;
        steady.run();
        long now = now();
        boolean moved = false;
        if (heard == 0 && reads < READS && now >= readAt) {
            reads++;
            readAt = now + READ_AGAIN_MS;
            read(() -> {});
        }
        for (Link link : new ArrayList<>(links.values())) if (link.ahead) moved |= settle(link, now);
        for (Leaving done : new ArrayList<>(leaving.values())) {
            if (now < done.again) continue;
            if (done.finished) moved |= spare(done, now);
            boolean sent = control(done.row, done.finished ? "dismiss" : "cancel", (ok, data, error) -> {});
            done.again = now + (sent ? Math.min(LEAVE_MOST_MS, ANSWER_MS << Math.min(done.tries++, 3)) : REFUSED_MS);
        }
        watch(now);
        post(now);
        return moved;
    }

    private void post(long now) {
        long next = Long.MAX_VALUE;
        if (heard == 0 && reads < READS) next = readAt;
        if (!away) for (Link link : links.values()) if (link.ahead) next = Math.min(next, Math.max(link.quiet, link.busy));
        for (Leaving done : leaving.values()) next = Math.min(next, done.again);
        if (watch == Watch.OFF && watched()) next = Math.min(next, watchAt);
        ui.cancel(tick);
        if (next != Long.MAX_VALUE) ui.post(tick, Math.max(1, next - now));
    }

    /**
     * Bring the kiosk's timer to where the one here is, one change at a time: KS works a new time out from the one it
     * last heard of, so a second change must wait until the first has come back. While Home Assistant is away, KS takes a
     * change and it is lost, so they wait for it. True when the one here changed instead.
     */
    private boolean settle(Link link, long now) {
        long wall = clock.millis();
        Timers.Timer timer = timers.get(link.timer, wall);
        if (timer == null || timer.state == Timers.State.RINGING) {
            link.ahead = false;
            return false;
        }
        if (away || now < link.busy) return false;
        boolean runs = timer.state == Timers.State.RUNNING;
        long left = left(timer, wall);
        if (runs == link.row.active && Math.abs(left - link.row.left(now)) < SAME_MS) {
            // There. From now on both show the same second, unless something that was sent before is still to come.
            link.ahead = false;
            link.tries = 0;
            if (now < link.comes) link.echo = link.comes;
            follow(link);
            return true;
        }
        if (now < link.quiet) return false;
        if (link.tries >= TRIES) {
            // Home Assistant does not hear, or not of this one. The timer here is right, and rings here. One on another
            // kiosk is not for this one to take away, so there that kiosk's word goes, from here on.
            link.ahead = false;
            link.echo = Long.MIN_VALUE;
            if (link.row.origin.isEmpty()) drop(link);
            else follow(link);
            return true;
        }
        PluginHost.CommandCallback answer = (ok, data, error) -> {
            if (ok || !link.ahead) return;
            link.busy = now() + REFUSED_MS;
            post(now());
        };
        link.tries++;
        boolean sent;
        if (runs != link.row.active) {
            link.busy = now + ANSWER_MS;
            sent = control(link.row, runs ? "resume" : "pause", answer);
        } else {
            link.busy = now + TIME_ANSWER_MS;
            Map<String, Object> arguments = new LinkedHashMap<>();
            arguments.put("id", link.id);
            arguments.put("seconds", String.valueOf(Math.max(1, Math.min(LONGEST, (left + 999) / 1000))));
            sent = command("setTimerRemaining", arguments, answer);
        }
        if (sent) {
            // KS works a new time out from the one it last heard of, so two of them add up.
            if (now < link.comes && runs == link.row.active) link.echo = now + ASK_MS;
            link.sentRuns = runs == link.row.active ? null : (Boolean) runs;
            if (link.sentRuns == null) link.row.due = now + left;
            link.sentLeft = left;
            link.sentAt = now;
            link.comes = now + ASK_MS;
        } else {
            link.tries--;
            link.busy = now + REFUSED_MS;
        }
        return false;
    }

    /** The kiosk's timer goes, and the one here has nothing more to do with it. */
    private void drop(Link link) {
        links.remove(link.id);
        timers.keep(link.timer);
        leaving.put(link.id, new Leaving(link.row, now()));
    }

    /** With one ring KS stops every other of the same kiosk. Those are not meant, so they ring on here. True when there were any. */
    private boolean spare(Leaving stopped, long now) {
        boolean any = false;
        for (Link other : new ArrayList<>(links.values())) {
            if (!other.row.finished || !other.row.origin.equals(stopped.row.origin)) continue;
            links.remove(other.id);
            timers.keep(other.timer);
            // It goes with the others. Only one that stays has to be stopped again.
            leaving.put(other.id, new Leaving(other.row, now + ANSWER_MS));
            any = true;
        }
        return any;
    }

    // Home Assistant's comings and goings.

    /** Whether the kiosk has a timer that Home Assistant can lose. One on another kiosk is that kiosk's worry. */
    private boolean watched() {
        for (Link link : links.values()) if (link.row.origin.isEmpty()) return true;
        return false;
    }

    /**
     * KS tells a plugin that the connection dropped, or came back, only through a subscription of the plugin's own. This
     * one is to an event that is open to every user and hardly ever comes.
     */
    private void watch(long now) {
        if (!watched()) {
            unseen = false;
            watchAt = Long.MIN_VALUE;
            if (watch == Watch.OFF) return;
            unwatched(false);
            try {
                host.haUnsubscribe(WATCH);
            } catch (RuntimeException | LinkageError unavailable) {
                // It ends with the session.
            }
            return;
        }
        if (watch != Watch.OFF || now < watchAt) return;
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("type", "subscribe_events");
        message.put("event_type", "core_config_updated");
        watch = Watch.ASKED;
        watchAt = now + WATCH_AGAIN_MS;
        int asked = ++watches;
        PluginHost to = host;
        try {
            // KS holds on to the key of one that Home Assistant ended.
            to.haUnsubscribe(WATCH);
            to.haSubscribe(WATCH, message, (ok, data, error) -> {
                synchronized (lock) {
                    if (host != to || asked != watches) return;
                    if (ok) {
                        watch = Watch.ON;
                        if (unseen) back = now();
                        unseen = false;
                    } else {
                        unwatched(true);
                        post(now());
                    }
                }
            });
        } catch (RuntimeException | LinkageError refused) {
            unwatched(true);
        }
    }

    private void unwatched(boolean needed) {
        watch = Watch.OFF;
        watches++;
        away = false;
        unseen = needed;
    }

    // Shared.

    private boolean control(Row row, String action, PluginHost.CommandCallback answer) {
        if (row.ends(now())) stops = now() + REFUSED_MS;
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("id", row.id);
        arguments.put("action", action);
        return command("controlTimer", arguments, answer);
    }

    /** False when KS did not take the command, as with too many waiting. */
    private boolean command(String name, Map<String, Object> arguments, PluginHost.CommandCallback answer) {
        PluginHost to = host;
        int use = uses;
        try {
            to.executeCommand(name, arguments, (ok, data, error) -> {
                synchronized (lock) {
                    if (host != to || !on || uses != use) return;
                    try {
                        answer.onResult(ok, data, error);
                    } catch (RuntimeException sessionEnded) {
                        // KS revokes the host before stop, and this may be its last answer.
                    }
                }
            });
            return true;
        } catch (RuntimeException refused) {
            return false;
        }
    }

    private Link link(int timer) {
        for (Link link : links.values()) if (link.timer == timer) return link;
        return null;
    }

    /** Waits are counted on a clock nobody can set, where the tablet has one. */
    private long now() {
        long steady = ui.elapsed();
        return steady >= 0 ? steady : clock.millis();
    }

    private static long left(Timers.Timer timer, long wall) {
        return timer.state == Timers.State.RUNNING ? Math.max(0, timer.value - wall) : timer.state == Timers.State.PAUSED ? timer.value : 0;
    }

    private static String end(String id) {
        return id.substring(Math.max(0, id.length() - TAIL));
    }

    /** A timer nobody named goes by its length. */
    private String length(int seconds) {
        return seconds > 0 && seconds % 60 == 0 ? strings.duration(seconds / 60) : Durations.clock(seconds);
    }

    /** A label as a name KS takes, cut between two characters and never inside one. */
    static String name(String label) {
        String name = label.trim();
        if (name.length() <= NAME_MOST) return name;
        return name.substring(0, Character.isHighSurrogate(name.charAt(NAME_MOST - 1)) ? NAME_MOST - 1 : NAME_MOST).trim();
    }
}

// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Kitchen timers: several at once, each running, paused or ringing. Times come from the clock passed in, so tests
 * and the plugin share the same arithmetic. Not thread safe: the plugin uses it under its lock.
 */
final class Timers {
    enum State { RUNNING, PAUSED, RINGING }

    /** A snapshot of one timer for the views. */
    static final class Timer {
        final int id;
        final String label;
        final int total;
        final State state;
        /** Whole seconds left, rounded up, so a timer shows 0:01 until it rings. Zero while ringing. */
        final int left;
        /** The recipe that started it, and which of its steps did, so that a step's timer is not started twice. Empty and -1 when none. */
        final String recipe;
        final int step;
        /** When it rings in epoch milliseconds, or when it rang, or while paused, the milliseconds left. */
        final long value;
        /**
         * The name of the recipe that started it, when that is not the recipe open now and its name is known, or empty.
         * Its label names only the step, and step 3 of one recipe must not read as step 3 of the next.
         */
        final String from;
        /** Started at the kiosk and not here: by voice, on its own screens, or on another kiosk that shares it. */
        final boolean foreign;
        /** The kiosk rings it: nothing sounds here while it does. */
        final boolean belled;

        Timer(int id, String label, int total, State state, int left, String recipe, int step, long value, String from, boolean foreign, boolean belled) {
            this.id = id;
            this.label = label;
            this.total = total;
            this.state = state;
            this.left = left;
            this.recipe = recipe;
            this.step = step;
            this.value = value;
            this.from = from;
            this.foreign = foreign;
            this.belled = belled;
        }

        /** The label with the recipe in front when it is another one, for the words that show no recipe of their own. */
        String shown() {
            return from.isEmpty() ? label : from + " · " + label;
        }
    }

    /** At most this many timers run at once. A kitchen rarely needs more, and the bar stays readable. The kiosk's own do not count. */
    static final int MAX = 6;
    /** How long after its end a timer that the kiosk is to ring may stay quiet. Then it rings here. */
    static final long BELL_MS = 5_000L;
    /** How far the wall clock must stray from the steady one to count as set. Android itself leaves smaller corrections alone. */
    private static final long CLOCK_SET_MS = 5_000L;
    /** 2026-11-01. No clock that was ever set reads earlier than this plugin, so an end before it was taken on a clock at its floor. */
    static final long SET_CLOCKS_FROM = 1_793_491_200_000L;

    private static final class Entry {
        final int id;
        final String label;
        int total;
        final String recipe;
        /** Only for the eye, so it is not saved: the snapshot has no room for it. Empty when it is not known. */
        final String recipeName;
        final int step;
        /** Started at the kiosk, whose word goes for all of it, and the other kiosk it runs on, or empty. */
        boolean foreign;
        String origin = "";
        /** While it runs, the kiosk is to ring it. While it rings, the kiosk does. */
        boolean belled;
        /** While ringing: silenced here, and still on show. */
        boolean muted;
        State state = State.RUNNING;
        /** While running, when it rings in epoch milliseconds. */
        long endsAt;
        /** While running, the same on the steady clock, which nobody can set, or -1 until that is known. */
        long steadyEnd = -1;
        /** Its end is a time from before a restart, which only the wall clock can say. */
        boolean restored;
        /** While paused, the milliseconds that were left. */
        long remaining;
        /** While ringing, when it started to. */
        long rangAt;

        Entry(int id, String label, int total, String recipe, String recipeName, int step) {
            this.id = id;
            this.label = label;
            this.total = total;
            this.recipe = recipe;
            this.recipeName = recipeName;
            this.step = step;
        }
    }

    private final List<Entry> entries = new ArrayList<>();
    private int nextId = 1;
    /** A timer was moved onto the steady clock since this was last asked, so what is saved is out of date. */
    private boolean moved;

    /** Whether one more can be started here. */
    boolean room() {
        int own = 0;
        for (Entry entry : entries) if (!entry.foreign) own++;
        return own < MAX;
    }

    /** Start a timer and return its id, or 0 when MAX timers already exist. */
    int start(String label, int seconds, String recipe, String recipeName, int step, long now) {
        if (seconds <= 0 || !room()) return 0;
        Entry entry = new Entry(nextId++, label, seconds, recipe, recipeName, step);
        entry.endsAt = now + seconds * 1000L;
        entries.add(entry);
        return entry.id;
    }

    /**
     * Bring back a timer from before a restart: running until value, or paused with value milliseconds left. It was there
     * before, so there is room for it, even when more than MAX came together because the kiosk had lost some of its own.
     */
    int restore(String label, int total, boolean paused, long value, String recipe, String recipeName, int step) {
        Entry entry = new Entry(nextId++, label, total, recipe, recipeName, step);
        if (paused) {
            entry.state = State.PAUSED;
            entry.remaining = value;
        } else {
            entry.endsAt = value;
            entry.restored = true;
        }
        entries.add(entry);
        return entry.id;
    }

    // The kiosk's timers.

    /** Take in a timer that was started at the kiosk, or on the other kiosk of this name. What the kiosk says of it follows. */
    int follow(String label, String origin) {
        Entry entry = new Entry(nextId++, label, 0, "", "", -1);
        entry.foreign = true;
        entry.origin = origin;
        entries.add(entry);
        return entry.id;
    }

    /**
     * What the kiosk says of a timer that it is to ring: it runs until value, or is paused with value milliseconds left.
     * The length counts only for one that was started there. One of ours keeps the length its step names.
     */
    void set(int id, boolean runs, long value, int total) {
        Entry entry = find(id);
        if (entry == null) return;
        entry.state = runs ? State.RUNNING : State.PAUSED;
        if (runs) entry.endsAt = value;
        else entry.remaining = value;
        entry.steadyEnd = -1;
        entry.restored = false;
        entry.belled = true;
        if (entry.foreign) entry.total = total;
    }

    /** A timer has been in the list under another number, which goes: this one takes its place, with all that became of it. */
    void replace(int standIn, int id) {
        Entry from = find(standIn);
        Entry to = find(id);
        if (from == null || to == null) return;
        to.state = from.state;
        to.endsAt = from.endsAt;
        to.steadyEnd = from.steadyEnd;
        to.remaining = from.remaining;
        to.rangAt = from.rangAt;
        to.belled = from.belled;
        to.muted = from.muted;
        to.restored = false;
        entries.remove(from);
    }

    /** The kiosk rings this one now, so nothing sounds here. True when it was not ringing yet. */
    boolean ring(int id, long now) {
        Entry entry = find(id);
        if (entry == null) return false;
        entry.belled = true;
        if (entry.state == State.RINGING) return false;
        entry.state = State.RINGING;
        entry.rangAt = now;
        entry.muted = false;
        return true;
    }

    /** The kiosk has nothing more to do with this one. From here on it counts and rings here, like any other. */
    void keep(int id) {
        Entry entry = find(id);
        if (entry == null) return;
        entry.foreign = false;
        entry.belled = false;
    }

    /**
     * The tablet's clock can be set under a running timer: one with no battery starts with it far behind and learns the time
     * later. A timer started here goes on counting what it had left. One from before a restart ends at a time on the wall
     * clock, so it waits for the clock to be set, and may then turn out to have ended long ago. Those that ended more than
     * late milliseconds ago are gone, and their number is returned. An elapsed below zero means there is no steady clock.
     */
    int steady(long now, long elapsed, long late) {
        if (elapsed < 0) return 0;
        int gone = 0;
        for (int i = entries.size() - 1; i >= 0; i--) {
            Entry entry = entries.get(i);
            if (entry.state == State.RINGING && entry.rangAt > now) {
                // The clock was set back since. A restart must not wait for that time to come again.
                entry.rangAt = now;
                moved = true;
            }
            if (entry.state != State.RUNNING) continue;
            long byWall = entry.endsAt - now;
            if (entry.steadyEnd < 0) {
                entry.steadyEnd = elapsed + byWall;
                continue;
            }
            long bySteady = entry.steadyEnd - elapsed;
            if (Math.abs(byWall - bySteady) < CLOCK_SET_MS) continue;
            // An end from before a restart that was taken on a clock at its floor says nothing on a clock that is right.
            if (!entry.restored || entry.endsAt < SET_CLOCKS_FROM) {
                entry.endsAt = now + bySteady;
                entry.restored = false;
                moved = true;
                continue;
            }
            entry.restored = false;
            entry.steadyEnd = elapsed + byWall;
            if (byWall < -late) {
                entries.remove(i);
                gone++;
            }
        }
        return gone;
    }

    /** Whether steady moved a timer since the last time this was asked. */
    boolean takeMoved() {
        boolean was = moved;
        moved = false;
        return was;
    }

    boolean pause(int id, long now) {
        Entry entry = find(id);
        if (entry == null || entry.state != State.RUNNING) return false;
        entry.remaining = Math.max(0, entry.endsAt - now);
        entry.state = State.PAUSED;
        return true;
    }

    boolean resume(int id, long now) {
        Entry entry = find(id);
        if (entry == null || entry.state != State.PAUSED) return false;
        entry.endsAt = now + entry.remaining;
        entry.steadyEnd = -1;
        entry.state = State.RUNNING;
        return true;
    }

    /** Add or take away seconds. A timer taken below zero rings at once, and a ringing one starts again for that long. */
    boolean add(int id, int seconds, long now) {
        Entry entry = find(id);
        if (entry == null) return false;
        if (entry.state == State.RINGING) {
            if (seconds <= 0) return false;
            entry.state = State.RUNNING;
            entry.endsAt = now + seconds * 1000L;
            entry.steadyEnd = -1;
            entry.restored = false;
            entry.belled = false;
            return true;
        }
        if (entry.state == State.PAUSED) {
            entry.remaining = Math.max(0, entry.remaining + seconds * 1000L);
        } else {
            entry.endsAt = Math.max(now, entry.endsAt + seconds * 1000L);
            entry.steadyEnd = -1;
        }
        return true;
    }

    /** Cancel a timer, or silence it while it rings. */
    boolean cancel(int id) {
        Entry entry = find(id);
        return entry != null && entries.remove(entry);
    }

    /** Silence and remove every ringing timer. Returns how many there were. */
    int dismissRinging() {
        int count = 0;
        for (int i = entries.size() - 1; i >= 0; i--) {
            if (entries.get(i).state == State.RINGING) {
                entries.remove(i);
                count++;
            }
        }
        return count;
    }

    /**
     * Move running timers whose time is up to ringing. Returns the ones that started ringing now. One that the kiosk is to
     * ring gets here only when the kiosk is late, and then it sounds here.
     */
    List<Timer> due(long now) {
        List<Timer> rang = new ArrayList<>();
        for (Entry entry : entries) {
            if (entry.state == State.RUNNING && rings(entry) <= now) {
                entry.state = State.RINGING;
                entry.rangAt = now;
                entry.belled = false;
                entry.muted = false;
                rang.add(snapshot(entry, now, null));
            }
        }
        return rang;
    }

    /** When the next running timer rings here, or -1 when none runs. */
    long nextDue() {
        long next = -1;
        for (Entry entry : entries) {
            if (entry.state == State.RUNNING && (next < 0 || rings(entry) < next)) next = rings(entry);
        }
        return next;
    }

    private static long rings(Entry entry) {
        return entry.belled ? entry.endsAt + BELL_MS : entry.endsAt;
    }

    boolean ringing() {
        for (Entry entry : entries) if (entry.state == State.RINGING) return true;
        return false;
    }

    /** Whether one rings that the kiosk does not ring, silenced or not. */
    boolean ringsHere() {
        for (Entry entry : entries) if (entry.state == State.RINGING && !entry.belled) return true;
        return false;
    }

    /** Whether one of those is not silenced, so that something is to be heard from here. */
    boolean sounds() {
        for (Entry entry : entries) if (entry.state == State.RINGING && !entry.belled && !entry.muted) return true;
        return false;
    }

    /** Silence the ones that ring here. They stay on show. False when they all were silenced before. */
    boolean hush() {
        boolean sounded = sounds();
        for (Entry entry : entries) if (entry.state == State.RINGING && !entry.belled) entry.muted = true;
        return sounded;
    }

    /** Whether any timer exists: the screen stays on and the timer bar shows while one does. */
    boolean any() {
        return !entries.isEmpty();
    }

    /** Ringing first, then by time left, so the most urgent is first. */
    List<Timer> list(long now) {
        return list(now, null);
    }

    /** The same, with the recipe open now, so that the timers of any other recipe say which one they belong to. */
    List<Timer> list(long now, String current) {
        List<Timer> list = new ArrayList<>();
        for (Entry entry : entries) list.add(snapshot(entry, now, current));
        Collections.sort(list, (a, b) -> {
            if (a.state == State.RINGING || b.state == State.RINGING) {
                if (a.state != b.state) return a.state == State.RINGING ? -1 : 1;
            }
            if (a.left != b.left) return Integer.compare(a.left, b.left);
            return Integer.compare(a.id, b.id);
        });
        return list;
    }

    /** This one as it stands now, or null when it is gone. */
    Timer get(int id, long now) {
        Entry entry = find(id);
        return entry == null ? null : snapshot(entry, now, null);
    }

    void clear() {
        entries.clear();
    }

    private Entry find(int id) {
        for (Entry entry : entries) if (entry.id == id) return entry;
        return null;
    }

    private static Timer snapshot(Entry entry, long now, String current) {
        long millis;
        long value;
        if (entry.state == State.RUNNING) {
            millis = Math.max(0, entry.endsAt - now);
            value = entry.endsAt;
        } else if (entry.state == State.PAUSED) {
            millis = entry.remaining;
            value = entry.remaining;
        } else {
            millis = 0;
            value = entry.rangAt;
        }
        int left = (int) ((millis + 999) / 1000);
        // Another kiosk's says so everywhere: what it times is not in this kitchen.
        String from = !entry.origin.isEmpty() ? entry.origin : current != null && !entry.recipe.equals(current) ? entry.recipeName : "";
        return new Timer(entry.id, entry.label, entry.total, entry.state, left, entry.recipe, entry.step, value, from, entry.foreign, entry.belled);
    }
}

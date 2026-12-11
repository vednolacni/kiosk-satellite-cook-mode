// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Starts and follows timers through the kiosk's own, and says when Cook Mode must keep one itself. It knows nothing of
 * Android or of Cook: the kiosk comes in as KioskTimers, the time as a Clock. One tap makes one timer, so a start the
 * kiosk did not answer well waits a while for its timer to show up before an own one takes its place.
 * Calls from Cook come under its lock. The kiosk's callbacks come on another thread, so every method holds this one's.
 */
final class KioskFollower {
    /** The longest timer the kiosk starts, a day less a second. */
    static final int MAX_SECONDS = 86399;
    /** The longest name the kiosk keeps. */
    static final int NAME_LENGTH = 40;
    /** How long a start that failed or timed out waits for its timer to show up, before an own one takes its place. */
    static final long FALLBACK_WAIT_MS = 4_000L;
    /** The kiosk answers a command within this long. A start with no answer by then is treated as failed. */
    static final long COMMAND_TIMEOUT_MS = 8_000L;
    /** How long a start the kiosk accepted waits for its timer. After that it is let go and its timer is no longer Cook Mode's. */
    static final long ACCEPTED_KEEP_MS = 60_000L;

    /** One timer as the kiosk lists it. */
    static final class Remote {
        final String id;
        final String name;
        final int duration;
        final int remaining;
        final Timers.State state;
        /** The kiosk that shares it, or empty for this kiosk's own. */
        final String origin;
        final boolean canEdit;
        /** In epoch milliseconds on this kiosk's clock, or -1 while it is paused or rings. */
        final long endsAt;

        Remote(String id, String name, int duration, int remaining, Timers.State state, String origin, boolean canEdit, long endsAt) {
            this.id = id;
            this.name = name;
            this.duration = duration;
            this.remaining = remaining;
            this.state = state;
            this.origin = origin;
            this.canEdit = canEdit;
            this.endsAt = endsAt;
        }

        /** Whole seconds left, rounded up, from the end the kiosk named, since it sends nothing while a timer only runs down. */
        int left(long now) {
            if (state == Timers.State.RINGING) return 0;
            if (state == Timers.State.PAUSED || endsAt < 0) return remaining;
            return (int) (Math.max(0, endsAt - now) + 999) / 1000;
        }
    }

    /** The recipe and step a timer Cook Mode started belongs to. */
    static final class Link {
        final String recipe;
        final String recipeName;
        final int step;
        /**
         * The length it was asked for, which a press on the step's chip is compared with. The kiosk's own length starts over
         * when the time is changed. Zero for a link from a saved session, until the kiosk has said what the timer holds.
         */
        final int seconds;

        Link(String recipe, String recipeName, int step, int seconds) {
            this.recipe = recipe;
            this.recipeName = recipeName;
            this.step = step;
            this.seconds = seconds;
        }
    }

    /** A timer asked for at a tap, with what an own one needs if it comes to that. */
    static final class Start {
        final String label;
        final int seconds;
        final String recipe;
        final String recipeName;
        final int step;
        /** The tap, in epoch milliseconds. An own timer counts from here and not from when it was given up on. */
        final long at;

        Start(String label, int seconds, String recipe, String recipeName, int step, long at) {
            this.label = label;
            this.seconds = seconds;
            this.recipe = recipe;
            this.recipeName = recipeName;
            this.step = step;
            this.at = at;
        }

        /** The name the kiosk gets and shows. */
        String name() {
            return label.length() > NAME_LENGTH ? label.substring(0, NAME_LENGTH) : label;
        }
    }

    private static final class Waiting {
        final Start start;
        /** The kiosk started it, so there is no giving up on it for an own one. */
        boolean accepted;
        /** The kiosk said it could not, and an own timer takes over once the wait is over. */
        boolean failed;
        /** When it is let go, or while it has not been accepted, given up on for an own timer. */
        long until;

        Waiting(Start start, long until) {
            this.start = start;
            this.until = until;
        }
    }

    /** A start that gave up on the kiosk, and the own timer made for it, in case the kiosk's timer comes after all. */
    static final class Fallen {
        final Start start;
        final int ownId;
        final long until;

        Fallen(Start start, int ownId, long until) {
            this.start = start;
            this.ownId = ownId;
            this.until = until;
        }
    }

    private final KioskTimers kiosk;
    private final Clock clock;
    private final Runnable changed;
    private boolean following;
    /** Bumps with each change of the option, so an answer to an older read is not taken for the latest. */
    private int generation;
    /** Some state, from a read or an event, has come. Until then nothing is known of the kiosk's timers, nor whether it can start one. */
    private boolean known;
    /** An event has come, which is newer than any read. */
    private boolean live;
    private boolean canStart;
    private List<Remote> timers = new ArrayList<>();
    /** The ids seen so far. A timer with another id is new, and may be one asked for. */
    private final Set<String> seen = new HashSet<>();
    private final Map<String, Link> links = new LinkedHashMap<>();
    /** Links from before a restart, kept until the first state says which timers are still there. */
    private Map<String, Link> held = new HashMap<>();
    private final List<Waiting> waiting = new ArrayList<>();
    private final List<Fallen> fallen = new ArrayList<>();
    /** The fallen back starts whose timer came from the kiosk after all, until Cook has dealt with their own timers. */
    private final List<Fallen> late = new ArrayList<>();
    private int rang;

    /** The callback is told of every change that does not come from a call, and runs outside this lock. */
    KioskFollower(KioskTimers kiosk, Clock clock, Runnable changed) {
        this.kiosk = kiosk;
        this.clock = clock;
        this.changed = changed;
    }

    /** Subscribe and read once. False when the kiosk is too old, and then everything stays with the plugin's own timers. */
    synchronized boolean follow() {
        if (following) return true;
        if (!kiosk.subscribe()) return false;
        following = true;
        known = false;
        live = false;
        canStart = false;
        int current = ++generation;
        kiosk.read((ok, data) -> {
            synchronized (KioskFollower.this) {
                // A later event is newer than this read, and a change of the option makes it stale.
                if (!following || current != generation || live || !ok || !(data instanceof Map)) return;
                apply(Json.object(data));
            }
            changed.run();
        });
        return true;
    }

    /** Stop following. The starts that failed and were waiting come back, to be given to an own timer. Timers already running stay where they are. */
    synchronized List<Start> unfollow() {
        List<Start> failed = new ArrayList<>();
        for (Waiting wait : waiting) if (wait.failed) failed.add(wait.start);
        waiting.clear();
        fallen.clear();
        late.clear();
        if (following) kiosk.unsubscribe();
        following = false;
        generation++;
        known = false;
        live = false;
        timers = new ArrayList<>();
        seen.clear();
        links.clear();
        held = new HashMap<>();
        rang = 0;
        return failed;
    }

    synchronized boolean following() {
        return following;
    }

    /** A timers.state event. */
    synchronized void event(Object payload) {
        if (!following) return;
        live = true;
        apply(Json.object(payload));
    }

    /** Whether a timer of this length is asked of the kiosk rather than started here. */
    synchronized boolean canTake(int seconds) {
        return following && known && canStart && seconds >= 1 && seconds <= MAX_SECONDS;
    }

    /** Ask the kiosk for a timer. Call only after canTake. */
    synchronized void start(Start start) {
        long now = clock.millis();
        Waiting wait = new Waiting(start, now + COMMAND_TIMEOUT_MS + FALLBACK_WAIT_MS);
        waiting.add(wait);
        kiosk.start(start.name(), start.seconds, ok -> {
            synchronized (KioskFollower.this) {
                if (!waiting.contains(wait)) return;
                if (ok) {
                    // Never an own timer for this tap now: the kiosk has one, and it shows up with an event.
                    wait.accepted = true;
                    wait.until = start.at + ACCEPTED_KEEP_MS;
                } else {
                    // A timeout can still start the timer later, so this waits for it too.
                    wait.failed = true;
                    wait.until = Math.min(wait.until, clock.millis() + FALLBACK_WAIT_MS);
                }
            }
            changed.run();
        });
    }

    /** The starts that gave up on the kiosk and now need an own timer, once each. Accepted ones that never showed are let go. */
    synchronized List<Start> due() {
        long now = clock.millis();
        List<Start> own = new ArrayList<>();
        for (Iterator<Waiting> each = waiting.iterator(); each.hasNext();) {
            Waiting wait = each.next();
            if (wait.until > now) continue;
            each.remove();
            if (!wait.accepted) own.add(wait.start);
        }
        return own;
    }

    /** Cook made an own timer for a start that gave up. If the kiosk's timer still comes, that start's timer is late. */
    synchronized void fellBack(Start start, int ownId) {
        fallen.add(new Fallen(start, ownId, clock.millis() + ACCEPTED_KEEP_MS));
    }

    /** The own timers made for starts whose kiosk timer came after all, once each. Cook decides what to do with them. */
    synchronized List<Fallen> takeLate() {
        List<Fallen> taken = new ArrayList<>(late);
        late.clear();
        return taken;
    }

    /** When the next wait ends in epoch milliseconds, or -1 when none waits. */
    synchronized long nextDue() {
        long next = -1;
        for (Waiting wait : waiting) if (next < 0 || wait.until < next) next = wait.until;
        return next;
    }

    /** Whether a timer for this step and length is on its way, so a second press does not ask for another. */
    synchronized boolean asked(String recipe, int step, int seconds) {
        for (Waiting wait : waiting) {
            Start start = wait.start;
            if (start.seconds == seconds && start.step == step && start.recipe.equals(recipe)) return true;
        }
        return false;
    }

    /** How many timers Cook Mode started or is starting, which count against the limit of timers. */
    synchronized int started() {
        return links.size() + waiting.size();
    }

    /** Every timer the kiosk has, the ringing ones first. */
    synchronized List<Remote> timers() {
        return new ArrayList<>(timers);
    }

    synchronized Link link(String id) {
        return links.get(id);
    }

    synchronized Remote find(String id) {
        for (Remote remote : timers) if (remote.id.equals(id)) return remote;
        return null;
    }

    synchronized boolean ringing() {
        for (Remote remote : timers) if (remote.state == Timers.State.RINGING) return true;
        return false;
    }

    /** The ids of the timers Cook Mode started, with where they belong, for saving. Links not yet checked against the kiosk are kept too. */
    synchronized Map<String, Link> links() {
        Map<String, Link> all = new LinkedHashMap<>(links);
        for (Map.Entry<String, Link> link : held.entrySet()) if (!all.containsKey(link.getKey())) all.put(link.getKey(), link.getValue());
        return all;
    }

    /** Links from a saved session. Those whose timer the kiosk no longer has are dropped, once it has said. */
    synchronized void restore(Map<String, Link> saved) {
        if (!following) return;
        if (!known) {
            held.putAll(saved);
            return;
        }
        for (Map.Entry<String, Link> link : saved.entrySet()) {
            Remote remote = find(link.getKey());
            if (remote != null && !links.containsKey(link.getKey())) links.put(link.getKey(), adopt(link.getValue(), remote));
        }
    }

    /** A link from a saved session, with the length the kiosk now says the timer has. */
    private static Link adopt(Link saved, Remote remote) {
        return new Link(saved.recipe, saved.recipeName, saved.step, remote.duration);
    }

    /** How many timers started to ring since this was last asked. */
    synchronized int takeRang() {
        int count = rang;
        rang = 0;
        return count;
    }

    // Controls.

    synchronized void pause(String id) {
        Remote remote = find(id);
        if (remote != null && remote.state == Timers.State.RUNNING) kiosk.control(id, "pause");
    }

    synchronized void resume(String id) {
        Remote remote = find(id);
        if (remote != null && remote.state == Timers.State.PAUSED) kiosk.control(id, "resume");
    }

    synchronized void cancel(String id) {
        if (find(id) != null) kiosk.control(id, "cancel");
    }

    /** Stop every ring the kiosk has going. */
    synchronized void dismissRinging() {
        for (Remote remote : timers) if (remote.state == Timers.State.RINGING) kiosk.control(remote.id, "dismiss");
    }

    /**
     * A minute more or less, on a timer that can be changed. What it has left comes from the kiosk, and the new time stays
     * within what the kiosk takes. The kiosk does not say what a time does to a ringing timer, so a ringing one is only
     * ever given more, from zero, as starting it again for that long.
     */
    synchronized void add(String id, int seconds) {
        Remote remote = find(id);
        if (remote == null || !remote.canEdit) return;
        if (remote.state == Timers.State.RINGING && seconds <= 0) return;
        int left = Math.max(1, Math.min(MAX_SECONDS, remote.left(clock.millis()) + seconds));
        kiosk.setRemaining(id, left);
    }

    // The state.

    private void apply(Map<String, Object> state) {
        boolean first = !known;
        known = true;
        long now = clock.millis();
        canStart = Json.bool(state.get("canStart"), false);
        List<Remote> list = new ArrayList<>();
        for (Object item : Json.list(state.get("timers"))) {
            Remote remote = remote(Json.object(item), now);
            if (remote != null) list.add(remote);
        }
        Set<String> present = new HashSet<>();
        for (Remote remote : list) {
            present.add(remote.id);
            boolean ringsNow = remote.state == Timers.State.RINGING;
            if (first) {
                // What was there before is no new timer, and is not rung for.
                seen.add(remote.id);
                continue;
            }
            if (!seen.add(remote.id)) {
                if (ringsNow && !rings(remote.id)) rang++;
                continue;
            }
            if (ringsNow) rang++;
            Waiting match = match(remote);
            if (match != null) {
                waiting.remove(match);
                links.put(remote.id, link(match.start));
            } else {
                // A timer that came after the wait. It is this kiosk's own, and the one of ours is the extra one.
                Fallen after = after(remote);
                if (after != null) {
                    fallen.remove(after);
                    late.add(after);
                    links.put(remote.id, link(after.start));
                }
            }
        }
        if (first) {
            for (Remote remote : list) {
                Link link = held.get(remote.id);
                if (link != null) links.put(remote.id, adopt(link, remote));
            }
            held = new HashMap<>();
        }
        seen.retainAll(present);
        links.keySet().retainAll(present);
        timers = list;
    }

    private static Link link(Start start) {
        return new Link(start.recipe, start.recipeName, start.step, start.seconds);
    }

    /** The oldest fallen back start, not too long ago, that has this timer's name and length. */
    private Fallen after(Remote remote) {
        if (!remote.origin.isEmpty()) return null;
        long now = clock.millis();
        for (Iterator<Fallen> each = fallen.iterator(); each.hasNext();) {
            Fallen back = each.next();
            if (back.until <= now) {
                each.remove();
            } else if (back.start.name().equals(remote.name) && back.start.seconds == remote.duration) {
                return back;
            }
        }
        return null;
    }

    /** Whether the timer was already ringing in the list before this one. */
    private boolean rings(String id) {
        for (Remote before : timers) if (before.id.equals(id)) return before.state == Timers.State.RINGING;
        return false;
    }

    /** The oldest start waiting that has this timer's name and length. A timer another kiosk shares is never one of ours. */
    private Waiting match(Remote remote) {
        if (!remote.origin.isEmpty()) return null;
        for (Waiting wait : waiting) {
            if (wait.start.name().equals(remote.name) && wait.start.seconds == remote.duration) return wait;
        }
        return null;
    }

    private static Remote remote(Map<String, Object> item, long now) {
        String id = Json.text(item.get("id"));
        if (id.isEmpty()) return null;
        boolean finished = Json.bool(item.get("finished"), false);
        Timers.State state = finished ? Timers.State.RINGING : Json.bool(item.get("active"), false) ? Timers.State.RUNNING : Timers.State.PAUSED;
        Object ends = item.get("endsAt");
        int remaining = (int) Json.integer(item.get("remaining"), 0);
        // A running timer with no end has what it had left when the kiosk sent it.
        long endsAt = ends instanceof Number ? ((Number) ends).longValue() : state == Timers.State.RUNNING ? now + remaining * 1000L : -1;
        return new Remote(id, Json.text(item.get("name")), (int) Json.integer(item.get("duration"), 0), remaining, state,
            Json.text(item.get("origin")), Json.bool(item.get("canEdit"), false), endsAt);
    }
}

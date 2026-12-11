// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

/**
 * What Cook Mode needs from the kiosk's own timers, which Kiosk Satellite 2026.12.11 and later offers. The plugin
 * works through HostKioskTimers, and the tests stand in their own. Callbacks may come on any thread.
 */
interface KioskTimers {
    /** The answer to a read: the kiosk's timers as it sends them, or not ok. */
    interface Reply {
        void onResult(boolean ok, Object data);
    }

    /** The answer to a start: whether the kiosk started the timer. */
    interface Started {
        void onResult(boolean ok);
    }

    /** Follow the timers.state event. False when this kiosk is too old to have it. */
    boolean subscribe();

    void unsubscribe();

    /** Every timer now, as getTimers answers. */
    void read(Reply reply);

    /** Start a timer with this name and length. The timer comes with the next event, not with the answer. */
    void start(String name, int seconds, Started started);

    /** Pause, resume, cancel or dismiss, sent at once, without waiting for an answer. */
    void control(String id, String action);

    /** Set the time left on a timer that can be changed. */
    void setRemaining(String id, int seconds);
}

// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import me.jxl.kiosk.plugins.PluginHost;

/** The kiosk's timers through its host commands. An older kiosk refuses them, which shows as a failed call. */
final class HostKioskTimers implements KioskTimers {
    static final String EVENT = "timers.state";

    private final PluginHost host;

    HostKioskTimers(PluginHost host) {
        this.host = host;
    }

    @Override public boolean subscribe() {
        try {
            host.subscribe(EVENT);
            return true;
        } catch (IllegalArgumentException | UnsupportedOperationException older) {
            return false;
        }
    }

    @Override public void unsubscribe() {
        try {
            host.unsubscribe(EVENT);
        } catch (IllegalArgumentException | UnsupportedOperationException older) {
            // It was never subscribed.
        }
    }

    @Override public void read(Reply reply) {
        try {
            host.executeCommand("getTimers", Collections.<String, Object>emptyMap(), (ok, data, error) -> reply.onResult(ok, data));
        } catch (RuntimeException refused) {
            reply.onResult(false, null);
        }
    }

    @Override public void start(String name, int seconds, Started started) {
        // Arguments go as text, like setVolume's percent.
        Map<String, Object> arguments = new HashMap<>();
        arguments.put("seconds", String.valueOf(seconds));
        arguments.put("name", name);
        try {
            host.executeCommand("startTimer", arguments, (ok, data, error) -> started.onResult(ok));
        } catch (RuntimeException refused) {
            started.onResult(false);
        }
    }

    @Override public void control(String id, String action) {
        Map<String, Object> arguments = new HashMap<>();
        arguments.put("id", id);
        arguments.put("action", action);
        send("controlTimer", arguments);
    }

    @Override public void setRemaining(String id, int seconds) {
        Map<String, Object> arguments = new HashMap<>();
        arguments.put("id", id);
        arguments.put("seconds", String.valueOf(seconds));
        send("setTimerRemaining", arguments);
    }

    private void send(String command, Map<String, Object> arguments) {
        try {
            host.executeCommand(command, arguments, (ok, data, error) -> {});
        } catch (RuntimeException refused) {
            // The next event shows the timer as it is, so a refused change simply does not happen.
        }
    }
}

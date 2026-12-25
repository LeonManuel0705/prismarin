// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.network;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.prismarin.api.admin.MaintenanceOverview;
import net.prismarin.api.admin.MaintenancePhaseEvent;
import net.prismarin.api.admin.MaintenanceWindow;
import net.prismarin.api.messaging.MessageBus;

public final class MaintenanceMirror {

    public static final Duration RESEND = Duration.ofSeconds(30);
    static final Duration EXPIRY = RESEND.multipliedBy(4);
    static final Duration OVERTAKEN = Duration.ofMinutes(1);
    static final int REMEMBERED = 1_000;
    private static final String NETWORK = "";

    private record Received(MaintenanceView view, Instant at) {
    }

    private record Shown(String target, boolean active) {
    }

    private final Consumer<MaintenancePhaseEvent> phases;
    private final boolean repeated;
    private final Clock clock;
    private final Map<String, Received> views = new LinkedHashMap<>();
    private final Set<String> seen = new LinkedHashSet<>();
    private volatile Runnable look = () -> { };

    public MaintenanceMirror(Consumer<MaintenancePhaseEvent> phases, boolean repeated, Clock clock) {
        this.phases = phases;
        this.repeated = repeated;
        this.clock = clock;
    }

    public void lookWith(Runnable jobs) {
        look = jobs;
    }

    public void start(MessageBus bus) {
        bus.subscribe(MaintenanceWire.CHANNEL, message ->
                accept(JsonParser.parseString(message.payloadJson()).getAsJsonObject()));
        bus.publish(MaintenanceWire.CHANNEL, MaintenanceWire.query().toString());
    }

    public void accept(JsonObject message) {
        switch (MaintenanceWire.event(message)) {
            case MaintenanceWire.PHASE -> MaintenanceWire.phase(message, clock.millis()).filter(this::unseen)
                    .ifPresent(phases);
            case MaintenanceWire.VIEW -> keep(MaintenanceWire.view(message, clock.millis()));
            case MaintenanceWire.LOOK -> look.run();
            default -> {
            }
        }
    }

    public synchronized MaintenanceOverview current() {
        Instant now = clock.instant();
        if (repeated) {
            views.values().removeIf(received -> older(received, EXPIRY, now));
        }
        Set<Shown> shown = new HashSet<>();
        List<MaintenanceWindow> windows = new ArrayList<>();
        for (Received received : views.values()) {
            Set<Shown> own = new HashSet<>();
            for (MaintenanceWindow window : received.view().overview().windows()) {
                Shown key = new Shown(window.target().id(), window.active());
                boolean over = window.end().filter(end -> !end.isAfter(now)).isPresent();
                if (!over && !shown.contains(key)) {
                    windows.add(window);
                    own.add(key);
                }
            }
            shown.addAll(own);
        }
        return new MaintenanceOverview(windows);
    }

    private synchronized void keep(MaintenanceView view) {
        Instant now = clock.instant();
        String source = view.shared() ? NETWORK : view.proxy();
        Received known = views.get(source);
        if (known != null && view.shared() && view.revision() < known.view().revision()
                && !older(known, OVERTAKEN, now)) {
            return;
        }
        if (view.shared() || !repeated) {
            views.clear();
        }
        views.put(source, new Received(view, now));
    }

    private static boolean older(Received received, Duration age, Instant now) {
        return Duration.between(received.at(), now).abs().compareTo(age) > 0;
    }

    private synchronized boolean unseen(MaintenancePhaseEvent event) {
        if (!seen.add(event.id())) {
            return false;
        }
        if (seen.size() > REMEMBERED) {
            seen.remove(seen.iterator().next());
        }
        return true;
    }
}

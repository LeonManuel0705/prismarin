// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import java.time.Instant;
import java.util.Objects;

public record MaintenanceNotice(String id, Phase phase, Scope scope, String target, String kind, String reason,
                                Instant start, Instant end, Instant at, String actor) {

    public enum Phase {
        SCHEDULED(DiscordEvent.MAINTENANCE_SCHEDULED),
        STARTED(DiscordEvent.MAINTENANCE_STARTED),
        EXTENDED(DiscordEvent.MAINTENANCE_EXTENDED),
        ENDED(DiscordEvent.MAINTENANCE_ENDED),
        CANCELLED(DiscordEvent.MAINTENANCE_CANCELLED);

        private final DiscordEvent event;

        Phase(DiscordEvent event) {
            this.event = event;
        }

        DiscordEvent event() {
            return event;
        }
    }

    public enum Scope {
        NETWORK,
        GROUP,
        SERVER
    }

    public MaintenanceNotice {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(phase, "phase");
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(at, "at");
        target = target == null ? "" : target;
        kind = kind == null ? "" : kind;
        reason = reason == null ? "" : reason;
        actor = actor == null ? "" : actor;
    }

    String key() {
        String key = "maintenance:" + id + ":" + phase.event().id();
        return phase == Phase.EXTENDED && end != null ? key + ":" + end.toEpochMilli() : key;
    }
}

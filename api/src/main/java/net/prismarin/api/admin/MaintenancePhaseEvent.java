// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.admin;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import net.prismarin.api.event.PrismarinEvent;

public record MaintenancePhaseEvent(String id, String maintenanceId, MaintenancePhase phase,
                                    MaintenanceTarget target, String kind, String reason, Instant start,
                                    Optional<Instant> end, Instant at, String actor, boolean automatic,
                                    boolean blockOnly) implements PrismarinEvent {

    public MaintenancePhaseEvent {
        Objects.requireNonNull(id, "id");
        maintenanceId = maintenanceId == null ? "" : maintenanceId;
        Objects.requireNonNull(phase, "phase");
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(start, "start");
        Objects.requireNonNull(at, "at");
        kind = kind == null ? "" : kind;
        reason = reason == null ? "" : reason;
        end = end == null ? Optional.empty() : end;
        actor = actor == null ? "" : actor;
    }
}

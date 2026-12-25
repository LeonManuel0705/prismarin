// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import net.prismarin.api.admin.MaintenancePhase;
import net.prismarin.api.admin.MaintenancePhaseEvent;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.api.event.PrismarinEvent;

public record MaintenanceTransition(String id, String maintenanceId, Type type, MaintenanceTarget target,
                                    String kind, String reason, long start, long end, long at, String actor,
                                    boolean automatic, boolean blockOnly) implements PrismarinEvent {

    public enum Type {
        SCHEDULED,
        STARTED,
        EXTENDED,
        ENDED,
        CANCELLED;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        static Optional<Type> byId(String id) {
            for (Type type : values()) {
                if (type.id().equals(id)) {
                    return Optional.of(type);
                }
            }
            return Optional.empty();
        }
    }

    MaintenancePhaseEvent event() {
        return new MaintenancePhaseEvent(id, maintenanceId, MaintenancePhase.valueOf(type.name()), target, kind,
                reason, Instant.ofEpochMilli(start),
                end == MaintenanceEntry.OPEN_END ? Optional.empty() : Optional.of(Instant.ofEpochMilli(end)),
                Instant.ofEpochMilli(at), actor, automatic, blockOnly);
    }

    static MaintenanceTransition of(String id, Type type, MaintenanceEntry entry, long at, String actor,
                                    boolean automatic) {
        return new MaintenanceTransition(id, entry.id(), type, entry.target(), entry.kind(), entry.reason(),
                entry.startAt(), entry.endAt(), at, actor, automatic, entry.blockOnly());
    }
}

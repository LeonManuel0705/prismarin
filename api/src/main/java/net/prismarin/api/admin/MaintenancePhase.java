// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.admin;

import java.util.Locale;
import java.util.Optional;

public enum MaintenancePhase {
    SCHEDULED,
    STARTED,
    EXTENDED,
    ENDED,
    CANCELLED;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<MaintenancePhase> byId(String id) {
        for (MaintenancePhase phase : values()) {
            if (phase.id().equals(id)) {
                return Optional.of(phase);
            }
        }
        return Optional.empty();
    }
}

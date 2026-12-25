// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.admin;

import java.util.Objects;
import net.prismarin.api.event.PrismarinEvent;

public record MaintenanceChangedEvent(MaintenanceState state, String actor) implements PrismarinEvent {

    public MaintenanceChangedEvent {
        Objects.requireNonNull(state, "state");
        actor = actor == null ? "" : actor;
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.staff;

import java.util.UUID;
import net.prismarin.api.event.PrismarinEvent;

public record StaffModeChangedEvent(UUID player, boolean enabled, boolean nicked, boolean vanished)
        implements PrismarinEvent {
}

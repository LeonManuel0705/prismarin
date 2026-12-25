// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.home;

import java.util.Objects;
import java.util.UUID;
import net.prismarin.api.event.PrismarinEvent;

public record HomeDeletedEvent(UUID player, Home home) implements PrismarinEvent {

    public HomeDeletedEvent {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(home, "home");
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.playtime;

import java.util.Objects;
import java.util.UUID;
import net.prismarin.api.event.PrismarinEvent;

public record AfkChangedEvent(UUID player, boolean afk, long idleMillis) implements PrismarinEvent {

    public AfkChangedEvent {
        Objects.requireNonNull(player, "player");
        idleMillis = Math.max(0L, idleMillis);
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.spawn;

import java.util.Objects;
import net.prismarin.api.event.PrismarinEvent;
import net.prismarin.api.teleport.NetworkLocation;

public record SpawnSetEvent(NetworkLocation spawn) implements PrismarinEvent {

    public SpawnSetEvent {
        Objects.requireNonNull(spawn, "spawn");
    }
}

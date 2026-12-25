// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.stats;

import java.util.Objects;
import net.prismarin.api.event.PrismarinEvent;

public record StatChangedEvent(StatChange change) implements PrismarinEvent {

    public StatChangedEvent {
        Objects.requireNonNull(change, "change");
    }
}

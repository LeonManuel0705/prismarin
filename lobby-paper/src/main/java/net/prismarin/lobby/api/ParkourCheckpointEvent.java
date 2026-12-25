// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.api;

import java.util.Objects;
import java.util.UUID;
import net.prismarin.api.event.PrismarinEvent;

public record ParkourCheckpointEvent(UUID player, String course, int checkpoint, int checkpoints,
                                     long elapsedMillis) implements PrismarinEvent {

    public ParkourCheckpointEvent {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(course, "course");
        if (checkpoint < 1 || checkpoint > checkpoints) {
            throw new IllegalArgumentException("checkpoint " + checkpoint + " is not between 1 and " + checkpoints);
        }
        elapsedMillis = Math.max(0L, elapsedMillis);
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.api;

import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import net.prismarin.api.event.PrismarinEvent;

public record ParkourCancelEvent(UUID player, String course, Reason reason, long elapsedMillis)
        implements PrismarinEvent {

    public enum Reason {
        LEFT,
        FLIGHT,
        RIPTIDE,
        EFFECT,
        GAMEMODE,
        TELEPORT,
        WORLD,
        DEATH,
        QUIT,
        OTHER_COURSE,
        COURSE_CHANGED,
        SHUTDOWN,
        PLUGIN;

        public String id() {
            return name().toLowerCase(Locale.ROOT).replace('_', '-');
        }
    }

    public ParkourCancelEvent {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(course, "course");
        Objects.requireNonNull(reason, "reason");
        elapsedMillis = Math.max(0L, elapsedMillis);
    }
}

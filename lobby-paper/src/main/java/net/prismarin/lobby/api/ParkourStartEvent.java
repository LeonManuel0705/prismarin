// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.api;

import java.util.Objects;
import java.util.UUID;
import net.prismarin.api.event.Cancellable;
import net.prismarin.api.event.PrismarinEvent;

public final class ParkourStartEvent implements PrismarinEvent, Cancellable {

    private final UUID player;
    private final String course;
    private final boolean restart;
    private volatile boolean cancelled;

    public ParkourStartEvent(UUID player, String course, boolean restart) {
        this.player = Objects.requireNonNull(player, "player");
        this.course = Objects.requireNonNull(course, "course");
        this.restart = restart;
    }

    public UUID player() {
        return player;
    }

    public String course() {
        return course;
    }

    public boolean restart() {
        return restart;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancelled) {
        this.cancelled = cancelled;
    }
}

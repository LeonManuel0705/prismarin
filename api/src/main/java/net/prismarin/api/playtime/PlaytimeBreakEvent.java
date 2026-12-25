// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.playtime;

import java.util.Objects;
import java.util.UUID;
import net.prismarin.api.event.Cancellable;
import net.prismarin.api.event.PrismarinEvent;

public final class PlaytimeBreakEvent implements PrismarinEvent, Cancellable {

    private final UUID player;
    private final long minutes;
    private final long streakSeconds;
    private volatile String message;
    private volatile boolean cancelled;

    public PlaytimeBreakEvent(UUID player, long minutes, long streakSeconds, String message) {
        this.player = Objects.requireNonNull(player, "player");
        this.minutes = Math.max(0L, minutes);
        this.streakSeconds = Math.max(0L, streakSeconds);
        this.message = Objects.requireNonNull(message, "message");
    }

    public UUID player() {
        return player;
    }

    public long minutes() {
        return minutes;
    }

    public long streakSeconds() {
        return streakSeconds;
    }

    public String message() {
        return message;
    }

    public void message(String value) {
        if (value != null && !value.isBlank()) {
            message = value;
        }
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

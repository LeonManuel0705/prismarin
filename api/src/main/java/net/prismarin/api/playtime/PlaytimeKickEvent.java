// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.playtime;

import java.util.Objects;
import java.util.UUID;
import net.prismarin.api.event.Cancellable;
import net.prismarin.api.event.PrismarinEvent;

public final class PlaytimeKickEvent implements PrismarinEvent, Cancellable {

    public enum Moment {
        LIMIT,
        REJOIN
    }

    private final UUID player;
    private final long limitMinutes;
    private final long playedSeconds;
    private final Moment moment;
    private volatile boolean cancelled;

    public PlaytimeKickEvent(UUID player, long limitMinutes, long playedSeconds, Moment moment) {
        this.player = Objects.requireNonNull(player, "player");
        this.limitMinutes = Math.max(0L, limitMinutes);
        this.playedSeconds = Math.max(0L, playedSeconds);
        this.moment = Objects.requireNonNull(moment, "moment");
    }

    public UUID player() {
        return player;
    }

    public long limitMinutes() {
        return limitMinutes;
    }

    public long playedSeconds() {
        return playedSeconds;
    }

    public Moment moment() {
        return moment;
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

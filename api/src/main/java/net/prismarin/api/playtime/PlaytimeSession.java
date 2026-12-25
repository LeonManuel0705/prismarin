// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.playtime;

import java.util.Objects;
import java.util.UUID;

public record PlaytimeSession(UUID player, long startedAt, long playedSeconds, long afkSeconds, boolean afk,
                              long lastActivity, long streakStartedAt) {

    public PlaytimeSession {
        Objects.requireNonNull(player, "player");
        playedSeconds = Math.max(0L, playedSeconds);
        afkSeconds = Math.max(0L, afkSeconds);
        streakStartedAt = streakStartedAt <= 0L ? startedAt : streakStartedAt;
    }

    public PlaytimeSession(UUID player, long startedAt, long playedSeconds, long afkSeconds, boolean afk,
                           long lastActivity) {
        this(player, startedAt, playedSeconds, afkSeconds, afk, lastActivity, startedAt);
    }

    public long idleMillis(long now) {
        return Math.max(0L, now - lastActivity);
    }

    public long streakSeconds(long now) {
        return Math.max(0L, now - streakStartedAt) / 1_000L;
    }
}

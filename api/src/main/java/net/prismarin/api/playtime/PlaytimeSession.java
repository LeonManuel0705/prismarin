package net.prismarin.api.playtime;

import java.util.Objects;
import java.util.UUID;

public record PlaytimeSession(UUID player, long startedAt, long playedSeconds, long afkSeconds, boolean afk,
                              long lastActivity) {

    public PlaytimeSession {
        Objects.requireNonNull(player, "player");
        playedSeconds = Math.max(0L, playedSeconds);
        afkSeconds = Math.max(0L, afkSeconds);
    }

    public long idleMillis(long now) {
        return Math.max(0L, now - lastActivity);
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.travel;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.prismarin.api.teleport.TeleportKind;

public final class Cooldowns {

    private record Key(UUID player, TeleportKind kind) {
    }

    private final Clock clock;
    private final Map<Key, Long> until = new ConcurrentHashMap<>();

    public Cooldowns(Clock clock) {
        this.clock = clock;
    }

    public Duration remaining(UUID player, TeleportKind kind) {
        Key key = new Key(player, kind);
        Long end = until.get(key);
        if (end == null) {
            return Duration.ZERO;
        }
        long left = end - clock.millis();
        if (left <= 0L) {
            until.remove(key, end);
            return Duration.ZERO;
        }
        return Duration.ofMillis(left);
    }

    public void start(UUID player, TeleportKind kind, Duration length) {
        if (length == null || length.isZero() || length.isNegative()) {
            return;
        }
        until.put(new Key(player, kind), clock.millis() + length.toMillis());
    }

    public void dropExpired(UUID player) {
        long now = clock.millis();
        until.entrySet().removeIf(entry -> entry.getKey().player().equals(player) && entry.getValue() <= now);
    }

    int size() {
        return until.size();
    }

    public void clear(UUID player) {
        until.keySet().removeIf(key -> key.player().equals(player));
    }

    public void clear() {
        until.clear();
    }

    public static String text(Duration duration) {
        long seconds = Math.max(1L, (duration.toMillis() + 999L) / 1_000L);
        if (seconds < 60L) {
            return seconds + "s";
        }
        long minutes = seconds / 60L;
        if (minutes < 60L) {
            long rest = seconds % 60L;
            return rest == 0L ? minutes + "m" : minutes + "m " + rest + "s";
        }
        long hours = minutes / 60L;
        long rest = minutes % 60L;
        return rest == 0L ? hours + "h" : hours + "h " + rest + "m";
    }
}

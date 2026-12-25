// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.mention;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class MentionCooldowns {

    private static final int PURGE_ABOVE = 512;

    private final Clock clock;
    private final Map<Pair, Instant> until = new ConcurrentHashMap<>();

    public MentionCooldowns(Clock clock) {
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public boolean ready(UUID sender, UUID target) {
        Instant end = until.get(new Pair(sender, target));
        return end == null || !clock.instant().isBefore(end);
    }

    public void mark(UUID sender, UUID target, Duration cooldown) {
        Pair pair = new Pair(sender, target);
        if (cooldown.isNegative() || cooldown.isZero()) {
            until.remove(pair);
            return;
        }
        Instant now = clock.instant();
        if (until.size() >= PURGE_ABOVE) {
            until.values().removeIf(end -> !now.isBefore(end));
        }
        until.put(pair, now.plus(cooldown));
    }

    public void forget(UUID player) {
        until.keySet().removeIf(pair -> pair.sender().equals(player) || pair.target().equals(player));
    }

    public void clear() {
        until.clear();
    }

    private record Pair(UUID sender, UUID target) {

        Pair {
            Objects.requireNonNull(sender, "sender");
            Objects.requireNonNull(target, "target");
        }
    }
}

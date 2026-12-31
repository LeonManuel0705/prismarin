// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.server;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

public final class RefusedServers {

    // Lobbies that all refuse do so within seconds. One that restarts is back later than that, a fast one after a few.
    static final long REFUSED_MILLIS = 15_000L;
    static final long LEFT_MILLIS = 5_000L;

    private final Map<UUID, Map<String, Long>> refusals = new ConcurrentHashMap<>();
    private final LongSupplier clock;

    public RefusedServers(LongSupplier clock) {
        this.clock = clock;
    }

    // A server can also take a player in and send him away right after, so an arrival does not end the memory.
    public Set<String> add(UUID player, String server, boolean whileConnecting) {
        long now = clock.getAsLong();
        refusals.values().removeIf(known -> known.values().stream().allMatch(until -> until <= now));
        return refusals.compute(player, (key, known) -> {
            Map<String, Long> current = new HashMap<>(known == null ? Map.of() : known);
            current.values().removeIf(until -> until <= now);
            current.put(server, now + (whileConnecting ? REFUSED_MILLIS : LEFT_MILLIS));
            return Map.copyOf(current);
        }).keySet();
    }

    public void forget(UUID player) {
        refusals.remove(player);
    }

    int size() {
        return refusals.size();
    }
}

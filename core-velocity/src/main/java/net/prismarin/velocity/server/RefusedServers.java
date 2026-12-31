// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.server;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

public final class RefusedServers {

    static final long MEMORY_MILLIS = 30_000L;

    private record Refusals(Set<String> servers, long until) {

        private Refusals and(Refusals next) {
            Set<String> all = new HashSet<>(servers);
            all.addAll(next.servers());
            return new Refusals(Set.copyOf(all), next.until());
        }
    }

    private final Map<UUID, Refusals> refusals = new ConcurrentHashMap<>();
    private final LongSupplier clock;

    public RefusedServers(LongSupplier clock) {
        this.clock = clock;
    }

    // A server can also take a player in and send him away right after, so an arrival does not end the memory.
    public Set<String> add(UUID player, String server) {
        long now = clock.getAsLong();
        refusals.values().removeIf(known -> known.until() <= now);
        return refusals.merge(player, new Refusals(Set.of(server), now + MEMORY_MILLIS), Refusals::and).servers();
    }

    public void forget(UUID player) {
        refusals.remove(player);
    }

    int size() {
        return refusals.size();
    }
}

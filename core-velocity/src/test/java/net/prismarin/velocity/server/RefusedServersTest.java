// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.server;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class RefusedServersTest {

    private final AtomicLong time = new AtomicLong(1_000L);
    private final RefusedServers refusals = new RefusedServers(time::get);
    private final UUID steve = UUID.randomUUID();

    @Test
    void everyRefusalCountsForItsOwnFifteenSeconds() {
        assertEquals(Set.of("lobby"), refusals.add(steve, "lobby"));
        time.addAndGet(10_000L);
        assertEquals(Set.of("lobby", "lobby-2"), refusals.add(steve, "lobby-2"));
        assertEquals(Set.of("game"), refusals.add(UUID.randomUUID(), "game"));
        time.addAndGet(4_999L);
        assertEquals(Set.of("lobby", "lobby-2", "game"), refusals.add(steve, "game"));

        time.addAndGet(1L);
        assertEquals(Set.of("lobby-2", "game"), refusals.add(steve, "game"));

        time.addAndGet(15_000L);
        assertEquals(Set.of("lobby-2"), refusals.add(steve, "lobby-2"));
        assertEquals(1, refusals.size());
    }

    @Test
    void aPlayerWhoLeavesStartsAnew() {
        refusals.add(steve, "lobby");
        refusals.forget(steve);
        assertEquals(0, refusals.size());
        assertEquals(Set.of("lobby-2"), refusals.add(steve, "lobby-2"));
    }
}

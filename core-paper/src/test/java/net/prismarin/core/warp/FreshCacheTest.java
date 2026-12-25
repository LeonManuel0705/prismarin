// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.warp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class FreshCacheTest {

    private final FreshCache<List<String>> cache = new FreshCache<>(List.of());

    @Test
    void anOlderLoadCannotOverwriteANewerOne() {
        long older = cache.ticket();
        long newer = cache.ticket();

        assertTrue(cache.offer(newer, List.of("shop", "market")));
        assertFalse(cache.offer(older, List.of("shop")));
        assertEquals(List.of("shop", "market"), cache.get());
    }

    @Test
    void loadsInOrderAllCount() {
        assertTrue(cache.offer(cache.ticket(), List.of("shop")));
        assertTrue(cache.offer(cache.ticket(), List.of("market")));
        assertEquals(List.of("market"), cache.get());
        assertFalse(cache.offer(cache.ticket(), null));
        assertEquals(List.of("market"), cache.get());
    }

    @Test
    void clearingDropsLoadsThatStartedBefore() {
        long running = cache.ticket();
        cache.offer(cache.ticket(), List.of("shop"));

        cache.clear();

        assertEquals(List.of(), cache.get());
        assertFalse(cache.offer(running, List.of("shop")));
        assertTrue(cache.offer(cache.ticket(), List.of("market")));
        assertEquals(List.of("market"), cache.get());
    }
}

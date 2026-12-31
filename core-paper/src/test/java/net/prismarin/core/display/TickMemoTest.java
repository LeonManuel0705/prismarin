// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.display;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class TickMemoTest {

    private final AtomicInteger tick = new AtomicInteger();
    private final AtomicInteger loads = new AtomicInteger();
    private final TickMemo<String, Integer> memo = new TickMemo<>(tick::get);

    @Test
    void aValueIsWorkedOutOncePerTick() {
        assertEquals(1, memo.get("online", key -> loads.incrementAndGet()));
        assertEquals(1, memo.get("online", key -> loads.incrementAndGet()));
        assertEquals(2, memo.get("other", key -> loads.incrementAndGet()));

        tick.incrementAndGet();

        assertEquals(3, memo.get("online", key -> loads.incrementAndGet()));
    }
}

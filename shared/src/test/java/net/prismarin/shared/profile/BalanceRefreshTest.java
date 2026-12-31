// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.profile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class BalanceRefreshTest {

    private final UUID player = UUID.randomUUID();
    private final Semaphore reads = new Semaphore(0);

    private BalanceRefresh refresh(boolean down, int tries) {
        return new BalanceRefresh(uuid -> {
            reads.release();
            if (down) {
                throw new IllegalStateException("connection refused");
            }
        }, Runnable::run, Collections.nCopies(tries, Duration.ofMillis(50)));
    }

    @Test
    void itReadsAgainAfterOneFiveAndTwentySeconds() {
        assertEquals(List.of(1L, 4L, 15L), BalanceRefresh.PAUSES.stream().map(Duration::toSeconds).toList());
    }

    @Test
    void severalLostAnswersInARowNeedOneRead() throws InterruptedException {
        BalanceRefresh refresh = refresh(false, 3);
        for (int i = 0; i < 20; i++) {
            refresh.later(player);
        }

        assertTrue(reads.tryAcquire(10, TimeUnit.SECONDS));
        assertEquals(false, reads.tryAcquire(200, TimeUnit.MILLISECONDS));

        refresh.later(player);
        assertTrue(reads.tryAcquire(10, TimeUnit.SECONDS));
    }

    @Test
    void itGivesUpWhenTheStorageStaysAway() throws InterruptedException {
        refresh(true, 3).later(player);

        assertTrue(reads.tryAcquire(3, 10, TimeUnit.SECONDS));
        assertEquals(false, reads.tryAcquire(200, TimeUnit.MILLISECONDS));
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.prismarin.api.economy.EconomyResult;
import net.prismarin.api.economy.EconomyResult.FailureReason;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class VaultBookingTest {

    private final AtomicInteger undone = new AtomicInteger();
    private final AtomicInteger logged = new AtomicInteger();
    private final Logger logger = Logger.getAnonymousLogger();

    @BeforeEach
    void setUp() {
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord entry) {
                logged.incrementAndGet();
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
    }

    private Optional<EconomyResult> book(CompletableFuture<EconomyResult> booking, EconomyResult reversal) {
        return new VaultCalls(Duration.ZERO, Duration.ZERO, () -> 0L, logger).book(() -> booking, () -> {
            undone.incrementAndGet();
            return CompletableFuture.completedFuture(reversal);
        });
    }

    @Test
    void aBookingInTimeIsPassedOn() {
        EconomyResult done = EconomyResult.success(5L);

        assertEquals(Optional.of(done), book(CompletableFuture.completedFuture(done), done));
        assertEquals(Optional.empty(), book(CompletableFuture.failedFuture(new IllegalStateException("down")), done));
        assertEquals(0, undone.get());
    }

    @Test
    void aBookingThatGoesThroughTooLateIsTakenBack() {
        CompletableFuture<EconomyResult> booking = new CompletableFuture<>();
        assertEquals(Optional.empty(), book(booking, EconomyResult.success(0L)));
        assertEquals(0, undone.get());

        booking.complete(EconomyResult.success(5L));

        assertEquals(1, undone.get());
        assertEquals(1, logged.get());
    }

    @Test
    void aBookingThatFailsLateHasNothingToTakeBack() {
        CompletableFuture<EconomyResult> booking = new CompletableFuture<>();
        book(booking, EconomyResult.success(0L));

        booking.complete(EconomyResult.failure(FailureReason.INSUFFICIENT_FUNDS, 0L));

        assertEquals(0, undone.get());
        assertEquals(1, logged.get());
    }

    @Test
    void whatCannotBeTakenBackIsLogged() {
        CompletableFuture<EconomyResult> spent = new CompletableFuture<>();
        book(spent, EconomyResult.failure(FailureReason.INSUFFICIENT_FUNDS, 0L));
        CompletableFuture<EconomyResult> set = new CompletableFuture<>();
        new VaultCalls(Duration.ZERO, Duration.ZERO, () -> 0L, logger).book(() -> set, null);
        assertEquals(2, logged.get());

        spent.complete(EconomyResult.success(5L));
        set.complete(EconomyResult.success(5L));

        assertEquals(4, logged.get());
    }
}

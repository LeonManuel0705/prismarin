// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.prismarin.api.economy.EconomyResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class VaultCallsTest {

    private static final Duration PAUSE = Duration.ofSeconds(10);

    private final List<String> logged = new ArrayList<>();
    private final Logger logger = Logger.getAnonymousLogger();
    private long now = Long.MAX_VALUE - Duration.ofSeconds(5).toNanos();
    private int started;
    private final VaultCalls calls = new VaultCalls(Duration.ZERO, PAUSE, () -> now, logger);

    @BeforeEach
    void setUp() {
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord entry) {
                logged.add(entry.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
    }

    private Supplier<CompletableFuture<String>> call(CompletableFuture<String> answer) {
        return () -> {
            started++;
            return answer;
        };
    }

    private Optional<String> hanging() {
        return calls.ask(call(new CompletableFuture<>()));
    }

    private Optional<String> answered() {
        return calls.ask(call(CompletableFuture.completedFuture("yes")));
    }

    private void pass(Duration time) {
        now += time.toNanos();
    }

    @Test
    void afterOneTimeoutNothingIsStartedForTenSeconds() {
        assertEquals(Optional.empty(), hanging());
        pass(PAUSE.minusNanos(1L));
        for (int i = 0; i < 50; i++) {
            assertEquals(Optional.empty(), answered());
            assertEquals(Optional.empty(), calls.book(() -> {
                started++;
                return CompletableFuture.completedFuture(EconomyResult.success(1L));
            }, null));
        }

        assertEquals(1, started);
        assertEquals(1, logged.size());
    }

    @Test
    void oneAnsweredCallEndsThePause() {
        hanging();
        pass(PAUSE);

        assertEquals(Optional.of("yes"), answered());
        assertEquals(Optional.of("yes"), answered());

        assertEquals(3, started);
        assertEquals(2, logged.size());
        assertTrue(logged.getLast().startsWith("The storage answers Vault again"), logged.getLast());
    }

    @Test
    void aStorageThatKeepsHangingGetsOneCallPerPauseAndNoFurtherLine() {
        hanging();
        for (int round = 0; round < 6; round++) {
            pass(PAUSE);
            assertEquals(Optional.empty(), round % 2 == 0 ? hanging()
                    : calls.ask(call(CompletableFuture.failedFuture(new IllegalStateException("refused")))));
            assertEquals(Optional.empty(), answered());
        }

        assertEquals(7, started);
        assertEquals(1, logged.size());

        pass(PAUSE);
        assertEquals(Optional.of("yes"), answered());
        assertEquals(2, logged.size());
    }

    @Test
    void whileOneCallTriesTheOthersFailAtOnce() {
        hanging();
        pass(PAUSE);

        List<Optional<String>> meanwhile = new ArrayList<>();
        Optional<String> probe = calls.ask(() -> {
            meanwhile.add(answered());
            return CompletableFuture.completedFuture("yes");
        });

        assertEquals(Optional.of("yes"), probe);
        assertEquals(List.of(Optional.empty()), meanwhile);
    }

    @Test
    void aCallThatThrowsWhileItTriesDoesNotBlockTheNextOne() {
        hanging();
        pass(PAUSE);
        assertEquals(Optional.empty(), calls.ask(() -> {
            throw new IllegalStateException("stopped");
        }));
        pass(PAUSE);

        assertEquals(Optional.of("yes"), answered());
    }

    @Test
    void aBookingOfThePauseThatGoesThroughLateIsTakenBack() {
        CompletableFuture<EconomyResult> booking = new CompletableFuture<>();
        List<String> undone = new ArrayList<>();
        assertEquals(Optional.empty(), calls.book(() -> booking, () -> {
            undone.add("undo");
            return CompletableFuture.completedFuture(EconomyResult.success(0L));
        }));

        booking.complete(EconomyResult.success(5L));

        assertEquals(List.of("undo"), undone);
        assertEquals(1, logged.size());
    }

    @Test
    void twoCallsForOneNameWaitNoLongerThanOne() {
        VaultCalls slow = new VaultCalls(Duration.ofHours(1), PAUSE, () -> now, logger);

        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> slow.together(() -> {
            slow.ask(() -> {
                pass(Duration.ofHours(1));
                return CompletableFuture.completedFuture("name");
            });
            return slow.ask(call(new CompletableFuture<>()));
        }));

        assertEquals(1, logged.size());
    }

    @Test
    void aFailureWithinTheTimeLimitPausesNothing() {
        calls.ask(call(CompletableFuture.failedFuture(new IllegalStateException("no profile"))));

        assertEquals(Optional.of("yes"), answered());
        assertEquals(List.of("Vault economy call failed"), logged);
    }
}

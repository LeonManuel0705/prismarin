// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.bridge;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.prismarin.api.economy.EconomyResult;

// Vault wants an answer at once, so a call holds the main thread until the storage answers. While the storage hangs
// only one call every few seconds may wait for it, a row of them would last until the watchdog stops the server.
final class VaultCalls {

    private static final Duration LIMIT = Duration.ofSeconds(3);
    private static final Duration PAUSE = Duration.ofSeconds(10);

    private enum Turn {
        NORMAL,
        PROBE,
        REFUSED
    }

    private final Duration limit;
    private final Duration pause;
    private final LongSupplier nanos;
    private final Logger logger;
    private final ThreadLocal<Long> sharedStart = new ThreadLocal<>();
    private boolean paused;
    private boolean probing;
    private long pausedAt;

    VaultCalls(Logger logger) {
        this(LIMIT, PAUSE, System::nanoTime, logger);
    }

    VaultCalls(Duration limit, Duration pause, LongSupplier nanos, Logger logger) {
        this.limit = limit;
        this.pause = pause;
        this.nanos = nanos;
        this.logger = logger;
    }

    // A name takes two answers of the storage, together they may not hold the thread longer than one.
    <T> T together(Supplier<T> calls) {
        if (sharedStart.get() != null) {
            return calls.get();
        }
        sharedStart.set(nanos.getAsLong());
        try {
            return calls.get();
        } finally {
            sharedStart.remove();
        }
    }

    private long left() {
        Long start = sharedStart.get();
        return start == null ? limit.toNanos() : Math.max(0L, limit.toNanos() - (nanos.getAsLong() - start));
    }

    <T> Optional<T> ask(Supplier<CompletableFuture<T>> call) {
        Turn turn = turn();
        return turn == Turn.REFUSED ? Optional.empty() : await(started(call), turn);
    }

    // Without an answer in time the other plugin hears that nothing was booked. A booking that goes through after that
    // has to be taken back, or a player pays for nothing or is paid twice.
    Optional<EconomyResult> book(Supplier<CompletableFuture<EconomyResult>> call,
                                 Supplier<CompletableFuture<EconomyResult>> undo) {
        Turn turn = turn();
        if (turn == Turn.REFUSED) {
            return Optional.empty();
        }
        CompletableFuture<EconomyResult> booking = started(call);
        Optional<EconomyResult> answer = await(booking, turn);
        if (answer.isEmpty()) {
            takeBack(booking, undo);
        }
        return answer;
    }

    private void takeBack(CompletableFuture<EconomyResult> booking, Supplier<CompletableFuture<EconomyResult>> undo) {
        booking.handle((late, error) -> error == null && late.success()).thenCompose(booked -> {
            if (!booked) {
                return CompletableFuture.completedFuture(true);
            }
            return undo == null ? CompletableFuture.completedFuture(false)
                    : undo.get().thenApply(EconomyResult::success);
        }).whenComplete((settled, error) -> {
            if (error != null) {
                logger.log(Level.WARNING, "A late Vault economy call failed", error);
            } else if (!settled) {
                logger.warning("A Vault economy call went through after it was reported as failed and could not be"
                        + " taken back");
            }
        });
    }

    private <T> Optional<T> await(CompletableFuture<T> future, Turn turn) {
        try {
            Optional<T> answer = Optional.ofNullable(future.get(left(), TimeUnit.NANOSECONDS));
            answered(turn);
            return answer;
        } catch (ExecutionException e) {
            failed(turn, e.getCause());
        } catch (TimeoutException e) {
            silent(turn);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            interrupted(turn);
        }
        return Optional.empty();
    }

    private static <T> CompletableFuture<T> started(Supplier<CompletableFuture<T>> call) {
        try {
            return call.get();
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    private synchronized Turn turn() {
        if (!paused) {
            return Turn.NORMAL;
        }
        if (probing || nanos.getAsLong() - pausedAt < pause.toNanos()) {
            return Turn.REFUSED;
        }
        probing = true;
        return Turn.PROBE;
    }

    private synchronized void answered(Turn turn) {
        if (turn == Turn.PROBE) {
            paused = false;
            probing = false;
            logger.info("The storage answers Vault again, economy calls of other plugins work as usual");
        }
    }

    private synchronized void failed(Turn turn, Throwable cause) {
        if (turn == Turn.PROBE) {
            postpone(turn);
        } else if (!paused) {
            logger.log(Level.WARNING, "Vault economy call failed", cause);
        }
    }

    private synchronized void silent(Turn turn) {
        if (!paused) {
            paused = true;
            logger.warning("The storage did not answer a Vault economy call within " + limit.toSeconds()
                    + " seconds. Until it answers again such calls fail at once, so that the server keeps running."
                    + " PRISMARIN tries one every " + pause.toSeconds() + " seconds");
        }
        postpone(turn);
    }

    private synchronized void interrupted(Turn turn) {
        if (turn == Turn.PROBE) {
            probing = false;
        }
    }

    private void postpone(Turn turn) {
        pausedAt = nanos.getAsLong();
        if (turn == Turn.PROBE) {
            probing = false;
        }
    }
}

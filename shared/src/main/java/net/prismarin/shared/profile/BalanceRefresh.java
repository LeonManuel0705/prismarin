// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.profile;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

final class BalanceRefresh {

    static final List<Duration> PAUSES = List.of(Duration.ofSeconds(1), Duration.ofSeconds(4), Duration.ofSeconds(15));

    private final Consumer<UUID> read;
    private final Executor executor;
    private final List<Duration> pauses;
    private final Set<UUID> waiting = ConcurrentHashMap.newKeySet();

    BalanceRefresh(Consumer<UUID> read, Executor executor, List<Duration> pauses) {
        this.read = read;
        this.executor = executor;
        this.pauses = pauses;
    }

    void later(UUID player) {
        later(player, 0);
    }

    private void later(UUID player, int round) {
        if (round < pauses.size() && waiting.add(player)) {
            CompletableFuture.delayedExecutor(pauses.get(round).toMillis(), TimeUnit.MILLISECONDS, executor)
                    .execute(() -> run(player, round));
        }
    }

    private void run(UUID player, int round) {
        waiting.remove(player);
        try {
            read.accept(player);
        } catch (RuntimeException e) {
            later(player, round + 1);
        }
    }
}

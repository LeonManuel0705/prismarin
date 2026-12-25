// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

record PunishmentLimits(Duration retry, Duration login, Duration denied, Duration answer, Duration claim,
                        Duration stale, Duration nick) {

    static final PunishmentLimits DEFAULT = new PunishmentLimits(Duration.ofSeconds(1), Duration.ofSeconds(5),
            Duration.ofSeconds(1), Duration.ofSeconds(5), Duration.ofSeconds(1), Duration.ofSeconds(2),
            Duration.ofSeconds(1));

    static <T> CompletableFuture<T> within(Duration limit, CompletableFuture<T> answer, Runnable late) {
        CompletableFuture<T> limited = answer.copy().orTimeout(limit.toMillis(), TimeUnit.MILLISECONDS);
        limited.whenComplete((value, error) -> {
            if (error instanceof TimeoutException) {
                answer.whenComplete((lateValue, lateError) -> late.run());
            }
        });
        return limited;
    }
}

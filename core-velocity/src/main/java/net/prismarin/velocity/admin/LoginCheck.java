// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import com.velocitypowered.api.proxy.Player;
import java.util.Collections;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import net.prismarin.api.moderation.Punishment;

final class LoginCheck {

    private final Function<Player, CompletableFuture<Optional<Punishment>>> bans;
    private final CheckFailures failures;
    private final Executor executor;
    private final PunishmentLimits limits;
    private final Set<Player> missed = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    LoginCheck(Function<Player, CompletableFuture<Optional<Punishment>>> bans, CheckFailures failures,
               Executor executor, PunishmentLimits limits) {
        this.bans = bans;
        this.failures = failures;
        this.executor = executor;
        this.limits = limits;
    }

    CompletableFuture<Optional<Punishment>> ban(Player player) {
        Executor afterPause = CompletableFuture.delayedExecutor(limits.retry().toMillis(), TimeUnit.MILLISECONDS,
                executor);
        return bans.apply(player)
                .exceptionallyComposeAsync(error -> bans.apply(player), afterPause)
                .orTimeout(limits.login().toMillis(), TimeUnit.MILLISECONDS)
                .exceptionallyAsync(error -> {
                    missed.add(player);
                    failures.login(player.getUsername(), error);
                    return Optional.empty();
                }, executor);
    }

    CompletableFuture<Optional<Punishment>> banOfDenied(Player player) {
        return bans.apply(player)
                .orTimeout(limits.denied().toMillis(), TimeUnit.MILLISECONDS)
                .exceptionallyAsync(error -> Optional.empty(), executor);
    }

    boolean missed(Player player) {
        return missed.contains(player);
    }

    void madeUpFor(Player player) {
        missed.remove(player);
    }
}

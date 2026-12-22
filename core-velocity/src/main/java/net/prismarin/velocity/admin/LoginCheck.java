package net.prismarin.velocity.admin;

import com.velocitypowered.api.proxy.Player;
import java.time.Duration;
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
    private final Duration pause;
    private final Duration limit;
    private final Set<Player> missed = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    LoginCheck(Function<Player, CompletableFuture<Optional<Punishment>>> bans, CheckFailures failures,
               Executor executor, Duration pause, Duration limit) {
        this.bans = bans;
        this.failures = failures;
        this.executor = executor;
        this.pause = pause;
        this.limit = limit;
    }

    CompletableFuture<Optional<Punishment>> ban(Player player) {
        Executor afterPause = CompletableFuture.delayedExecutor(pause.toMillis(), TimeUnit.MILLISECONDS, executor);
        return bans.apply(player)
                .exceptionallyComposeAsync(error -> bans.apply(player), afterPause)
                .orTimeout(limit.toMillis(), TimeUnit.MILLISECONDS)
                .exceptionallyAsync(error -> {
                    missed.add(player);
                    failures.login(player.getUsername(), error);
                    return Optional.empty();
                }, executor);
    }

    boolean missed(Player player) {
        return missed.contains(player);
    }

    void madeUpFor(Player player) {
        missed.remove(player);
    }
}

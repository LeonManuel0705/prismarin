// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import com.velocitypowered.api.proxy.Player;
import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.prismarin.api.moderation.Punishment;
import net.prismarin.api.moderation.PunishmentType;
import net.prismarin.shared.moderation.PunishmentBus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class PunishmentEnforcer {

    static final Duration LATE = Duration.ofMinutes(5);

    private static final Logger LOGGER = LoggerFactory.getLogger("PrismarinCore");
    private static final int REMEMBERED = 1_000;
    private static final String KEY = "punishment.";
    private static final String LIFTED = "lifted ";

    private static final Runnable NOT_AGAIN = () -> {
    };

    private static final class Unread extends RuntimeException {

        Unread(Throwable cause) {
            super(cause);
        }
    }

    private final AdminContext context;
    private final PunishmentFlow flow;
    private final AddressKeys addresses;
    private final PunishmentBus bus;
    private final Executor executor;
    private final LoginCheck loginCheck;
    private final CheckFailures failures;
    private final PunishmentLimits limits;
    private final Map<UUID, CompletableFuture<Void>> lanes = new ConcurrentHashMap<>();
    private final Map<String, CompletableFuture<Boolean>> handled = Collections.synchronizedMap(new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, CompletableFuture<Boolean>> eldest) {
            return size() > REMEMBERED;
        }
    });
    private final Map<Player, Punishment> mutes = Collections.synchronizedMap(new WeakHashMap<>());
    private volatile Consumer<Punishment> banListener;

    PunishmentEnforcer(AdminContext context, PunishmentFlow flow, AddressKeys addresses, PunishmentBus bus,
                       Executor executor, LoginCheck loginCheck, CheckFailures failures, PunishmentLimits limits) {
        this.context = context;
        this.flow = flow;
        this.addresses = addresses;
        this.bus = bus;
        this.executor = executor;
        this.loginCheck = loginCheck;
        this.failures = failures;
        this.limits = limits;
    }

    void onBanFromElsewhere(Consumer<Punishment> listener) {
        banListener = listener;
    }

    boolean concerns(UUID target, PunishmentType type) {
        return here(target) || type == PunishmentType.BAN && banListener != null;
    }

    CompletableFuture<Boolean> enforce(Punishment punishment) {
        long asked = System.nanoTime();
        return once(punishment.id(), punishment.target(), () -> {
            if (System.nanoTime() - asked < limits.stale().toNanos()) {
                return CompletableFuture.completedFuture(carryOut(punishment));
            }
            return history(punishment.target(), NOT_AGAIN)
                    .thenApply(history -> stored(punishment.id(), history).isPresent())
                    .exceptionally(error -> !handled.containsKey(LIFTED + punishment.id()))
                    .thenApplyAsync(current -> current && carryOut(punishment), executor);
        });
    }

    private boolean carryOut(Punishment punishment) {
        boolean reached = apply(punishment);
        if (reached && bus != null && !punishment.type().lasting()) {
            bus.claim(punishment.id());
        }
        return reached;
    }

    CompletableFuture<Boolean> enforceStored(String id, UUID target) {
        return once(id, target, () -> readAndEnforce(id, target, () ->
                inOrder(target, () -> readAndEnforce(id, target, NOT_AGAIN))
                        .exceptionally(error -> failed("Enforcing the punishment #" + id + " later", error))));
    }

    private CompletableFuture<Boolean> readAndEnforce(String id, UUID target, Runnable late) {
        return history(target, late).thenComposeAsync(history -> stored(id, history)
                .map(entry -> entry.type().lasting() ? CompletableFuture.completedFuture(applyLasting(entry))
                        : claimed(entry))
                .orElseGet(() -> CompletableFuture.completedFuture(false)), executor);
    }

    private boolean applyLasting(Punishment punishment) {
        boolean reached = apply(punishment);
        Consumer<Punishment> listener = banListener;
        if (listener != null && punishment.type() == PunishmentType.BAN) {
            listener.accept(punishment);
        }
        return reached;
    }

    private static Optional<Punishment> stored(String id, List<Punishment> history) {
        return history.stream().filter(entry -> entry.id().equals(id) && current(entry)).findFirst();
    }

    Optional<CompletableFuture<Boolean>> handled(String id) {
        return Optional.ofNullable(handled.get(id));
    }

    void lifted(String id, UUID target, PunishmentType type) {
        if (type != PunishmentType.MUTE || !here(target)) {
            handled.putIfAbsent(LIFTED + id, CompletableFuture.completedFuture(false));
            return;
        }
        once(LIFTED + id, target, () -> history(target, NOT_AGAIN)
                .thenApply(history -> endsMute(id, history))
                .exceptionally(error -> true)
                .thenApplyAsync(ended -> ended && unmute(target), executor));
    }

    void arrived(Player player, boolean switched) {
        boolean checkAddress = loginCheck.missed(player) || switched && bus == null
                && PunishmentBus.sharedStorage(context.services().config().storageMode());
        check(player, checkAddress, false);
    }

    private void check(Player player, boolean checkAddress, boolean repeated) {
        UUID uuid = player.getUniqueId();
        Runnable late = repeated ? NOT_AGAIN : () -> {
            if (here(uuid)) {
                check(player, checkAddress, true);
            }
        };
        inOrder(uuid, () -> history(uuid, late).thenComposeAsync(history -> {
            Optional<Punishment> ban = PunishmentFlow.active(history, PunishmentType.BAN);
            if (ban.isEmpty()) {
                PunishmentFlow.active(history, PunishmentType.MUTE).ifPresentOrElse(mute -> mute(player, mute),
                        () -> mutes.remove(player));
            }
            return ban.isPresent() || !checkAddress ? CompletableFuture.completedFuture(ban)
                    : read(flow.addressBan(player), late);
        }, executor).thenApply(ban -> {
            loginCheck.madeUpFor(player);
            ban.ifPresent(punishment -> player.disconnect(flow.screen(player, punishment)));
            return ban.isPresent();
        })).exceptionally(error -> {
            if (!(error.getCause() instanceof Unread)) {
                return failed("Checking the punishments of " + player.getUsername(), error);
            }
            if (!repeated) {
                failures.serverSwitch(player.getUsername(), error);
            }
            return false;
        });
    }

    boolean here(UUID player) {
        return context.proxy().getPlayer(player).isPresent();
    }

    private static boolean current(Punishment punishment) {
        long now = System.currentTimeMillis();
        return punishment.type().lasting() ? punishment.inForce(now)
                : now - punishment.createdAt() <= LATE.toMillis();
    }

    // Kicks and warnings cannot be lifted, so the storage does not tell whether another proxy already carried them out.
    private CompletableFuture<Boolean> claimed(Punishment punishment) {
        if (!here(punishment.target())) {
            return CompletableFuture.completedFuture(false);
        }
        return bus.claim(punishment.id()).completeOnTimeout(false, limits.claim().toMillis(), TimeUnit.MILLISECONDS)
                .exceptionally(error -> {
                    LOGGER.warn("Redis could not claim the punishment #{} ({}), this proxy enforces it without the "
                            + "claim", punishment.id(), error.getMessage());
                    return true;
                }).thenApplyAsync(won -> won && apply(punishment), executor);
    }

    private boolean apply(Punishment punishment) {
        Optional<Player> online = context.proxy().getPlayer(punishment.target());
        switch (punishment.type()) {
            case BAN -> {
                online.ifPresent(player -> player.disconnect(flow.screen(player, punishment)));
                if (punishment.addressBound() && flow.settings().ipBans()) {
                    CompletableFuture.supplyAsync(() -> disconnectAddress(punishment), executor).exceptionally(error ->
                            failed("Disconnecting the address of the punishment #" + punishment.id(), error));
                }
            }
            case KICK -> online.ifPresent(player -> player.disconnect(context.messages().render(player,
                    KEY + "screen.kick", flow.resolvers(player, punishment, true))));
            case MUTE -> online.ifPresent(player -> {
                mute(player, punishment);
                tellMuted(player, punishment);
            });
            case WARN -> online.ifPresent(player -> context.send(player, KEY + "notice.warn",
                    flow.resolvers(player, punishment, true)));
        }
        return online.isPresent();
    }

    private boolean disconnectAddress(Punishment punishment) {
        for (Player player : context.proxy().getAllPlayers()) {
            if (!player.getUniqueId().equals(punishment.target()) && !player.hasPermission(PunishmentFlow.IP_BYPASS)
                    && addresses.of(player.getRemoteAddress()).map(punishment.addressHash()::equals).orElse(false)) {
                player.disconnect(flow.screen(player, punishment));
            }
        }
        return true;
    }

    Optional<Punishment> muted(Player player) {
        return Optional.ofNullable(mutes.get(player)).filter(mute -> mute.inForce(System.currentTimeMillis()));
    }

    void tellMuted(Player player, Punishment mute) {
        context.send(player, KEY + "notice." + PunishmentKind.of(mute).key(), flow.resolvers(player, mute, true));
    }

    // In order with everything else about the player, so an unmute that runs right now has the last word.
    void muteAgain(Player player) {
        inOrder(player.getUniqueId(), () -> {
            Optional<Punishment> mute = muted(player);
            mute.ifPresent(punishment -> mute(player, punishment));
            return CompletableFuture.completedFuture(mute.isPresent());
        });
    }

    private void mute(Player player, Punishment punishment) {
        mutes.put(player, punishment);
        context.channel().sendMute(player, punishment.expiresAt(), flow.reason(player, punishment), punishment.id(),
                flow.settings().appealUrl());
    }

    private static boolean endsMute(String id, List<Punishment> history) {
        return PunishmentFlow.active(history, PunishmentType.MUTE).isEmpty() && history.stream()
                .anyMatch(entry -> entry.id().equals(id) && entry.type() == PunishmentType.MUTE);
    }

    private boolean unmute(UUID target) {
        Optional<Player> online = context.proxy().getPlayer(target);
        online.ifPresent(player -> {
            mutes.remove(player);
            context.channel().sendUnmute(player);
            context.send(player, KEY + "notice.unmuted");
        });
        return online.isPresent();
    }

    private CompletableFuture<List<Punishment>> history(UUID player, Runnable late) {
        return read(context.services().punishments().history(player), late);
    }

    private <T> CompletableFuture<T> read(CompletableFuture<T> answer, Runnable late) {
        return PunishmentLimits.within(limits.answer(), answer, late)
                .exceptionallyCompose(error -> CompletableFuture.failedFuture(new Unread(error)));
    }

    private CompletableFuture<Boolean> once(String key, UUID player, Supplier<CompletableFuture<Boolean>> work) {
        CompletableFuture<Boolean> result = new CompletableFuture<>();
        CompletableFuture<Boolean> known = handled.putIfAbsent(key, result);
        if (known != null) {
            return known;
        }
        inOrder(player, work)
                .exceptionallyAsync(error -> failed("Enforcing the punishment #" + key, error), executor)
                .thenAccept(result::complete);
        return result;
    }

    private CompletableFuture<Boolean> inOrder(UUID player, Supplier<CompletableFuture<Boolean>> work) {
        CompletableFuture<Void> mine = new CompletableFuture<>();
        CompletableFuture<Void> before = lanes.put(player, mine);
        return (before == null ? CompletableFuture.<Void>completedFuture(null).thenCompose(done -> work.get())
                : before.thenComposeAsync(done -> work.get(), executor))
                .whenComplete((result, error) -> {
                    lanes.remove(player, mine);
                    mine.complete(null);
                });
    }

    private static boolean failed(String action, Throwable error) {
        LOGGER.warn("{} failed", action, error);
        return false;
    }
}

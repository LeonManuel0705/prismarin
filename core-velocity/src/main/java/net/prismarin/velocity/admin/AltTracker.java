// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.event.EventTask;
import com.velocitypowered.api.event.PostOrder;
import com.velocitypowered.api.event.ResultedEvent;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.LoginEvent;
import com.velocitypowered.api.proxy.Player;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.prismarin.api.moderation.AltAccount;
import net.prismarin.api.moderation.BannedAltJoinEvent;
import net.prismarin.api.moderation.Punishment;
import net.prismarin.api.moderation.PunishmentIssuedEvent;
import net.prismarin.api.moderation.PunishmentType;
import net.prismarin.shared.moderation.DocumentAltService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class AltTracker {

    public static final String STAFF = "prismarin.staff.alts";
    public static final String BYPASS = "prismarin.alts.bypass";

    private static final Logger LOGGER = LoggerFactory.getLogger("PrismarinCore");

    private final AdminContext context;
    private final AltSettings settings;
    private final DocumentAltService alts;
    private final AddressKeys addresses;
    private final PunishmentFlow punishments;
    private final Executor executor;

    private record Finding(List<AltAccount> banned, Optional<Punishment> ban) {
    }

    public AltTracker(AdminContext context, AltSettings settings, DocumentAltService alts, AddressKeys addresses,
                      PunishmentFlow punishments, Executor executor) {
        this.context = context;
        this.settings = settings;
        this.alts = alts;
        this.addresses = addresses;
        this.punishments = punishments;
        this.executor = executor;
        settings.problems().forEach(problem -> LOGGER.warn("{}: {}", AltSettings.FILE_NAME, problem));
        if (enforcing()) {
            context.services().events().subscribe(PunishmentIssuedEvent.class, event -> banned(event.punishment()));
            punishments.enforcer().onBanFromElsewhere(this::banned);
        }
    }

    public void prune() {
        alts.prune().thenAccept(removed -> {
            if (removed > 0) {
                LOGGER.info("Removed {} expired alt records", removed);
            }
        }).exceptionally(error -> {
            LOGGER.warn("Removing expired alt records failed", error);
            return null;
        });
    }

    @Subscribe(order = PostOrder.LATE)
    public EventTask onLogin(LoginEvent event) {
        Player player = event.getPlayer();
        boolean missed = punishments != null && punishments.missedAtLogin(player);
        CompletableFuture<Boolean> recorded = missed ? CompletableFuture.completedFuture(true) : record(player);
        if (!event.getResult().isAllowed() || player.hasPermission(BYPASS)
                || !settings.alertStaff() && !enforcing()) {
            return EventTask.resumeWhenComplete(CompletableFuture.completedFuture(null));
        }
        CompletableFuture<Finding> found = recorded
                .thenCompose(known -> known ? alts.bannedAlts(player.getUniqueId())
                        : CompletableFuture.completedFuture(List.<AltAccount>of()))
                .thenCompose(this::withBan);
        if (!enforcing() || missed) {
            afterLogin(player, found);
            return EventTask.resumeWhenComplete(CompletableFuture.completedFuture(null));
        }
        return EventTask.resumeWhenComplete(PunishmentLimits
                .within(punishments.limits().login(), found, () -> afterLogin(player, found.thenCompose(finding ->
                        withBan(finding.banned()))))
                .thenAccept(finding -> react(player, finding, event.getResult().isAllowed(), screen ->
                        event.setResult(ResultedEvent.ComponentResult.denied(screen))))
                .exceptionallyAsync(error -> failed(player, error), executor));
    }

    private CompletableFuture<Boolean> record(Player player) {
        return CompletableFuture.supplyAsync(() -> addresses.of(player.getRemoteAddress()), executor)
                .thenCompose(hash -> hash.isEmpty() ? CompletableFuture.completedFuture(false)
                        : alts.record(player.getUniqueId(), player.getUsername(), hash.get()).thenApply(done -> true))
                .exceptionally(error -> {
                    LOGGER.warn("Could not store the address hash of {} ({})", player.getUsername(),
                            CheckFailures.cause(error));
                    return true;
                });
    }

    private void afterLogin(Player player, CompletableFuture<Finding> found) {
        found.thenAccept(finding -> react(player, finding, player.isActive(), player::disconnect))
                .exceptionally(error -> failed(player, error));
    }

    private CompletableFuture<Finding> withBan(List<AltAccount> banned) {
        if (banned.isEmpty() || !enforcing()) {
            return CompletableFuture.completedFuture(new Finding(banned, Optional.empty()));
        }
        return context.services().punishments().active(banned.getFirst().uuid(), PunishmentType.BAN)
                .thenApply(ban -> new Finding(banned, ban));
    }

    private void react(Player player, Finding finding, boolean stillThere, Consumer<Component> turnAway) {
        if (finding.banned().isEmpty()) {
            return;
        }
        boolean denied = finding.ban().isPresent() && stillThere;
        if (denied) {
            turnAway.accept(punishments.screen(player, finding.ban().get()));
        }
        announce(player, finding.banned(), denied);
    }

    private static Void failed(Player player, Throwable error) {
        if (error.getCause() instanceof TimeoutException) {
            LOGGER.warn("Checking the alts of {} takes too long, the login goes on until the storage answers",
                    player.getUsername());
            return null;
        }
        LOGGER.warn("Could not check the alts of {} ({})", player.getUsername(), CheckFailures.cause(error));
        return null;
    }

    private void announce(Player player, List<AltAccount> banned, boolean denied) {
        if (settings.alertStaff()) {
            for (Player staff : context.proxy().getAllPlayers()) {
                if (staff.hasPermission(STAFF) && !staff.getUniqueId().equals(player.getUniqueId())) {
                    staff.sendMessage(alert(staff, player.getUsername(), banned, denied));
                }
            }
            context.proxy().getConsoleCommandSource().sendMessage(alert(context.proxy().getConsoleCommandSource(),
                    player.getUsername(), banned, denied));
        }
        context.services().audit().record("Alts", denied ? "alts.denied" : "alts.banned-alt", player.getUsername(),
                String.join(", ", banned.stream().map(AltCommands::name).toList()));
        try {
            context.services().events().publish(new BannedAltJoinEvent(player.getUniqueId(), player.getUsername(),
                    banned, denied));
        } catch (RuntimeException error) {
            LOGGER.warn("A BannedAltJoinEvent listener failed", error);
        }
    }

    private Component alert(CommandSource viewer, String name,
                            List<AltAccount> banned, boolean denied) {
        return context.commands().click(context.messages().render(viewer,
                        denied ? "alts.join-denied" : "alts.join-alert",
                        Placeholder.unparsed("player", name),
                        Placeholder.component("alts", AltCommands.names(context, viewer, banned)))
                .hoverEvent(HoverEvent.showText(context.messages().render(viewer, "alts.join-hover",
                        Placeholder.unparsed("player", name)))), viewer, "/alts " + name);
    }

    private void banned(Punishment punishment) {
        if (punishment.type() != PunishmentType.BAN || !punishment.inForce(System.currentTimeMillis())) {
            return;
        }
        alts.alts(punishment.target()).thenCompose(found -> whileBanned(punishment, found)).thenAccept(found -> {
            for (AltAccount alt : found) {
                context.proxy().getPlayer(alt.uuid())
                        .filter(player -> !player.hasPermission(BYPASS))
                        .ifPresent(player -> {
                            player.disconnect(punishments.screen(player, punishment));
                            context.notifyStaff(STAFF, "alts.removed", Placeholder.unparsed("player",
                                    player.getUsername()), Placeholder.unparsed("target", punishment.targetName()));
                        });
            }
        }).exceptionally(error -> {
            LOGGER.warn("Removing the alts of {} failed", punishment.targetName(), error);
            return null;
        });
    }

    private CompletableFuture<List<AltAccount>> whileBanned(Punishment punishment, List<AltAccount> found) {
        if (found.isEmpty()) {
            return CompletableFuture.completedFuture(found);
        }
        return context.services().punishments().active(punishment.target(), PunishmentType.BAN)
                .thenApply(ban -> ban.filter(entry -> entry.id().equals(punishment.id())).isPresent() ? found
                        : List.of());
    }

    private boolean enforcing() {
        return settings.enforceBans() && punishments != null;
    }
}

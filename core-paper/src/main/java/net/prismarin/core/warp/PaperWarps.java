// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.warp;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.logging.Level;
import net.prismarin.api.event.EventBus;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.api.teleport.TeleportKind;
import net.prismarin.api.warp.Warp;
import net.prismarin.api.warp.WarpDeletedEvent;
import net.prismarin.api.warp.WarpRules;
import net.prismarin.api.warp.WarpService;
import net.prismarin.api.warp.WarpSetEvent;
import net.prismarin.api.warp.WarpSetResult;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.travel.ArrivalText;
import net.prismarin.core.travel.TravelRequest;
import net.prismarin.core.travel.TravelService;
import net.prismarin.shared.config.CoreConfig;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

@Singleton
public final class PaperWarps implements WarpService {

    static final long REFRESH_TICKS = 20L * 60L;

    public enum EditResult {
        CHANGED,
        UNCHANGED,
        NOT_FOUND,
        CANCELLED
    }

    public record EditOutcome(EditResult result, Optional<Warp> before, Optional<Warp> after) {
    }

    private final PrismarinCorePlugin plugin;
    private final WarpStore store;
    private final TravelService travel;
    private final EventBus events;
    private final ExecutorService executor;
    private final String currency;
    private final Executor main;
    private final FreshCache<List<Warp>> cache = new FreshCache<>(List.of());
    private volatile WarpSettings settings;
    private volatile BukkitTask refresher;

    @Inject
    public PaperWarps(PrismarinCorePlugin plugin, WarpStore store, TravelService travel, EventBus events,
                      ExecutorService executor, CoreConfig config) {
        this.plugin = plugin;
        this.store = store;
        this.travel = travel;
        this.events = events;
        this.executor = executor;
        this.currency = config.primaryCurrency().id();
        this.main = task -> {
            if (plugin.getServer().isPrimaryThread()) {
                task.run();
            } else {
                plugin.getServer().getScheduler().runTask(plugin, task);
            }
        };
        this.settings = WarpSettings.load(file(), currency);
    }

    public void start() {
        report(settings);
        load(true);
        refresher = plugin.getServer().getScheduler().runTaskTimer(plugin, this::refresh, REFRESH_TICKS,
                REFRESH_TICKS);
    }

    public void stop() {
        if (refresher != null) {
            refresher.cancel();
            refresher = null;
        }
        cache.clear();
    }

    public void reload() {
        WarpSettings fresh = WarpSettings.load(file(), currency);
        report(fresh);
        settings = fresh;
        load(true);
    }

    public WarpSettings settings() {
        return settings;
    }

    public TravelService travel() {
        return travel;
    }

    public List<Warp> cached() {
        return cache.get();
    }

    public Optional<Warp> cached(String name) {
        return cache.get().stream().filter(warp -> warp.named(name)).findFirst();
    }

    public NetworkLocation here(Player player) {
        Location at = player.getLocation();
        return new NetworkLocation(travel.serverId(), at.getWorld().getName(), at.getX(), at.getY(), at.getZ(),
                at.getYaw(), at.getPitch());
    }

    public boolean permitted(Player player, Warp warp) {
        return !warp.restricted() || player.hasPermission(warp.permission())
                || player.hasPermission(PERMISSION_MANAGE);
    }

    public WarpAccess access(Player player, Warp warp) {
        WarpSettings current = settings;
        return WarpAccess.of(permitted(player, warp), current.showLocked(),
                travel.allowedHere(player, current.rules(warp), PERMISSION_BYPASS_RULES));
    }

    @Override
    public CompletableFuture<List<Warp>> warps() {
        long ticket = cache.ticket();
        return CompletableFuture.supplyAsync(store::all, executor)
                .whenComplete((warps, error) -> cache.offer(ticket, warps));
    }

    @Override
    public CompletableFuture<Optional<Warp>> warp(String name) {
        return CompletableFuture.supplyAsync(() -> store.find(name), executor);
    }

    @Override
    public CompletableFuture<WarpSetResult> set(Warp warp) {
        return set(warp, warp.updatedBy().orElse(null)).thenApply(WarpStore.SetOutcome::result);
    }

    static Optional<String> refusal(Warp warp) {
        if (Warp.reserved(warp.name())) {
            return Optional.of("the warp name " + warp.name() + " is reserved for /warp edit");
        }
        for (String place : warp.rules().map(WarpRules::places).orElse(List.of())) {
            if (WarpCommandParser.place(place).isEmpty()) {
                return Optional.of(place + " is no place such as group:lobby or survival-1/world_nether");
            }
        }
        return Optional.empty();
    }

    static List<String> unknownCurrencies(List<Warp> warps, Predicate<String> known) {
        return warps.stream()
                .filter(warp -> warp.cost().filter(cost -> !cost.free() && !known.test(cost.currency())).isPresent())
                .map(warp -> "warp " + warp.name() + " costs " + warp.cost().orElseThrow().amount() + " "
                        + warp.cost().orElseThrow().currency() + ", which is no currency of economy.currencies, "
                        + "so it is free")
                .toList();
    }

    public CompletableFuture<WarpStore.SetOutcome> set(Warp warp, UUID actor) {
        Optional<String> refused = refusal(warp);
        if (refused.isPresent()) {
            return CompletableFuture.failedFuture(new IllegalArgumentException(refused.get()));
        }
        return CompletableFuture.supplyAsync(() -> store.find(warp.name()), executor)
                .thenApplyAsync(previous -> {
                    WarpSetEvent event = new WarpSetEvent(previous.flatMap(Warp::createdBy)
                            .map(warp::withCreatedBy).orElse(warp), previous.orElse(null), actor);
                    events.publish(event);
                    return !event.isCancelled();
                }, main)
                .thenApplyAsync(allowed -> allowed ? store.set(warp) : new WarpStore.SetOutcome(
                        WarpSetResult.CANCELLED, Optional.empty(), Optional.empty()), executor)
                .whenComplete((outcome, error) -> changed(error));
    }

    public CompletableFuture<WarpStore.SetOutcome> place(String name, NetworkLocation location, UUID actor) {
        return CompletableFuture.supplyAsync(() -> store.find(name), executor)
                .thenApplyAsync(previous -> {
                    WarpSetEvent event = new WarpSetEvent(WarpStore.placed(previous, name, location, actor),
                            previous.orElse(null), actor);
                    events.publish(event);
                    return !event.isCancelled();
                }, main)
                .thenApplyAsync(allowed -> allowed ? store.place(name, location, actor) : new WarpStore.SetOutcome(
                        WarpSetResult.CANCELLED, Optional.empty(), Optional.empty()), executor)
                .whenComplete((outcome, error) -> changed(error));
    }

    public CompletableFuture<EditOutcome> edit(String name, UnaryOperator<Warp> change, UUID actor) {
        return CompletableFuture.supplyAsync(() -> store.find(name), executor)
                .thenApplyAsync(found -> {
                    if (found.isEmpty()) {
                        return new EditOutcome(EditResult.NOT_FOUND, Optional.empty(), Optional.empty());
                    }
                    Warp after = change.apply(found.get());
                    if (after.equals(found.get())) {
                        return new EditOutcome(EditResult.UNCHANGED, found, found);
                    }
                    WarpSetEvent event = new WarpSetEvent(after, found.get(), actor);
                    events.publish(event);
                    return new EditOutcome(event.isCancelled() ? EditResult.CANCELLED : EditResult.CHANGED, found,
                            Optional.of(after));
                }, main)
                .thenApplyAsync(planned -> {
                    if (planned.result() != EditResult.CHANGED) {
                        return planned;
                    }
                    WarpStore.ChangeOutcome stored = store.change(name, change);
                    if (!stored.found()) {
                        return new EditOutcome(EditResult.NOT_FOUND, planned.before(), Optional.empty());
                    }
                    return new EditOutcome(EditResult.CHANGED, stored.before(), stored.after());
                }, executor)
                .whenComplete((outcome, error) -> changed(error));
    }

    public CompletableFuture<WarpStore.RenameOutcome> rename(String name, String to, UUID actor) {
        return CompletableFuture.supplyAsync(() -> new Names(store.snapshot(name), store.find(to)), executor)
                .thenApplyAsync(found -> {
                    if (found.from().isEmpty()) {
                        return new Renaming(WarpStore.RenameOutcome.of(WarpStore.RenameResult.NOT_FOUND,
                                Optional.empty()), null);
                    }
                    WarpStore.Snapshot from = found.from().get();
                    Warp before = from.warp();
                    if (found.to().isPresent() || before.named(to)) {
                        return new Renaming(WarpStore.RenameOutcome.of(WarpStore.RenameResult.NAME_TAKEN,
                                Optional.of(before)), from);
                    }
                    WarpSetEvent event = new WarpSetEvent(WarpStore.renamed(before, to, actor), before, actor);
                    events.publish(event);
                    return new Renaming(WarpStore.RenameOutcome.of(event.isCancelled()
                            ? WarpStore.RenameResult.CANCELLED : WarpStore.RenameResult.RENAMED,
                            Optional.of(before)), from);
                }, main)
                .thenApplyAsync(planned -> planned.outcome().result() == WarpStore.RenameResult.RENAMED
                        ? store.rename(planned.from(), to, actor) : planned.outcome(), executor)
                .thenApplyAsync(outcome -> {
                    if (outcome.result() == WarpStore.RenameResult.RENAMED) {
                        events.publish(new WarpDeletedEvent(outcome.before().orElseThrow(),
                                Optional.ofNullable(actor)));
                    }
                    return outcome;
                }, main)
                .whenComplete((outcome, error) -> changed(error));
    }

    private record Names(Optional<WarpStore.Snapshot> from, Optional<Warp> to) {
    }

    private record Renaming(WarpStore.RenameOutcome outcome, WarpStore.Snapshot from) {
    }

    @Override
    public CompletableFuture<Boolean> delete(String name) {
        return delete(name, null);
    }

    public CompletableFuture<Boolean> delete(String name, UUID actor) {
        return CompletableFuture.supplyAsync(() -> store.delete(name), executor)
                .thenApplyAsync(removed -> {
                    removed.ifPresent(warp -> events.publish(new WarpDeletedEvent(warp, Optional.ofNullable(actor))));
                    return removed.isPresent();
                }, main)
                .whenComplete((result, error) -> changed(error));
    }

    @Override
    public CompletableFuture<Boolean> teleport(UUID player, String name) {
        return warp(name).thenApplyAsync(warp -> {
            Player online = plugin.getServer().getPlayer(player);
            if (warp.isEmpty() || online == null) {
                return false;
            }
            teleport(online, warp.get(), false, null);
            return true;
        }, main);
    }

    public void teleport(Player player, Warp warp, boolean unsafe, String retryCommand) {
        WarpSettings current = settings;
        travel.request(player, new TravelRequest(TeleportKind.WARP, warp.name(),
                new TravelRequest.Exact(warp.location()), current.teleport(warp), current.rules(warp),
                PERMISSION_BYPASS_RULES, unsafe, retryCommand, ArrivalText.shown(warp.displayName())));
    }

    public void refresh() {
        load(false);
    }

    private void load(boolean report) {
        warps().whenComplete((warps, error) -> {
            if (error != null) {
                plugin.getLogger().log(Level.FINE, "Could not load the warps", error);
            } else if (report) {
                unknownCurrencies(warps, travel::knownCurrency).forEach(problem ->
                        plugin.getLogger().warning(WarpSettings.FILE_NAME + ": " + problem));
            }
        });
    }

    private void changed(Throwable error) {
        if (error != null) {
            plugin.getLogger().log(Level.WARNING, "Could not change the warps", error);
        }
        refresh();
    }

    private void report(WarpSettings loaded) {
        loaded.problems().forEach(problem -> plugin.getLogger().warning(WarpSettings.FILE_NAME + ": " + problem));
        WarpMenu.unknownMaterials(loaded).forEach(problem ->
                plugin.getLogger().warning(WarpSettings.FILE_NAME + ": " + problem));
        travel.costNotes(WarpSettings.FILE_NAME, loaded.teleport()).forEach(plugin.getLogger()::info);
    }

    private Path file() {
        return plugin.getDataFolder().toPath().resolve(WarpSettings.FILE_NAME);
    }
}

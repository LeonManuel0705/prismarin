// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.home;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.function.Predicate;
import java.util.logging.Level;
import net.prismarin.api.event.EventBus;
import net.prismarin.api.home.Home;
import net.prismarin.api.home.HomeDeletedEvent;
import net.prismarin.api.home.HomeService;
import net.prismarin.api.home.HomeSetEvent;
import net.prismarin.api.home.HomeSetResult;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.api.teleport.TeleportKind;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.travel.ArrivalText;
import net.prismarin.core.travel.TravelRequest;
import net.prismarin.core.travel.TravelService;
import net.prismarin.core.travel.TravelSettings;
import net.prismarin.shared.config.CoreConfig;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.permissions.PermissionAttachmentInfo;

@Singleton
public final class PaperHomes implements HomeService, Listener {

    private static final Comparator<Home> BY_NAME = Comparator.comparing(Home::name);

    private final PrismarinCorePlugin plugin;
    private final HomeStore store;
    private final TravelService travel;
    private final EventBus events;
    private final ExecutorService executor;
    private final String currency;
    private final Map<UUID, List<Home>> cache = new ConcurrentHashMap<>();
    private final Executor main;
    private volatile HomeSettings settings;

    @Inject
    public PaperHomes(PrismarinCorePlugin plugin, HomeStore store, TravelService travel, EventBus events,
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
        this.settings = HomeSettings.load(file(), currency);
    }

    public void start() {
        report(settings);
        plugin.getServer().getOnlinePlayers().forEach(player -> {
            cache.put(player.getUniqueId(), List.of());
            refresh(player.getUniqueId());
        });
    }

    public void stop() {
        cache.clear();
    }

    public void reload() {
        HomeSettings fresh = HomeSettings.load(file(), currency);
        report(fresh);
        settings = fresh;
        refresh();
    }

    public HomeSettings settings() {
        return settings;
    }

    public TravelService travel() {
        return travel;
    }

    public Predicate<Home> scope() {
        return settings.scope().partition(travel.serverId(), travel.group(), travel::groupOf);
    }

    public List<String> cachedNames(UUID player) {
        return cache.getOrDefault(player, List.of()).stream().map(Home::name).toList();
    }

    public int limit(Player player) {
        List<String> granted = new ArrayList<>();
        for (PermissionAttachmentInfo info : player.getEffectivePermissions()) {
            if (info.getValue()) {
                granted.add(info.getPermission());
            }
        }
        return HomeLimits.limit(granted, settings.defaultLimit());
    }

    public NetworkLocation here(Player player) {
        Location at = player.getLocation();
        return new NetworkLocation(travel.serverId(), at.getWorld().getName(), at.getX(), at.getY(), at.getZ(),
                at.getYaw(), at.getPitch());
    }

    public boolean maySetHere(Player player) {
        return travel.allowedHere(player, settings.set(), PERMISSION_BYPASS_RULES);
    }

    @Override
    public CompletableFuture<List<Home>> homes(UUID player) {
        Predicate<Home> scope = scope();
        return CompletableFuture.supplyAsync(() -> sorted(store.visible(player, scope)), executor)
                .whenComplete((homes, error) -> {
                    if (homes != null) {
                        cache.replace(player, homes);
                    }
                });
    }

    @Override
    public CompletableFuture<Optional<Home>> home(UUID player, String name) {
        return homes(player).thenApply(homes -> homes.stream().filter(home -> home.named(name)).findFirst());
    }

    @Override
    public CompletableFuture<HomeSetResult> set(UUID player, Home home) {
        return CompletableFuture.supplyAsync(() -> limitOf(player), main)
                .thenCompose(limit -> set(player, home, limit));
    }

    public CompletableFuture<HomeSetResult> set(UUID player, Home home, int limit) {
        Predicate<Home> scope = scope();
        return CompletableFuture.supplyAsync(() -> store.find(player, home.name(), scope), executor)
                .thenApplyAsync(previous -> {
                    HomeSetEvent event = new HomeSetEvent(player, previous.isPresent() && home.icon().isEmpty()
                            ? home.withIcon(previous.get().icon()) : home, previous.orElse(null));
                    events.publish(event);
                    return !event.isCancelled();
                }, main)
                .thenApplyAsync(allowed -> allowed ? store.set(player, home, scope, limit).result()
                        : HomeSetResult.CANCELLED, executor)
                .whenComplete((result, error) -> changed(player, error));
    }

    @Override
    public CompletableFuture<Boolean> delete(UUID player, String name) {
        Predicate<Home> scope = scope();
        return CompletableFuture.supplyAsync(() -> store.delete(player, name, scope), executor)
                .thenApplyAsync(removed -> {
                    removed.ifPresent(home -> events.publish(new HomeDeletedEvent(player, home)));
                    return removed.isPresent();
                }, main)
                .whenComplete((result, error) -> changed(player, error));
    }

    public CompletableFuture<HomeStore.RenameOutcome> rename(UUID player, Home home, String to) {
        Predicate<Home> scope = scope();
        return CompletableFuture.supplyAsync(() -> {
                    HomeSetEvent event = new HomeSetEvent(player, home.withName(to), home);
                    events.publish(event);
                    return !event.isCancelled();
                }, main)
                .thenApplyAsync(allowed -> allowed ? store.rename(player, home.name(), to, scope)
                        : new HomeStore.RenameOutcome(HomeStore.RenameResult.CANCELLED, Optional.of(home),
                        Optional.empty()), executor)
                .whenComplete((result, error) -> changed(player, error));
    }

    public CompletableFuture<Optional<Home>> icon(UUID player, Home home, String icon) {
        Predicate<Home> scope = scope();
        return CompletableFuture.supplyAsync(() -> {
                    HomeSetEvent event = new HomeSetEvent(player, home.withIcon(icon), home);
                    events.publish(event);
                    return !event.isCancelled();
                }, main)
                .thenApplyAsync(allowed -> allowed ? store.icon(player, home.name(), icon, scope)
                        : Optional.<Home>empty(), executor)
                .whenComplete((result, error) -> changed(player, error));
    }

    public CompletableFuture<HomeStore.MoveResult> move(UUID player, Home home, NetworkLocation to) {
        Predicate<Home> scope = scope();
        return CompletableFuture.supplyAsync(() -> {
                    HomeSetEvent event = new HomeSetEvent(player, home.withLocation(to), home);
                    events.publish(event);
                    return !event.isCancelled();
                }, main)
                .thenApplyAsync(allowed -> allowed ? store.move(player, home.name(), to, scope)
                        : HomeStore.MoveResult.CANCELLED, executor)
                .whenComplete((result, error) -> changed(player, error));
    }

    @Override
    public CompletableFuture<OptionalInt> limit(UUID player) {
        return CompletableFuture.supplyAsync(() -> {
            int limit = limitOf(player);
            return limit == HomeLimits.UNLIMITED ? OptionalInt.empty() : OptionalInt.of(limit);
        }, main);
    }

    private int limitOf(UUID player) {
        Player online = plugin.getServer().getPlayer(player);
        return online == null ? settings.defaultLimit() : limit(online);
    }

    @Override
    public CompletableFuture<Boolean> teleport(UUID player, String name) {
        return home(player, name).thenApplyAsync(home -> {
            Player online = plugin.getServer().getPlayer(player);
            if (home.isEmpty() || online == null) {
                return false;
            }
            teleport(online, home.get(), HomeMenu.self(online), false, null);
            return true;
        }, main);
    }

    public void teleport(Player player, Home home, HomeMenu.Owner owner, boolean unsafe, String retryCommand) {
        HomeSettings current = settings;
        TravelSettings teleport = owner.self() ? current.teleport() : current.teleport().free();
        travel.request(player, new TravelRequest(TeleportKind.HOME, home.name(),
                new TravelRequest.Exact(home.location()), teleport, current.use(), PERMISSION_BYPASS_RULES, unsafe,
                retryCommand, owner.self() ? ArrivalText.PLAIN : ArrivalText.ownedBy(owner.name())));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        cache.put(uuid, List.of());
        refresh(uuid);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        cache.remove(event.getPlayer().getUniqueId());
    }

    public void refresh() {
        cache.keySet().forEach(this::refresh);
    }

    private void refresh(UUID player) {
        homes(player).exceptionally(error -> {
            plugin.getLogger().log(Level.FINE, "Could not load the homes of " + player, error);
            return List.of();
        });
    }

    private void changed(UUID player, Throwable error) {
        if (error != null) {
            plugin.getLogger().log(Level.WARNING, "Could not change the homes of " + player, error);
        }
        if (cache.containsKey(player)) {
            refresh(player);
        }
    }

    private void report(HomeSettings loaded) {
        loaded.problems().forEach(problem -> plugin.getLogger().warning(HomeSettings.FILE_NAME + ": " + problem));
        HomeMenu.unknownMaterials(loaded).forEach(problem ->
                plugin.getLogger().warning(HomeSettings.FILE_NAME + ": " + problem));
        travel.costNotes(HomeSettings.FILE_NAME, loaded.teleport()).forEach(plugin.getLogger()::info);
    }

    private Path file() {
        return plugin.getDataFolder().toPath().resolve(HomeSettings.FILE_NAME);
    }

    private static List<Home> sorted(List<Home> homes) {
        return homes.stream().sorted(BY_NAME).toList();
    }
}

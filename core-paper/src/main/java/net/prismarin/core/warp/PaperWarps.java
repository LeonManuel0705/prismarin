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
import java.util.function.UnaryOperator;
import java.util.logging.Level;
import net.prismarin.api.event.EventBus;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.api.teleport.TeleportKind;
import net.prismarin.api.warp.Warp;
import net.prismarin.api.warp.WarpDeletedEvent;
import net.prismarin.api.warp.WarpService;
import net.prismarin.api.warp.WarpSetEvent;
import net.prismarin.api.warp.WarpSetResult;
import net.prismarin.core.PrismarinCorePlugin;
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
    private volatile WarpSettings settings;
    private volatile List<Warp> cache = List.of();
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
        refresh();
        refresher = plugin.getServer().getScheduler().runTaskTimer(plugin, this::refresh, REFRESH_TICKS,
                REFRESH_TICKS);
    }

    public void stop() {
        if (refresher != null) {
            refresher.cancel();
            refresher = null;
        }
        cache = List.of();
    }

    public void reload() {
        WarpSettings fresh = WarpSettings.load(file(), currency);
        report(fresh);
        settings = fresh;
        refresh();
    }

    public WarpSettings settings() {
        return settings;
    }

    public TravelService travel() {
        return travel;
    }

    public List<Warp> cached() {
        return cache;
    }

    public Optional<Warp> cached(String name) {
        return cache.stream().filter(warp -> warp.named(name)).findFirst();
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
        return CompletableFuture.supplyAsync(store::all, executor).whenComplete((warps, error) -> {
            if (warps != null) {
                cache = warps;
            }
        });
    }

    @Override
    public CompletableFuture<Optional<Warp>> warp(String name) {
        return warps().thenApply(warps -> warps.stream().filter(warp -> warp.named(name)).findFirst());
    }

    @Override
    public CompletableFuture<WarpSetResult> set(Warp warp) {
        return set(warp, warp.updatedBy().orElse(null)).thenApply(WarpStore.SetOutcome::result);
    }

    public CompletableFuture<WarpStore.SetOutcome> set(Warp warp, UUID actor) {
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
                PERMISSION_BYPASS_RULES, unsafe, retryCommand));
    }

    private void refresh() {
        warps().exceptionally(error -> {
            plugin.getLogger().log(Level.FINE, "Could not load the warps", error);
            return List.of();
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

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.spawn;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BiPredicate;
import java.util.function.Supplier;
import java.util.logging.Level;
import net.prismarin.api.event.EventBus;
import net.prismarin.api.queue.QueueTarget;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.api.spawn.SpawnClearedEvent;
import net.prismarin.api.spawn.SpawnService;
import net.prismarin.api.spawn.SpawnSetEvent;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.api.teleport.TeleportKind;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.api.LobbySpawnProvider;
import net.prismarin.core.travel.ArrivalText;
import net.prismarin.core.travel.TravelArrivals;
import net.prismarin.core.travel.TravelRequest;
import net.prismarin.core.travel.TravelService;
import net.prismarin.shared.config.CoreConfig;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

@Singleton
public final class PaperSpawns implements SpawnService, Listener {

    private final PrismarinCorePlugin plugin;
    private final SpawnStore store;
    private final TravelService travel;
    private final TravelArrivals arrivals;
    private final LobbySpawnRegistry lobbies;
    private final ServerDirectory directory;
    private final EventBus events;
    private final ExecutorService executor;
    private final String currency;
    private final Executor main;
    private final ReentrantLock writes = new ReentrantLock();
    private volatile SpawnSettings settings;
    private volatile Map<String, NetworkLocation> spawns = Map.of();

    @Inject
    public PaperSpawns(PrismarinCorePlugin plugin, SpawnStore store, TravelService travel, TravelArrivals arrivals,
                       LobbySpawnRegistry lobbies, ServerDirectory directory, EventBus events,
                       ExecutorService executor, CoreConfig config) {
        this.plugin = plugin;
        this.store = store;
        this.travel = travel;
        this.arrivals = arrivals;
        this.lobbies = lobbies;
        this.directory = directory;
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
        this.settings = SpawnSettings.load(file(), currency);
    }

    public void start() {
        report(settings);
        travel.spawns(this::arrivalSpawn);
        arrivals.joinsWithoutArrival(this::joined);
        refresh();
    }

    public void stop() {
        travel.spawns(null);
        arrivals.joinsWithoutArrival(null);
        spawns = Map.of();
    }

    public void reload() {
        SpawnSettings fresh = SpawnSettings.load(file(), currency);
        report(fresh);
        if (!fresh.defaultWorld().isEmpty() && plugin.getServer().getWorld(fresh.defaultWorld()) == null) {
            plugin.getLogger().warning(SpawnSettings.FILE_NAME + ": default-world " + fresh.defaultWorld()
                    + " is not loaded, the main world counts until it is");
        }
        settings = fresh;
        refresh();
    }

    public SpawnSettings settings() {
        return settings;
    }

    public String serverId() {
        return travel.serverId();
    }

    public String retry() {
        return settings.command("spawn") ? TravelService.command("spawn") + " " + TravelService.UNSAFE_FLAG : null;
    }

    public Optional<LobbySpawnProvider> lobby(World world) {
        if (world == null) {
            return Optional.empty();
        }
        return lobbies.provider().filter(provider -> SpawnChoice.lobbyWorld(true, provider.handles(world),
                settings.lobbyWorld(world.getName())));
    }

    private boolean leftToLobby(World world, BiPredicate<LobbySpawnProvider, World> handled) {
        return world != null && lobbies.provider()
                .filter(provider -> SpawnChoice.leftToLobby(true, handled.test(provider, world)))
                .isPresent();
    }

    public void teleport(Player player, boolean unsafe, String retryCommand) {
        SpawnSettings current = settings;
        if (SpawnChoice.remote(current.target(), travel.serverId(), travel.group())) {
            QueueTarget target = current.target().orElseThrow();
            travel.request(player, new TravelRequest(TeleportKind.SPAWN, "", new TravelRequest.ServerSpawn(target),
                    current.teleport(), current.use(), PERMISSION_BYPASS_RULES, unsafe, retryCommand,
                    ArrivalText.PLAIN));
            return;
        }
        Location at = resolve(player, player.getWorld().getName());
        travel.request(player, new TravelRequest(TeleportKind.SPAWN, "", new TravelRequest.Exact(location(at)),
                current.teleport(), current.use(), PERMISSION_BYPASS_RULES, unsafe, retryCommand, ArrivalText.PLAIN));
    }

    public NetworkLocation here(Player player) {
        return location(player.getLocation());
    }

    @Override
    public CompletableFuture<Optional<NetworkLocation>> spawn(String server, String world) {
        Objects.requireNonNull(server, "server");
        Objects.requireNonNull(world, "world");
        return CompletableFuture.supplyAsync(() -> store.find(server, world), executor);
    }

    @Override
    public CompletableFuture<Void> set(NetworkLocation spawn) {
        Objects.requireNonNull(spawn, "spawn");
        return CompletableFuture.runAsync(() -> locked(() -> {
                    store.set(spawn);
                    cacheIfOwn(spawn.server());
                    return null;
                }), executor)
                .thenRunAsync(() -> events.publish(new SpawnSetEvent(spawn)), main);
    }

    @Override
    public CompletableFuture<Boolean> clear(String server, String world) {
        Objects.requireNonNull(server, "server");
        Objects.requireNonNull(world, "world");
        return CompletableFuture.supplyAsync(() -> locked(() -> {
                    Optional<NetworkLocation> removed = store.clear(server, world);
                    cacheIfOwn(server);
                    return removed;
                }), executor)
                .thenApplyAsync(removed -> {
                    removed.ifPresent(spawn -> events.publish(new SpawnClearedEvent(spawn.server(), spawn.world())));
                    return removed.isPresent();
                }, main);
    }

    @Override
    public CompletableFuture<Boolean> teleport(UUID player) {
        return CompletableFuture.supplyAsync(() -> {
            Player online = plugin.getServer().getPlayer(player);
            if (online == null) {
                return false;
            }
            teleport(online, false, retry());
            return true;
        }, main);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        boolean respawnPoint = player.getRespawnLocation(false) != null && !event.isMissingRespawnBlock();
        if (!SpawnChoice.takesRespawn(settings.respawnAtSpawn(), event.isBedSpawn() || event.isAnchorSpawn(),
                respawnPoint, leftToLobby(player.getWorld(), LobbySpawnProvider::handlesRespawn))) {
            return;
        }
        String world = event.getRespawnReason() == PlayerRespawnEvent.RespawnReason.END_PORTAL
                ? defaultWorld().getName() : player.getWorld().getName();
        setSpawn(player, world).ifPresent(event::setRespawnLocation);
    }

    private void joined(Player player, boolean first) {
        SpawnSettings current = settings;
        if (!SpawnChoice.takesJoin(current.teleportOnJoin(), current.teleportOnFirstJoin(), first,
                leftToLobby(player.getWorld(), LobbySpawnProvider::handlesJoin))) {
            return;
        }
        setSpawn(player, player.getWorld().getName()).ifPresent(location ->
                player.teleportAsync(location, PlayerTeleportEvent.TeleportCause.PLUGIN));
    }

    private Location resolve(Player player, String world) {
        return SpawnChoice.forWorld(world, defaultWorld().getName(), name -> lobbySpawn(player, name), this::stored,
                this::vanilla);
    }

    private Optional<Location> setSpawn(Player player, String world) {
        return SpawnChoice.set(world, defaultWorld().getName(), name -> lobbySpawn(player, name), this::stored);
    }

    private Location arrivalSpawn(Player player) {
        return SpawnChoice.onArrival(player.getWorld().getName(), defaultWorld().getName(),
                name -> lobbySpawn(player, name), this::stored, this::vanilla);
    }

    private Optional<Location> lobbySpawn(Player player, String name) {
        World world = plugin.getServer().getWorld(name);
        return lobby(world).flatMap(provider -> provider.spawn(player, world))
                .filter(location -> location.getWorld() != null);
    }

    private Optional<Location> stored(String name) {
        NetworkLocation spawn = spawns.get(name.toLowerCase(Locale.ROOT));
        World world = spawn == null ? null : plugin.getServer().getWorld(spawn.world());
        if (world == null) {
            return Optional.empty();
        }
        return Optional.of(new Location(world, spawn.x(), spawn.y(), spawn.z(), spawn.yaw(), spawn.pitch()));
    }

    private Location vanilla(String name) {
        World world = plugin.getServer().getWorld(name);
        return TravelService.worldSpawn(world == null ? defaultWorld() : world);
    }

    private World defaultWorld() {
        String name = settings.defaultWorld();
        World chosen = name.isEmpty() ? null : plugin.getServer().getWorld(name);
        return chosen == null ? plugin.getServer().getWorlds().getFirst() : chosen;
    }

    private NetworkLocation location(Location at) {
        return new NetworkLocation(travel.serverId(), at.getWorld().getName(), at.getX(), at.getY(), at.getZ(),
                at.getYaw(), at.getPitch());
    }

    private void refresh() {
        String server = travel.serverId();
        CompletableFuture.runAsync(() -> locked(() -> {
            spawns = SpawnStore.byWorld(store.all(server));
            return null;
        }), executor).exceptionally(error -> {
            plugin.getLogger().log(Level.WARNING, "Could not load the spawns of this server", error);
            return null;
        });
    }

    private void cacheIfOwn(String server) {
        if (server.strip().equalsIgnoreCase(travel.serverId())) {
            spawns = SpawnStore.byWorld(store.all(server));
        }
    }

    private <T> T locked(Supplier<T> work) {
        writes.lock();
        try {
            return work.get();
        } finally {
            writes.unlock();
        }
    }

    private void report(SpawnSettings loaded) {
        loaded.problems().forEach(problem -> plugin.getLogger().warning(SpawnSettings.FILE_NAME + ": " + problem));
        travel.costNotes(SpawnSettings.FILE_NAME, loaded.teleport()).forEach(plugin.getLogger()::info);
        Optional<QueueTarget> remote = loaded.target()
                .filter(target -> SpawnChoice.remote(loaded.target(), travel.serverId(), travel.group()));
        remote.filter(target -> target.isServer() ? directory.byName(target.name()).isEmpty()
                        : directory.byGroup(target.name()).isEmpty())
                .ifPresent(target -> plugin.getLogger().warning(SpawnSettings.FILE_NAME + ": target "
                        + target.id() + " is not in servers.yml, /spawn cannot reach it"));
        if (remote.isPresent() && !travel.sharedStorage()) {
            plugin.getLogger().info(SpawnSettings.FILE_NAME + ": target " + remote.get().id() + " needs shared "
                    + "storage (storage.mode MYSQL, MARIADB or MONGO). With this storage every server keeps its own, "
                    + "so the target server cannot see the teleport and the player stays where he lands there");
        }
    }

    private Path file() {
        return plugin.getDataFolder().toPath().resolve(SpawnSettings.FILE_NAME);
    }
}

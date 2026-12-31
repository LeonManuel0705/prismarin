// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.travel;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.function.Function;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.economy.Currency;
import net.prismarin.api.economy.EconomyService;
import net.prismarin.api.event.EventBus;
import net.prismarin.api.event.Subscription;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.api.queue.QueueLeftEvent;
import net.prismarin.api.queue.QueueResult;
import net.prismarin.api.queue.QueueStatus;
import net.prismarin.api.queue.QueueTarget;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.api.teleport.TeleportKind;
import net.prismarin.api.teleport.TeleportStartEvent;
import net.prismarin.api.teleport.TeleportedEvent;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.command.CurrencyNames;
import net.prismarin.core.locale.PlayerLocales;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.network.ProxyLink;
import net.prismarin.shared.status.QueueingConnector;
import net.prismarin.shared.text.Numbers;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;

@Singleton
public final class TravelService {

    public static final String PERMISSION_INSTANT = "prismarin.teleport.instant";
    public static final String PERMISSION_BYPASS_COOLDOWN = "prismarin.teleport.bypass-cooldown";
    public static final String PERMISSION_FREE = "prismarin.teleport.free";
    public static final String UNSAFE_FLAG = "--unsafe";
    public static final String NAMESPACE = "prismarincore";

    private final PrismarinCorePlugin plugin;
    private final CoreConfig config;
    private final ServerDirectory directory;
    private final QueueingConnector connector;
    private final EconomyService economy;
    private final EventBus events;
    private final LocaleService locale;
    private final ProfileService profiles;
    private final ExecutorService executor;
    private final PendingTeleports pendings;
    private final Warmups warmups;
    private final Cooldowns cooldowns = new Cooldowns(Clock.systemUTC());
    private final PendingWrites written = new PendingWrites();
    private final Flights flights = new Flights();
    private final Map<UUID, CompletableFuture<Void>> storage = new ConcurrentHashMap<>();
    private volatile Function<Player, Location> spawns = TravelService::mainWorldSpawn;
    private volatile Subscription queueLeft;

    @Inject
    public TravelService(PrismarinCorePlugin plugin, CoreConfig config, ServerDirectory directory,
                         QueueingConnector connector, EconomyService economy, EventBus events, LocaleService locale,
                         ProfileService profiles, ExecutorService executor, PendingTeleports pendings,
                         Warmups warmups) {
        this.plugin = plugin;
        this.config = config;
        this.directory = directory;
        this.connector = connector;
        this.economy = economy;
        this.events = events;
        this.locale = locale;
        this.profiles = profiles;
        this.executor = executor;
        this.pendings = pendings;
        this.warmups = warmups;
    }

    public String serverId() {
        return config.serverId();
    }

    public String group() {
        return groupOf(config.serverId()).orElse(NetworkServer.GROUP_DEFAULT);
    }

    public Optional<String> groupOf(String server) {
        return directory.byName(server).map(NetworkServer::group);
    }

    public static String command(String label) {
        return "/" + NAMESPACE + ":" + label;
    }

    public boolean sharedStorage() {
        return config.storageMode() == CoreConfig.StorageMode.MYSQL
                || config.storageMode() == CoreConfig.StorageMode.MONGO;
    }

    public Component serverName(String server) {
        return locale.format(directory.byName(server).map(NetworkServer::displayName).orElse(server));
    }

    public void spawns(Function<Player, Location> resolver) {
        spawns = resolver == null ? TravelService::mainWorldSpawn : resolver;
    }

    public void start() {
        if (queueLeft == null) {
            queueLeft = events.subscribe(QueueLeftEvent.class, this::queueLeft);
        }
    }

    public void stop() {
        if (queueLeft != null) {
            queueLeft.unsubscribe();
            queueLeft = null;
        }
        warmups.stopAll();
        cooldowns.clear();
        written.clear();
        flights.clear();
    }

    public void left(UUID player) {
        cooldowns.dropExpired(player);
        flights.drop(player);
    }

    public void taken(UUID player) {
        written.forget(player);
    }

    public List<String> costNotes(String file, TravelSettings settings) {
        List<String> notes = new ArrayList<>();
        if (!settings.paid()) {
            return notes;
        }
        if (!economy.enabled()) {
            notes.add(file + " sets a teleport cost, but systems.economy is off, so these teleports are free");
        } else if (economy.currency(settings.currency()).isEmpty()) {
            notes.add(file + " charges " + settings.currency() + ", which is no currency of economy.currencies, "
                    + "so these teleports are free");
        }
        return notes;
    }

    public Optional<Currency> charge(TravelSettings settings) {
        if (!settings.paid() || !economy.enabled()) {
            return Optional.empty();
        }
        return economy.currency(settings.currency());
    }

    public boolean knownCurrency(String id) {
        return economy.enabled() ? economy.currency(id).isPresent() : known(id, config.currencies());
    }

    static boolean known(String id, List<Currency> currencies) {
        return id != null && currencies.stream().anyMatch(currency -> currency.id().equalsIgnoreCase(id.strip()));
    }

    static long due(long cost, boolean currencyKnown, boolean free) {
        return currencyKnown && !free ? Math.max(0L, cost) : 0L;
    }

    public boolean allowedHere(Player player, PlaceRules rules, String bypassPermission) {
        return (!bypassPermission.isEmpty() && player.hasPermission(bypassPermission))
                || rules.allows(serverId(), group(), player.getWorld().getName());
    }

    public void request(Player player, TravelRequest request) {
        UUID uuid = player.getUniqueId();
        if (flights.flying(uuid)) {
            return;
        }
        TeleportStartEvent event = new TeleportStartEvent(uuid, request.kind(), request.name(),
                request.location().orElse(null));
        events.publish(event);
        if (event.isCancelled()) {
            return;
        }
        if (!allowedHere(player, request.rules(), request.bypassRulesPermission())) {
            send(player, "teleport.blocked-here");
            return;
        }
        Duration left = cooldowns.remaining(uuid, request.kind());
        if (!left.isZero() && !player.hasPermission(PERMISSION_BYPASS_COOLDOWN)) {
            send(player, "teleport.cooldown", Placeholder.unparsed("time", Cooldowns.text(left)));
            return;
        }
        Charge charge = charge(player, request.settings().cost(), request.settings().currency(),
                request.settings().cooldownSeconds());
        affordable(player, charge, () -> {
            if (flights.flying(uuid)) {
                return;
            }
            warmup(player, request, charge, replacePending(uuid, request));
        });
    }

    public void arrive(Player player, PendingTeleport pending) {
        Charge charge = charge(player, pending.cost(), pending.currency(), pending.cooldownSeconds());
        affordable(player, charge, () -> land(player, pending, charge));
    }

    private void land(Player player, PendingTeleport pending, Charge charge) {
        NetworkLocation location = pending.location().orElseGet(() -> located(spawns.apply(player)));
        World world = plugin.getServer().getWorld(location.world());
        if (world == null) {
            send(player, "teleport.world-missing", Placeholder.unparsed("world", location.world()));
            return;
        }
        chunks(world, location).whenComplete((unused, error) -> main(() -> {
            if (!player.isOnline()) {
                return;
            }
            Optional<SafeSpots.Spot> spot = pending.unsafe() ? Optional.empty()
                    : SafeSpots.find(new BukkitBlockProbe(world), location.x(), location.y(), location.z(),
                            maxDrop(player));
            if (spot.isEmpty() && !keepsTargetWithoutSafeSpot(pending)) {
                fallback(player, world, pending, charge.free());
                return;
            }
            Location target = spot.map(found -> at(world, found, location)).orElseGet(() -> new Location(world,
                    location.x(), location.y(), location.z(), location.yaw(), location.pitch()));
            go(player, target, pending.kind(), pending.name(), pending.arrival(), charge, true, false, () -> { });
        }));
    }

    static boolean keepsTargetWithoutSafeSpot(PendingTeleport pending) {
        return pending.unsafe() || pending.kind() == TeleportKind.SPAWN;
    }

    private void fallback(Player player, World world, PendingTeleport pending, Charge charge) {
        Location centre = worldSpawn(world);
        NetworkLocation around = located(centre);
        chunks(world, around).whenComplete((unused, error) -> main(() -> {
            if (!player.isOnline()) {
                return;
            }
            Location target = SafeSpots.find(new BukkitBlockProbe(world), around.x(), around.y(), around.z(),
                            maxDrop(player))
                    .map(spot -> at(world, spot, around))
                    .orElse(centre);
            go(player, target, pending.kind(), pending.name(), pending.arrival(), charge, true, true, () -> { });
        }));
    }

    static Optional<String> statusKey(QueueStatus status) {
        return switch (status) {
            case SENT, QUEUED, ALREADY_QUEUED, ALREADY_THERE, NOT_LEADER, MAINTENANCE -> Optional.empty();
            case UNKNOWN_TARGET -> Optional.of("teleport.unknown-server");
            case NO_SERVER -> Optional.of("teleport.server-unavailable");
            case OFFLINE, CANCELLED, DISABLED, FAILED -> Optional.of("teleport.failed");
        };
    }

    private Charge charge(Player player, long cost, String currencyId, int cooldownSeconds) {
        Optional<Currency> currency = cost > 0L && economy.enabled() ? economy.currency(currencyId)
                : Optional.empty();
        long amount = due(cost, currency.isPresent(), player.hasPermission(PERMISSION_FREE));
        return amount <= 0L ? new Charge(null, 0L, cooldownSeconds)
                : new Charge(currency.get(), amount, cooldownSeconds);
    }

    private Optional<QueueTarget> replacePending(UUID uuid, TravelRequest request) {
        Optional<QueueTarget> queued = written.queued(uuid, System.currentTimeMillis());
        if (queued.isPresent() && !request.local(serverId(), group())
                && queued.get().id().equalsIgnoreCase(request.target().id())) {
            return Optional.empty();
        }
        if (queued.isEmpty()) {
            written.forget(uuid);
        }
        io(uuid, () -> pendings.delete(uuid));
        return queued;
    }

    private void leave(UUID uuid, QueueTarget target) {
        written.forget(uuid);
        connector.leave(uuid, target).whenComplete((left, error) -> {
            if (error != null) {
                plugin.getLogger().log(Level.FINE, "Could not take " + uuid + " out of the queue of " + target.id(),
                        error);
            }
        });
    }

    private void affordable(Player player, Charge charge, Runnable next) {
        if (charge.currency() == null || charge.amount() <= 0L) {
            next.run();
            return;
        }
        String name = player.getName();
        economy.balance(player.getUniqueId(), charge.currency()).whenComplete((balance, error) -> main(() -> {
            if (!player.isOnline()) {
                return;
            }
            if (error != null || balance == null) {
                plugin.getLogger().log(Level.WARNING, "Could not read the balance of " + name, error);
                send(player, "teleport.failed");
                return;
            }
            if (balance < charge.amount()) {
                Locale target = language(player);
                send(player, "teleport.not-enough-money",
                        Placeholder.unparsed("amount", Numbers.format(charge.amount(), target)),
                        Placeholder.unparsed("missing", Numbers.format(charge.amount() - balance, target)),
                        Placeholder.component("currency", CurrencyNames.render(locale, charge.currency(), target)));
                return;
            }
            next.run();
        }));
    }

    private void warmup(Player player, TravelRequest request, Charge charge, Optional<QueueTarget> leaving) {
        TravelSettings settings = request.settings();
        int seconds = player.hasPermission(PERMISSION_INSTANT) ? 0 : settings.warmupSeconds();
        Runnable depart = () -> flights.depart(player.getUniqueId())
                .ifPresent(flight -> execute(player, request, charge, leaving, flight));
        warmups.start(player, seconds, settings.cancelOnMove(), settings.cancelOnDamage(), () -> {
            if (seconds <= 0) {
                depart.run();
            } else {
                affordable(player, charge, depart);
            }
        });
    }

    private void execute(Player player, TravelRequest request, Charge charge, Optional<QueueTarget> leaving,
                         Flights.Flight flight) {
        try {
            if (!player.isOnline()) {
                flight.land();
                return;
            }
            if (!allowedHere(player, request.rules(), request.bypassRulesPermission())) {
                flight.land();
                send(player, "teleport.blocked-here");
                return;
            }
            leaving.ifPresent(target -> leave(player.getUniqueId(), target));
            if (!request.local(serverId(), group())) {
                sendAway(player, request, request.target(), charge, flight);
                return;
            }
            switch (request.destination()) {
                case TravelRequest.ServerSpawn ignored -> here(player, request, located(spawns.apply(player)),
                        charge, flight);
                case TravelRequest.Exact exact -> here(player, request, exact.location(), charge, flight);
            }
        } catch (RuntimeException e) {
            failed(player, flight, e);
        }
    }

    private void failed(Player player, Flights.Flight flight, RuntimeException error) {
        flight.land();
        plugin.getLogger().log(Level.WARNING, "The teleport of " + player.getName() + " failed", error);
        if (player.isOnline()) {
            send(player, "teleport.failed");
        }
    }

    private void here(Player player, TravelRequest request, NetworkLocation location, Charge charge,
                      Flights.Flight flight) {
        World world = plugin.getServer().getWorld(location.world());
        if (world == null) {
            flight.land();
            send(player, "teleport.world-missing", Placeholder.unparsed("world", location.world()));
            return;
        }
        chunks(world, location).whenComplete((unused, error) -> main(() -> {
            try {
                if (!player.isOnline()) {
                    flight.land();
                    return;
                }
                Location target = new Location(world, location.x(), location.y(), location.z(), location.yaw(),
                        location.pitch());
                if (!request.unsafe()) {
                    Optional<SafeSpots.Spot> spot = SafeSpots.find(new BukkitBlockProbe(world), location.x(),
                            location.y(), location.z(), maxDrop(player));
                    if (spot.isEmpty()) {
                        flight.land();
                        unsafe(player, request.retry());
                        return;
                    }
                    target = at(world, spot.get(), location);
                }
                go(player, target, request.kind(), request.name(), request.arrival(), charge, false, false,
                        flight::land);
            } catch (RuntimeException e) {
                failed(player, flight, e);
            }
        }));
    }

    private void sendAway(Player player, TravelRequest request, QueueTarget target, Charge charge,
                          Flights.Flight flight) {
        UUID uuid = player.getUniqueId();
        TravelSettings settings = charge.currency() == null ? request.settings().free() : request.settings();
        long now = System.currentTimeMillis();
        long expires = now + PendingTeleports.SENT_MILLIS;
        PendingTeleport pending = PendingTeleport.of(request, target, settings, expires);
        written.remember(uuid, target, expires, now);
        stored(uuid, () -> pendings.write(uuid, pending, now))
                .thenCompose(unused -> player.isOnline() ? connector.travel(uuid, target)
                        : CompletableFuture.completedFuture(QueueResult.of(QueueStatus.OFFLINE)))
                .whenComplete((result, error) -> main(() -> {
                    flight.land();
                    answer(player, target, result, error);
                }));
    }

    private void answer(Player player, QueueTarget target, QueueResult result, Throwable error) {
        UUID uuid = player.getUniqueId();
        switch (pendingFate(result, error)) {
            case EXTEND -> {
                long expires = System.currentTimeMillis() + PendingTeleports.QUEUED_MILLIS;
                written.extend(uuid, expires);
                io(uuid, () -> pendings.extend(uuid, expires));
            }
            case KEEP -> {
                if (ProxyLink.carrierLeft(error)) {
                    plugin.getLogger().info("Keeping the pending teleport of " + player.getName() + " to "
                            + target.id() + ": the player left before the proxy answered and may have been sent");
                } else if (player.isOnline()) {
                    send(player, "teleport.connecting",
                            Placeholder.component("server", serverName(result.server().orElse(target.name()))));
                }
            }
            case DROP -> {
                if (result == null) {
                    plugin.getLogger().log(Level.WARNING, "Could not send " + player.getName() + " to "
                            + target.id(), error);
                }
                written.forget(uuid);
                io(uuid, () -> pendings.delete(uuid));
                if (player.isOnline()) {
                    (result == null ? Optional.of("teleport.failed") : statusKey(result.status()))
                            .ifPresent(key -> send(player, key,
                                    Placeholder.component("server", serverName(target.name()))));
                }
            }
        }
    }

    static PendingFate pendingFate(QueueResult result, Throwable error) {
        if (ProxyLink.carrierLeft(error)) {
            return PendingFate.KEEP;
        }
        if (error != null || result == null) {
            return PendingFate.DROP;
        }
        if (result.sent()) {
            return PendingFate.KEEP;
        }
        return result.waiting() ? PendingFate.EXTEND : PendingFate.DROP;
    }

    private void go(Player player, Location target, TeleportKind kind, String name, ArrivalText arrival,
                    Charge charge, boolean switched, boolean fallback, Runnable landed) {
        player.teleportAsync(target, PlayerTeleportEvent.TeleportCause.COMMAND).whenComplete((done, error) ->
                main(() -> {
                    landed.run();
                    if (!player.isOnline()) {
                        return;
                    }
                    if (error != null || !Boolean.TRUE.equals(done)) {
                        send(player, error == null ? "teleport.refused" : "teleport.failed");
                        return;
                    }
                    arrived(player, target, kind, name, arrival, charge, switched, fallback);
                }));
    }

    private void arrived(Player player, Location target, TeleportKind kind, String name, ArrivalText arrival,
                         Charge charge, boolean switched, boolean fallback) {
        UUID uuid = player.getUniqueId();
        cooldowns.start(uuid, kind, Duration.ofSeconds(charge.cooldownSeconds()));
        if (fallback) {
            send(player, "teleport.spawn-fallback");
        } else {
            send(player, arrival.key(kind), arrival.display().isEmpty() ? Placeholder.unparsed("name", name)
                    : Placeholder.component("name", locale.format(arrival.display())),
                    Placeholder.unparsed("player", arrival.owner()));
        }
        if (charge.currency() != null && charge.amount() > 0L && !player.hasPermission(PERMISSION_FREE)) {
            Currency currency = charge.currency();
            String playerName = player.getName();
            economy.withdraw(uuid, currency, charge.amount()).whenComplete((paid, error) -> main(() -> {
                if (error != null || paid == null || !paid.success()) {
                    plugin.getLogger().warning("Could not charge " + charge.amount() + " " + currency.id() + " from "
                            + playerName + " for a teleport" + (error == null ? "" : ": " + error.getMessage()));
                    return;
                }
                if (player.isOnline()) {
                    Locale language = language(player);
                    send(player, "teleport.paid", Placeholder.unparsed("amount",
                                    Numbers.format(charge.amount(), language)),
                            Placeholder.component("currency", CurrencyNames.render(locale, currency, language)));
                }
            }));
        }
        events.publish(new TeleportedEvent(uuid, kind, name, located(target), switched));
    }

    private void unsafe(Player player, Optional<String> retry) {
        Locale language = language(player);
        Component message = locale.render("teleport.unsafe", language);
        if (retry.isPresent()) {
            message = message.append(Component.space()).append(locale.render("teleport.unsafe-anyway", language)
                    .clickEvent(ClickEvent.runCommand(retry.get()))
                    .hoverEvent(HoverEvent.showText(locale.render("teleport.unsafe-hover", language))));
        }
        player.sendMessage(message);
    }

    private CompletableFuture<Void> chunks(World world, NetworkLocation location) {
        int minX = (location.blockX() - SafeSpots.RADIUS) >> 4;
        int maxX = (location.blockX() + SafeSpots.RADIUS) >> 4;
        int minZ = (location.blockZ() - SafeSpots.RADIUS) >> 4;
        int maxZ = (location.blockZ() + SafeSpots.RADIUS) >> 4;
        List<CompletableFuture<?>> loads = new ArrayList<>();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                loads.add(world.getChunkAtAsync(x, z));
            }
        }
        return CompletableFuture.allOf(loads.toArray(CompletableFuture[]::new));
    }

    private static Location at(World world, SafeSpots.Spot spot, NetworkLocation original) {
        return new Location(world, spot.x(), spot.y(), spot.z(), original.yaw(), original.pitch());
    }

    private NetworkLocation located(Location at) {
        return new NetworkLocation(serverId(), at.getWorld().getName(), at.getX(), at.getY(), at.getZ(), at.getYaw(),
                at.getPitch());
    }

    public static Location worldSpawn(World world) {
        Location spawn = world.getSpawnLocation();
        SafeSpots.Spot centre = SafeSpots.centred(spawn.getX(), spawn.getY(), spawn.getZ());
        return new Location(world, centre.x(), centre.y(), centre.z(), spawn.getYaw(), spawn.getPitch());
    }

    private void queueLeft(QueueLeftEvent event) {
        List<UUID> players = new ArrayList<>(event.party());
        players.add(event.player());
        long now = System.currentTimeMillis();
        for (UUID uuid : players) {
            OptionalLong ours = written.through(uuid, event.target(), now);
            OptionalLong writtenBy = dropsPending(event.reason(), uuid.equals(event.player()),
                    plugin.getServer().getPlayer(uuid) != null, ours);
            if (writtenBy.isEmpty()) {
                continue;
            }
            if (ours.isPresent()) {
                written.forget(uuid);
            }
            io(uuid, () -> pendings.cancel(uuid, event.target(), writtenBy.getAsLong()));
        }
    }

    static OptionalLong dropsPending(QueueLeftEvent.Reason reason, boolean subject, boolean here, OptionalLong ours) {
        if (!here) {
            return ours;
        }
        return subject && reason == QueueLeftEvent.Reason.DISCONNECTED ? OptionalLong.empty()
                : OptionalLong.of(Long.MAX_VALUE);
    }

    static double maxDrop(boolean canFly, GameMode mode) {
        return canFly || mode == GameMode.CREATIVE || mode == GameMode.SPECTATOR ? SafeSpots.ANY_DROP
                : SafeSpots.MAX_DROP;
    }

    private static double maxDrop(Player player) {
        return maxDrop(player.getAllowFlight(), player.getGameMode());
    }

    private static Location mainWorldSpawn(Player player) {
        return worldSpawn(player.getServer().getWorlds().getFirst());
    }

    private void send(Player player, String key, TagResolver... values) {
        player.sendMessage(locale.render(key, language(player), values));
    }

    private Locale language(Player player) {
        return PlayerLocales.of(player, profiles);
    }

    private void io(UUID player, Runnable task) {
        stored(player, task).exceptionally(error -> {
            plugin.getLogger().log(Level.WARNING, "A pending teleport could not be stored", error);
            return null;
        });
    }

    private CompletableFuture<Void> stored(UUID player, Runnable task) {
        CompletableFuture<Void> next = new CompletableFuture<>();
        CompletableFuture<Void> previous = storage.put(player, next);
        (previous == null ? CompletableFuture.<Void>completedFuture(null) : previous)
                .handle((unused, error) -> null)
                .thenRunAsync(task, executor)
                .whenComplete((unused, error) -> {
                    storage.remove(player, next);
                    if (error != null) {
                        next.completeExceptionally(error);
                    } else {
                        next.complete(null);
                    }
                });
        return next;
    }

    private void main(Runnable task) {
        if (!plugin.isEnabled()) {
            return;
        }
        if (plugin.getServer().isPrimaryThread()) {
            task.run();
            return;
        }
        plugin.getServer().getScheduler().runTask(plugin, task);
    }

    enum PendingFate {
        KEEP,
        EXTEND,
        DROP
    }

    private record Charge(Currency currency, long amount, int cooldownSeconds) {

        private Charge {
            amount = currency == null ? 0L : Math.max(0L, amount);
        }

        private Charge free() {
            return new Charge(null, 0L, cooldownSeconds);
        }
    }
}

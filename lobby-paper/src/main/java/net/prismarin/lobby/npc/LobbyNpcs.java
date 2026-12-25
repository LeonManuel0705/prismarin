// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.npc;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.event.Subscription;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.api.queue.QueueTarget;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.api.server.ServerGroup;
import net.prismarin.api.vanish.VanishApi;
import net.prismarin.core.locale.PlayerLocales;
import net.prismarin.core.maintenance.MaintenanceLabels;
import net.prismarin.lobby.LobbyPlugin;
import net.prismarin.lobby.api.LobbyNpc;
import net.prismarin.lobby.leaderboard.LeaderboardsFile;
import net.prismarin.lobby.network.QueueBoard;
import net.prismarin.lobby.util.ConfigText;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.status.NetworkStatusService;
import org.bukkit.Chunk;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

@Singleton
public final class LobbyNpcs implements Listener {

    private static final double DEFAULT_HEIGHT = 1.8d;
    private static final double MAX_DRIFT = 0.01d;
    private static final long LOOK_PERIOD_TICKS = 2L;
    private static final long SKIN_PAUSE_MILLIS = 300L;

    private final LobbyPlugin plugin;
    private final NpcBodies bodies;
    private final NpcClicks clicks;
    private final NpcSkins skins;
    private final LocaleService locale;
    private final ProfileService profiles;
    private final ConfigText texts;
    private final CoreConfig config;
    private final ServerDirectory directory;
    private final NetworkStatusService status;
    private final QueueBoard queues;
    private final ExecutorService executor;
    private final MaintenanceLabels maintenance;
    private final Map<String, ActiveNpc> active = new LinkedHashMap<>();
    private final Map<UUID, ActiveNpc> owners = new HashMap<>();
    private final Map<UUID, String> viewers = new HashMap<>();
    private volatile NpcsFile file;
    private volatile boolean running;
    private BukkitTask refreshTask;
    private BukkitTask lookTask;

    @Inject
    public LobbyNpcs(LobbyPlugin plugin, NpcBodies bodies, NpcClicks clicks, NpcSkins skins, LocaleService locale,
                     ProfileService profiles, ConfigText texts, CoreConfig config, ServerDirectory directory,
                     NetworkStatusService status, QueueBoard queues, ExecutorService executor,
                     MaintenanceLabels maintenance) {
        this.plugin = plugin;
        this.bodies = bodies;
        this.clicks = clicks;
        this.skins = skins;
        this.locale = locale;
        this.profiles = profiles;
        this.texts = texts;
        this.config = config;
        this.directory = directory;
        this.status = status;
        this.queues = queues;
        this.executor = executor;
        this.maintenance = maintenance;
    }

    public void start() {
        NpcsFile loaded = NpcsFile.load(path());
        file = loaded;
        report(loaded);
        clicks.cooldown(loaded.settings().clickCooldownMillis());
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        running = true;
        removeStrays();
        loaded.npcs().forEach(npc -> active.put(npc.id(), new ActiveNpc(npc, false)));
        plugin.getServer().getOnlinePlayers().forEach(this::assign);
        spawnAll();
        schedule();
        checkGroups();
        fetchPendingSkins();
        if (!active.isEmpty() && !bodies.mannequins()) {
            plugin.getLogger().info("This server has no mannequins (Minecraft before 1.21.9), the "
                    + active.size() + " NPCs are shown as " + loaded.settings().fallbackEntity());
        }
    }

    public void stop() {
        running = false;
        cancelTasks();
        HandlerList.unregisterAll(this);
        active.values().forEach(this::despawn);
        active.clear();
        owners.clear();
        viewers.clear();
        clicks.clear();
    }

    public boolean running() {
        return running;
    }

    public NpcsFile file() {
        return file;
    }

    public List<LobbyNpc> npcs() {
        return active.values().stream().sorted(Comparator.comparing(ActiveNpc::external))
                .map(ActiveNpc::definition).toList();
    }

    public Optional<LobbyNpc> npc(String id) {
        return find(id).map(ActiveNpc::definition);
    }

    public boolean saved(String id) {
        return find(id).filter(npc -> !npc.external()).isPresent();
    }

    public boolean external(String id) {
        return find(id).filter(ActiveNpc::external).isPresent();
    }

    public Optional<Entity> body(String id) {
        return find(id).map(ActiveNpc::body).filter(Entity::isValid);
    }

    public Optional<String> npcOf(Entity entity) {
        return owner(entity).map(ActiveNpc::id);
    }

    Optional<ActiveNpc> owner(Entity entity) {
        if (entity == null || owners.isEmpty()) {
            return Optional.empty();
        }
        return Optional.ofNullable(owners.get(entity.getUniqueId()));
    }

    public void place(LobbyNpc npc) {
        file.put(npc);
        replace(new ActiveNpc(npc, false));
    }

    public boolean remove(String id) {
        Optional<ActiveNpc> found = find(id).filter(npc -> !npc.external());
        if (found.isEmpty()) {
            return false;
        }
        despawn(found.get());
        active.remove(found.get().id());
        bodies.forget(found.get().id());
        file.remove(found.get().id());
        scheduleLook();
        return true;
    }

    public Subscription add(LobbyNpc npc) {
        if (!running) {
            throw new IllegalStateException("the npcs feature of PrismarinLobby is switched off");
        }
        if (active.containsKey(npc.id())) {
            throw new IllegalArgumentException("an NPC with the id '" + npc.id() + "' already exists");
        }
        ActiveNpc entry = new ActiveNpc(npc, true);
        replace(entry);
        return () -> {
            if (plugin.getServer().isPrimaryThread()) {
                withdraw(entry);
            } else if (plugin.isEnabled()) {
                plugin.getServer().getScheduler().runTask(plugin, () -> withdraw(entry));
            }
        };
    }

    public CompletableFuture<NpcsFile> reload() {
        Path target = path();
        return CompletableFuture.supplyAsync(() -> NpcsFile.load(target), executor).thenApplyAsync(fresh -> {
            if (running) {
                apply(fresh);
            }
            return fresh;
        }, mainThread());
    }

    public CompletableFuture<Void> save() {
        NpcsFile current = file;
        return CompletableFuture.runAsync(current::save, executor);
    }

    public void refresh() {
        if (!running) {
            return;
        }
        plugin.getServer().getOnlinePlayers().forEach(this::assign);
        spawnAll();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (running && player.isOnline()) {
                assign(player);
                spawnAll();
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        viewers.remove(event.getPlayer().getUniqueId());
        clicks.forget(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        Chunk chunk = event.getChunk();
        String world = chunk.getWorld().getName();
        List<ActiveNpc> inside = active.values().stream()
                .filter(npc -> npc.definition().position().world().equals(world))
                .filter(npc -> npc.definition().position().chunkX() == chunk.getX()
                        && npc.definition().position().chunkZ() == chunk.getZ())
                .toList();
        if (!inside.isEmpty()) {
            plugin.getServer().getScheduler().runTask(plugin, () -> spawn(inside));
        }
    }

    @EventHandler
    public void onWorldLoad(WorldLoadEvent event) {
        String world = event.getWorld().getName();
        List<ActiveNpc> inside = active.values().stream()
                .filter(npc -> npc.definition().position().world().equals(world))
                .toList();
        if (!inside.isEmpty()) {
            plugin.getServer().getScheduler().runTask(plugin, () -> spawn(inside));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        for (Entity entity : event.getEntities()) {
            if (!owners.containsKey(entity.getUniqueId()) && bodies.marked(entity).isPresent()) {
                entity.remove();
            }
        }
    }

    private void apply(NpcsFile fresh) {
        report(fresh);
        List<ActiveNpc> external = active.values().stream().filter(ActiveNpc::external).toList();
        active.values().forEach(this::despawn);
        active.clear();
        owners.clear();
        bodies.forgetAll();
        file = fresh;
        clicks.cooldown(fresh.settings().clickCooldownMillis());
        fresh.npcs().forEach(npc -> active.put(npc.id(), new ActiveNpc(npc, false)));
        for (ActiveNpc entry : external) {
            if (active.containsKey(entry.id())) {
                plugin.getLogger().warning(NpcsFile.FILE_NAME + ": npcs." + entry.id()
                        + " uses the id of an NPC from a plugin, the one in the file is shown");
            } else {
                active.put(entry.id(), entry);
            }
        }
        spawnAll();
        schedule();
        checkGroups();
        fetchPendingSkins();
    }

    private void replace(ActiveNpc entry) {
        ActiveNpc previous = active.put(entry.id(), entry);
        if (previous != null) {
            despawn(previous);
        }
        bodies.forget(entry.id());
        spawn(List.of(entry));
        scheduleLook();
    }

    private void withdraw(ActiveNpc entry) {
        if (active.get(entry.id()) != entry) {
            return;
        }
        despawn(entry);
        active.remove(entry.id());
        scheduleLook();
    }

    private Optional<ActiveNpc> find(String id) {
        return id == null ? Optional.empty() : Optional.ofNullable(active.get(id.toLowerCase(Locale.ROOT)));
    }

    private void spawnAll() {
        spawn(List.copyOf(active.values()));
    }

    private void spawn(List<ActiveNpc> npcs) {
        if (!running) {
            return;
        }
        Map<String, NpcGroupStats> stats = new HashMap<>();
        for (ActiveNpc npc : npcs) {
            if (active.get(npc.id()) == npc) {
                spawn(npc, stats);
            }
        }
    }

    private void spawn(ActiveNpc npc, Map<String, NpcGroupStats> stats) {
        LobbyNpc.Position position = npc.definition().position();
        World world = plugin.getServer().getWorld(position.world());
        if (world == null || !world.isChunkLoaded(position.chunkX(), position.chunkZ())) {
            return;
        }
        Entity body = npc.body();
        if (body == null || !body.isValid()) {
            if (body != null) {
                owners.remove(body.getUniqueId());
                npc.body(null);
            }
            Entity spawned = bodies.spawn(npc.definition(), location(world, position),
                    file.settings().fallbackEntity());
            if (spawned == null || !spawned.isValid()) {
                if (spawned != null) {
                    spawned.remove();
                }
                npc.languages().forEach(language -> removeHologram(npc, language));
                bodies.warnOnce(npc.id() + ".spawn", "npcs." + npc.id() + " could not be spawned in "
                        + position.world() + ", another plugin may block it");
                return;
            }
            owners.put(spawned.getUniqueId(), npc);
            npc.body(spawned);
            npc.facing(npc.rest());
        } else if (drifted(body, position)) {
            body.teleport(location(world, position));
            npc.facing(npc.rest());
        }
        holograms(npc, world, stats);
    }

    private static boolean drifted(Entity body, LobbyNpc.Position position) {
        Location at = body.getLocation();
        double dx = at.getX() - position.x();
        double dy = at.getY() - position.y();
        double dz = at.getZ() - position.z();
        return !body.getWorld().getName().equals(position.world()) || dx * dx + dy * dy + dz * dz > MAX_DRIFT;
    }

    private void holograms(ActiveNpc npc, World world, Map<String, NpcGroupStats> stats) {
        Set<String> languages = new HashSet<>(viewers.values());
        for (String language : npc.languages()) {
            TextDisplay display = npc.hologram(language);
            if (!languages.contains(language) || display == null || !display.isValid()) {
                removeHologram(npc, language);
            }
        }
        if (languages.isEmpty()) {
            return;
        }
        LobbyNpc definition = npc.definition();
        NpcGroupStats numbers = stats.computeIfAbsent(definition.group(), this::stats);
        Location at = hologramLocation(npc, world);
        for (String language : languages) {
            Component text = text(definition, language, numbers);
            TextDisplay display = npc.hologram(language);
            if (text == null) {
                if (display != null) {
                    removeHologram(npc, language);
                }
                continue;
            }
            if (display != null) {
                if (!text.equals(npc.text(language))) {
                    display.text(text);
                    npc.text(language, text);
                }
                continue;
            }
            TextDisplay spawned = world.spawn(at, TextDisplay.class, entity -> {
                entity.setPersistent(false);
                entity.setVisibleByDefault(false);
                bodies.mark(entity, definition.id());
                style(entity);
                entity.text(text);
            });
            if (!spawned.isValid()) {
                spawned.remove();
                continue;
            }
            owners.put(spawned.getUniqueId(), npc);
            npc.hologram(language, spawned, text);
            viewers.forEach((uuid, chosen) -> {
                Player viewer = plugin.getServer().getPlayer(uuid);
                if (viewer != null && chosen.equals(language)) {
                    viewer.showEntity(plugin, spawned);
                }
            });
        }
    }

    private Component text(LobbyNpc npc, String language, NpcGroupStats stats) {
        Locale target = Locale.forLanguageTag(language);
        List<String> templates = NpcLines.chosen(npc, file.settings().lines(), language, defaultLanguage()).stream()
                .map(line -> locale.raw(line, target))
                .toList();
        if (templates.isEmpty()) {
            return null;
        }
        int queue = npc.hasGroup() ? queues.waiting(QueueTarget.group(npc.group())) : 0;
        NpcLines.Data data = new NpcLines.Data(!npc.name().isEmpty(), npc.hasGroup(), stats.online(),
                stats.joinable(), queue);
        List<String> visible = NpcLines.visible(templates, data);
        if (visible.isEmpty()) {
            return null;
        }
        Map<String, String> numbers = NpcLines.numbers(data, target);
        Component group = npc.hasGroup() ? groupName(npc.group()) : Component.empty();
        Component name = npc.name().isEmpty() ? group : texts.render(npc.name(), target, null);
        Component state = (npc.hasGroup() ? maintenance.group(target, npc.group()) : Optional.<Component>empty())
                .orElseGet(() -> locale.render(stats.stateKey(), target));
        TagResolver[] resolvers = {
                Placeholder.component(NpcLines.NAME, name),
                Placeholder.component(NpcLines.GROUP, group),
                Placeholder.unparsed(NpcLines.ONLINE, numbers.get(NpcLines.ONLINE)),
                Placeholder.unparsed(NpcLines.JOINABLE, numbers.get(NpcLines.JOINABLE)),
                Placeholder.unparsed(NpcLines.QUEUE, numbers.get(NpcLines.QUEUE)),
                Placeholder.component(NpcLines.STATE, state)};
        return Component.join(JoinConfiguration.newlines(),
                visible.stream().map(line -> locale.format(line, resolvers)).toList());
    }

    private Component groupName(String group) {
        return locale.format(directory.group(group).map(ServerGroup::displayName).orElse(group));
    }

    private NpcGroupStats stats(String group) {
        if (group.isEmpty()) {
            return NpcGroupStats.NONE;
        }
        return NpcGroupStats.of(directory.byGroup(group), status::status);
    }

    private Location hologramLocation(ActiveNpc npc, World world) {
        LobbyNpc.Position position = npc.definition().position();
        Entity body = npc.body();
        boolean standing = body != null && body.isValid();
        double height = standing ? body.getHeight() : DEFAULT_HEIGHT;
        double base = standing ? body.getLocation().getY() : position.y();
        return new Location(world, position.x(), base + height + file.settings().offset(), position.z(),
                position.yaw(), 0.0f);
    }

    private void style(TextDisplay entity) {
        LeaderboardsFile.Display display = file.settings().display();
        entity.setBillboard(billboard(display.billboard()));
        entity.setAlignment(TextDisplay.TextAlignment.CENTER);
        entity.setShadowed(display.shadow());
        entity.setSeeThrough(false);
        entity.setLineWidth(display.lineWidth());
        Optional<Integer> argb = display.argb();
        if (argb.isPresent()) {
            entity.setDefaultBackground(false);
            entity.setBackgroundColor(Color.fromARGB(argb.get()));
        } else {
            entity.setDefaultBackground(true);
        }
        float scale = (float) display.scale();
        Transformation current = entity.getTransformation();
        entity.setTransformation(new Transformation(current.getTranslation(), new AxisAngle4f(),
                new Vector3f(scale, scale, scale), new AxisAngle4f()));
    }

    private void assign(Player player) {
        String language = language(player);
        String previous = viewers.put(player.getUniqueId(), language);
        if (language.equals(previous)) {
            return;
        }
        for (ActiveNpc npc : active.values()) {
            TextDisplay old = previous == null ? null : npc.hologram(previous);
            if (old != null && old.isValid()) {
                player.hideEntity(plugin, old);
            }
            TextDisplay display = npc.hologram(language);
            if (display != null && display.isValid()) {
                player.showEntity(plugin, display);
            }
        }
    }

    private void despawn(ActiveNpc npc) {
        for (Entity entity : npc.entities()) {
            owners.remove(entity.getUniqueId());
            entity.remove();
        }
        npc.clear();
    }

    private void removeHologram(ActiveNpc npc, String language) {
        TextDisplay display = npc.hologram(language);
        if (display != null) {
            owners.remove(display.getUniqueId());
            display.remove();
        }
        npc.forgetHologram(language);
    }

    private void removeStrays() {
        for (World world : plugin.getServer().getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (bodies.marked(entity).isPresent()) {
                    entity.remove();
                }
            }
        }
    }

    private void schedule() {
        cancelTasks();
        long period = file.settings().refreshSeconds() * 20L;
        refreshTask = plugin.getServer().getScheduler().runTaskTimer(plugin, this::refresh, period, period);
        scheduleLook();
    }

    private void scheduleLook() {
        boolean wanted = running && file.settings().lookAtPlayers()
                && active.values().stream().anyMatch(npc -> npc.definition().lookAtPlayers());
        if (wanted && lookTask == null) {
            lookTask = plugin.getServer().getScheduler().runTaskTimer(plugin, this::look, LOOK_PERIOD_TICKS,
                    LOOK_PERIOD_TICKS);
        } else if (!wanted && lookTask != null) {
            lookTask.cancel();
            lookTask = null;
        }
    }

    private void cancelTasks() {
        if (refreshTask != null) {
            refreshTask.cancel();
            refreshTask = null;
        }
        if (lookTask != null) {
            lookTask.cancel();
            lookTask = null;
        }
    }

    private void look() {
        double radius = file.settings().lookRadius();
        for (ActiveNpc npc : active.values()) {
            Entity body = npc.body();
            if (!npc.definition().lookAtPlayers() || body == null || !body.isValid()
                    || body.getWorld().getPlayerCount() == 0) {
                continue;
            }
            Location eye = body instanceof LivingEntity living ? living.getEyeLocation() : body.getLocation();
            Player nearest = nearest(eye, radius);
            LookAt.Angles target = nearest == null ? npc.rest() : towards(eye, nearest.getEyeLocation());
            if (LookAt.turned(npc.facing(), target)) {
                bodies.face(body, target.yaw(), target.pitch());
                npc.facing(target);
            }
        }
    }

    private Player nearest(Location eye, double radius) {
        Player nearest = null;
        double best = Double.MAX_VALUE;
        for (Player player : eye.getWorld().getNearbyPlayers(eye, radius)) {
            if (player.getGameMode() == GameMode.SPECTATOR || vanished(player)) {
                continue;
            }
            Location other = player.getEyeLocation();
            double dx = other.getX() - eye.getX();
            double dy = other.getY() - eye.getY();
            double dz = other.getZ() - eye.getZ();
            double distance = dx * dx + dy * dy + dz * dz;
            if (LookAt.within(dx, dy, dz, radius) && distance < best) {
                best = distance;
                nearest = player;
            }
        }
        return nearest;
    }

    private static LookAt.Angles towards(Location from, Location to) {
        return LookAt.towards(to.getX() - from.getX(), to.getY() - from.getY(), to.getZ() - from.getZ());
    }

    private static boolean vanished(Player player) {
        return VanishApi.service().map(vanish -> vanish.vanished(player.getUniqueId())).orElse(false);
    }

    private void checkGroups() {
        for (ActiveNpc npc : active.values()) {
            String group = npc.definition().group();
            if (!npc.external() && !group.isEmpty() && directory.byGroup(group).isEmpty()) {
                plugin.getLogger().warning(NpcsFile.FILE_NAME + ": npcs." + npc.id() + ".group: " + group
                        + " has no server in servers.yml, the NPC shows it as offline");
            }
        }
    }

    private void fetchPendingSkins() {
        NpcsFile target = file;
        List<LobbyNpc> pending = target.npcs().stream()
                .filter(npc -> npc.skin().pending())
                .filter(npc -> NpcArguments.PLAYER_NAME.matcher(npc.skin().player()).matches())
                .toList();
        if (pending.isEmpty()) {
            return;
        }
        executor.execute(() -> {
            for (LobbyNpc npc : pending) {
                if (!running || file != target) {
                    return;
                }
                Optional<LobbyNpc.Skin> skin = skins.lookup(npc.skin().player());
                if (plugin.isEnabled()) {
                    plugin.getServer().getScheduler().runTask(plugin, () -> applySkin(target, npc, skin));
                }
                try {
                    Thread.sleep(SKIN_PAUSE_MILLIS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        });
    }

    private void applySkin(NpcsFile target, LobbyNpc requested, Optional<LobbyNpc.Skin> skin) {
        Optional<ActiveNpc> current = find(requested.id()).filter(npc -> !npc.external());
        if (!running || file != target || current.isEmpty() || !current.get().definition().equals(requested)) {
            return;
        }
        if (skin.isEmpty()) {
            plugin.getLogger().warning(NpcsFile.FILE_NAME + ": npcs." + requested.id() + ".skin: no skin found for "
                    + requested.skin().player());
            return;
        }
        place(requested.withSkin(skin.get()));
        save().whenComplete((done, error) -> {
            if (error != null) {
                plugin.getLogger().log(Level.WARNING, "Could not save " + NpcsFile.FILE_NAME, error);
            }
        });
    }

    private void report(NpcsFile loaded) {
        loaded.warnings().forEach(warning -> plugin.getLogger().warning(NpcsFile.FILE_NAME + ": " + warning));
    }

    private Executor mainThread() {
        return task -> {
            if (plugin.isEnabled()) {
                plugin.getServer().getScheduler().runTask(plugin, task);
            }
        };
    }

    private Path path() {
        return plugin.getDataFolder().toPath().resolve(NpcsFile.FILE_NAME);
    }

    private String language(Player player) {
        String language = PlayerLocales.of(player, profiles).getLanguage();
        return language.isEmpty() ? defaultLanguage() : language;
    }

    private String defaultLanguage() {
        return Locale.forLanguageTag(config.defaultLocale()).getLanguage();
    }

    private static Location location(World world, LobbyNpc.Position position) {
        return new Location(world, position.x(), position.y(), position.z(), position.yaw(), position.pitch());
    }

    private static Display.Billboard billboard(String value) {
        return switch (value) {
            case "fixed" -> Display.Billboard.FIXED;
            case "vertical" -> Display.Billboard.VERTICAL;
            case "horizontal" -> Display.Billboard.HORIZONTAL;
            default -> Display.Billboard.CENTER;
        };
    }
}

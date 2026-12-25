// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.jumppad;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.prismarin.api.event.EventBus;
import net.prismarin.lobby.LobbyPlugin;
import net.prismarin.lobby.action.SoundSpec;
import net.prismarin.lobby.api.JumpPadLaunchEvent;
import net.prismarin.lobby.parkour.ParkourTracker;
import net.prismarin.lobby.player.BuildModeService;
import net.prismarin.lobby.util.PressurePlates;
import net.prismarin.lobby.world.LobbyWorlds;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.util.Vector;

@Singleton
public final class JumpPads implements Listener {

    private static final double SPREAD = 0.3;
    private static final double PARTICLE_SPEED = 0.05;

    private final LobbyPlugin plugin;
    private final LobbyWorlds worlds;
    private final BuildModeService buildMode;
    private final ParkourTracker parkour;
    private final EventBus events;
    private final ExecutorService executor;
    private final Map<String, Optional<Particle>> particles = new ConcurrentHashMap<>();
    private volatile JumpPadsFile file;
    private volatile JumpPadIndex index = JumpPadIndex.EMPTY;
    private volatile JumpPadCooldowns cooldowns;
    private CompletableFuture<Void> writes = CompletableFuture.completedFuture(null);

    @Inject
    public JumpPads(LobbyPlugin plugin, LobbyWorlds worlds, BuildModeService buildMode, ParkourTracker parkour,
                    EventBus events, ExecutorService executor, JumpPadsFile file) {
        this.plugin = plugin;
        this.worlds = worlds;
        this.buildMode = buildMode;
        this.parkour = parkour;
        this.events = events;
        this.executor = executor;
        this.file = file;
    }

    public void start() {
        use(file);
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    public void stop() {
        HandlerList.unregisterAll(this);
        index = JumpPadIndex.EMPTY;
    }

    public JumpPadsFile file() {
        return file;
    }

    public JumpPadIndex index() {
        return index;
    }

    public void put(JumpPad pad) {
        file.put(pad);
        rebuild();
    }

    public boolean remove(String id) {
        boolean removed = file.remove(id);
        rebuild();
        return removed;
    }

    public CompletableFuture<Void> save() {
        JumpPadsFile current = file;
        CompletableFuture<Void> next = writes.thenRunAsync(current::save, executor);
        writes = next.exceptionally(error -> null);
        return next;
    }

    public CompletableFuture<JumpPadsFile> reload() {
        Path path = file.path();
        CompletableFuture<JumpPadsFile> loaded = writes.thenApplyAsync(done -> JumpPadsFile.load(path), executor);
        writes = loaded.handle((done, error) -> null);
        return loaded;
    }

    public void use(JumpPadsFile fresh) {
        file = fresh;
        fresh.warnings().forEach(warning -> plugin.getLogger().warning(JumpPadsFile.FILE_NAME + ": " + warning));
        cooldowns = new JumpPadCooldowns(Duration.ofMillis(fresh.cooldownMillis()),
                Duration.ofSeconds(fresh.fallProtectionSeconds()));
        particles.clear();
        rebuild();
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.PHYSICAL) {
            return;
        }
        Block block = event.getClickedBlock();
        JumpPadIndex current = index;
        if (current.isEmpty() || !PressurePlates.is(block) || !worlds.isLobbyWorld(block.getWorld())) {
            return;
        }
        Optional<JumpPad> pad = current.at(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        Optional<JumpPadCombination> combination = pad.isPresent() ? Optional.empty()
                : current.combination(block.getType().name(), block.getRelative(BlockFace.DOWN).getType().name());
        if (pad.isEmpty() && combination.isEmpty()) {
            return;
        }
        event.setCancelled(true);
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();
        if (parkour.running(uuid) || buildMode.active(player) || player.getGameMode() == GameMode.SPECTATOR
                || !cooldowns.ready(uuid, now)) {
            return;
        }
        JumpPadMath.Launch launch = pad.map(JumpPad::launch)
                .orElseGet(() -> combination.get().launch(player.getLocation().getYaw()));
        JumpPadLaunchEvent launchEvent = new JumpPadLaunchEvent(uuid,
                pad.map(JumpPad::id).orElseGet(() -> combination.get().id()),
                pad.isPresent() ? JumpPadLaunchEvent.Kind.PLACED : JumpPadLaunchEvent.Kind.BLOCKS,
                new Vector(launch.x(), launch.y(), launch.z()));
        events.publish(launchEvent);
        if (launchEvent.isCancelled()) {
            cooldowns.hold(uuid, now);
            return;
        }
        cooldowns.launched(uuid, now);
        player.setFallDistance(0.0f);
        player.setVelocity(launchEvent.velocity());
        effects(player, pad.map(JumpPad::style).orElseGet(() -> combination.get().style()));
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onDamage(EntityDamageEvent event) {
        if (event.getCause() == EntityDamageEvent.DamageCause.FALL && event.getEntity() instanceof Player player
                && cooldowns.absorbFall(player.getUniqueId(), System.currentTimeMillis())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        cooldowns.forget(event.getPlayer().getUniqueId());
    }

    private void rebuild() {
        List<JumpPadCombination> usable = file.combinations().stream().filter(this::usable).toList();
        index = JumpPadIndex.of(file.pads(), usable);
    }

    private boolean usable(JumpPadCombination combination) {
        if (!combination.enabled()) {
            return false;
        }
        Material plate = Material.matchMaterial(combination.plate());
        Material block = Material.matchMaterial(combination.block());
        if (plate == null || !Tag.PRESSURE_PLATES.isTagged(plate) || block == null || !block.isBlock()) {
            plugin.getLogger().warning(JumpPadsFile.FILE_NAME + ": combinations." + combination.id()
                    + " needs a pressure plate on a block, '" + combination.plate() + "' on '" + combination.block()
                    + "' is left out");
            return false;
        }
        return true;
    }

    private void effects(Player player, JumpPadStyle style) {
        if (!style.sound().isEmpty()) {
            SoundSpec sound = SoundSpec.parse(style.sound());
            player.playSound(Sound.sound(Key.key(sound.key()), Sound.Source.MASTER, sound.volume(), sound.pitch()),
                    Sound.Emitter.self());
        }
        Optional<ParticleSpec> spec = ParticleSpec.parse(style.particle());
        Optional<Particle> particle = spec.flatMap(found -> particles.computeIfAbsent(found.name(), this::particle));
        if (spec.isEmpty() || particle.isEmpty()) {
            return;
        }
        Location at = player.getLocation();
        for (Player viewer : player.getWorld().getPlayers()) {
            if (viewer.equals(player) || viewer.canSee(player)) {
                viewer.spawnParticle(particle.get(), at, spec.get().count(), SPREAD, SPREAD / 3.0, SPREAD,
                        PARTICLE_SPEED);
            }
        }
    }

    private Optional<Particle> particle(String name) {
        NamespacedKey key = NamespacedKey.fromString(name.toLowerCase(Locale.ROOT));
        Particle particle = key == null ? null : Registry.PARTICLE_TYPE.get(key);
        if (particle == null || particle.getDataType() != Void.class) {
            plugin.getLogger().warning(JumpPadsFile.FILE_NAME + ": '" + name + "' is no particle without extra data,"
                    + " such as cloud or end_rod");
            return Optional.empty();
        }
        return Optional.of(particle);
    }
}

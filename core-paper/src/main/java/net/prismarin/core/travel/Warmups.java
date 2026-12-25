// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.travel;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.locale.PlayerLocales;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.scheduler.BukkitTask;

@Singleton
public final class Warmups implements Listener {

    private final PrismarinCorePlugin plugin;
    private final LocaleService locale;
    private final ProfileService profiles;
    private final Map<UUID, Warmup> running = new ConcurrentHashMap<>();

    private record Warmup(BukkitTask task, UUID world, int x, int y, int z, boolean cancelOnMove,
                          boolean cancelOnDamage) {
    }

    @Inject
    public Warmups(PrismarinCorePlugin plugin, LocaleService locale, ProfileService profiles) {
        this.plugin = plugin;
        this.locale = locale;
        this.profiles = profiles;
    }

    public void start(Player player, int seconds, boolean cancelOnMove, boolean cancelOnDamage, Runnable done) {
        UUID uuid = player.getUniqueId();
        cancel(uuid);
        if (seconds <= 0) {
            done.run();
            return;
        }
        int[] left = {seconds};
        show(player, left[0], cancelOnMove);
        Location at = player.getLocation();
        Warmup[] self = new Warmup[1];
        BukkitTask task = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (running.get(uuid) != self[0]) {
                return;
            }
            left[0]--;
            if (left[0] > 0) {
                show(player, left[0], cancelOnMove);
                return;
            }
            stop(uuid);
            player.sendActionBar(Component.empty());
            done.run();
        }, 20L, 20L);
        self[0] = new Warmup(task, at.getWorld().getUID(), at.getBlockX(), at.getBlockY(), at.getBlockZ(),
                cancelOnMove, cancelOnDamage);
        running.put(uuid, self[0]);
    }

    public boolean active(UUID player) {
        return running.containsKey(player);
    }

    public void cancel(UUID player) {
        stop(player);
    }

    public void stopAll() {
        running.keySet().forEach(this::stop);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        moved(event.getPlayer(), event.getTo());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        moved(event.getPlayer(), event.getTo());
    }

    private void moved(Player player, Location to) {
        Warmup warmup = running.get(player.getUniqueId());
        if (warmup == null || !warmup.cancelOnMove()) {
            return;
        }
        if (to.getWorld().getUID().equals(warmup.world()) && to.getBlockX() == warmup.x()
                && to.getBlockY() == warmup.y() && to.getBlockZ() == warmup.z()) {
            return;
        }
        interrupt(player, "teleport.cancelled-move");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        Warmup warmup = running.get(player.getUniqueId());
        if (warmup != null && warmup.cancelOnDamage()) {
            interrupt(player, "teleport.cancelled-damage");
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        stop(event.getPlayer().getUniqueId());
    }

    private void interrupt(Player player, String key) {
        stop(player.getUniqueId());
        player.sendActionBar(Component.empty());
        player.sendMessage(locale.render(key, PlayerLocales.of(player, profiles)));
    }

    private void stop(UUID player) {
        Warmup warmup = running.remove(player);
        if (warmup != null) {
            warmup.task().cancel();
        }
    }

    private void show(Player player, int seconds, boolean still) {
        player.sendActionBar(locale.render(still ? "teleport.warmup-still" : "teleport.warmup",
                PlayerLocales.of(player, profiles), Placeholder.unparsed("seconds", String.valueOf(seconds))));
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.listener;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.prismarin.core.essentials.FlightGrants;
import net.prismarin.core.vanish.VanishService;
import net.prismarin.lobby.parkour.ParkourTracker;
import net.prismarin.lobby.world.LobbyWorlds;
import org.bukkit.GameMode;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.util.Vector;

@Singleton
public final class DoubleJumpListener implements Listener {

    private static final double FORWARD_STRENGTH = 1.4;
    private static final double UPWARD_STRENGTH = 0.9;

    private final LobbyWorlds worlds;
    private final VanishService vanish;
    private final FlightGrants grants;
    private final ParkourTracker parkour;
    private final JumpFlight jumps;

    @Inject
    public DoubleJumpListener(LobbyWorlds worlds, VanishService vanish, FlightGrants grants, ParkourTracker parkour,
                              JumpFlight jumps) {
        this.worlds = worlds;
        this.vanish = vanish;
        this.grants = grants;
        this.parkour = parkour;
        this.jumps = jumps;
    }

    private boolean freeFlight(Player player) {
        return JumpFlight.free(grants.granted(player), vanish.vanished(player), vanish.hidden(player),
                vanish.settings().flight());
    }

    @EventHandler
    public void onToggleFlight(PlayerToggleFlightEvent event) {
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        if (!worlds.isLobbyWorld(player.getWorld()) || parkour.running(player.getUniqueId())
                || JumpFlight.otherVanish(grants.granted(player), vanish.vanished(player), vanish.hidden(player),
                        vanish.settings().flight())
                || !jumps.jump(player.getUniqueId(), player.getAllowFlight(), JumpFlight.prismarinFlight(
                        grants.granted(player), vanish.vanished(player), vanish.settings().flight()))) {
            return;
        }
        event.setCancelled(true);
        player.setAllowFlight(false);
        player.setFlying(false);
        Vector velocity = player.getLocation().getDirection().multiply(FORWARD_STRENGTH).setY(UPWARD_STRENGTH);
        player.setVelocity(velocity);
        player.getWorld().spawnParticle(Particle.CLOUD, player.getLocation(), 24, 0.4, 0.2, 0.4, 0.08);
        player.playSound(Sound.sound(Key.key("entity.ender_dragon.flap"), Sound.Source.MASTER, 0.8f, 1.1f),
                Sound.Emitter.self());
    }

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        if (!event.hasChangedPosition()) {
            return;
        }
        Player player = event.getPlayer();
        if (parkour.running(player.getUniqueId())) {
            return;
        }
        jumps.lost(player.getUniqueId(), player.getAllowFlight());
        if (player.getAllowFlight() || freeFlight(player)) {
            return;
        }
        if (player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        if (!worlds.isLobbyWorld(player.getWorld())) {
            return;
        }
        if (standsOnBlock(player) && jumps.grant(player.getUniqueId(), player.getAllowFlight())) {
            player.setAllowFlight(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        jumps.forget(event.getPlayer().getUniqueId());
    }

    private static boolean standsOnBlock(Player player) {
        return player.getLocation().subtract(0.0, 0.1, 0.0).getBlock().getType().isSolid();
    }
}

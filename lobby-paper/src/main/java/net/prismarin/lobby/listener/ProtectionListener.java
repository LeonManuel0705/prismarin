// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.listener;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import io.papermc.paper.event.player.PlayerItemFrameChangeEvent;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.prismarin.lobby.config.LobbySettings;
import net.prismarin.lobby.config.SpawnRules;
import net.prismarin.lobby.network.LobbyDirectory;
import net.prismarin.lobby.player.BuildModeService;
import net.prismarin.lobby.world.LobbyWorlds;
import org.bukkit.World;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.weather.ThunderChangeEvent;
import org.bukkit.event.weather.WeatherChangeEvent;

@Singleton
public final class ProtectionListener implements Listener {

    private final LobbyWorlds worlds;
    private final BuildModeService buildMode;
    private final LobbyDirectory lobbies;
    private final SpawnRules spawning;

    @Inject
    public ProtectionListener(LobbyWorlds worlds, BuildModeService buildMode, LobbyDirectory lobbies,
                              LobbySettings settings) {
        this.worlds = worlds;
        this.buildMode = buildMode;
        this.lobbies = lobbies;
        this.spawning = settings.spawning();
    }

    public List<String> unknownSpawnRules() {
        Set<String> entities = Arrays.stream(EntityType.values()).map(Enum::name).collect(Collectors.toSet());
        Set<String> reasons = Arrays.stream(CreatureSpawnEvent.SpawnReason.values()).map(Enum::name)
                .collect(Collectors.toSet());
        return spawning.unknown(entities, reasons);
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        if (protectedFor(event.getPlayer(), event.getBlock().getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onBlockPlace(BlockPlaceEvent event) {
        if (protectedFor(event.getPlayer(), event.getBlock().getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player) || !worlds.isLobbyWorld(player.getWorld())) {
            return;
        }
        EntityDamageEvent.DamageCause cause = event.getCause();
        if (cause != EntityDamageEvent.DamageCause.VOID && cause != EntityDamageEvent.DamageCause.KILL) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        if (!worlds.isLobbyWorld(event.getPlayer().getWorld())) {
            return;
        }
        event.setKeepInventory(true);
        event.getDrops().clear();
        event.setKeepLevel(true);
        event.setShouldDropExperience(false);
        event.deathMessage(null);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        if (worlds.isLobbyWorld(player.getWorld())) {
            lobbies.rescueSpawn(player).ifPresent(event::setRespawnLocation);
        }
    }

    @EventHandler
    public void onHunger(FoodLevelChangeEvent event) {
        if (event.getEntity() instanceof Player player && worlds.isLobbyWorld(player.getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        if (protectedFor(event.getPlayer(), event.getPlayer().getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player && protectedFor(player, player.getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onArmorStand(PlayerArmorStandManipulateEvent event) {
        if (protectedFor(event.getPlayer(), event.getRightClicked().getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onItemFrame(PlayerItemFrameChangeEvent event) {
        if (protectedFor(event.getPlayer(), event.getItemFrame().getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onHangingBreak(HangingBreakByEntityEvent event) {
        World world = event.getEntity().getWorld();
        if (event.getRemover() instanceof Player player ? protectedFor(player, world) : worlds.isLobbyWorld(world)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onWeatherChange(WeatherChangeEvent event) {
        if (event.toWeatherState() && worlds.isLobbyWorld(event.getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onThunderChange(ThunderChangeEvent event) {
        if (event.toThunderState() && worlds.isLobbyWorld(event.getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        if (worlds.isLobbyWorld(event.getLocation().getWorld())
                && !spawning.allows(event.getEntityType().name(), event.getSpawnReason().name())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onIgnite(BlockIgniteEvent event) {
        if (worlds.isLobbyWorld(event.getBlock().getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onBurn(BlockBurnEvent event) {
        if (worlds.isLobbyWorld(event.getBlock().getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onEntityExplode(EntityExplodeEvent event) {
        if (worlds.isLobbyWorld(event.getLocation().getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onBlockExplode(BlockExplodeEvent event) {
        if (worlds.isLobbyWorld(event.getBlock().getWorld())) {
            event.setCancelled(true);
        }
    }

    private boolean protectedFor(Player player, World world) {
        return worlds.isLobbyWorld(world) && !buildMode.active(player);
    }
}

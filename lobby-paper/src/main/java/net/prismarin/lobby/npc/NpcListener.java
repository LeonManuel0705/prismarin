// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.npc;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import java.util.List;
import java.util.Optional;
import net.prismarin.api.event.EventBus;
import net.prismarin.lobby.action.ActionRunner;
import net.prismarin.lobby.action.ItemAction;
import net.prismarin.lobby.api.LobbyNpcClick;
import net.prismarin.lobby.api.LobbyNpcClickEvent;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityDropItemEvent;
import org.bukkit.event.entity.EntityPortalEvent;
import org.bukkit.event.entity.EntitySpawnEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.entity.PlayerLeashEntityEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerShearEntityEvent;
import org.bukkit.event.vehicle.VehicleEnterEvent;
import org.bukkit.inventory.EquipmentSlot;

@Singleton
public final class NpcListener implements Listener {

    private final LobbyNpcs npcs;
    private final NpcBodies bodies;
    private final NpcClicks clicks;
    private final ActionRunner actions;
    private final EventBus events;

    @Inject
    public NpcListener(LobbyNpcs npcs, NpcBodies bodies, NpcClicks clicks, ActionRunner actions, EventBus events) {
        this.npcs = npcs;
        this.bodies = bodies;
        this.clicks = clicks;
        this.actions = actions;
        this.events = events;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSpawn(EntitySpawnEvent event) {
        if (event.isCancelled() && bodies.marked(event.getEntity()).isPresent()) {
            event.setCancelled(false);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEntityEvent event) {
        rightClick(event, event.getPlayer(), event.getRightClicked(), event.getHand());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteractAt(PlayerInteractAtEntityEvent event) {
        rightClick(event, event.getPlayer(), event.getRightClicked(), event.getHand());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onManipulate(PlayerArmorStandManipulateEvent event) {
        cancelFor(event, event.getRightClicked());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onAttack(PrePlayerAttackEntityEvent event) {
        Optional<ActiveNpc> npc = npcs.owner(event.getAttacked());
        if (npc.isPresent()) {
            event.setCancelled(true);
            click(event.getPlayer(), npc.get(), true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent event) {
        EntityDamageEvent.DamageCause cause = event.getCause();
        if (cause != EntityDamageEvent.DamageCause.VOID && cause != EntityDamageEvent.DamageCause.KILL) {
            cancelFor(event, event.getEntity());
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCombust(EntityCombustEvent event) {
        cancelFor(event, event.getEntity());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onTarget(EntityTargetEvent event) {
        cancelFor(event, event.getEntity());
        cancelFor(event, event.getTarget());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onLeash(PlayerLeashEntityEvent event) {
        cancelFor(event, event.getEntity());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onShear(PlayerShearEntityEvent event) {
        cancelFor(event, event.getEntity());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onTransform(EntityTransformEvent event) {
        cancelFor(event, event.getEntity());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(EntityDropItemEvent event) {
        cancelFor(event, event.getEntity());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onVehicle(VehicleEnterEvent event) {
        cancelFor(event, event.getEntered());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPortal(EntityPortalEvent event) {
        cancelFor(event, event.getEntity());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onFish(PlayerFishEvent event) {
        cancelFor(event, event.getCaught());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(EntityDeathEvent event) {
        if (npcs.owner(event.getEntity()).isPresent()) {
            event.getDrops().clear();
            event.setDroppedExp(0);
        }
    }

    private void rightClick(Cancellable event, Player player, Entity clicked, EquipmentSlot hand) {
        Optional<ActiveNpc> npc = npcs.owner(clicked);
        if (npc.isEmpty()) {
            return;
        }
        event.setCancelled(true);
        if (hand == EquipmentSlot.HAND) {
            click(player, npc.get(), false);
        }
    }

    private void click(Player player, ActiveNpc npc, boolean left) {
        if (!clicks.tryClick(player.getUniqueId(), System.currentTimeMillis())) {
            return;
        }
        LobbyNpcClick click = LobbyNpcClick.of(left, player.isSneaking());
        LobbyNpcClickEvent event = new LobbyNpcClickEvent(player.getUniqueId(), npc.id(), click);
        events.publish(event);
        if (event.isCancelled() || !player.isOnline()) {
            return;
        }
        List<ItemAction> list = npc.actionsFor(click);
        if (!list.isEmpty()) {
            actions.run(player, list);
        }
    }

    private void cancelFor(Cancellable event, Entity entity) {
        if (npcs.owner(entity).isPresent()) {
            event.setCancelled(true);
        }
    }
}

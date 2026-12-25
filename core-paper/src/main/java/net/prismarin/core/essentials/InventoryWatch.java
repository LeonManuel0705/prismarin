// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.essentials;

import com.google.inject.Singleton;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;

@Singleton
public final class InventoryWatch implements Listener {

    private final Map<UUID, Inventory> viewOnly = new ConcurrentHashMap<>();

    public void open(Player viewer, Inventory inventory, boolean editable) {
        viewOnly.remove(viewer.getUniqueId());
        viewer.openInventory(inventory);
        if (!editable) {
            viewOnly.put(viewer.getUniqueId(), inventory);
        }
    }

    private boolean locked(Player player, Inventory top) {
        Inventory watched = viewOnly.get(player.getUniqueId());
        return watched != null && watched.equals(top);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player player && locked(player, event.getView().getTopInventory())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(InventoryDragEvent event) {
        if (event.getWhoClicked() instanceof Player player && locked(player, event.getView().getTopInventory())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        Inventory watched = viewOnly.get(event.getPlayer().getUniqueId());
        if (watched != null && watched.equals(event.getInventory())) {
            viewOnly.remove(event.getPlayer().getUniqueId());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        viewOnly.remove(player.getUniqueId());
        // What a viewer takes out after the player was saved would exist twice.
        closeViewers(player, player.getInventory());
        closeViewers(player, player.getEnderChest());
    }

    private static void closeViewers(Player owner, Inventory inventory) {
        for (HumanEntity viewer : List.copyOf(inventory.getViewers())) {
            if (!viewer.getUniqueId().equals(owner.getUniqueId())) {
                viewer.closeInventory();
            }
        }
    }
}

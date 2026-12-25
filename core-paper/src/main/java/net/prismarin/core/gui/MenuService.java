// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.gui;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import java.util.logging.Level;
import net.kyori.adventure.key.InvalidKeyException;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.config.MenuSettings;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;

@Singleton
public final class MenuService implements Listener {

    static final long CLICK_PAUSE_MILLIS = 300L;

    private final PrismarinCorePlugin plugin;
    private final LongSupplier millis;
    private final Sound clickSound;
    private final Map<UUID, Menu> openMenus = new ConcurrentHashMap<>();
    private final Map<UUID, Menu> opening = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastClicks = new ConcurrentHashMap<>();

    @Inject
    public MenuService(PrismarinCorePlugin plugin, MenuSettings settings) {
        this(plugin, settings, () -> System.nanoTime() / 1_000_000L);
    }

    MenuService(PrismarinCorePlugin plugin, MenuSettings settings, LongSupplier millis) {
        this.plugin = plugin;
        this.millis = millis;
        this.clickSound = Sound.sound(
                soundKey(settings.clickSound()),
                Sound.Source.MASTER,
                settings.clickVolume(),
                settings.clickPitch());
    }

    public void open(Player player, Menu menu) {
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            menu.prepare(player);
            MenuHolder holder = new MenuHolder(menu, menu.buttons());
            Inventory inventory = plugin.getServer().createInventory(holder, menu.size(), menu.title());
            holder.inventory(inventory);
            holder.buttons().forEach((slot, button) -> inventory.setItem(slot, button.icon()));
            opening.put(player.getUniqueId(), menu);
            try {
                player.openInventory(inventory);
            } finally {
                opening.remove(player.getUniqueId());
            }
            openMenus.put(player.getUniqueId(), menu);
        });
    }

    public Optional<Menu> openMenu(Player player) {
        return Optional.ofNullable(openMenus.get(player.getUniqueId()));
    }

    public void refresh(Player player) {
        Menu menu = openMenus.get(player.getUniqueId());
        if (menu != null) {
            open(player, menu);
        }
    }

    public void close(Player player) {
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (player.isOnline() && player.getOpenInventory().getTopInventory().getHolder() instanceof MenuHolder) {
                player.closeInventory();
            }
        });
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof MenuHolder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (event.getClickedInventory() != event.getInventory()) {
            return;
        }
        MenuButton button = holder.buttonAt(event.getSlot());
        if (button == null || holder.menu().clickPause() && !fresh(player.getUniqueId(), event.getClick())) {
            return;
        }
        player.playSound(clickSound, Sound.Emitter.self());
        button.action().accept(new ClickContext(player, event.getSlot(), event.getClick(), holder.menu(), this));
    }

    private boolean fresh(UUID player, ClickType click) {
        if (click == ClickType.DOUBLE_CLICK) {
            return false;
        }
        long now = millis.getAsLong();
        Long last = lastClicks.get(player);
        if (last != null && now >= last && now - last < CLICK_PAUSE_MILLIS) {
            return false;
        }
        lastClicks.put(player, now);
        return true;
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof MenuHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof MenuHolder holder)) {
            return;
        }
        UUID id = event.getPlayer().getUniqueId();
        if (openMenus.get(id) == holder.menu()) {
            openMenus.remove(id);
        }
        if (opening.get(id) != holder.menu() && event.getPlayer() instanceof Player player) {
            try {
                holder.menu().closed(player);
            } catch (RuntimeException e) {
                plugin.getLogger().log(Level.WARNING, "A menu close action failed", e);
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastClicks.remove(event.getPlayer().getUniqueId());
    }

    private static Key soundKey(String configured) {
        try {
            return Key.key(configured);
        } catch (InvalidKeyException e) {
            return Key.key("minecraft", "ui.button.click");
        }
    }
}

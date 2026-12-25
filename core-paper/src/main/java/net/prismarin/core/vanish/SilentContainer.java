// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.vanish;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

public final class SilentContainer implements InventoryHolder {

    private final Location location;
    private final ItemStack[] snapshot;
    private final Inventory inventory;

    SilentContainer(Location location, Inventory source, Component title) {
        this.location = location;
        this.snapshot = copy(source.getContents());
        this.inventory = Bukkit.createInventory(this, source.getSize(), title);
        this.inventory.setContents(copy(source.getContents()));
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    Location location() {
        return location;
    }

    boolean unchanged(Inventory current) {
        ItemStack[] contents = current.getContents();
        if (contents.length != snapshot.length) {
            return false;
        }
        for (int i = 0; i < contents.length; i++) {
            ItemStack before = snapshot[i];
            ItemStack now = contents[i];
            if (before == null ? now != null && !now.isEmpty() : !before.equals(now)) {
                return false;
            }
        }
        return true;
    }

    // Somebody else used the container, or it is gone. Writing the whole view back would bring back what they took,
    // so only what this player moved is carried over.
    boolean carryOver(Inventory current, Player player) {
        return carryOver(moved(snapshot, inventory.getContents()), current, player);
    }

    static boolean carryOver(Map<ItemStack, Integer> moved, Inventory current, Player player) {
        moved.forEach((item, amount) -> {
            if (amount < 0) {
                ItemStack taken = item.asQuantity(-amount);
                rest(current == null ? null : current.removeItem(taken), taken)
                        .forEach(missing -> takeBack(player, missing));
            }
        });
        moved.forEach((item, amount) -> {
            if (amount > 0) {
                ItemStack added = item.asQuantity(amount);
                rest(current == null ? null : current.addItem(added), added)
                        .forEach(spare -> handOver(player, spare));
            }
        });
        return !moved.isEmpty();
    }

    static Map<ItemStack, Integer> moved(ItemStack[] before, ItemStack[] after) {
        Map<ItemStack, Integer> moved = new LinkedHashMap<>();
        count(moved, after, 1);
        count(moved, before, -1);
        moved.values().removeIf(amount -> amount == 0);
        return moved;
    }

    private static void count(Map<ItemStack, Integer> amounts, ItemStack[] items, int sign) {
        for (ItemStack item : items) {
            if (item != null && !item.isEmpty()) {
                amounts.merge(item.asOne(), sign * item.getAmount(), Integer::sum);
            }
        }
    }

    private static Collection<ItemStack> rest(Map<Integer, ItemStack> left, ItemStack all) {
        return left == null ? List.of(all) : left.values();
    }

    private static void takeBack(Player player, ItemStack missing) {
        ItemStack cursor = player.getItemOnCursor();
        int held = missing.isSimilar(cursor) ? Math.min(cursor.getAmount(), missing.getAmount()) : 0;
        if (held > 0) {
            player.setItemOnCursor(cursor.asQuantity(cursor.getAmount() - held));
        }
        if (missing.getAmount() > held) {
            player.getInventory().removeItemAnySlot(missing.asQuantity(missing.getAmount() - held));
        }
    }

    private static void handOver(Player player, ItemStack spare) {
        player.getInventory().addItem(spare).values()
                .forEach(item -> player.getWorld().dropItem(player.getLocation(), item));
    }

    private static ItemStack[] copy(ItemStack[] items) {
        ItemStack[] copy = new ItemStack[items.length];
        for (int i = 0; i < items.length; i++) {
            copy[i] = items[i] == null ? null : items[i].clone();
        }
        return copy;
    }
}

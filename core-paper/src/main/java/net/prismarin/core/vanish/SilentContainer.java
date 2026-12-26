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
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

public final class SilentContainer implements InventoryHolder {

    private final Location location;
    private final InventoryType type;
    private final Inventory inventory;
    private ItemStack[] snapshot;

    // The window of a shulker box refuses other shulker boxes, a plain one of the same size would take them.
    SilentContainer(Location location, Inventory source, boolean shulkerBox, Component title) {
        this.location = location;
        this.type = source.getType();
        this.snapshot = copy(source.getContents());
        this.inventory = shulkerBox ? Bukkit.createInventory(this, type, title)
                : Bukkit.createInventory(this, source.getSize(), title);
        this.inventory.setContents(copy(source.getContents()));
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    Location location() {
        return location;
    }

    // Runs every tick while the view is open, before every click and when it closes. What the player took is then gone
    // from the container before somebody else can take it a second time. Only slots that changed are written: a chest
    // whose loot is not generated yet would lose it to a write of all slots.
    boolean settle(Inventory found, Player player) {
        Inventory current = sameType(found) ? found : null;
        ItemStack[] view = inventory.getContents();
        boolean corrected = false;
        if (current != null && same(snapshot, current.getContents())) {
            write(view, snapshot, current);
        } else {
            corrected = carryOver(moved(snapshot, view), current, player);
        }
        if (fits(current)) {
            write(current.getContents(), view, inventory);
            snapshot = copy(current.getContents());
        } else {
            inventory.clear();
            snapshot = new ItemStack[inventory.getSize()];
        }
        return corrected;
    }

    boolean fits(Inventory current) {
        return sameType(current) && current.getSize() == inventory.getSize();
    }

    private boolean sameType(Inventory current) {
        return current != null && current.getType() == type;
    }

    private static void write(ItemStack[] from, ItemStack[] known, Inventory to) {
        for (int slot = 0; slot < from.length; slot++) {
            if (!same(from[slot], known[slot])) {
                to.setItem(slot, from[slot] == null ? null : from[slot].clone());
            }
        }
    }

    private static boolean same(ItemStack[] first, ItemStack[] second) {
        if (first.length != second.length) {
            return false;
        }
        for (int slot = 0; slot < first.length; slot++) {
            if (!same(first[slot], second[slot])) {
                return false;
            }
        }
        return true;
    }

    private static boolean same(ItemStack first, ItemStack second) {
        boolean empty = first == null || first.isEmpty();
        return empty ? second == null || second.isEmpty() : first.equals(second);
    }

    // Something else used the container in between, or it is gone. Writing the view back would bring back what was
    // taken, so only what this player moved is carried over.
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

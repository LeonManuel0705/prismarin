// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.vanish;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.block.Beehive;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Campfire;
import org.bukkit.block.Chest;
import org.bukkit.block.ShulkerBox;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.BlockInventoryHolder;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

final class SilentBreak {

    private SilentBreak() {
    }

    // Setting a block to air deletes what is inside. A visible player in creative gets no block back either, but its
    // contents drop, those of a shulker box and a beehive inside the block.
    static void inCreative(Block block) {
        List<ItemStack> contents = takeContents(block);
        block.setType(Material.AIR);
        contents.forEach(item -> block.getWorld().dropItemNaturally(block.getLocation(), item));
    }

    private static List<ItemStack> takeContents(Block block) {
        BlockState state = block.getState(false);
        List<ItemStack> contents = new ArrayList<>();
        if (state instanceof Campfire campfire) {
            for (int slot = 0; slot < campfire.getSize(); slot++) {
                add(contents, campfire.getItem(slot));
            }
        } else if (state instanceof Beehive hive) {
            if (hive.getEntityCount() > 0 || honey(block) > 0) {
                contents.addAll(block.getDrops(silkTouch()));
            }
        } else if (state instanceof BlockInventoryHolder holder) {
            Inventory inventory = holder instanceof Chest chest ? chest.getBlockInventory() : holder.getInventory();
            if (!(holder instanceof ShulkerBox)) {
                for (int slot = 0; slot < inventory.getSize(); slot++) {
                    add(contents, inventory.getItem(slot));
                }
            } else if (!inventory.isEmpty()) {
                contents.addAll(block.getDrops());
            }
            inventory.clear();
        }
        return contents;
    }

    private static int honey(Block hive) {
        return ((org.bukkit.block.data.type.Beehive) hive.getBlockData()).getHoneyLevel();
    }

    private static ItemStack silkTouch() {
        ItemStack tool = new ItemStack(Material.DIAMOND_AXE);
        tool.addEnchantment(Enchantment.SILK_TOUCH, 1);
        return tool;
    }

    private static void add(List<ItemStack> contents, ItemStack item) {
        if (item != null && !item.isEmpty()) {
            contents.add(item.clone());
        }
    }
}

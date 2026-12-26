// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.vanish;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Barrel;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Campfire;
import org.bukkit.block.Chest;
import org.bukkit.block.ShulkerBox;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

class SilentBreakTest {

    private final Block block = mock(Block.class);
    private final World world = mock(World.class);
    private final ItemStack diamonds = item();
    private final ItemStack stones = item();

    private static ItemStack item() {
        ItemStack item = mock(ItemStack.class);
        when(item.clone()).thenReturn(item);
        return item;
    }

    private static Inventory inventory(ItemStack... slots) {
        Inventory inventory = mock(Inventory.class);
        when(inventory.getSize()).thenReturn(slots.length);
        for (int slot = 0; slot < slots.length; slot++) {
            when(inventory.getItem(slot)).thenReturn(slots[slot]);
        }
        return inventory;
    }

    @BeforeEach
    void setUp() {
        when(block.getWorld()).thenReturn(world);
    }

    private void breakBlock(BlockState state) {
        when(block.getState(false)).thenReturn(state);
        SilentBreak.inCreative(block);
        verify(block).setType(Material.AIR);
    }

    private void dropped(ItemStack... items) {
        for (ItemStack item : items) {
            verify(world).dropItemNaturally(any(), same(item));
        }
        verify(world, times(items.length)).dropItemNaturally(any(), any());
    }

    @Test
    void aNormalBlockDropsNothing() {
        breakBlock(mock(BlockState.class));
        dropped();
    }

    @Test
    void theContentsOfAContainerDropAfterItIsEmptyAndGone() {
        Barrel barrel = mock(Barrel.class);
        Inventory inventory = inventory(diamonds, null, stones);
        when(barrel.getInventory()).thenReturn(inventory);

        breakBlock(barrel);

        dropped(diamonds, stones);
        verify(block, never()).getDrops();
        InOrder order = inOrder(inventory, block, world);
        order.verify(inventory).clear();
        order.verify(block).setType(Material.AIR);
        order.verify(world, times(2)).dropItemNaturally(any(), any());
    }

    @Test
    void onlyTheBrokenHalfOfADoubleChestDrops() {
        Chest chest = mock(Chest.class);
        Inventory half = inventory(diamonds);
        Inventory both = inventory(diamonds, stones);
        when(chest.getBlockInventory()).thenReturn(half);
        when(chest.getInventory()).thenReturn(both);

        breakBlock(chest);

        dropped(diamonds);
        verify(both, never()).clear();
    }

    @Test
    void aFilledShulkerBoxDropsAsAWhole() {
        ShulkerBox box = mock(ShulkerBox.class);
        Inventory inventory = inventory(diamonds);
        ItemStack filled = item();
        when(box.getInventory()).thenReturn(inventory);
        when(block.getDrops()).thenReturn(List.of(filled));

        breakBlock(box);

        dropped(filled);
        InOrder order = inOrder(block, inventory);
        order.verify(block).getDrops();
        order.verify(inventory).clear();
    }

    @Test
    void anEmptyShulkerBoxDropsNothing() {
        ShulkerBox box = mock(ShulkerBox.class);
        Inventory inventory = inventory();
        ItemStack empty = item();
        when(inventory.isEmpty()).thenReturn(true);
        when(box.getInventory()).thenReturn(inventory);
        when(block.getDrops()).thenReturn(List.of(empty));

        breakBlock(box);

        dropped();
    }

    @Test
    void whatLiesOnACampfireDrops() {
        Campfire campfire = mock(Campfire.class);
        when(campfire.getSize()).thenReturn(4);
        when(campfire.getItem(2)).thenReturn(stones);

        breakBlock(campfire);

        dropped(stones);
    }
}

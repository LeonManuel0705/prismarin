// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.vanish;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SilentContainerTest {

    private final ItemStack diamond = kind();
    private final ItemStack stone = kind();
    private final Inventory chest = mock(Inventory.class);
    private final PlayerInventory pockets = mock(PlayerInventory.class);
    private final Player player = mock(Player.class);

    private static ItemStack kind() {
        ItemStack kind = mock(ItemStack.class);
        when(kind.asQuantity(anyInt())).thenAnswer(call -> stack(kind, call.getArgument(0)));
        return kind;
    }

    private static ItemStack stack(ItemStack kind, int amount) {
        ItemStack stack = mock(ItemStack.class);
        when(stack.getAmount()).thenReturn(amount);
        when(stack.isEmpty()).thenReturn(amount == 0);
        when(stack.asOne()).thenReturn(kind);
        when(stack.isSimilar(any())).thenAnswer(call -> call.getArgument(0) != null
                && ((ItemStack) call.getArgument(0)).asOne() == kind);
        when(stack.asQuantity(anyInt())).thenAnswer(call -> stack(kind, call.getArgument(0)));
        return stack;
    }

    private static ItemStack like(ItemStack kind, int amount) {
        return argThat(item -> item != null && item.asOne() == kind && item.getAmount() == amount);
    }

    @BeforeEach
    void setUp() {
        when(player.getInventory()).thenReturn(pockets);
        when(chest.removeItem(any())).thenReturn(new HashMap<>());
        when(chest.addItem(any())).thenReturn(new HashMap<>());
        when(pockets.addItem(any())).thenReturn(new HashMap<>());
    }

    private Map<ItemStack, Integer> moved(ItemStack[] before, ItemStack... after) {
        return SilentContainer.moved(before, after);
    }

    @Test
    void onlyAmountsThatChangedCount() {
        ItemStack[] before = {stack(diamond, 10), null, stack(stone, 64)};

        assertEquals(Map.of(), moved(before, stack(stone, 64), stack(diamond, 4), stack(diamond, 6)));
        assertEquals(Map.of(diamond, -10, stone, 32), moved(before, stack(stone, 64), stack(stone, 32), null));
    }

    @Test
    void whatThePlayerMovedIsCarriedOver() {
        assertTrue(SilentContainer.carryOver(moved(new ItemStack[]{stack(diamond, 10)}, stack(diamond, 7),
                stack(stone, 5)), chest, player));

        verify(chest).removeItem(like(diamond, 3));
        verify(chest).addItem(like(stone, 5));
        verify(pockets, never()).removeItemAnySlot(any());
        verify(pockets, never()).addItem(any());
        assertFalse(SilentContainer.carryOver(Map.of(), chest, player));
    }

    @Test
    void whatSomebodyElseTookFirstIsTakenBackFromTheCursorAndTheInventory() {
        ItemStack missing = stack(diamond, 8);
        when(chest.removeItem(any())).thenReturn(new HashMap<>(Map.of(0, missing)));
        ItemStack held = stack(diamond, 3);
        when(player.getItemOnCursor()).thenReturn(held);

        SilentContainer.carryOver(moved(new ItemStack[]{stack(diamond, 10)}), chest, player);

        verify(player).setItemOnCursor(like(diamond, 0));
        verify(pockets).removeItemAnySlot(like(diamond, 5));
    }

    @Test
    void aContainerThatIsGoneKeepsAndGivesNothing() {
        SilentContainer.carryOver(moved(new ItemStack[]{stack(diamond, 10)}, stack(stone, 5)), null, player);

        verify(pockets).removeItemAnySlot(like(diamond, 10));
        verify(pockets).addItem(like(stone, 5));
    }
}

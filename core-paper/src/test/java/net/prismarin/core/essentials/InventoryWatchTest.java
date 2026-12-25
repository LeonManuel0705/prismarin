// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.essentials;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.Test;

class InventoryWatchTest {

    private static Player player() {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        return player;
    }

    @Test
    void nobodyKeepsTheInventoriesOfAPlayerWhoLeftOpen() {
        Player owner = player();
        Player first = player();
        Player second = player();
        PlayerInventory inventory = mock(PlayerInventory.class);
        Inventory enderChest = mock(Inventory.class);
        when(owner.getInventory()).thenReturn(inventory);
        when(owner.getEnderChest()).thenReturn(enderChest);
        List<HumanEntity> viewers = new ArrayList<>(List.of(owner, first));
        when(inventory.getViewers()).thenReturn(viewers);
        when(enderChest.getViewers()).thenReturn(List.of(second));

        new InventoryWatch().onQuit(new PlayerQuitEvent(owner, Component.empty(),
                PlayerQuitEvent.QuitReason.DISCONNECTED));

        verify(first).closeInventory();
        verify(second).closeInventory();
        verify(owner, never()).closeInventory();
    }
}

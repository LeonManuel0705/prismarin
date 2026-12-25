// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import net.kyori.adventure.text.Component;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.config.MenuSettings;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;

class MenuServiceTest {

    private final AtomicLong time = new AtomicLong(1_000_000L);
    private final MenuService menus = new MenuService(mock(PrismarinCorePlugin.class),
            new MenuSettings("minecraft:ui.button.click", 0.6f, 1.2f), time::get);
    private final List<String> clicks = new ArrayList<>();
    private final Inventory inventory = mock(Inventory.class);
    private final Player leon = player();
    private final Player tim = player();

    MenuServiceTest() {
        Menu menu = new Menu(Component.text("Homes"), 1);
        menu.button(0, new MenuButton(mock(ItemStack.class), context ->
                clicks.add(context.player().getName() + " " + context.clickType())));
        when(inventory.getHolder()).thenReturn(new MenuHolder(menu, menu.buttons()));
    }

    @Test
    void aDoubleClickRunsTheButtonOnce() {
        click(leon, ClickType.LEFT);
        time.addAndGet(120L);
        click(leon, ClickType.LEFT);
        time.addAndGet(10L);
        click(leon, ClickType.DOUBLE_CLICK);

        assertEquals(1, clicks.size());
    }

    @Test
    void theNextClickCountsAfterAShortPause() {
        click(leon, ClickType.LEFT);
        time.addAndGet(MenuService.CLICK_PAUSE_MILLIS - 1L);
        click(leon, ClickType.RIGHT);
        click(tim, ClickType.LEFT);
        time.addAndGet(1L);
        click(leon, ClickType.RIGHT);

        assertEquals(List.of(leon.getName() + " LEFT", tim.getName() + " LEFT", leon.getName() + " RIGHT"), clicks);
    }

    @Test
    void aMenuWithoutTheClickPauseRunsEveryClick() {
        Menu shop = new Menu(Component.text("Shop"), 1).clickPause(false);
        shop.button(0, new MenuButton(mock(ItemStack.class), context -> clicks.add("shop " + context.clickType())));
        Inventory shopInventory = mock(Inventory.class);
        when(shopInventory.getHolder()).thenReturn(new MenuHolder(shop, shop.buttons()));

        click(leon, ClickType.LEFT, shopInventory);
        click(leon, ClickType.LEFT, shopInventory);
        click(leon, ClickType.DOUBLE_CLICK, shopInventory);
        click(leon, ClickType.LEFT);

        assertEquals(List.of("shop LEFT", "shop LEFT", "shop DOUBLE_CLICK", leon.getName() + " LEFT"), clicks);
    }

    @Test
    void aClockThatStepsBackDoesNotBlockTheNextClick() {
        click(leon, ClickType.LEFT);
        time.addAndGet(-60_000L);
        click(leon, ClickType.LEFT);

        assertEquals(2, clicks.size());
    }

    @Test
    void leavingForgetsTheLastClick() {
        click(leon, ClickType.LEFT);
        PlayerQuitEvent quit = mock(PlayerQuitEvent.class);
        when(quit.getPlayer()).thenReturn(leon);
        menus.onQuit(quit);
        click(leon, ClickType.LEFT);

        assertEquals(2, clicks.size());
    }

    private void click(Player player, ClickType type) {
        click(player, type, inventory);
    }

    private void click(Player player, ClickType type, Inventory top) {
        InventoryClickEvent event = mock(InventoryClickEvent.class);
        when(event.getInventory()).thenReturn(top);
        when(event.getClickedInventory()).thenReturn(top);
        when(event.getWhoClicked()).thenReturn(player);
        when(event.getSlot()).thenReturn(0);
        when(event.getClick()).thenReturn(type);
        menus.onClick(event);
    }

    private static Player player() {
        Player player = mock(Player.class);
        UUID uuid = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(uuid);
        when(player.getName()).thenReturn("player-" + uuid);
        return player;
    }
}

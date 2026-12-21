package net.prismarin.core.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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

    private final MovingClock clock = new MovingClock();
    private final MenuService menus = new MenuService(mock(PrismarinCorePlugin.class),
            new MenuSettings("minecraft:ui.button.click", 0.6f, 1.2f), clock);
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
        clock.advance(120L);
        click(leon, ClickType.LEFT);
        clock.advance(10L);
        click(leon, ClickType.DOUBLE_CLICK);

        assertEquals(1, clicks.size());
    }

    @Test
    void theNextClickCountsAfterAShortPause() {
        click(leon, ClickType.LEFT);
        clock.advance(MenuService.CLICK_PAUSE_MILLIS - 1L);
        click(leon, ClickType.RIGHT);
        click(tim, ClickType.LEFT);
        clock.advance(1L);
        click(leon, ClickType.RIGHT);

        assertEquals(List.of(leon.getName() + " LEFT", tim.getName() + " LEFT", leon.getName() + " RIGHT"), clicks);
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
        InventoryClickEvent event = mock(InventoryClickEvent.class);
        when(event.getInventory()).thenReturn(inventory);
        when(event.getClickedInventory()).thenReturn(inventory);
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

    private static final class MovingClock extends Clock {

        private long millis = 1_000_000L;

        void advance(long by) {
            millis += by;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return Instant.ofEpochMilli(millis);
        }

        @Override
        public long millis() {
            return millis;
        }
    }
}

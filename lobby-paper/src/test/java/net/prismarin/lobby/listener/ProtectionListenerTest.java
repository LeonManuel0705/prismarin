// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.listener;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.papermc.paper.event.player.PlayerItemFrameChangeEvent;
import io.papermc.paper.event.player.PlayerItemFrameChangeEvent.ItemFrameChangeAction;
import java.util.List;
import net.prismarin.lobby.config.LobbySettings;
import net.prismarin.lobby.player.BuildModeService;
import net.prismarin.lobby.world.LobbyWorlds;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Painting;
import org.bukkit.entity.Player;
import org.bukkit.entity.Skeleton;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ProtectionListenerTest {

    private final World lobby = mock(World.class);
    private final World game = mock(World.class);
    private final Player player = mock(Player.class);
    private final Player builder = mock(Player.class);
    private final LobbyWorlds worlds = mock(LobbyWorlds.class);
    private final BuildModeService buildMode = mock(BuildModeService.class);
    private ProtectionListener listener;

    @BeforeEach
    void setUp() {
        when(worlds.isLobbyWorld(any())).thenAnswer(call -> call.getArgument(0) == lobby);
        when(buildMode.active(any())).thenAnswer(call -> call.getArgument(0) == builder);
        listener = new ProtectionListener(worlds, buildMode, null, mock(LobbySettings.class));
    }

    private static <T extends Entity> T in(World world, Class<T> type) {
        T entity = mock(type);
        when(entity.getWorld()).thenReturn(world);
        return entity;
    }

    private boolean armorStand(Player who, World world) {
        PlayerArmorStandManipulateEvent event = new PlayerArmorStandManipulateEvent(who, in(world, ArmorStand.class),
                null, null, EquipmentSlot.HEAD, EquipmentSlot.HAND);
        listener.onArmorStand(event);
        return event.isCancelled();
    }

    private boolean itemFrame(Player who, World world, ItemFrameChangeAction action) {
        PlayerItemFrameChangeEvent event = new PlayerItemFrameChangeEvent(who, in(world, ItemFrame.class), null,
                action);
        listener.onItemFrame(event);
        return event.isCancelled();
    }

    private boolean painting(Entity who, World world) {
        HangingBreakByEntityEvent event = new HangingBreakByEntityEvent(in(world, Painting.class), who,
                HangingBreakEvent.RemoveCause.ENTITY);
        listener.onHangingBreak(event);
        return event.isCancelled();
    }

    @Test
    void nobodyTakesTheDecorationOfTheLobbyOutsideBuildMode() {
        assertEquals(List.of(true, false, false), List.of(armorStand(player, lobby), armorStand(builder, lobby),
                armorStand(player, game)));
        for (ItemFrameChangeAction action : ItemFrameChangeAction.values()) {
            assertEquals(List.of(true, false, false), List.of(itemFrame(player, lobby, action),
                    itemFrame(builder, lobby, action), itemFrame(player, game, action)));
        }
        assertEquals(List.of(true, false, false), List.of(painting(player, lobby), painting(builder, lobby),
                painting(player, game)));
    }

    @Test
    void mobsKnockNothingOffInTheLobby() {
        assertEquals(List.of(true, false), List.of(painting(mock(Skeleton.class), lobby),
                painting(mock(Skeleton.class), game)));
    }
}

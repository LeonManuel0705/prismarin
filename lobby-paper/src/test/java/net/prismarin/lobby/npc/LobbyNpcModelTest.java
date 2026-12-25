// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.npc;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.prismarin.lobby.api.LobbyNpc;
import net.prismarin.lobby.api.LobbyNpcClick;
import net.prismarin.lobby.api.LobbyNpcClickEvent;
import net.prismarin.shared.skin.SkinTextures;
import org.junit.jupiter.api.Test;

class LobbyNpcModelTest {

    private static final LobbyNpc.Position SPAWN = new LobbyNpc.Position(" lobby ", 0.5, 64.0, 0.5, 45.0f, 120.0f);

    @Test
    void anNpcNormalisesItsFields() {
        LobbyNpc npc = new LobbyNpc("BedWars", SPAWN, " BedWars ", null, null, " Villager ", " Crouching ", true,
                Map.of(" Hand ", "STICK", "chest", " "), Map.of("EN_us", List.of("Hello"), "de", List.of()),
                Map.of(LobbyNpcClick.RIGHT_CLICK, List.of("group: bedwars"), LobbyNpcClick.LEFT_CLICK, List.of()));

        assertEquals("bedwars", npc.id());
        assertEquals("lobby", npc.position().world());
        assertEquals(90.0f, npc.position().pitch());
        assertEquals("bedwars", npc.group());
        assertTrue(npc.hasGroup());
        assertEquals("", npc.name());
        assertEquals(LobbyNpc.Skin.NONE, npc.skin());
        assertEquals("villager", npc.entity());
        assertEquals("crouching", npc.pose());
        assertEquals(Map.of("hand", "STICK"), npc.equipment());
        assertEquals(Map.of("en-us", List.of("Hello")), npc.lines());
        assertEquals(Map.of(LobbyNpcClick.RIGHT_CLICK, List.of("group: bedwars")), npc.actions());
        LobbyNpc.Position edge = new LobbyNpc.Position("lobby", 31.9, 64.0, -0.1, 0.0f, 0.0f);
        assertEquals(1, edge.chunkX());
        assertEquals(-1, edge.chunkZ());
    }

    @Test
    void brokenValuesAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> LobbyNpc.of("-x", SPAWN));
        assertThrows(IllegalArgumentException.class, () -> LobbyNpc.of("x", SPAWN).withGroup("bed wars"));
        assertThrows(IllegalArgumentException.class, () -> LobbyNpc.of("x", SPAWN).withLines("!!", List.of("a")));
        assertThrows(IllegalArgumentException.class, () -> new LobbyNpc.Position(" ", 0, 0, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new LobbyNpc.Position("w", Double.NaN, 0, 0, 0, 0));
        assertThrows(NullPointerException.class, () -> LobbyNpc.of("x", (LobbyNpc.Position) null));
    }

    @Test
    void copiesChangeOnlyWhatTheySay() {
        LobbyNpc npc = LobbyNpc.of("arena", SPAWN)
                .withGroup("arena")
                .withEquipment("head", "GOLDEN_HELMET")
                .withLines("de", List.of("Arena"))
                .withActions(LobbyNpcClick.RIGHT_CLICK, List.of("player: arena join"));
        LobbyNpc moved = npc.withPosition(new LobbyNpc.Position("lobby", 9.0, 70.0, 9.0, 0.0f, 0.0f))
                .withEquipment("head", null)
                .withLines("de", null)
                .withActions(LobbyNpcClick.RIGHT_CLICK, List.of());

        assertEquals("arena", moved.group());
        assertEquals(9.0, moved.position().x());
        assertTrue(moved.equipment().isEmpty());
        assertTrue(moved.lines().isEmpty());
        assertTrue(moved.actions().isEmpty());
        assertTrue(npc.lookAtPlayers());
        assertEquals(Map.of("head", "GOLDEN_HELMET"), npc.equipment());
        assertEquals(Map.of(LobbyNpc.EVERY_LANGUAGE, List.of("A", "B")), npc.withLines(List.of("A", "B")).lines());
    }

    @Test
    void shiftClicksFallBackToThePlainClick() {
        LobbyNpc npc = LobbyNpc.of("shop", SPAWN)
                .withActions(LobbyNpcClick.RIGHT_CLICK, List.of("menu: profile"))
                .withActions(LobbyNpcClick.SHIFT_LEFT_CLICK, List.of("menu: friends"));

        assertEquals(List.of("menu: profile"), npc.actionsFor(LobbyNpcClick.SHIFT_RIGHT_CLICK));
        assertEquals(List.of("menu: friends"), npc.actionsFor(LobbyNpcClick.SHIFT_LEFT_CLICK));
        assertEquals(List.of(), npc.actionsFor(LobbyNpcClick.LEFT_CLICK));
        assertEquals(2, ActiveNpc.parse(npc).size());
    }

    @Test
    void clicksReadLikeTheCustomItems() {
        assertEquals(Optional.of(LobbyNpcClick.SHIFT_RIGHT_CLICK), LobbyNpcClick.byId("shift_right"));
        assertEquals(Optional.of(LobbyNpcClick.LEFT_CLICK), LobbyNpcClick.byId(" Left-Click "));
        assertEquals(Optional.empty(), LobbyNpcClick.byId("middle-click"));
        assertEquals(Optional.empty(), LobbyNpcClick.byId(null));
        assertEquals(LobbyNpcClick.SHIFT_LEFT_CLICK, LobbyNpcClick.of(true, true));
        assertEquals(LobbyNpcClick.RIGHT_CLICK, LobbyNpcClick.of(false, false));
        assertTrue(LobbyNpcClick.SHIFT_LEFT_CLICK.left() && LobbyNpcClick.SHIFT_LEFT_CLICK.sneaking());
        assertEquals(LobbyNpcClick.LEFT_CLICK, LobbyNpcClick.SHIFT_LEFT_CLICK.base());
    }

    @Test
    void theClickEventCanBeCancelled() {
        UUID player = UUID.randomUUID();
        LobbyNpcClickEvent event = new LobbyNpcClickEvent(player, "bedwars", LobbyNpcClick.SHIFT_RIGHT_CLICK);

        assertEquals(player, event.player());
        assertEquals("bedwars", event.npc());
        assertFalse(event.left());
        assertTrue(event.sneaking());
        assertFalse(event.isCancelled());
        event.setCancelled(true);
        assertTrue(event.isCancelled());
        assertThrows(NullPointerException.class, () -> new LobbyNpcClickEvent(player, null, LobbyNpcClick.LEFT_CLICK));
    }

    @Test
    void npcsOfPluginsAreChecked() {
        String texture = SkinTextures.encode("http://textures.minecraft.net/texture/0123456789abcdef0123", true);
        LobbyNpc valid = LobbyNpc.of("arena", SPAWN)
                .withSkin(LobbyNpc.Skin.of(texture, ""))
                .withEquipment("off-hand", "SHIELD")
                .withPose("sleeping")
                .withEntity("zombie")
                .withActions(LobbyNpcClick.RIGHT_CLICK, List.of("player: arena join"));

        assertDoesNotThrow(() -> NpcChecks.require(valid));
        assertThrows(IllegalArgumentException.class, () -> NpcChecks.require(
                valid.withActions(LobbyNpcClick.LEFT_CLICK, List.of("teleport: spawn"))));
        assertThrows(IllegalArgumentException.class, () -> NpcChecks.require(valid.withEquipment("hat", "STONE")));
        assertThrows(IllegalArgumentException.class, () -> NpcChecks.require(valid.withPose("dancing")));
        assertThrows(IllegalArgumentException.class, () -> NpcChecks.require(valid.withEntity("not a type!")));
        assertThrows(IllegalArgumentException.class, () -> NpcChecks.require(
                valid.withSkin(LobbyNpc.Skin.of("bm90IGEgdGV4dHVyZQ==", ""))));
    }

    @Test
    void aSkinKnowsWhetherItStillHasToBeFetched() {
        assertTrue(LobbyNpc.Skin.player(" Notch ").pending());
        assertEquals("Notch", LobbyNpc.Skin.player(" Notch ").player());
        assertFalse(LobbyNpc.Skin.NONE.pending());
        assertFalse(LobbyNpc.Skin.NONE.present());
        assertTrue(LobbyNpc.Skin.of("value", "signature").present());
        assertFalse(LobbyNpc.Skin.of("value", "signature").pending());
    }
}

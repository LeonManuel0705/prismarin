// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.npc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;

class NpcBodyTypeTest {

    private static final Predicate<String> MODERN = Set.of("mannequin", "armor_stand", "villager", "zombie")::contains;
    private static final Predicate<String> LEGACY = Set.of("armor_stand", "villager", "zombie")::contains;

    @Test
    void newServersShowMannequins() {
        NpcBodyType.Choice choice = NpcBodyType.choose("", NpcBodyType.ARMOR_STAND, MODERN);

        assertEquals(NpcBodyType.MANNEQUIN, choice.type());
        assertTrue(choice.mannequin());
        assertTrue(choice.warning().isEmpty());
        assertEquals(NpcBodyType.MANNEQUIN, NpcBodyType.choose("minecraft:Mannequin", "zombie", MODERN).type());
    }

    @Test
    void serversWithoutMannequinsUseTheFallbackQuietly() {
        assertEquals(new NpcBodyType.Choice(NpcBodyType.ARMOR_STAND, ""),
                NpcBodyType.choose("", NpcBodyType.ARMOR_STAND, LEGACY));
        assertEquals(new NpcBodyType.Choice("villager", ""), NpcBodyType.choose(null, "Villager", LEGACY));
        assertEquals(new NpcBodyType.Choice("zombie", ""), NpcBodyType.choose("mannequin", "minecraft:zombie",
                LEGACY));
    }

    @Test
    void anNpcMayAskForAnotherLivingEntity() {
        assertEquals(new NpcBodyType.Choice("villager", ""), NpcBodyType.choose("villager", "zombie", MODERN));
        assertEquals(new NpcBodyType.Choice("zombie", ""), NpcBodyType.choose("Minecraft:Zombie", "villager",
                LEGACY));
    }

    @Test
    void unknownTypesFallBackWithAWarning() {
        NpcBodyType.Choice modern = NpcBodyType.choose("dragon_thing", NpcBodyType.ARMOR_STAND, MODERN);
        NpcBodyType.Choice legacy = NpcBodyType.choose("dragon_thing", "villager", LEGACY);
        NpcBodyType.Choice brokenFallback = NpcBodyType.choose("", "giant_squid", LEGACY);
        NpcBodyType.Choice mannequinFallback = NpcBodyType.choose("", "mannequin", LEGACY);

        assertEquals(NpcBodyType.MANNEQUIN, modern.type());
        assertTrue(modern.warning().orElseThrow().contains("dragon_thing"));
        assertEquals("villager", legacy.type());
        assertTrue(legacy.warning().orElseThrow().contains("using villager"));
        assertEquals(NpcBodyType.ARMOR_STAND, brokenFallback.type());
        assertTrue(brokenFallback.warning().orElseThrow().startsWith("fallback-entity 'giant_squid'"));
        assertEquals(NpcBodyType.ARMOR_STAND, mannequinFallback.type());
        assertTrue(mannequinFallback.warning().isPresent());
        assertEquals(NpcBodyType.ARMOR_STAND, NpcBodyType.choose("not a type!", "nope", LEGACY).type());
    }

    @Test
    void typesArePlainKeys() {
        assertEquals("armor_stand", NpcBodyType.normalize(" minecraft:Armor-Stand "));
        assertEquals("", NpcBodyType.normalize(null));
        assertTrue(NpcBodyType.wellFormed(""));
        assertTrue(NpcBodyType.wellFormed("villager"));
        assertFalse(NpcBodyType.wellFormed("not a type!"));
    }

    @Test
    void posesAndSlotsAcceptTheirCommonNames() {
        assertEquals(Optional.of("STANDING"), NpcBodyType.pose(""));
        assertEquals(Optional.of("SNEAKING"), NpcBodyType.pose("Crouching"));
        assertEquals(Optional.of("FALL_FLYING"), NpcBodyType.pose("fall-flying"));
        assertEquals(Optional.of("SLEEPING"), NpcBodyType.pose("sleeping"));
        assertEquals(Optional.empty(), NpcBodyType.pose("dancing"));
        assertEquals(Optional.of("OFF_HAND"), NpcBodyType.slot("off_hand"));
        assertEquals(Optional.of("OFF_HAND"), NpcBodyType.slot("offhand"));
        assertEquals(Optional.of("HAND"), NpcBodyType.slot("Hand"));
        assertEquals(Optional.of("HEAD"), NpcBodyType.slot("helmet"));
        assertEquals(Optional.of("FEET"), NpcBodyType.slot("boots"));
        assertEquals(Optional.empty(), NpcBodyType.slot("hat"));
        assertEquals(Optional.empty(), NpcBodyType.slot(null));
    }
}

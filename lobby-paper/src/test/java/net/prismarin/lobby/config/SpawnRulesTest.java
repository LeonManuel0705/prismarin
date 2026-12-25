// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SpawnRulesTest {

    @Test
    void defaultsLetStandsMannequinsPluginsAndCommandsThrough() {
        SpawnRules rules = SpawnRules.DEFAULT;
        assertTrue(rules.allows("ARMOR_STAND", "DEFAULT"));
        assertTrue(rules.allows("MANNEQUIN", "DEFAULT"));
        assertTrue(rules.allows("ZOMBIE", "CUSTOM"));
        assertTrue(rules.allows("VILLAGER", "COMMAND"));
        assertFalse(rules.allows("ZOMBIE", "NATURAL"));
        assertFalse(rules.allows("COW", "SPAWNER_EGG"));
        assertFalse(rules.allows("SKELETON", "SPAWNER"));
        assertFalse(rules.allows("PIG", "DEFAULT"));
    }

    @Test
    void namesAreReadLikeMinecraftAndBukkitWriteThem() {
        SpawnRules rules = SpawnRules.of(List.of("minecraft:villager", " Iron-Golem ", "Wandering Trader"),
                List.of("spawner_egg"));
        assertEquals(Set.of("VILLAGER", "IRON_GOLEM", "WANDERING_TRADER"), rules.entities());
        assertEquals(Set.of("SPAWNER_EGG"), rules.reasons());
        assertTrue(rules.allows("VILLAGER", "NATURAL"));
        assertTrue(rules.allows("IRON_GOLEM", "VILLAGE_DEFENSE"));
        assertTrue(rules.allows("COW", "SPAWNER_EGG"));
        assertFalse(rules.allows("MANNEQUIN", "CUSTOM"));
    }

    @Test
    void emptyListsBlockEveryCreature() {
        SpawnRules rules = SpawnRules.of(List.of("", "  "), List.of());
        assertEquals(Set.of(), rules.entities());
        assertFalse(rules.allows("ARMOR_STAND", "DEFAULT"));
        assertFalse(rules.allows("MANNEQUIN", "CUSTOM"));
    }

    @Test
    void reportsTyposButNotBundledTypesAnOlderServerLacks() {
        SpawnRules rules = SpawnRules.of(List.of("ARMOR_STAND", "MANNEQUIN", "VILAGER", "mypets:dragon"),
                List.of("CUSTOM", "PLUGIN"));
        Set<String> entities = Set.of("ARMOR_STAND", "VILLAGER", "ZOMBIE");
        Set<String> reasons = Set.of("CUSTOM", "COMMAND", "NATURAL");
        assertEquals(List.of(
                "protection.spawning.allow-entities: 'MYPETS:DRAGON' is no entity type on this server",
                "protection.spawning.allow-entities: 'VILAGER' is no entity type on this server",
                "protection.spawning.allow-reasons: 'PLUGIN' is no spawn reason on this server"),
                rules.unknown(entities, reasons));
        assertEquals(List.of(), SpawnRules.DEFAULT.unknown(entities, reasons));
    }
}

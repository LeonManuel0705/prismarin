// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import net.prismarin.api.event.Subscription;
import org.junit.jupiter.api.Test;

class KeyedRegistryTest {

    private record Item(String key, int order) {
    }

    private final KeyedRegistry<Item> registry = new KeyedRegistry<>("setting", Item::key, Item::order);

    @Test
    void entriesFollowTheirOrderThenTheirRegistration() {
        registry.register(new Item("playtime-kick", 10));
        registry.register(new Item("mentions", 0));
        registry.register(new Item("playtime-breaks", 10));
        registry.register(new Item("bedwars-hints", -5));

        assertEquals(List.of("bedwars-hints", "mentions", "playtime-kick", "playtime-breaks"),
                registry.values().stream().map(Item::key).toList());
        assertEquals(Optional.of(new Item("mentions", 0)), registry.get("mentions"));
        assertEquals(Optional.empty(), registry.get("unknown"));
        assertEquals(Optional.empty(), registry.get(null));
    }

    @Test
    void aKeyCanOnlyBeTakenOnce() {
        registry.register(new Item("mentions", 0));

        IllegalArgumentException twice = assertThrows(IllegalArgumentException.class,
                () -> registry.register(new Item("mentions", 5)));
        assertTrue(twice.getMessage().contains("mentions"));
        assertEquals(1, registry.values().size());
    }

    @Test
    void unsubscribingFreesTheKeyAndLeavesTheOthers() {
        Subscription kick = registry.register(new Item("playtime-kick", 0));
        registry.register(new Item("mentions", 0));

        kick.unsubscribe();
        kick.unsubscribe();

        assertEquals(List.of(new Item("mentions", 0)), registry.values());
        registry.register(new Item("playtime-kick", 1));
        assertEquals(List.of("mentions", "playtime-kick"), registry.values().stream().map(Item::key).toList());
    }

    @Test
    void nullEntriesAreRefused() {
        assertThrows(NullPointerException.class, () -> registry.register(null));
        assertTrue(registry.isEmpty());
    }
}

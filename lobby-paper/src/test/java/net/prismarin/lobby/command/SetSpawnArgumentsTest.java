// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class SetSpawnArgumentsTest {

    @Test
    void clearAndRemoveClearTheSpawn() {
        assertTrue(SetSpawnArguments.clears(new String[] {"clear"}));
        assertTrue(SetSpawnArguments.clears(new String[] {"REMOVE"}));
        assertFalse(SetSpawnArguments.clears(new String[0]));
        assertFalse(SetSpawnArguments.clears(new String[] {"here"}));
    }

    @Test
    void onlyClearIsSuggested() {
        assertEquals(List.of("clear"), SetSpawnArguments.suggestions(new String[] {""}));
        assertEquals(List.of("clear"), SetSpawnArguments.suggestions(new String[] {"Cl"}));
        assertEquals(List.of(), SetSpawnArguments.suggestions(new String[] {"rem"}));
        assertEquals(List.of(), SetSpawnArguments.suggestions(new String[] {"clear", ""}));
    }

    @Test
    void theLobbyKeepsItsOwnSetSpawnForServersWithoutTheCoreSpawn() throws IOException {
        try (InputStream stream = getClass().getClassLoader().getResourceAsStream("plugin.yml")) {
            assertNotNull(stream);
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            ConfigurationNode plugin = YamlConfigurationLoader.builder().source(() -> reader).build().load();
            assertFalse(plugin.node("commands", "setspawn").virtual());
            assertTrue(plugin.node("commands", "setspawn", "permission").virtual());
            assertTrue(plugin.node("commands", "spawn").virtual());
            assertEquals("op", plugin.node("permissions", "prismarin.lobby.setspawn", "default").getString());
        }
    }
}

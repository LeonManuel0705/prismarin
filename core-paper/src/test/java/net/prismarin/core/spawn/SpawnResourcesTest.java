// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.spawn;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import net.prismarin.api.spawn.SpawnService;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class SpawnResourcesTest {

    private static final Pattern PLACEHOLDER = Pattern.compile("%[a-z_]+%");

    private static final Set<String> SPAWN = Set.of("usage.spawn", "usage.setspawn", "set", "cleared", "none",
            "failed");

    @Test
    void bothLanguagesShareTheSpawnTexts() throws IOException {
        Map<String, String> german = texts(load("messages_de.yml").node("spawn"));
        Map<String, String> english = texts(load("messages_en.yml").node("spawn"));

        assertEquals(SPAWN, german.keySet());
        assertEquals(german.keySet(), english.keySet());
        german.forEach((key, text) -> {
            String other = english.get(key);
            assertEquals(placeholders(text), placeholders(other), key);
            for (String value : new String[] {text, other}) {
                assertFalse(value.contains("\u2014"), key);
                assertFalse(value.contains("\u2013"), key);
                assertFalse(value.isBlank(), key);
                assertTrue(value.startsWith("%brand_prefix%") || value.startsWith("%error_prefix%")
                        || value.startsWith("%success_prefix%"), key);
            }
        });
        assertEquals(Set.of("%success_prefix%", "%x%", "%y%", "%z%", "%world%"), placeholders(german.get("set")));
    }

    @Test
    void onlyTheUsageLinesNameACommand() throws IOException {
        for (String language : new String[] {"messages_de.yml", "messages_en.yml"}) {
            Map<String, String> texts = texts(load(language).node("spawn"));
            texts.forEach((key, text) -> {
                if (!key.startsWith("usage.")) {
                    assertFalse(text.contains("/spawn") || text.contains("/setspawn"), language + " spawn." + key);
                }
            });
            assertTrue(texts.get("usage.spawn").contains("/spawn"));
            assertTrue(texts.get("usage.setspawn").contains("/setspawn"));
        }
    }

    @Test
    void pluginYmlDeclaresTheSpawnCommandsAndPermissions() throws IOException {
        ConfigurationNode plugin = load("plugin.yml");
        for (String command : SpawnSettings.COMMANDS) {
            assertFalse(plugin.node("commands", command).virtual(), command);
        }
        assertEquals(SpawnService.PERMISSION_USE, plugin.node("commands", "spawn", "permission").getString());
        assertTrue(plugin.node("commands", "setspawn", "permission").virtual(),
                "the world decides the permission of /setspawn");
        assertTrue(plugin.node("commands", "spawn", "aliases").virtual());
        assertTrue(plugin.node("commands", "setspawn", "aliases").virtual());
        assertEquals("true", plugin.node("permissions", SpawnService.PERMISSION_USE, "default").getString());
        assertEquals("op", plugin.node("permissions", SpawnService.PERMISSION_SET, "default").getString());
        assertEquals("op", plugin.node("permissions", SpawnService.PERMISSION_BYPASS_RULES, "default").getString());
    }

    private static Set<String> placeholders(String text) {
        return Set.copyOf(PLACEHOLDER.matcher(text).results().map(MatchResult::group).toList());
    }

    private static ConfigurationNode load(String resource) throws IOException {
        try (InputStream stream = SpawnResourcesTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(stream, resource);
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            return YamlConfigurationLoader.builder().source(() -> reader).build().load();
        }
    }

    private static Map<String, String> texts(ConfigurationNode root) {
        Map<String, String> texts = new TreeMap<>();
        collect(root, "", texts);
        return texts;
    }

    private static void collect(ConfigurationNode node, String prefix, Map<String, String> texts) {
        if (node.childrenMap().isEmpty()) {
            texts.put(prefix, node.getString(""));
            return;
        }
        node.childrenMap().forEach((key, child) ->
                collect(child, prefix.isEmpty() ? key.toString() : prefix + "." + key, texts));
    }
}

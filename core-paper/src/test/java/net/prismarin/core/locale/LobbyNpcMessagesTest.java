// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.locale;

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
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class LobbyNpcMessagesTest {

    private static final Pattern PLACEHOLDER = Pattern.compile("%[a-z_]+%");
    private static final List<String> USED = List.of("line.name", "line.players", "line.queue", "state.open",
            "state.offline", "no-group", "usage", "created", "created-group", "removed", "moved", "named",
            "name-cleared", "skin-loading", "skin-set", "skin-unknown", "list-header", "list-entry", "list-plugin",
            "list-empty", "unknown", "exists", "invalid-id", "invalid-player", "unknown-group", "plugin-owned",
            "file-broken", "reloaded", "reload-warnings", "failed");

    @Test
    void bothLanguagesShareEveryNpcText() throws IOException {
        Map<String, String> german = texts("messages_de.yml");
        Map<String, String> english = texts("messages_en.yml");

        assertEquals(german.keySet(), english.keySet());
        german.forEach((key, text) -> {
            assertEquals(placeholders(text), placeholders(english.get(key)), key);
            assertFalse(text.contains("\u2014") || text.contains("\u2013"), key);
            assertFalse(english.get(key).contains("\u2014") || english.get(key).contains("\u2013"), key);
        });
    }

    @Test
    void everyTextTheLobbyAsksForExists() throws IOException {
        Map<String, String> english = texts("messages_en.yml");

        assertEquals(USED.stream().map(key -> "lobby.npc." + key).collect(Collectors.toSet()),
                english.keySet());
        assertTrue(english.get("lobby.npc.line.name").contains("%name%"));
        assertTrue(english.get("lobby.npc.line.players").contains("%online%"));
        assertTrue(english.get("lobby.npc.line.players").contains("%state%"));
        assertTrue(english.get("lobby.npc.line.queue").contains("%queue%"));
        assertTrue(english.get("lobby.npc.file-broken").contains("%error%"));
    }

    @Test
    void prefixesFollowTheHouseStyle() throws IOException {
        for (String file : List.of("messages_de.yml", "messages_en.yml")) {
            Map<String, String> texts = texts(file);
            for (String key : List.of("usage", "skin-loading", "list-header", "list-empty", "reload-warnings")) {
                assertTrue(texts.get("lobby.npc." + key).startsWith("%brand_prefix%"), file + " " + key);
            }
            for (String key : List.of("created", "created-group", "removed", "moved", "named", "name-cleared",
                    "skin-set", "reloaded")) {
                assertTrue(texts.get("lobby.npc." + key).startsWith("%success_prefix%"), file + " " + key);
            }
            for (String key : List.of("skin-unknown", "unknown", "exists", "invalid-id", "invalid-player",
                    "unknown-group", "plugin-owned", "file-broken", "failed")) {
                assertTrue(texts.get("lobby.npc." + key).startsWith("%error_prefix%"), file + " " + key);
            }
        }
    }

    private static Map<String, String> texts(String resource) throws IOException {
        try (InputStream stream = LobbyNpcMessagesTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(stream, resource);
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            ConfigurationNode root = YamlConfigurationLoader.builder().source(() -> reader).build().load();
            Map<String, String> texts = new TreeMap<>();
            collect(root.node("lobby", "npc"), "lobby.npc", texts);
            return texts;
        }
    }

    private static void collect(ConfigurationNode node, String prefix, Map<String, String> texts) {
        if (node.childrenMap().isEmpty()) {
            texts.put(prefix, node.getString(""));
            return;
        }
        node.childrenMap().forEach((key, child) -> collect(child, prefix + "." + key, texts));
    }

    private static Set<String> placeholders(String text) {
        return Set.copyOf(PLACEHOLDER.matcher(text).results().map(MatchResult::group).toList());
    }
}

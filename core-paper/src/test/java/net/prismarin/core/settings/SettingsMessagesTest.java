// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.settings;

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
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class SettingsMessagesTest {

    private static final Pattern PLACEHOLDER = Pattern.compile("%[a-z_]+%");
    private static final List<String> MENU = List.of("menu.title", "menu.info.name", "menu.info.lore",
            "menu.info.page", "menu.empty.name", "menu.empty.lore", "menu.selected", "menu.option", "menu.click",
            "menu.click-back", "menu.failed", "value.on", "value.off");
    private static final List<String> BUILT_IN = List.of("mentions", "announcements", "playtime-breaks",
            "playtime-kick");
    private static final List<String> GROUPS = List.of("social", "chat", "game");
    private static final List<String> SOCIAL = List.of("requests", "notifications", "jump", "party-invites",
            "messages", "clan-invites");

    @Test
    void bothLanguagesShareTheSettingsTexts() throws IOException {
        Map<String, String> german = texts("messages_de.yml", "settings");
        Map<String, String> english = texts("messages_en.yml", "settings");

        assertEquals(german.keySet(), english.keySet());
        german.forEach((key, text) -> {
            assertEquals(placeholders(text), placeholders(english.get(key)), key);
            for (String value : List.of(text, english.get(key))) {
                assertFalse(value.contains("—") || value.contains("–"), key);
                assertFalse(value.codePoints().anyMatch(point -> point >= 0x1F300), key);
            }
        });
    }

    @Test
    void theMenuFindsEveryTextItUses() throws IOException {
        for (String resource : List.of("messages_de.yml", "messages_en.yml")) {
            Map<String, String> texts = texts(resource, "settings");
            for (String key : MENU) {
                assertTrue(texts.containsKey("settings." + key), resource + " " + key);
            }
            for (String group : GROUPS) {
                assertTrue(texts.containsKey("settings.group." + group), resource + " " + group);
            }
            for (String setting : BUILT_IN) {
                assertTrue(texts.containsKey("settings.entry." + setting + ".name"), resource + " " + setting);
                assertTrue(texts.containsKey("settings.entry." + setting + ".lore"), resource + " " + setting);
            }
            for (String line : List.of("lore-2", "lore-3", "lore-today", "lore-today-2", "lore-today-3")) {
                assertTrue(texts.containsKey("settings.entry.playtime-kick." + line), resource + " " + line);
            }
            assertTrue(texts.get("settings.entry.playtime-kick.value").contains("%time%"), resource);
            assertTrue(texts.get("settings.entry.playtime-kick.lore-3").contains("%pause%"), resource);
            assertTrue(texts.get("settings.menu.failed").startsWith("%error_prefix%"), resource);
            assertTrue(texts.get("settings.menu.selected").contains("%value%"), resource);
            assertTrue(texts.get("settings.menu.click").contains("%value%"), resource);
            assertTrue(texts.get("settings.menu.info.page").contains("%pages%"), resource);
            Map<String, String> friends = texts(resource, "friends");
            for (String social : SOCIAL) {
                assertTrue(friends.containsKey("friends.menu.setting." + social), resource + " " + social);
            }
            for (String value : List.of("everyone", "friends", "friends-of-friends", "nobody", "on", "off")) {
                assertTrue(friends.containsKey("friends.value." + value), resource + " " + value);
            }
            assertTrue(friends.containsKey("friends.menu.unavailable"), resource);
            assertFalse(friends.containsKey("friends.menu.settings.title"), resource);
            Map<String, String> lobby = texts(resource, "lobby");
            for (String part : List.of("name", "lore", "click")) {
                assertTrue(lobby.containsKey("lobby.profile.settings." + part), resource + " " + part);
            }
        }
    }

    @Test
    void pluginYmlDeclaresTheCommandAndItsPermission() throws IOException {
        ConfigurationNode plugin = load("plugin.yml");

        assertEquals("prismarin.command.settings", plugin.node("commands", "settings", "permission").getString());
        assertEquals(List.of("options"), plugin.node("commands", "settings", "aliases").childrenList().stream()
                .map(ConfigurationNode::getString).toList());
        assertEquals("true", plugin.node("permissions", "prismarin.command.settings", "default").getString());
    }

    private static Map<String, String> texts(String resource, String block) throws IOException {
        Map<String, String> texts = new TreeMap<>();
        collect(load(resource).node(block), block, texts);
        assertFalse(texts.isEmpty(), resource + " " + block);
        return texts;
    }

    private static ConfigurationNode load(String resource) throws IOException {
        try (InputStream stream = SettingsMessagesTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(stream, resource);
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            return YamlConfigurationLoader.builder().source(() -> reader).build().load();
        }
    }

    private static void collect(ConfigurationNode node, String path, Map<String, String> texts) {
        if (node.childrenMap().isEmpty()) {
            String value = node.getString();
            if (value != null) {
                texts.put(path, value);
            }
            return;
        }
        node.childrenMap().forEach((key, child) -> collect(child, path + "." + key, texts));
    }

    private static Set<String> placeholders(String text) {
        return Set.copyOf(PLACEHOLDER.matcher(text).results().map(MatchResult::group).toList());
    }
}

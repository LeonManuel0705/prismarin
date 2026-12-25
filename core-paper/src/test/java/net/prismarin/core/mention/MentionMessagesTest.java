// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.mention;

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
import net.prismarin.api.mention.MentionService;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class MentionMessagesTest {

    private static final Pattern PLACEHOLDER = Pattern.compile("%[a-z_]+%");
    private static final Set<String> USED = Set.of("actionbar", "actionbar-everyone", "enabled", "disabled",
            "failed", "usage");

    @Test
    void bothLanguagesShareTheMentionTexts() throws IOException {
        Map<String, String> german = texts("messages_de.yml");
        Map<String, String> english = texts("messages_en.yml");

        assertEquals(USED, german.keySet());
        assertEquals(german.keySet(), english.keySet());
        german.forEach((key, text) -> {
            assertEquals(placeholders(text), placeholders(english.get(key)), key);
            for (String value : List.of(text, english.get(key))) {
                assertFalse(value.contains("—") || value.contains("–"), key);
            }
        });
    }

    @Test
    void textsFollowTheHouseStyle() throws IOException {
        for (String resource : List.of("messages_de.yml", "messages_en.yml")) {
            Map<String, String> texts = texts(resource);
            assertTrue(texts.get("enabled").startsWith("%success_prefix%"), resource);
            assertTrue(texts.get("disabled").startsWith("%success_prefix%"), resource);
            assertTrue(texts.get("failed").startsWith("%error_prefix%"), resource);
            assertTrue(texts.get("usage").startsWith("%brand_prefix%"), resource);
            assertTrue(texts.get("usage").contains("/mentions [on|off]"), resource);
            assertTrue(texts.get("actionbar").contains("%player%"), resource);
            assertTrue(texts.get("actionbar-everyone").contains("%player%"), resource);
        }
    }

    @Test
    void pluginYmlDeclaresTheCommandAndItsPermissions() throws IOException {
        ConfigurationNode plugin = load("plugin.yml");

        assertEquals("prismarin.command.mentions", plugin.node("commands", "mentions", "permission").getString());
        assertEquals("true", plugin.node("permissions", "prismarin.command.mentions", "default").getString());
        assertEquals("op", plugin.node("permissions", MentionService.PERMISSION_EVERYONE, "default").getString());
    }

    private static Map<String, String> texts(String resource) throws IOException {
        Map<String, String> texts = new TreeMap<>();
        collect(load(resource).node("mentions"), "", texts);
        return texts;
    }

    private static ConfigurationNode load(String resource) throws IOException {
        try (InputStream stream = MentionMessagesTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(stream, resource);
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            return YamlConfigurationLoader.builder().source(() -> reader).build().load();
        }
    }

    private static void collect(ConfigurationNode node, String prefix, Map<String, String> texts) {
        if (node.childrenMap().isEmpty()) {
            texts.put(prefix, node.getString(""));
            return;
        }
        node.childrenMap().forEach((key, child) ->
                collect(child, prefix.isEmpty() ? key.toString() : prefix + "." + key, texts));
    }

    private static Set<String> placeholders(String text) {
        return Set.copyOf(PLACEHOLDER.matcher(text).results().map(MatchResult::group).toList());
    }
}

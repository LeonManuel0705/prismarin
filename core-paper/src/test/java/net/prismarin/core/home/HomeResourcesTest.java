// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.home;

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
import net.prismarin.api.home.HomeService;
import net.prismarin.api.teleport.TeleportKind;
import net.prismarin.core.travel.TravelService;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class HomeResourcesTest {

    private static final Pattern PLACEHOLDER = Pattern.compile("%[a-z_]+%");

    private static final Set<String> TELEPORT = Set.of(
            "warmup", "warmup-still", "cancelled-move", "cancelled-damage", "cooldown", "not-enough-money",
            "blocked-here", "world-missing", "unsafe", "unsafe-anyway", "unsafe-hover", "spawn-fallback", "refused",
            "connecting", "unknown-server", "server-unavailable", "failed", "paid", "arrived.home",
            "arrived.home-other", "arrived.warp", "arrived.spawn");

    private static final Set<String> HOMES = Set.of(
            "usage.home", "usage.sethome", "usage.delhome", "usage.homes", "none", "none-short", "not-found",
            "not-found-other", "invalid-name", "set", "moved", "limit", "limit-short", "set-blocked", "deleted",
            "deleted-other", "renamed", "name-taken", "rename-prompt", "failed", "menu.title", "menu.title-unlimited",
            "menu.title-other", "menu.empty.name", "menu.empty.lore", "menu.empty.lore-short", "menu.empty.lore-other",
            "menu.home.name", "menu.home.server", "menu.home.world", "menu.home.position", "menu.home.cost",
            "menu.home.click", "menu.home.right-click",
            "menu.edit.title", "menu.edit.icon.name", "menu.edit.icon.lore", "menu.edit.rename.name",
            "menu.edit.rename.lore", "menu.edit.move.name", "menu.edit.move.lore", "menu.edit.delete.name",
            "menu.edit.delete.lore", "menu.icons.title", "menu.icons.choose", "menu.icons.current",
            "menu.delete.title", "menu.delete.confirm", "menu.delete.cancel");

    private static final Set<String> PROMPT = Set.of("cancel-word", "cancelled", "timeout");

    @Test
    void bothLanguagesShareTheTeleportTexts() throws IOException {
        compare("teleport", TELEPORT);
        for (TeleportKind kind : TeleportKind.values()) {
            assertTrue(TELEPORT.contains("arrived." + kind.id()), kind.id());
        }
    }

    @Test
    void bothLanguagesShareTheHomeTexts() throws IOException {
        compare("homes", HOMES);
    }

    @Test
    void bothLanguagesShareThePromptTexts() throws IOException {
        compare("menu.prompt", PROMPT);
        Map<String, String> german = texts(load("messages_de.yml").node("menu", "prompt"));
        assertEquals("abbrechen", german.get("cancel-word"));
    }

    @Test
    void chatMessagesStartWithAPrefix() throws IOException {
        Set<String> plain = Set.of("warmup", "warmup-still", "unsafe-anyway", "unsafe-hover");
        for (String language : new String[] {"messages_de.yml", "messages_en.yml"}) {
            texts(load(language).node("teleport")).forEach((key, text) -> {
                if (!plain.contains(key)) {
                    assertTrue(text.startsWith("%brand_prefix%") || text.startsWith("%error_prefix%")
                            || text.startsWith("%success_prefix%"), language + " teleport." + key);
                }
            });
            texts(load(language).node("homes")).forEach((key, text) -> {
                if (!key.startsWith("menu.")) {
                    assertTrue(text.startsWith("%brand_prefix%") || text.startsWith("%error_prefix%")
                            || text.startsWith("%success_prefix%"), language + " homes." + key);
                }
            });
        }
    }

    @Test
    void pluginYmlDeclaresTheHomeCommandsAndPermissions() throws IOException {
        ConfigurationNode plugin = load("plugin.yml");
        for (String command : HomeSettings.COMMANDS) {
            ConfigurationNode node = plugin.node("commands", command);
            assertFalse(node.virtual(), command);
            assertEquals(HomeService.PERMISSION_USE, node.node("permission").getString(), command);
        }
        assertEquals("true", plugin.node("permissions", HomeService.PERMISSION_USE, "default").getString());
        for (String permission : Set.of(HomeService.PERMISSION_OTHERS, HomeService.PERMISSION_BYPASS_RULES,
                TravelService.PERMISSION_INSTANT, TravelService.PERMISSION_BYPASS_COOLDOWN,
                TravelService.PERMISSION_FREE)) {
            assertEquals("op", plugin.node("permissions", permission, "default").getString(), permission);
        }
    }

    @Test
    void textsForSwitchedOffCommandsNameNoCommand() throws IOException {
        for (String language : new String[] {"messages_de.yml", "messages_en.yml"}) {
            Map<String, String> texts = texts(load(language).node("homes"));
            for (String key : Set.of("none-short", "limit-short", "menu.empty.lore-short")) {
                String text = texts.get(key);
                assertFalse(text.contains("/home") || text.contains("/sethome") || text.contains("/delhome"),
                        language + " homes." + key);
            }
        }
    }

    private static void compare(String section, Set<String> keys) throws IOException {
        Object[] path = section.split("\\.");
        Map<String, String> german = texts(load("messages_de.yml").node(path));
        Map<String, String> english = texts(load("messages_en.yml").node(path));
        assertEquals(keys, german.keySet());
        assertEquals(german.keySet(), english.keySet());
        german.forEach((key, text) -> {
            String other = english.get(key);
            assertEquals(placeholders(text), placeholders(other), key);
            for (String value : new String[] {text, other}) {
                assertFalse(value.contains("—"), key);
                assertFalse(value.contains("–"), key);
                assertFalse(value.isBlank(), key);
            }
        });
    }

    private static Set<String> placeholders(String text) {
        return Set.copyOf(PLACEHOLDER.matcher(text).results().map(MatchResult::group).toList());
    }

    private static ConfigurationNode load(String resource) throws IOException {
        try (InputStream stream = HomeResourcesTest.class.getClassLoader().getResourceAsStream(resource)) {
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

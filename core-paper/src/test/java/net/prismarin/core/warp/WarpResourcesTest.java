// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.warp;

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
import net.prismarin.api.warp.WarpRules;
import net.prismarin.api.warp.WarpService;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class WarpResourcesTest {

    private static final Pattern PLACEHOLDER = Pattern.compile("%[a-z_]+%");
    private static final List<String> LANGUAGES = List.of("messages_de.yml", "messages_en.yml");
    private static final Set<String> PLAIN = Set.of("delete.button", "delete.hover");

    private static final Set<String> WARPS = Set.of(
            "usage.warp", "usage.warps", "usage.setwarp", "usage.delwarp", "usage.edit", "usage.icon", "usage.category",
            "usage.permission", "usage.cost", "usage.rules", "usage.name", "usage.description", "usage.rename",
            "not-found", "locked", "invalid-name", "reserved", "set", "moved", "renamed", "name-taken", "deleted",
            "failed", "delete.question", "delete.button", "delete.hover", "delete.expired", "word.none", "word.free",
            "word.price", "word.price-unused", "word.whitelist", "word.blacklist", "edit.icon", "edit.category",
            "edit.category-none", "edit.permission", "edit.permission-none", "edit.cost", "edit.cost-free",
            "edit.cost-default", "edit.rules-mode", "edit.rules-nowhere", "edit.rules-added", "edit.rules-listed",
            "edit.rules-removed", "edit.rules-not-listed", "edit.rules-cleared", "edit.rules-default",
            "edit.rules-full", "edit.name", "edit.name-reset", "edit.description", "edit.description-none",
            "edit.hand-empty", "edit.bad-icon", "edit.unknown-category", "edit.no-categories", "edit.bad-permission",
            "edit.bad-amount", "edit.unknown-currency", "edit.bad-place", "edit.too-long", "edit.changed",
            "prompt.name", "prompt.description", "prompt.permission", "prompt.cost", "prompt.rules", "prompt.rename",
            "menu.title", "menu.title-admin", "menu.tab.all", "menu.tab.click", "menu.tab.current", "menu.empty.name",
            "menu.empty.lore", "menu.empty.lore-short", "menu.warp.name", "menu.warp.name-unavailable",
            "menu.warp.description", "menu.warp.cost", "menu.warp.server", "menu.warp.world", "menu.warp.position",
            "menu.warp.category", "menu.warp.permission", "menu.warp.rules", "menu.warp.rules-general",
            "menu.warp.click", "menu.warp.right-click", "menu.warp.edit-click", "menu.warp.blocked", "menu.warp.locked",
            "menu.edit.title", "menu.edit.icon.name", "menu.edit.icon.lore", "menu.edit.category.name",
            "menu.edit.category.lore", "menu.edit.category.hint", "menu.edit.name.name", "menu.edit.name.lore",
            "menu.edit.name.hint", "menu.edit.description.name", "menu.edit.description.lore",
            "menu.edit.description.hint", "menu.edit.permission.name", "menu.edit.permission.lore",
            "menu.edit.permission.hint", "menu.edit.cost.name", "menu.edit.cost.lore", "menu.edit.cost.hint",
            "menu.edit.rules.name", "menu.edit.rules.now", "menu.edit.rules.now-general", "menu.edit.rules.click",
            "menu.edit.rules.right-click", "menu.edit.rules.shift-click", "menu.edit.rename.name",
            "menu.edit.rename.lore", "menu.edit.move.name", "menu.edit.move.lore", "menu.edit.delete.name",
            "menu.edit.delete.lore", "menu.delete.title", "menu.delete.confirm", "menu.delete.cancel");

    @Test
    void bothLanguagesShareTheWarpTexts() throws IOException {
        Map<String, String> german = texts(load("messages_de.yml").node("warps"));
        Map<String, String> english = texts(load("messages_en.yml").node("warps"));
        assertEquals(WARPS, german.keySet());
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

    @Test
    void chatMessagesStartWithAPrefix() throws IOException {
        for (String language : LANGUAGES) {
            texts(load(language).node("warps")).forEach((key, text) -> {
                if (!key.startsWith("menu.") && !key.startsWith("word.") && !PLAIN.contains(key)) {
                    assertTrue(text.startsWith("%brand_prefix%") || text.startsWith("%error_prefix%")
                            || text.startsWith("%success_prefix%"), language + " warps." + key);
                }
            });
        }
    }

    @Test
    void everyRuleModeHasAWord() throws IOException {
        for (String language : LANGUAGES) {
            Map<String, String> texts = texts(load(language).node("warps"));
            for (WarpRules.Mode mode : WarpRules.Mode.values()) {
                assertTrue(texts.containsKey("word." + mode.id()), language + " " + mode.id());
            }
        }
    }

    @Test
    void pluginYmlDeclaresTheWarpCommandsAndPermissions() throws IOException {
        ConfigurationNode plugin = load("plugin.yml");
        Map<String, String> commands = Map.of("warp", WarpService.PERMISSION_USE, "warps", WarpService.PERMISSION_USE,
                "setwarp", WarpService.PERMISSION_MANAGE, "delwarp", WarpService.PERMISSION_MANAGE);
        assertEquals(Set.copyOf(WarpSettings.COMMANDS), commands.keySet());
        commands.forEach((command, permission) -> {
            ConfigurationNode node = plugin.node("commands", command);
            assertFalse(node.virtual(), command);
            assertEquals(permission, node.node("permission").getString(), command);
        });
        assertEquals("true", plugin.node("permissions", WarpService.PERMISSION_USE, "default").getString());
        for (String permission : Set.of(WarpService.PERMISSION_MANAGE, WarpService.PERMISSION_BYPASS_RULES)) {
            assertEquals("op", plugin.node("permissions", permission, "default").getString(), permission);
        }
    }

    @Test
    void onlyUsageTextsNameACommand() throws IOException {
        for (String language : LANGUAGES) {
            texts(load(language).node("warps")).forEach((key, text) -> {
                if (!key.startsWith("usage.") && !key.equals("menu.empty.lore")) {
                    for (String command : WarpSettings.COMMANDS) {
                        assertFalse(text.contains("/" + command), language + " warps." + key);
                    }
                }
            });
        }
    }

    private static Set<String> placeholders(String text) {
        return Set.copyOf(PLACEHOLDER.matcher(text).results().map(MatchResult::group).toList());
    }

    private static ConfigurationNode load(String resource) throws IOException {
        try (InputStream stream = WarpResourcesTest.class.getClassLoader().getResourceAsStream(resource)) {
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

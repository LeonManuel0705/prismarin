// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.importer;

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
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class ImportResourcesTest {

    private static final Pattern PLACEHOLDER = Pattern.compile("%[a-z_]+%");

    private static final Set<String> KEYS = Set.of("usage", "server-id", "no-folder", "unreadable", "running", "start",
            "dry-start", "local", "unlisted", "progress", "homes", "warps", "spawn-none", "spawn-new", "spawn-there",
            "spawn-earlier", "spawn-moved", "spawn-kept", "spawn-lobby", "spawn-skipped", "spawn-failed",
            "default-world", "default-world-empty", "default-world-other", "default-world-failed", "moved",
            "earlier", "taken", "adjusted", "permission", "permission-unknown", "open-warps", "unloaded",
            "offline-ids", "list", "stopped", "failures", "failed", "done", "dry-done", "still-left", "still-off",
            "losses", "keep");

    @Test
    void bothLanguagesShareTheImportTexts() throws IOException {
        Map<String, String> german = texts("messages_de.yml");
        Map<String, String> english = texts("messages_en.yml");

        assertEquals(KEYS, german.keySet());
        assertEquals(KEYS, english.keySet());
        german.forEach((key, text) -> {
            String other = english.get(key);
            assertEquals(placeholders(text), placeholders(other), key);
            for (String value : new String[] {text, other}) {
                assertFalse(value.contains("\u2014"), key);
                assertFalse(value.contains("\u2013"), key);
                assertFalse(value.isBlank(), key);
                assertTrue(value.startsWith("%brand_prefix%") || value.startsWith("%error_prefix%")
                        || value.startsWith("%success_prefix%") || value.startsWith(" <gray>"), key);
            }
        });
    }

    @Test
    void theUsageNamesEveryFlag() throws IOException {
        for (String language : new String[] {"messages_de.yml", "messages_en.yml"}) {
            String usage = texts(language).get("usage");
            assertTrue(usage.contains("/prismarin " + ImportOptions.COMMAND + " " + ImportOptions.SOURCE + " ["
                    + ImportOptions.DRY_RUN + "] [" + ImportOptions.AGAIN + "]"), usage);
        }
    }

    @Test
    void theClosingLinesNameTheLossesAndTheOtherWay() throws IOException {
        assertTrue(texts("messages_en.yml").get("losses").contains("balances, kits and mail"));
        assertTrue(texts("messages_de.yml").get("losses").contains("Kontost\u00e4nde, Kits und Mails"));
        for (String language : new String[] {"messages_de.yml", "messages_en.yml"}) {
            String keep = texts(language).get("keep");
            for (String word : new String[] {"compatibility", "homes", "warps", "spawn", "keep"}) {
                assertTrue(keep.contains(word), keep);
            }
        }
    }

    private static Set<String> placeholders(String text) {
        return Set.copyOf(PLACEHOLDER.matcher(text).results().map(MatchResult::group).toList());
    }

    private static Map<String, String> texts(String resource) throws IOException {
        try (InputStream stream = ImportResourcesTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(stream, resource);
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            ConfigurationNode root = YamlConfigurationLoader.builder().source(() -> reader).build().load();
            Map<String, String> texts = new TreeMap<>();
            root.node("admin", "import").childrenMap()
                    .forEach((key, child) -> texts.put(key.toString(), child.getString("")));
            return texts;
        }
    }
}

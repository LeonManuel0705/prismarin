// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.playtime;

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

class PlaytimeMessagesTest {

    private static final Pattern PLACEHOLDER = Pattern.compile("%[a-z_]+%");

    @Test
    void bothLanguagesShareEveryPlaytimeText() throws IOException {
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
    void everyTextTheCodeAsksForExists() throws IOException {
        Map<String, String> english = texts("messages_en.yml");
        for (String key : List.of("usage", "header", "total", "rank", "today", "today-afk", "weekly", "monthly",
                "afk", "streak", "streak-afk", "next", "groups", "group", "none", "failed", "milestone",
                "break.gentle", "break.strong", "kick.warning", "kick.after-round", "kick.screen", "kick.again",
                "time.hours", "time.minutes", "time.seconds", "stat.game", "stat.total", "stat.group",
                "stat.afk")) {
            assertTrue(english.containsKey("playtime." + key), key);
        }
        for (String key : List.of(PlaytimeDuration.HOURS, PlaytimeDuration.MINUTES, PlaytimeDuration.SECONDS,
                PlaytimeKeys.GAME_TEXT, PlaytimeKeys.TOTAL_TEXT, PlaytimeKeys.GROUP_TEXT, PlaytimeKeys.AFK_TEXT,
                PlaytimeSettings.GENTLE, PlaytimeSettings.STRONG)) {
            assertTrue(english.containsKey(key), key);
        }
        assertTrue(english.get("playtime.total").contains("%time%"));
        assertTrue(english.get("playtime.total").contains("%rank%"));
        assertTrue(english.get("playtime.next").contains("%hours%") && english.get("playtime.next").contains("%time%"));
        assertTrue(english.get("playtime.streak").contains("%server%"));
        assertTrue(english.get("playtime.today").contains("%afk%"));
        for (String key : List.of("break.gentle", "break.strong")) {
            assertTrue(english.get("playtime." + key).contains("%time%"), key);
        }
        assertTrue(english.get("playtime.break.strong").contains("%pause%"));
        assertTrue(english.get("playtime.kick.screen").contains("%time%")
                && english.get("playtime.kick.screen").contains("%played%"));
        assertTrue(english.get("playtime.kick.warning").contains("%minutes%")
                && english.get("playtime.kick.warning").contains("%limit%"));
        assertTrue(english.get("playtime.usage").contains("[\\<player>]"));
    }

    @Test
    void prefixesFollowTheHouseStyle() throws IOException {
        for (String file : List.of("messages_de.yml", "messages_en.yml")) {
            Map<String, String> texts = texts(file);
            for (String key : List.of("playtime.usage", "playtime.header", "playtime.none", "playtime.break.gentle",
                    "playtime.kick.warning", "playtime.kick.after-round")) {
                assertTrue(texts.get(key).startsWith("%brand_prefix%"), file + " " + key);
            }
            assertTrue(texts.get("playtime.failed").startsWith("%error_prefix%"), file);
            assertTrue(texts.get("playtime.milestone").startsWith("%success_prefix%"), file);
        }
    }

    @Test
    void statNamesStayPlainSoEveryListCanShowThem() throws IOException {
        for (String file : List.of("messages_de.yml", "messages_en.yml")) {
            Map<String, String> texts = texts(file);
            assertFalse(texts.get("playtime.stat.game").contains("%"), file);
            assertFalse(texts.get("playtime.stat.total").contains("%"), file);
            assertFalse(texts.get("playtime.stat.afk").contains("%"), file);
            assertEquals(Set.of("%group%"), placeholders(texts.get("playtime.stat.group")), file);
            assertFalse(texts.get("playtime.stat.group").contains("<"), file);
        }
    }

    private static Map<String, String> texts(String resource) throws IOException {
        try (InputStream stream = PlaytimeMessagesTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(stream, resource);
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            ConfigurationNode root = YamlConfigurationLoader.builder().source(() -> reader).build().load();
            Map<String, String> texts = new TreeMap<>();
            collect(root.node("playtime"), "playtime", texts);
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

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
import java.util.TreeSet;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class LobbyParkourMessagesTest {

    private static final Pattern PLACEHOLDER = Pattern.compile("%[a-z_]+%");

    private static final List<String> PARKOUR = List.of("started", "restarted", "checkpoint", "skipped", "incomplete",
            "back-checkpoint", "back-start", "timer", "timer-direct", "finished", "first", "best", "slower",
            "record-line", "record-new", "record-broadcast", "goal", "best-wait", "wait.hours", "wait.minutes",
            "no-flight-start", "effect-start", "not-running", "stats-off", "cancelled.left", "cancelled.flight",
            "cancelled.riptide", "cancelled.effect", "cancelled.gamemode", "cancelled.teleport", "cancelled.world",
            "cancelled.death", "cancelled.course-changed", "cancelled.shutdown", "cancelled.plugin", "blocked.flight",
            "blocked.elytra", "blocked.pearl", "blocked.mount", "item.checkpoint.name", "item.checkpoint.lore",
            "item.restart.name", "item.restart.lore", "item.leave.name", "item.leave.lore", "hologram.title",
            "hologram.record", "hologram.no-record", "hologram.hint", "top.header", "top.line", "top.own",
            "top.empty", "top.failed", "usage", "usage-admin", "created", "exists", "unknown", "invalid-id",
            "invalid-number", "invalid-height", "no-plate", "other-world", "plate-taken", "too-many", "start-set",
            "checkpoint-added", "checkpoint-removed", "no-checkpoint", "finish-set", "ready", "fall-set",
            "fall-cleared", "below-fall", "not-lobby-world", "removed", "list-header", "list-entry", "list-empty",
            "state.ready", "state.no-start", "state.no-finish", "state.empty", "role.start", "role.finish",
            "role.checkpoint", "info.header", "info.world", "info.start", "info.checkpoints", "info.checkpoint",
            "info.finish", "info.fall", "info.void", "info.point", "info.unset", "info.hologram-on",
            "info.hologram-off", "info.stats", "info.record", "info.no-record", "info.reward-first",
            "info.reward-best", "info.goal", "info.goals-none", "info.reward-none", "reloaded", "reload-problems",
            "reload-failed", "unreadable", "failed", "stat.game", "stat.best", "stat.completions");

    private static final List<String> JUMP_PAD = List.of("usage", "created", "exists", "unknown", "invalid-id",
            "invalid-power", "invalid-height", "no-plate", "taken", "not-lobby-world", "removed", "list-header",
            "list-pad", "list-combination", "list-empty", "state-on", "state-off", "reloaded", "reload-problems",
            "reload-failed", "unreadable", "failed");

    @Test
    void bothLanguagesShareEveryParkourAndJumpPadText() throws IOException {
        Map<String, String> german = texts("messages_de.yml");
        Map<String, String> english = texts("messages_en.yml");
        Set<String> used = new TreeSet<>();
        PARKOUR.forEach(key -> used.add("lobby.parkour." + key));
        JUMP_PAD.forEach(key -> used.add("lobby.jump-pad." + key));

        assertEquals(used, german.keySet());
        assertEquals(german.keySet(), english.keySet());
        german.forEach((key, text) -> {
            assertEquals(placeholders(text), placeholders(english.get(key)), key);
            for (String value : List.of(text, english.get(key))) {
                assertFalse(value.contains("—") || value.contains("–"), key);
                assertFalse(value.codePoints().anyMatch(point -> point >= 0x1F000), key);
                assertFalse(value.contains("PRISMARIN"), key);
            }
        });
    }

    @Test
    void prefixesFollowTheHouseStyle() throws IOException {
        for (String file : List.of("messages_de.yml", "messages_en.yml")) {
            Map<String, String> texts = texts(file);
            Stream.of("created", "start-set", "checkpoint-added", "checkpoint-removed", "finish-set", "fall-set",
                            "fall-cleared", "removed", "reloaded", "finished")
                    .forEach(key -> assertTrue(texts.get("lobby.parkour." + key).startsWith("%success_prefix%"),
                            file + " " + key));
            Stream.of("exists", "unknown", "invalid-id", "invalid-number", "invalid-height", "no-plate",
                            "other-world", "plate-taken", "too-many", "no-checkpoint", "unreadable", "failed",
                            "reload-failed", "not-running", "stats-off", "top.failed", "cancelled.riptide",
                            "cancelled.effect")
                    .forEach(key -> assertTrue(texts.get("lobby.parkour." + key).startsWith("%error_prefix%"),
                            file + " " + key));
            Stream.of("created", "removed", "reloaded")
                    .forEach(key -> assertTrue(texts.get("lobby.jump-pad." + key).startsWith("%success_prefix%"),
                            file + " " + key));
            Stream.of("exists", "unknown", "invalid-id", "invalid-power", "invalid-height", "no-plate", "taken",
                            "unreadable", "failed", "reload-failed")
                    .forEach(key -> assertTrue(texts.get("lobby.jump-pad." + key).startsWith("%error_prefix%"),
                            file + " " + key));
        }
    }

    @Test
    void theCodeGetsThePlaceholdersItFillsIn() throws IOException {
        Map<String, String> english = texts("messages_en.yml");

        assertEquals(Set.of("%course%", "%time%", "%checkpoint%", "%checkpoints%"),
                placeholders(english.get("lobby.parkour.timer")));
        assertEquals(Set.of("%brand_prefix%", "%player%", "%course%", "%time%"),
                placeholders(english.get("lobby.parkour.record-broadcast")));
        assertEquals(Set.of("%previous%", "%difference%"), placeholders(english.get("lobby.parkour.best")));
        assertEquals(Set.of("%best%", "%difference%"), placeholders(english.get("lobby.parkour.slower")));
        assertEquals(Set.of("%error_prefix%", "%effect%"), placeholders(english.get("lobby.parkour.cancelled.effect")));
        assertEquals(Set.of("%effect%"), placeholders(english.get("lobby.parkour.effect-start")));
        assertEquals(Set.of("%goal%"), placeholders(english.get("lobby.parkour.goal")));
        assertEquals(Set.of("%time%"), placeholders(english.get("lobby.parkour.best-wait")));
        assertEquals(Set.of("%hours%"), placeholders(english.get("lobby.parkour.info.reward-best")));
        assertEquals(Set.of("%success_prefix%", "%id%", "%power%", "%height%"),
                placeholders(english.get("lobby.jump-pad.created")));
        assertTrue(english.get("lobby.parkour.usage").contains("\\<course>"));
    }

    @Test
    void statNamesStayPlainSoEveryListCanShowThem() throws IOException {
        for (String file : List.of("messages_de.yml", "messages_en.yml")) {
            Map<String, String> texts = texts(file);
            assertFalse(texts.get("lobby.parkour.stat.game").contains("%"), file);
            for (String key : List.of("lobby.parkour.stat.best", "lobby.parkour.stat.completions")) {
                assertEquals(Set.of("%course%"), placeholders(texts.get(key)), file + " " + key);
                assertFalse(texts.get(key).contains("<"), file + " " + key);
            }
        }
    }

    private static Map<String, String> texts(String resource) throws IOException {
        try (InputStream stream = LobbyParkourMessagesTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(stream, resource);
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            ConfigurationNode root = YamlConfigurationLoader.builder().source(() -> reader).build().load();
            Map<String, String> texts = new TreeMap<>();
            collect(root.node("lobby", "parkour"), "lobby.parkour", texts);
            collect(root.node("lobby", "jump-pad"), "lobby.jump-pad", texts);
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

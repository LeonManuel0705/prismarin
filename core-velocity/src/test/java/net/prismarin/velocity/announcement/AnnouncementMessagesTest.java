// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.announcement;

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
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.prismarin.api.announcement.AnnouncementDisplay;
import net.prismarin.shared.text.TextFormatter;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class AnnouncementMessagesTest {

    private static final Pattern PLACEHOLDER = Pattern.compile("%[a-z_-]+%");
    private static final List<String> USED = List.of("help-header", "status-shown", "status-hidden", "hidden", "shown",
            "not-saved", "usage-send", "unknown", "sent", "no-receivers", "cancelled", "list-empty", "list-header",
            "list-entry", "list-entry-off", "list-plugin", "list-hover", "everywhere", "reloaded", "reload-problems",
            "reload-failed", "separator", "no-value", "target." + AnnouncementCommands.Target.GROUP,
            "target." + AnnouncementCommands.Target.SERVER);

    @Test
    void bothLanguagesShareTheSameKeysAndPlaceholders() throws IOException {
        Map<String, String> german = texts("messages_de.yml", "announcements");
        Map<String, String> english = texts("messages_en.yml", "announcements");

        assertEquals(german.keySet(), english.keySet());
        german.forEach((key, text) -> {
            assertEquals(placeholders(text), placeholders(english.get(key)), key);
            for (String value : List.of(text, english.get(key))) {
                assertFalse(value.contains("—") || value.contains("–"), key);
                assertFalse(value.contains("✔") || value.contains("✖") || value.contains("✓"), key);
            }
        });
    }

    @Test
    void everyKeyTheCommandsAndTheListSendExists() throws IOException {
        for (String resource : List.of("messages_de.yml", "messages_en.yml")) {
            Map<String, String> texts = texts(resource, "announcements");
            for (String key : USED) {
                assertTrue(texts.containsKey("announcements." + key), resource + " " + key);
            }
            for (String action : AnnouncementCommands.ACTIONS) {
                assertTrue(texts.containsKey("announcements.help." + action), resource + " " + action);
            }
            for (AnnouncementDisplay display : AnnouncementDisplay.values()) {
                assertTrue(texts.containsKey("announcements.display." + display.id()), resource + " " + display);
            }
            for (String kind : List.of(AnnouncementCommands.Target.GROUP, AnnouncementCommands.Target.SERVER)) {
                assertTrue(texts.get("announcements.target." + kind).contains("%name%"), resource + " " + kind);
            }
            for (AnnouncementSettings.Order order : AnnouncementSettings.Order.values()) {
                assertTrue(texts.containsKey("announcements.order." + order.id()), resource + " " + order);
            }
            Map<String, String> time = texts(resource, "punishment");
            for (String unit : List.of("separator", "second", "seconds", "minute", "minutes", "hour", "hours")) {
                assertTrue(time.containsKey("punishment.time." + unit), resource + " " + unit);
            }
        }
    }

    @Test
    void prefixesFollowTheMeaningOfTheMessage() throws IOException {
        for (String resource : List.of("messages_de.yml", "messages_en.yml")) {
            Map<String, String> texts = texts(resource, "announcements");
            for (String key : List.of("hidden", "shown", "sent", "reloaded")) {
                assertTrue(texts.get("announcements." + key).startsWith("%success_prefix%"), resource + " " + key);
            }
            for (String key : List.of("not-saved", "unknown", "no-receivers", "cancelled", "reload-problems",
                    "reload-failed")) {
                assertTrue(texts.get("announcements." + key).startsWith("%error_prefix%"), resource + " " + key);
            }
            for (String key : List.of("help-header", "status-shown", "status-hidden", "usage-send", "list-empty",
                    "list-header")) {
                assertTrue(texts.get("announcements." + key).startsWith("%brand_prefix%"), resource + " " + key);
            }
        }
    }

    @Test
    void helpAndUsageShowTheArgumentInAngleBrackets() throws IOException {
        TextFormatter formatter = TextFormatter.plain();
        Map<String, String> english = texts("messages_en.yml", "announcements");
        Map<String, String> german = texts("messages_de.yml", "announcements");

        assertEquals(" /announcements send <id> » send an announcement now to everyone it is meant for (staff)",
                plain(formatter, english.get("announcements.help.send")));
        assertEquals("Usage: /announcements send <id>", plain(formatter, english.get("announcements.usage-send")));
        assertEquals("Verwendung: /announcements send <ID>", plain(formatter, german.get("announcements.usage-send")));
        assertEquals(" /announcements toggle » switch the automatic announcements off or on for you",
                plain(formatter, english.get("announcements.help.toggle")));
    }

    private static String plain(TextFormatter formatter, String text) {
        return PlainTextComponentSerializer.plainText().serialize(formatter.format(text,
                Placeholder.unparsed("command", "/announcements"), Placeholder.parsed("brand_prefix", "<gray>"),
                Placeholder.parsed("success_prefix", "<gray>"), Placeholder.parsed("error_prefix", "<gray>")));
    }

    private static Set<String> placeholders(String text) {
        return Set.copyOf(PLACEHOLDER.matcher(text).results().map(MatchResult::group).toList());
    }

    private static Map<String, String> texts(String resource, String block) throws IOException {
        try (InputStream stream = AnnouncementMessagesTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(stream, resource);
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            ConfigurationNode root = YamlConfigurationLoader.builder().source(() -> reader).build().load();
            Map<String, String> texts = new TreeMap<>();
            collect(root.node(block), block, texts);
            assertFalse(texts.isEmpty(), resource);
            return texts;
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
}

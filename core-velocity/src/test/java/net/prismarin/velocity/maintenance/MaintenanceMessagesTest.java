// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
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

class MaintenanceMessagesTest {

    private static final Path SOURCES = Path.of("src/main/java/net/prismarin/velocity/maintenance");
    private static final Pattern PLACEHOLDER = Pattern.compile("%[a-z_]+%");
    private static final Pattern KEY = Pattern.compile("\"maintenance\\.([a-z.-]*[a-z])\"");
    private static final Pattern DASH = Pattern.compile("[\u2012-\u2015]");
    private static final Pattern EMOJI = Pattern.compile("[\\x{1F000}-\\x{1FAFF}\\x{2600}-\\x{27BF}]");

    private static Map<String, String> texts(String file) throws IOException {
        Map<String, String> texts = new TreeMap<>();
        collect(YamlConfigurationLoader.builder().path(Path.of("src/main/resources", file)).build().load()
                .node("maintenance"), "", texts);
        return texts;
    }

    private static void collect(ConfigurationNode node, String path, Map<String, String> texts) {
        if (!node.isMap()) {
            texts.put(path, node.getString(""));
            return;
        }
        node.childrenMap().forEach((key, child) ->
                collect(child, path.isEmpty() ? key.toString() : path + "." + key, texts));
    }

    private static Set<String> placeholders(String text) {
        return Set.copyOf(PLACEHOLDER.matcher(text).results().map(MatchResult::group).toList());
    }

    @Test
    void bothLanguagesHaveTheSameTexts() throws IOException {
        Map<String, String> german = texts("messages_de.yml");
        Map<String, String> english = texts("messages_en.yml");
        assertEquals(german.keySet(), english.keySet());
        german.forEach((key, text) -> assertEquals(placeholders(text), placeholders(english.get(key)), key));
        for (Map<String, String> texts : Set.of(german, english)) {
            texts.forEach((key, text) -> {
                assertFalse(DASH.matcher(text).find(), key);
                assertFalse(EMOJI.matcher(text).find(), key);
            });
        }
    }

    @Test
    void everyTextOfTheCodeExistsAndNoneIsLeftOver() throws IOException {
        Set<String> used = new TreeSet<>();
        try (Stream<Path> files = Files.list(SOURCES)) {
            for (Path file : files.toList()) {
                KEY.matcher(Files.readString(file)).results().map(match -> match.group(1)).forEach(used::add);
            }
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
        used.addAll(Set.of("error-server", "error-group", "time.separator"));
        for (String unit : List.of("year", "day", "hour", "minute", "second")) {
            used.addAll(Set.of("time." + unit, "time." + unit + "s", "time.in." + unit, "time.in." + unit + "s"));
        }
        used.remove("yml");

        assertEquals(used, new TreeSet<>(texts("messages_en.yml").keySet()));
        assertTrue(used.contains("kick"));
    }
}

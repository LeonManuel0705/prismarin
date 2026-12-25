// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.maintenance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class MaintenanceMessagesTest {

    private static final Pattern PLACEHOLDER = Pattern.compile("%[a-z_]+%");
    private static final Pattern DASH = Pattern.compile("[\u2012-\u2015]");
    private static final Map<String, Set<String>> USED = Map.ofEntries(
            Map.entry("planned", Set.of("%left%")), Map.entry("active", Set.of()),
            Map.entry("active-left", Set.of("%left%")), Map.entry("reason", Set.of("%reason%")),
            Map.entry("access", Set.of()), Map.entry("time.separator", Set.of()),
            Map.entry("time.year", Set.of("%count%")), Map.entry("time.years", Set.of("%count%")),
            Map.entry("time.day", Set.of("%count%")), Map.entry("time.days", Set.of("%count%")),
            Map.entry("time.hour", Set.of("%count%")), Map.entry("time.hours", Set.of("%count%")),
            Map.entry("time.minute", Set.of("%count%")), Map.entry("time.minutes", Set.of("%count%")),
            Map.entry("time.in.year", Set.of("%count%")), Map.entry("time.in.years", Set.of("%count%")),
            Map.entry("time.in.day", Set.of("%count%")), Map.entry("time.in.days", Set.of("%count%")),
            Map.entry("time.in.hour", Set.of("%count%")), Map.entry("time.in.hours", Set.of("%count%")),
            Map.entry("time.in.minute", Set.of("%count%")), Map.entry("time.in.minutes", Set.of("%count%")));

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

    @Test
    void bothLanguagesHaveEveryTextWithItsPlaceholders() throws IOException {
        for (String file : List.of("messages_en.yml", "messages_de.yml")) {
            Map<String, String> texts = texts(file);
            assertEquals(USED.keySet(), texts.keySet(), file);
            texts.forEach((key, text) -> {
                assertEquals(USED.get(key), Set.copyOf(PLACEHOLDER.matcher(text).results().map(MatchResult::group)
                        .toList()), file + " " + key);
                assertFalse(DASH.matcher(text).find(), file + " " + key);
            });
        }
    }
}

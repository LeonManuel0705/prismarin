// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class CompatMessagesTest {

    private static final Pattern PLACEHOLDER = Pattern.compile("%[a-z_]+%");

    @Test
    void bothLanguagesHaveTheSameCompatibilityTexts() throws IOException {
        Map<String, String> german = compat("messages_de.yml");
        Map<String, String> english = compat("messages_en.yml");

        assertEquals(Set.of("compat-header", "compat-module", "compat-kept", "compat-kept-commands",
                "compat-undetected", "compat-off", "compat-command", "compat-server", "compat-hint", "compat-none"),
                english.keySet());
        assertEquals(english.keySet(), german.keySet());
        assertEquals(Set.of("%command%", "%plugin%"), placeholders(english.get("compat-command")));
        german.forEach((key, text) -> {
            assertEquals(placeholders(english.get(key)), placeholders(text), key);
            for (String line : List.of(text, english.get(key))) {
                assertFalse(line.contains("\u2014"), key);
                assertFalse(line.contains("\u2013"), key);
            }
        });
    }

    private static Map<String, String> compat(String resource) throws IOException {
        return PunishmentMessagesTest.texts(resource, "admin").entrySet().stream()
                .filter(entry -> entry.getKey().startsWith("compat-"))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    private static Set<String> placeholders(String text) {
        return Set.copyOf(PLACEHOLDER.matcher(text).results().map(MatchResult::group).toList());
    }
}

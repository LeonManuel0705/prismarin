// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class DiscordMessagesTest {

    private static final Pattern PLACEHOLDER = Pattern.compile("%[a-z_]+%");

    private static Map<String, String> texts(String resource) throws IOException {
        Map<String, String> texts = new TreeMap<>(PunishmentMessagesTest.texts(resource, "admin"));
        texts.keySet().removeIf(key -> !key.startsWith("discord-"));
        return texts;
    }

    @Test
    void bothLanguagesHaveTheSameDiscordTexts() throws IOException {
        Map<String, String> german = texts("messages_de.yml");
        Map<String, String> english = texts("messages_en.yml");

        assertEquals(Set.of("discord-usage", "discord-unknown", "discord-none", "discord-sending", "discord-sent",
                "discord-unset", "discord-gone", "discord-refused", "discord-failed"), english.keySet());
        assertEquals(english.keySet(), german.keySet());
        german.forEach((key, text) -> {
            assertEquals(placeholders(english.get(key)), placeholders(text), key);
            assertFalse((text + english.get(key)).matches(".*[\u2013\u2014].*"), key);
        });
    }

    private static Set<String> placeholders(String text) {
        return Set.copyOf(PLACEHOLDER.matcher(text).results().map(MatchResult::group).toList());
    }
}

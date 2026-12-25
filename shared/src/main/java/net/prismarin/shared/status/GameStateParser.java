// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.status;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import net.prismarin.api.server.GameState;

public final class GameStateParser {

    public static final String MOTD_PREFIX = "prismarin:";

    public static final Map<GameState, List<String>> DEFAULT_MAPPING = defaults();

    private static final Pattern FORMATTING =
            Pattern.compile("(?i)[§&]x(?:[§&][0-9a-f]){6}|&#[0-9a-f]{6}|[§&][0-9a-fk-or]|<[^<>]*>");

    private GameStateParser() {
        throw new AssertionError();
    }

    public static GameState parse(String text, Map<GameState, List<String>> mapping) {
        if (text == null || text.isBlank()) {
            return GameState.UNKNOWN;
        }
        String plain = FORMATTING.matcher(text).replaceAll("").toLowerCase(Locale.ROOT);
        for (Map.Entry<GameState, List<String>> entry : mapping.entrySet()) {
            for (String word : entry.getValue()) {
                if (!word.isBlank() && containsWord(plain, word.strip().toLowerCase(Locale.ROOT))) {
                    return entry.getKey();
                }
            }
        }
        return GameState.UNKNOWN;
    }

    private static boolean containsWord(String text, String word) {
        for (int at = text.indexOf(word); at >= 0; at = text.indexOf(word, at + 1)) {
            int end = at + word.length();
            boolean startsWord = at == 0 || !Character.isLetter(text.codePointBefore(at));
            boolean endsWord = end == text.length() || !Character.isLetter(text.codePointAt(end));
            if (startsWord && endsWord) {
                return true;
            }
        }
        return false;
    }

    public static Parsed parseMotd(String description) {
        if (description == null) {
            return new Parsed(GameState.UNKNOWN, "");
        }
        String trimmed = description.strip();
        if (trimmed.startsWith(MOTD_PREFIX)) {
            String rest = trimmed.substring(MOTD_PREFIX.length());
            int separator = rest.indexOf(':');
            String name = separator < 0 ? rest : rest.substring(0, separator);
            String text = separator < 0 ? "" : rest.substring(separator + 1);
            try {
                return new Parsed(GameState.valueOf(name.toUpperCase(Locale.ROOT)), text);
            } catch (IllegalArgumentException e) {
                return new Parsed(GameState.UNKNOWN, text);
            }
        }
        return new Parsed(parse(trimmed, DEFAULT_MAPPING), "");
    }

    public static String motd(GameState state, String text) {
        return MOTD_PREFIX + state.name() + ":" + (text == null ? "" : text);
    }

    private static Map<GameState, List<String>> defaults() {
        Map<GameState, List<String>> mapping = new LinkedHashMap<>();
        mapping.put(GameState.RESTARTING, List.of("restarting", "neustart", "resetting"));
        mapping.put(GameState.ENDING, List.of("ending", "ended", "finished", "endphase", "beendet"));
        mapping.put(GameState.STARTING, List.of("starting", "countdown", "startet"));
        mapping.put(GameState.RUNNING, List.of("ingame", "in-game", "in game", "playing", "running", "läuft"));
        mapping.put(GameState.WAITING, List.of("waiting", "wartet", "warten"));
        return Collections.unmodifiableMap(mapping);
    }

    public record Parsed(GameState state, String text) {
    }
}

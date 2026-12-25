// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.status;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import net.prismarin.api.server.GameState;
import org.junit.jupiter.api.Test;

class GameStateParserTest {

    @Test
    void defaultWordsAreRecognised() {
        assertEquals(GameState.WAITING, GameStateParser.parse("Waiting for players", GameStateParser.DEFAULT_MAPPING));
        assertEquals(GameState.RUNNING, GameStateParser.parse("§cIngame", GameStateParser.DEFAULT_MAPPING));
        assertEquals(GameState.STARTING, GameStateParser.parse("Starting in 5", GameStateParser.DEFAULT_MAPPING));
        assertEquals(GameState.RESTARTING, GameStateParser.parse("Restarting", GameStateParser.DEFAULT_MAPPING));
        assertEquals(GameState.UNKNOWN, GameStateParser.parse("A Minecraft Server", GameStateParser.DEFAULT_MAPPING));
    }

    @Test
    void wordsCountOnlyWhole() {
        assertEquals(GameState.UNKNOWN, GameStateParser.parse("PRISMARIN game", GameStateParser.DEFAULT_MAPPING));
        assertEquals(GameState.UNKNOWN, GameStateParser.parse("Welcome to Skyrunning", GameStateParser.DEFAULT_MAPPING));
        assertEquals(GameState.UNKNOWN, GameStateParser.parseMotd("Replaying the best maps").state());
        assertEquals(GameState.RUNNING, GameStateParser.parse("Round 2: running", GameStateParser.DEFAULT_MAPPING));
        assertEquals(GameState.RUNNING, GameStateParser.parse("INGAME_3", GameStateParser.DEFAULT_MAPPING));
    }

    @Test
    void formattingIsIgnored() {
        assertEquals(GameState.WAITING, GameStateParser.parse("<green>Waiting</green>", GameStateParser.DEFAULT_MAPPING));
        assertEquals(GameState.RUNNING, GameStateParser.parse("&aIn&fgame", GameStateParser.DEFAULT_MAPPING));
        assertEquals(GameState.ENDING, GameStateParser.parse("&#FF5555Ending", GameStateParser.DEFAULT_MAPPING));
    }

    @Test
    void customMappingWins() {
        Map<GameState, List<String>> mapping = Map.of(GameState.RUNNING, List.of("kampf"));
        assertEquals(GameState.RUNNING, GameStateParser.parse("KAMPF läuft", mapping));
    }

    @Test
    void prismarinMotdRoundTrips() {
        String motd = GameStateParser.motd(GameState.STARTING, "Map: Castle");
        GameStateParser.Parsed parsed = GameStateParser.parseMotd(motd);
        assertEquals(GameState.STARTING, parsed.state());
        assertEquals("Map: Castle", parsed.text());
    }

    @Test
    void foreignMotdFallsBackToWords() {
        assertEquals(GameState.WAITING, GameStateParser.parseMotd("  Waiting  ").state());
        assertEquals(GameState.UNKNOWN, GameStateParser.parseMotd("Lobby").state());
        assertEquals(GameState.UNKNOWN, GameStateParser.parseMotd(null).state());
        assertEquals(GameState.UNKNOWN, GameStateParser.parseMotd("prismarin:NONSENSE").state());
    }
}

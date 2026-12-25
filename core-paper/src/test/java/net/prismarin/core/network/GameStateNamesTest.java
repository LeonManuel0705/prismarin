// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.network;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import net.prismarin.api.server.GameState;
import net.prismarin.api.server.ServerStatus;
import org.junit.jupiter.api.Test;

class GameStateNamesTest {

    @Test
    void aServerWithoutAGameStateIsOnlineOrFull() {
        assertEquals("network.card.online", GameStateNames.key(status(3, GameState.UNKNOWN)));
        assertEquals("game-state.full", GameStateNames.key(status(20, GameState.UNKNOWN)));
    }

    @Test
    void aRunningRoundStaysVisibleOnAFullServer() {
        assertEquals("game-state.waiting", GameStateNames.key(status(3, GameState.WAITING)));
        assertEquals("game-state.full", GameStateNames.key(status(20, GameState.WAITING)));
        assertEquals("game-state.running", GameStateNames.key(status(20, GameState.RUNNING)));
    }

    private static ServerStatus status(int players, GameState state) {
        return new ServerStatus("bw-1", true, players, 20, 5L, "Paper", true, 20D, 1D, 100L, 1_000L, 60L,
                Instant.EPOCH, state, "");
    }
}

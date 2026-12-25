// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.npc;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import net.prismarin.api.server.GameState;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerStatus;
import org.junit.jupiter.api.Test;

class NpcGroupStatsTest {

    private static final List<NetworkServer> BEDWARS = List.of(server("bw-1"), server("bw-2"), server("bw-3"));

    @Test
    void countsPlayersAndFreeServersOfOnlineServers() {
        NpcGroupStats stats = NpcGroupStats.of(BEDWARS, statuses(Map.of(
                "bw-1", status("bw-1", 8, 8, GameState.RUNNING),
                "bw-2", status("bw-2", 3, 8, GameState.WAITING),
                "bw-3", ServerStatus.offline("bw-3", Instant.EPOCH))));

        assertEquals(new NpcGroupStats(11, 1, 2, "game-state.waiting"), stats);
    }

    @Test
    void theStateIsTheOneOfTheServerAClickWouldPick() {
        NpcGroupStats starting = NpcGroupStats.of(BEDWARS, statuses(Map.of(
                "bw-1", status("bw-1", 2, 8, GameState.WAITING),
                "bw-2", status("bw-2", 6, 8, GameState.STARTING))));
        NpcGroupStats running = NpcGroupStats.of(BEDWARS, statuses(Map.of(
                "bw-1", status("bw-1", 8, 8, GameState.RUNNING),
                "bw-2", status("bw-2", 7, 8, GameState.ENDING))));
        NpcGroupStats full = NpcGroupStats.of(BEDWARS, statuses(Map.of(
                "bw-1", status("bw-1", 8, 8, GameState.WAITING))));
        NpcGroupStats open = NpcGroupStats.of(List.of(server("survival")), statuses(Map.of(
                "survival", status("survival", 40, 100, GameState.UNKNOWN))));

        assertEquals("game-state.starting", starting.stateKey());
        assertEquals("game-state.running", running.stateKey());
        assertEquals(0, running.joinable());
        assertEquals(NpcGroupStats.FULL, full.stateKey());
        assertEquals(NpcGroupStats.OPEN, open.stateKey());
        assertEquals(40, open.online());
    }

    @Test
    void aGroupWithoutOnlineServersIsOffline() {
        assertEquals(NpcGroupStats.NONE, NpcGroupStats.of(BEDWARS, statuses(Map.of())));
        assertEquals(NpcGroupStats.NONE, NpcGroupStats.of(List.of(), statuses(Map.of())));
        assertEquals(NpcGroupStats.OFFLINE, NpcGroupStats.NONE.stateKey());
    }

    private static Function<String, Optional<ServerStatus>> statuses(Map<String, ServerStatus> known) {
        return name -> Optional.ofNullable(known.get(name));
    }

    private static NetworkServer server(String name) {
        return new NetworkServer(name, name, "127.0.0.1", 25565, "bedwars", Map.of());
    }

    private static ServerStatus status(String name, int players, int max, GameState state) {
        return new ServerStatus(name, true, players, max, 5L, "1.21.11", true, 20.0d, 5.0d, 512L, 2048L, 60L,
                Instant.EPOCH, state, "");
    }
}

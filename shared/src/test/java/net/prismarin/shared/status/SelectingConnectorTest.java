// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.status;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.prismarin.api.server.GameState;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.api.server.ServerStatus;
import net.prismarin.api.server.ServerStatusService;
import org.junit.jupiter.api.Test;

class SelectingConnectorTest {

    private static final NetworkServer FIRST = server("bw-1");
    private static final NetworkServer SECOND = server("bw-2");

    private final UUID player = UUID.randomUUID();
    private final Set<String> closed = new HashSet<>();
    private final Set<String> running = new HashSet<>();
    private final Set<String> offline = new HashSet<>();
    private final Set<String> forbidden = new HashSet<>();
    private final List<String> sent = new ArrayList<>();
    private final SelectingConnector connector = new SelectingConnector(directory(), statuses(), (uuid, server) -> {
        sent.add(server);
        return CompletableFuture.completedFuture(true);
    }, server -> closed.contains(server.name()),
            (uuid, server) -> uuid.equals(player) && !forbidden.contains(server.name()));

    private static NetworkServer server(String name) {
        return new NetworkServer(name, name, "localhost", 25_566, "bedwars", Map.of());
    }

    private static ServerDirectory directory() {
        return new ServerDirectory() {
            @Override
            public List<NetworkServer> servers() {
                return List.of(FIRST, SECOND);
            }

            @Override
            public Optional<NetworkServer> byName(String name) {
                return servers().stream().filter(server -> server.name().equals(name)).findFirst();
            }
        };
    }

    private ServerStatusService statuses() {
        ServerStatusService statuses = mock(ServerStatusService.class);
        when(statuses.status(anyString())).thenAnswer(call -> {
            String name = call.getArgument(0);
            return Optional.of(offline.contains(name) ? ServerStatus.offline(name, Instant.EPOCH)
                    : new ServerStatus(name, true, 0, 100, 1L, "", true, 20D, 1D, 0L, 0L, 0L, Instant.EPOCH,
                    running.contains(name) ? GameState.RUNNING : GameState.WAITING, ""));
        });
        return statuses;
    }

    @Test
    void aClosedServerIsNeverPickedWhileAnotherOneIsOpen() {
        closed.add("bw-1");

        assertEquals(Optional.of(SECOND), connector.pick("bedwars"));
        assertEquals(Optional.of(SECOND), connector.connectToGroup(player, "bedwars").join());
        running.add("bw-2");
        assertEquals(Optional.empty(), connector.connectToGroup(player, "bedwars").join());
        assertEquals(List.of("bw-2"), sent);
    }

    @Test
    void ofAGroupThatIsClosedCompletelyThePlayerGetsTheServerHeMayJoin() {
        closed.addAll(List.of("bw-1", "bw-2"));
        forbidden.add("bw-1");
        offline.add("bw-2");

        assertEquals(Optional.of(SECOND), connector.connectToGroup(player, "bedwars").join());
        forbidden.add("bw-2");
        assertEquals(Optional.of(FIRST), connector.connectToGroup(player, "bedwars").join());
    }

    @Test
    void aGroupThatIsClosedCompletelyStillSendsToTheProxyWhichDecides() {
        closed.addAll(List.of("bw-1", "bw-2"));
        running.addAll(List.of("bw-1", "bw-2"));
        offline.add("bw-1");

        assertEquals(Optional.empty(), connector.pick("bedwars"));
        assertEquals(Optional.of(SECOND), connector.connectToGroup(player, "bedwars").join());
        assertEquals(Optional.empty(), connector.connectToGroup(player, "mars").join());
    }
}

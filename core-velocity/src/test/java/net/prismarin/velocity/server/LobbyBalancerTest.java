// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Answers.RETURNS_DEEP_STUBS;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.event.EventManager;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.proxy.server.ServerInfo;
import com.velocitypowered.api.scheduler.Scheduler;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.api.server.ServerGroup;
import net.prismarin.velocity.config.ProxyConfigStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LobbyBalancerTest {

    @TempDir
    Path directory;

    private final ProxyServer proxy = mock(ProxyServer.class);
    private final Map<String, RegisteredServer> registered = new HashMap<>();
    private ProxyConfigStore configStore;

    @BeforeEach
    void setUp() {
        configStore = new ProxyConfigStore(directory.resolve("proxy.yml"));
        when(proxy.getEventManager()).thenReturn(mock(EventManager.class));
        when(proxy.getScheduler()).thenReturn(mock(Scheduler.class, RETURNS_DEEP_STUBS));
        when(proxy.getServer(anyString())).thenAnswer(invocation ->
                Optional.ofNullable(registered.get(invocation.getArgument(0, String.class))));
    }

    private void register(String name, int players) {
        RegisteredServer server = mock(RegisteredServer.class);
        when(server.getServerInfo()).thenReturn(new ServerInfo(name, InetSocketAddress.createUnresolved("x", 1)));
        when(server.getPlayersConnected()).thenReturn(Collections.nCopies(players, mock(Player.class)));
        registered.put(name, server);
    }

    private static NetworkServer lobby(String name, Map<String, String> properties) {
        return new NetworkServer(name, name, "x", 1, NetworkServer.GROUP_LOBBY, properties);
    }

    private static ServerDirectory directoryOf(List<NetworkServer> servers, Map<String, String> groupProperties) {
        return new ServerDirectory() {
            @Override
            public List<NetworkServer> servers() {
                return servers;
            }

            @Override
            public Optional<NetworkServer> byName(String name) {
                return servers.stream().filter(server -> server.name().equalsIgnoreCase(name)).findFirst();
            }

            @Override
            public List<ServerGroup> groups() {
                return List.of(new ServerGroup(NetworkServer.GROUP_LOBBY, "Lobby", groupProperties));
            }
        };
    }

    private static Player player(String... permissions) {
        Player player = mock(Player.class);
        Set<String> granted = Set.of(permissions);
        when(player.hasPermission(anyString())).thenAnswer(invocation ->
                granted.contains(invocation.getArgument(0, String.class)));
        return player;
    }

    private String picked(LobbyBalancer balancer, Player player, String exclude) {
        return balancer.pick(player, exclude).map(server -> server.getServerInfo().getName()).orElse("none");
    }

    @Test
    void sendsPlayersToTheEmptiestLobby() {
        register("lobby-1", 5);
        register("lobby-2", 2);
        LobbyBalancer balancer = new LobbyBalancer(proxy,
                directoryOf(List.of(lobby("lobby-1", Map.of()), lobby("lobby-2", Map.of())), Map.of()),
                configStore, true);
        assertEquals("lobby-2", picked(balancer, player(), null));
        assertEquals("lobby-1", picked(balancer, player(), "lobby-2"));
    }

    @Test
    void premiumLobbiesNeedThePermissionAndAnOptIn() {
        register("lobby-1", 9);
        register("vip", 0);
        List<NetworkServer> servers = List.of(lobby("lobby-1", Map.of()), lobby("vip", Map.of("permission", "rank.vip")));
        LobbyBalancer strict = new LobbyBalancer(proxy, directoryOf(servers, Map.of()), configStore, true);
        assertEquals("lobby-1", picked(strict, player("rank.vip"), null));
        LobbyBalancer optIn = new LobbyBalancer(proxy, directoryOf(servers, Map.of("premium-auto-join", "true")),
                configStore, true);
        assertEquals("vip", picked(optIn, player("rank.vip"), null));
        assertEquals("lobby-1", picked(optIn, player(), null));
    }

    @Test
    void fillFirstComesFromTheGroupProperties() {
        register("lobby-1", 10);
        register("lobby-2", 3);
        List<NetworkServer> servers = List.of(lobby("lobby-1", Map.of("soft-max-players", "20")),
                lobby("lobby-2", Map.of("soft-max-players", "20")));
        LobbyBalancer balancer = new LobbyBalancer(proxy, directoryOf(servers, Map.of("distribution", "fill-first")),
                configStore, true);
        assertEquals("lobby-1", picked(balancer, player(), null));
    }

    @Test
    void fallsBackToTheConfiguredLobbyServer() {
        register("lobby", 50);
        LobbyBalancer empty = new LobbyBalancer(proxy, directoryOf(List.of(), Map.of()), configStore, true);
        assertEquals("lobby", picked(empty, player(), null));
        assertEquals("none", picked(empty, player(), "lobby"));
        register("lobby-2", 0);
        LobbyBalancer disabled = new LobbyBalancer(proxy, directoryOf(List.of(lobby("lobby-2", Map.of())), Map.of()),
                configStore, false);
        assertEquals("lobby", picked(disabled, player(), null));
    }

    @Test
    void afterRefusalsOnlyTheOtherLobbiesAreLeft() {
        for (String name : List.of("lobby", "lobby-2", "lobby-3")) {
            register(name, 0);
        }
        ServerDirectory lobbies = directoryOf(List.of(lobby("lobby", Map.of()), lobby("lobby-2", Map.of()),
                lobby("lobby-3", Map.of())), Map.of());
        LobbyBalancer balancer = new LobbyBalancer(proxy, lobbies, configStore, true);
        Set<String> refused = new HashSet<>();
        for (String next : List.of("lobby", "lobby-2", "lobby-3", "none")) {
            assertEquals(next, balancer.pickAfter(player(), refused).map(server -> server.getServerInfo().getName())
                    .orElse("none"));
            refused.add(next);
        }

        LobbyBalancer disabled = new LobbyBalancer(proxy, lobbies, configStore, false);
        assertEquals(Optional.of(registered.get("lobby")), disabled.pickAfter(player(), Set.of("lobby-2")));
        assertEquals(Optional.empty(), disabled.pickAfter(player(), Set.of("lobby", "lobby-2")));
    }

    @Test
    void aClosedLobbyIsPassedOverAlsoWithoutBalancing() {
        register("lobby", 0);
        register("lobby-2", 5);
        register("lobby-3", 9);
        ServerDirectory lobbies = directoryOf(List.of(lobby("lobby", Map.of()), lobby("lobby-2", Map.of()),
                lobby("lobby-3", Map.of())), Map.of());
        Player builder = player("build");
        for (boolean balancing : List.of(true, false)) {
            LobbyBalancer balancer = new LobbyBalancer(proxy, lobbies, configStore, balancing);
            Set<String> closed = new HashSet<>(Set.of("lobby"));
            balancer.avoid(closed::contains, (player, server) -> player != builder && closed.contains(server));

            assertEquals("lobby-2", picked(balancer, player(), null));
            assertEquals("lobby-3", picked(balancer, player(), "lobby-2"));
            assertEquals("none", balancer.pickExcept(player(), Set.of("lobby-2", "lobby-3"))
                    .map(server -> server.getServerInfo().getName()).orElse("none"));
            assertEquals("lobby-2", picked(balancer, builder, null));
            assertEquals("lobby", balancer.pickExcept(builder, Set.of("lobby-2", "lobby-3")).orElseThrow()
                    .getServerInfo().getName());
            assertEquals(Optional.empty(), balancer.closedLobby(builder));

            closed.addAll(Set.of("lobby-2", "lobby-3"));

            Player guest = player();
            assertEquals("none", picked(balancer, guest, null));
            assertEquals("lobby", picked(balancer, builder, null));
            assertEquals(Optional.of("lobby"), balancer.closedLobby(guest));
        }
    }

    @Test
    void knowsWhichServersAreLobbies() {
        LobbyBalancer balancer = new LobbyBalancer(proxy, directoryOf(List.of(lobby("lobby-2", Map.of()),
                new NetworkServer("bedwars", "bedwars", "x", 1, "bedwars", Map.of())), Map.of()), configStore, true);
        assertTrue(balancer.isLobby("lobby"));
        assertTrue(balancer.isLobby("LOBBY-2"));
        assertFalse(balancer.isLobby("bedwars"));
    }
}

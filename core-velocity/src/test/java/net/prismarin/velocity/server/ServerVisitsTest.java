// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.gson.JsonParser;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.proxy.server.ServerInfo;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.prismarin.velocity.admin.ModerationChannel;
import net.prismarin.velocity.admin.VanishRegistry;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ServerVisitsTest {

    private final UUID uuid = UUID.randomUUID();
    private final RegisteredServer lobby = server("lobby");
    private final RegisteredServer game = server("game");
    private final Map<UUID, Player> online = new HashMap<>();
    private final ServerVisits visits = new ServerVisits(id -> Optional.ofNullable(online.get(id)));
    private final ModerationChannel channel = new ModerationChannel(new VanishRegistry(),
            new PlayerLocaleRegistry(), visits);
    private final Map<Player, AtomicReference<Optional<ServerConnection>>> connections = new IdentityHashMap<>();

    @Test
    void theFirstServerOfASessionIsAFreshLoginAndASwitchNamesTheOldServer() {
        Player player = player();

        assertEquals("", arrive(player, null, lobby));
        assertEquals("lobby", arrive(player, lobby, game));
    }

    @Test
    void aPlayerBroughtBackToALobbyWithoutAnOldServerComesFromHisLastServer() {
        Player player = player();
        arrive(player, null, lobby);
        arrive(player, lobby, game);

        assertEquals("game", arrive(player, null, lobby));
        assertEquals("lobby", arrive(player, null, game));
    }

    @Test
    void aNewLoginAfterADisconnectStartsFresh() {
        Player first = player();
        arrive(first, null, lobby);
        arrive(first, lobby, game);
        visits.onDisconnect(new DisconnectEvent(first, DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN));

        assertEquals("", arrive(player(), null, lobby));
    }

    @Test
    void aLateDisconnectOfTheOldSessionDoesNotForgetTheNewOne() {
        Player first = player();
        arrive(first, null, game);
        Player second = player();

        assertEquals("", arrive(second, null, lobby));
        visits.onDisconnect(new DisconnectEvent(first, DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN));
        assertEquals("lobby", arrive(second, null, game));
    }

    @Test
    void anArrivalHandledAfterTheDisconnectOfItsSessionIsNotKept() {
        Player player = player();
        arrive(player, null, lobby);
        visits.onDisconnect(new DisconnectEvent(player, DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN));
        online.remove(uuid);

        assertEquals("lobby", arrive(player, lobby, game));
        assertEquals("", visits.from(new ServerPostConnectEvent(player, null)));
    }

    @Test
    void withoutTheTrackerTheArrivalNamesTheOldServerVelocityKnows() {
        ServerVisits idle = new ServerVisits(id -> Optional.empty());
        Player player = player();
        connection(player, game);

        assertEquals("lobby", idle.from(new ServerPostConnectEvent(player, lobby)));
        assertEquals("", idle.from(new ServerPostConnectEvent(player, null)));
    }

    private String arrive(Player player, RegisteredServer previous, RegisteredServer next) {
        ServerConnection connection = connection(player, next);
        ServerPostConnectEvent event = new ServerPostConnectEvent(player, previous);
        visits.onPostConnect(event);
        channel.onServerPostConnect(event);
        ArgumentCaptor<byte[]> sent = ArgumentCaptor.forClass(byte[].class);
        verify(connection).sendPluginMessage(eq(ModerationChannel.ID), sent.capture());
        String from = JsonParser.parseString(new String(sent.getValue(), StandardCharsets.UTF_8)).getAsJsonObject()
                .get("from").getAsString();
        assertEquals(from, visits.from(event));
        return from;
    }

    private Player player() {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(uuid);
        AtomicReference<Optional<ServerConnection>> current = new AtomicReference<>(Optional.empty());
        when(player.getCurrentServer()).thenAnswer(invocation -> current.get());
        when(player.getUsername()).thenReturn("Steve");
        connections.put(player, current);
        online.put(uuid, player);
        return player;
    }

    private ServerConnection connection(Player player, RegisteredServer server) {
        ServerInfo info = server.getServerInfo();
        ServerConnection connection = mock(ServerConnection.class);
        when(connection.getServerInfo()).thenReturn(info);
        when(connection.getServer()).thenReturn(server);
        when(connection.getPlayer()).thenReturn(player);
        connections.get(player).set(Optional.of(connection));
        return connection;
    }

    private static RegisteredServer server(String name) {
        RegisteredServer server = mock(RegisteredServer.class);
        when(server.getServerInfo()).thenReturn(new ServerInfo(name, InetSocketAddress.createUnresolved(name, 25565)));
        return server;
    }
}

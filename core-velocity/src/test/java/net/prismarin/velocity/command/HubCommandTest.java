// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.command;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.proxy.ConnectionRequestBuilder;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.proxy.server.ServerInfo;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.velocity.config.ProxyConfigStore;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import net.prismarin.velocity.locale.ProxyMessages;
import net.prismarin.velocity.server.LobbyBalancer;
import net.prismarin.velocity.server.LobbyRescue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.helpers.NOPLogger;

class HubCommandTest {

    @TempDir
    Path directory;

    private final Player player = mock(Player.class);
    private final RegisteredServer other = server("lobby-2");
    private final ServerConnection onOther = connection("lobby-2");
    private RegisteredServer hub;
    private LobbyBalancer lobbies;
    private final ProxyMessages messages = new ProxyMessages(new Keys(), Locale.ENGLISH, new PlayerLocaleRegistry());
    private final AtomicReference<Optional<ServerConnection>> connected = new AtomicReference<>();
    private final SimpleCommand.Invocation invocation = mock(SimpleCommand.Invocation.class);

    @BeforeEach
    void setUp() {
        connected.set(Optional.of(connection("game")));
        when(player.getCurrentServer()).thenAnswer(ignored -> connected.get());
        when(player.isActive()).thenReturn(true);
        when(player.getUsername()).thenReturn("Steve");
        when(invocation.source()).thenReturn(player);
        ProxyConfigStore config = new ProxyConfigStore(directory.resolve("proxy.yml"));
        String fallback = config.config().lobbyServer();
        hub = server(fallback);
        Map<String, RegisteredServer> servers = Map.of(fallback, hub, "lobby-2", other);
        ProxyServer proxy = mock(ProxyServer.class);
        when(proxy.getServer(anyString())).thenAnswer(call ->
                Optional.ofNullable(servers.get(call.getArgument(0, String.class))));
        lobbies = new LobbyBalancer(proxy, mock(ServerDirectory.class), config, false);
        ConnectionRequestBuilder.Result landed = result(ConnectionRequestBuilder.Status.SUCCESS);
        ConnectionRequestBuilder toOther = mock(ConnectionRequestBuilder.class);
        when(toOther.connect()).thenAnswer(ignored -> {
            connected.set(Optional.of(onOther));
            return CompletableFuture.completedFuture(landed);
        });
        when(player.createConnectionRequest(other)).thenReturn(toOther);
    }

    @Test
    void aHubThatTurnsAStrandedPlayerAwayLeavesHimToTheRescueWithoutCallingTheLobbyUnreachable() {
        refusedByHub(true);

        command((who, refusedBy) -> Optional.of(other)).execute(invocation);

        verify(player).createConnectionRequest(other);
        verify(player, never()).sendMessage(Component.text("hub.unreachable"));
        verify(player, never()).disconnect(any());
    }

    @Test
    void aHubThatTurnsAwayAPlayerStillOnHisServerIsUnreachable() {
        refusedByHub(false);

        command((who, refusedBy) -> Optional.of(other)).execute(invocation);

        verify(player, never()).createConnectionRequest(other);
        verify(player).sendMessage(Component.text("hub.unreachable"));
    }

    @Test
    void aBrokenRescueIsLoggedAndTheLobbyIsUnreachable() {
        refusedByHub(true);

        command((who, refusedBy) -> {
            throw new IllegalStateException("the balancer broke");
        }).execute(invocation);

        verify(player).sendMessage(Component.text("hub.unreachable"));
    }

    @Test
    void aLobbyUnderMaintenanceIsNamedInsteadOfCalledUnreachable() {
        lobbies.avoid(server -> true, (who, server) -> true);

        new HubCommand(lobbies, messages, new LobbyRescue((who, refusedBy) -> Optional.empty(), messages),
                NOPLogger.NOP_LOGGER, who -> Optional.of(Component.text("maintenance"))).execute(invocation);

        verify(player).sendMessage(Component.text("maintenance"));
        verify(player, never()).createConnectionRequest(any());
    }

    private HubCommand command(BiFunction<Player, String, Optional<RegisteredServer>> rescueLobbies) {
        return new HubCommand(lobbies, messages, new LobbyRescue(rescueLobbies, messages), NOPLogger.NOP_LOGGER);
    }

    private void refusedByHub(boolean oldServerClosed) {
        ConnectionRequestBuilder.Result refused = result(ConnectionRequestBuilder.Status.SERVER_DISCONNECTED);
        ConnectionRequestBuilder toHub = mock(ConnectionRequestBuilder.class);
        when(toHub.connect()).thenAnswer(ignored -> {
            if (oldServerClosed) {
                connected.set(Optional.empty());
            }
            return CompletableFuture.completedFuture(refused);
        });
        when(player.createConnectionRequest(hub)).thenReturn(toHub);
    }

    private static ServerConnection connection(String name) {
        ServerConnection connection = mock(ServerConnection.class);
        when(connection.getServerInfo()).thenReturn(new ServerInfo(name, InetSocketAddress.createUnresolved(name, 1)));
        return connection;
    }

    private static RegisteredServer server(String name) {
        RegisteredServer server = mock(RegisteredServer.class);
        when(server.getServerInfo()).thenReturn(new ServerInfo(name, InetSocketAddress.createUnresolved(name, 1)));
        return server;
    }

    private static ConnectionRequestBuilder.Result result(ConnectionRequestBuilder.Status status) {
        ConnectionRequestBuilder.Result result = mock(ConnectionRequestBuilder.Result.class);
        when(result.getStatus()).thenReturn(status);
        when(result.isSuccessful()).thenReturn(status == ConnectionRequestBuilder.Status.SUCCESS);
        return result;
    }

    private static final class Keys implements LocaleService {

        @Override
        public Component render(String key, Locale locale, TagResolver... resolvers) {
            return Component.text(key);
        }

        @Override
        public String raw(String key, Locale locale) {
            return key;
        }

        @Override
        public Component format(String text, TagResolver... resolvers) {
            return Component.text(text);
        }
    }
}

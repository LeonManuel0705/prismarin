// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.server;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.proxy.ConnectionRequestBuilder;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import net.prismarin.velocity.locale.ProxyMessages;
import org.junit.jupiter.api.Test;

class LobbyRescueTest {

    private final Player player = mock(Player.class);
    private final RegisteredServer lobby = mock(RegisteredServer.class);
    private final ConnectionRequestBuilder request = mock(ConnectionRequestBuilder.class);
    private final LobbyRescue rescue = new LobbyRescue((who, refusedBy) -> Optional.of(lobby),
            new ProxyMessages(new Keys(), Locale.ENGLISH, new PlayerLocaleRegistry()));

    @Test
    void onlyARefusalOrAnErrorCountsAsRefused() {
        assertTrue(LobbyRescue.refused(result(ConnectionRequestBuilder.Status.SERVER_DISCONNECTED), null));
        assertTrue(LobbyRescue.refused(null, new IllegalStateException("closed")));
        assertFalse(LobbyRescue.refused(result(ConnectionRequestBuilder.Status.SUCCESS), null));
        assertFalse(LobbyRescue.refused(result(ConnectionRequestBuilder.Status.CONNECTION_IN_PROGRESS), null));
        assertFalse(LobbyRescue.refused(result(ConnectionRequestBuilder.Status.CONNECTION_CANCELLED), null));
    }

    @Test
    void aPlayerWithAServerOrWithoutAConnectionIsLeftAlone() {
        ConnectionRequestBuilder.Result refused = result(ConnectionRequestBuilder.Status.SERVER_DISCONNECTED);
        when(player.isActive()).thenReturn(false);
        assertFalse(rescue.after(player, "game", refused, null));
        when(player.isActive()).thenReturn(true);
        when(player.getCurrentServer()).thenReturn(Optional.of(mock(ServerConnection.class)));
        assertFalse(rescue.after(player, "game", refused, null));
        verify(player, never()).createConnectionRequest(any());
        verify(player, never()).disconnect(any());
    }

    @Test
    void aLobbyThatRefusesTooEndsTheConnectionWithAReason() {
        ConnectionRequestBuilder.Result refused = result(ConnectionRequestBuilder.Status.SERVER_DISCONNECTED);
        stranded(refused);

        assertTrue(rescue.after(player, "game", refused, null));

        verify(request).connect();
        verify(player).disconnect(Component.text(LobbyRescue.NO_LOBBY));
    }

    @Test
    void aPlayerAnotherConnectionIsMovingIsNotDisconnected() {
        ConnectionRequestBuilder.Result refused = result(ConnectionRequestBuilder.Status.SERVER_DISCONNECTED);
        stranded(result(ConnectionRequestBuilder.Status.CONNECTION_IN_PROGRESS));

        assertTrue(rescue.after(player, "game", refused, null));

        verify(player, never()).disconnect(any());
    }

    @Test
    void withoutAnOpenLobbyTheMaintenanceTextReplacesTheUsualOne() {
        ConnectionRequestBuilder.Result refused = result(ConnectionRequestBuilder.Status.SERVER_DISCONNECTED);
        stranded(refused);
        LobbyRescue closed = new LobbyRescue((who, refusedBy) -> Optional.empty(),
                new ProxyMessages(new Keys(), Locale.ENGLISH, new PlayerLocaleRegistry()),
                who -> Optional.of(Component.text("maintenance")));

        assertTrue(closed.after(player, "game", refused, null));

        verify(player).disconnect(Component.text("maintenance"));
    }

    private void stranded(ConnectionRequestBuilder.Result lobbyAnswer) {
        when(player.isActive()).thenReturn(true);
        when(player.getCurrentServer()).thenReturn(Optional.empty());
        when(request.connect()).thenReturn(CompletableFuture.completedFuture(lobbyAnswer));
        when(player.createConnectionRequest(lobby)).thenReturn(request);
    }

    private static ConnectionRequestBuilder.Result result(ConnectionRequestBuilder.Status status) {
        ConnectionRequestBuilder.Result result = mock(ConnectionRequestBuilder.Result.class);
        when(result.getStatus()).thenReturn(status);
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

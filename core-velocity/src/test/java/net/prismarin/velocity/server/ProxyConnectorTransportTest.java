// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.proxy.ConnectionRequestBuilder;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.proxy.server.ServerInfo;
import java.net.InetSocketAddress;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import net.prismarin.velocity.locale.ProxyMessages;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.helpers.NOPLogger;

class ProxyConnectorTransportTest {

    private final UUID uuid = UUID.randomUUID();
    private final ProxyServer proxy = mock(ProxyServer.class);
    private final Player player = mock(Player.class);
    private final ConnectionRequestBuilder request = mock(ConnectionRequestBuilder.class);
    private final ProxyMessages messages = new ProxyMessages(new Keys(), Locale.ENGLISH, new PlayerLocaleRegistry());
    private final LobbyRescue broken = new LobbyRescue((who, refusedBy) -> {
        throw new IllegalStateException("the balancer broke");
    }, messages);

    @BeforeEach
    void setUp() {
        RegisteredServer game = mock(RegisteredServer.class);
        when(game.getServerInfo()).thenReturn(new ServerInfo("game", InetSocketAddress.createUnresolved("game", 1)));
        when(proxy.getPlayer(uuid)).thenReturn(Optional.of(player));
        when(proxy.getServer("game")).thenReturn(Optional.of(game));
        when(player.createConnectionRequest(game)).thenReturn(request);
        when(player.isActive()).thenReturn(true);
        when(player.getCurrentServer()).thenReturn(Optional.empty());
    }

    @Test
    void aRescueThatFailsStillAnswersThatTheConnectFailed() {
        answer(ConnectionRequestBuilder.Status.SERVER_DISCONNECTED);

        CompletableFuture<Boolean> connected = new ProxyConnectorTransport(proxy, broken, NOPLogger.NOP_LOGGER)
                .connect(uuid, "game");

        assertEquals(false, connected.join());
        verify(player, never()).disconnect(any());
    }

    @Test
    void aConnectThatWorkedNeedsNoRescue() {
        answer(ConnectionRequestBuilder.Status.SUCCESS);

        assertEquals(true, new ProxyConnectorTransport(proxy, broken, NOPLogger.NOP_LOGGER).connect(uuid, "game")
                .join());
    }

    private void answer(ConnectionRequestBuilder.Status status) {
        ConnectionRequestBuilder.Result result = mock(ConnectionRequestBuilder.Result.class);
        when(result.getStatus()).thenReturn(status);
        when(result.isSuccessful()).thenReturn(status == ConnectionRequestBuilder.Status.SUCCESS);
        when(request.connect()).thenReturn(CompletableFuture.completedFuture(result));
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

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.listener;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.event.player.KickedFromServerEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.proxy.server.ServerInfo;
import java.net.InetSocketAddress;
import java.util.Locale;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import net.prismarin.velocity.locale.ProxyMessages;
import org.junit.jupiter.api.Test;

class LobbyRedirectListenerTest {

    private final Player player = mock(Player.class);
    private final RegisteredServer game = server("game");
    private final RegisteredServer lobby = server("lobby");
    private final LobbyRedirectListener listener = new LobbyRedirectListener(
            (who, kickedFrom) -> "game".equals(kickedFrom) ? Optional.of(lobby) : Optional.empty(),
            new ProxyMessages(new Keys(), Locale.ENGLISH, new PlayerLocaleRegistry()));

    @Test
    void aRefusalWhileTheOldServerIsStillThereKeepsVelocitysNotice() {
        when(player.getCurrentServer()).thenReturn(Optional.of(mock(ServerConnection.class)));
        KickedFromServerEvent.Notify notice = KickedFromServerEvent.Notify.create(Component.text("full"));
        KickedFromServerEvent event = new KickedFromServerEvent(player, game, Component.text("full"), true, notice);

        listener.onKickedFromServer(event);

        assertSame(notice, event.getResult());
    }

    @Test
    void aKickWhileConnectingWhoseOldServerClosedBeforeTheListenerRanSendsThePlayerToALobby() {
        when(player.getCurrentServer()).thenReturn(Optional.empty());
        KickedFromServerEvent event = new KickedFromServerEvent(player, game, Component.text("full"), true,
                KickedFromServerEvent.Notify.create(Component.text("full")));

        listener.onKickedFromServer(event);

        assertSame(lobby, assertInstanceOf(KickedFromServerEvent.RedirectPlayer.class, event.getResult()).getServer());
    }

    @Test
    void aKickFromTheCurrentServerSendsThePlayerToALobby() {
        when(player.getCurrentServer()).thenReturn(Optional.empty());
        KickedFromServerEvent event = new KickedFromServerEvent(player, game, null, false,
                KickedFromServerEvent.DisconnectPlayer.create(Component.text("bye")));

        listener.onKickedFromServer(event);

        assertSame(lobby, assertInstanceOf(KickedFromServerEvent.RedirectPlayer.class, event.getResult()).getServer());
    }

    @Test
    void aKickWhileEveryLobbyIsUnderMaintenanceSaysSo() {
        when(player.getCurrentServer()).thenReturn(Optional.empty());
        KickedFromServerEvent event = new KickedFromServerEvent(player, game, Component.text("bye"), false,
                KickedFromServerEvent.DisconnectPlayer.create(Component.text("bye")));

        underMaintenance("other").onKickedFromServer(event);

        assertEquals(Component.text("maintenance: ").append(Component.text("bye")),
                assertInstanceOf(KickedFromServerEvent.DisconnectPlayer.class, event.getResult())
                        .getReasonComponent());
    }

    @Test
    void aRedirectOfVelocityStaysWhenThePlayerMayJoinThatServer() {
        when(player.getCurrentServer()).thenReturn(Optional.empty());
        KickedFromServerEvent.ServerKickResult redirect = KickedFromServerEvent.RedirectPlayer.create(server("event"));
        KickedFromServerEvent open = new KickedFromServerEvent(player, game, null, false, redirect);
        KickedFromServerEvent closed = new KickedFromServerEvent(player, game, null, false,
                KickedFromServerEvent.RedirectPlayer.create(server("event")));

        underMaintenance("event").onKickedFromServer(open);
        underMaintenance("other").onKickedFromServer(closed);

        assertSame(redirect, open.getResult());
        assertEquals(Component.text("maintenance: "), assertInstanceOf(KickedFromServerEvent.DisconnectPlayer.class,
                closed.getResult()).getReasonComponent());
    }

    private static LobbyRedirectListener underMaintenance(String open) {
        return new LobbyRedirectListener((who, kickedFrom) -> Optional.empty(),
                new ProxyMessages(new Keys(), Locale.ENGLISH, new PlayerLocaleRegistry()),
                (who, server) -> server.equals(open),
                (who, reason) -> Optional.of(reason == null ? Component.text("maintenance: ")
                        : Component.text("maintenance: ").append(reason)));
    }

    private static RegisteredServer server(String name) {
        RegisteredServer server = mock(RegisteredServer.class);
        when(server.getServerInfo()).thenReturn(new ServerInfo(name, InetSocketAddress.createUnresolved(name, 25565)));
        return server;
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

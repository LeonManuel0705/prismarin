// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.joinme;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.server.ServerInfo;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.joinme.JoinMe;
import net.prismarin.api.joinme.JoinMeExpiredEvent;
import net.prismarin.api.joinme.JoinMeRequest;
import net.prismarin.api.joinme.JoinMeResult;
import net.prismarin.api.joinme.JoinMeSpot;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.player.PlayerService;
import net.prismarin.api.queue.QueueTarget;
import net.prismarin.api.server.GameState;
import net.prismarin.api.server.NetworkConnector;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.api.skin.SkinFaces;
import net.prismarin.shared.event.SimpleEventBus;
import net.prismarin.shared.joinme.JoinMeDraft;
import net.prismarin.shared.joinme.JoinMeLook;
import net.prismarin.shared.messaging.LocalMessageBus;
import net.prismarin.shared.skin.DefaultFaces;
import net.prismarin.shared.status.NetworkStatusService;
import net.prismarin.velocity.admin.AdminContext;
import net.prismarin.velocity.admin.ModerationChannel;
import net.prismarin.velocity.admin.VanishRegistry;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import net.prismarin.velocity.locale.ProxyMessages;
import net.prismarin.velocity.server.TravelGate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.helpers.NOPLogger;

class ProxyJoinMeCreatorTest {

    private static final UUID CREATOR = UUID.fromString("00000000-0000-0000-0000-00000000000c");

    private final ProxyServer proxy = mock(ProxyServer.class);
    private final Player creator = mock(Player.class);
    private final NetworkConnector connector = mock(NetworkConnector.class);
    private final SimpleEventBus events = new SimpleEventBus();
    private final List<JoinMeExpiredEvent> ended = new ArrayList<>();
    private ProxyJoinMeService service;
    private JoinMe joinMe;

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

    @BeforeEach
    void setUp() {
        when(creator.getUniqueId()).thenReturn(CREATOR);
        when(creator.getUsername()).thenReturn("Leon");
        when(creator.isActive()).thenReturn(true);
        when(proxy.getPlayer(CREATOR)).thenReturn(Optional.of(creator));
        when(proxy.getAllPlayers()).thenReturn(List.of(creator));
        ServerDirectory directory = mock(ServerDirectory.class);
        LocalMessageBus bus = new LocalMessageBus("proxy");
        VanishRegistry vanish = new VanishRegistry();
        PlayerLocaleRegistry locales = new PlayerLocaleRegistry();
        AdminContext context = new AdminContext(proxy, null, new ProxyMessages(new Keys(), Locale.ENGLISH, locales),
                vanish, new ModerationChannel(vanish, locales), connector, directory,
                new NetworkStatusService(directory, bus, Runnable::run), null);
        SkinFaces faces = mock(SkinFaces.class);
        when(faces.defaultFace(any())).thenReturn(DefaultFaces.forOwner(CREATOR));
        service = new ProxyJoinMeService(context, events, bus, mock(PlayerService.class), JoinMeSettings.defaults(),
                faces, Runnable::run, NOPLogger.NOP_LOGGER);
        events.subscribe(JoinMeExpiredEvent.class, ended::add);
        JoinMeDraft draft = JoinMeDraft.of(new JoinMeSpot(CREATOR, "bedwars-1", "bedwars", "arena-1",
                        GameState.WAITING), JoinMeRequest.of(CREATOR)).withShownName("Leon").withHandler("", true)
                .withLook(new JoinMeLook("", Map.of()));
        joinMe = service.create(draft).join().joinMe().orElseThrow();
    }

    @Test
    void aCreatorBroughtBackToALobbyWithoutAnOldServerEndsHisJoinMe() {
        on("lobby-1");

        service.onServerConnected(new ServerPostConnectEvent(creator, null));

        assertTrue(service.active().join().isEmpty());
        assertEquals(List.of(new JoinMeExpiredEvent(joinMe, JoinMeExpiredEvent.Reason.CREATOR_LEFT)), ended);
    }

    @Test
    void aCreatorWhoLandsOnTheServerOfHisJoinMeKeepsIt() {
        on("bedwars-1");

        service.onServerConnected(new ServerPostConnectEvent(creator, null));

        assertEquals(List.of(joinMe), service.active().join());
        assertTrue(ended.isEmpty());
    }

    @Test
    void aClickOnAJoinMeInAMaintenanceShowsTheMaintenanceBeforeTheOfflineServer() {
        UUID id = UUID.randomUUID();
        Player clicker = mock(Player.class);
        when(clicker.getUniqueId()).thenReturn(id);
        when(clicker.getUsername()).thenReturn("Steve");
        when(clicker.isActive()).thenReturn(true);
        when(clicker.getCurrentServer()).thenReturn(Optional.empty());
        when(clicker.hasPermission(anyString())).thenReturn(true);
        when(proxy.getPlayer(id)).thenReturn(Optional.of(clicker));
        List<QueueTarget> refused = new ArrayList<>();
        service.gateWith(new TravelGate() {
            @Override
            public boolean turnedAway(Player player, QueueTarget target) {
                return refused.add(target);
            }
        });

        assertEquals(JoinMeResult.Status.MAINTENANCE, service.join(id, joinMe.id()).join().status());

        assertEquals(List.of(QueueTarget.server("bedwars-1")), refused);
        verify(connector, never()).connect(any(), anyString());
        verify(clicker, never()).sendMessage(any(Component.class));
        service.gateWith(TravelGate.OPEN);
        assertEquals(JoinMeResult.Status.SERVER_OFFLINE, service.join(id, joinMe.id()).join().status());
    }

    private void on(String server) {
        ServerConnection connection = mock(ServerConnection.class);
        when(connection.getServerInfo()).thenReturn(new ServerInfo(server,
                InetSocketAddress.createUnresolved(server, 25565)));
        when(creator.getCurrentServer()).thenReturn(Optional.of(connection));
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.social;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.proxy.ConnectionRequestBuilder;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.proxy.server.ServerInfo;
import com.velocitypowered.api.scheduler.Scheduler;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.queue.QueueTarget;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.api.server.ServerStatusService;
import net.prismarin.api.social.SocialResult;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import net.prismarin.velocity.admin.ModerationChannel;
import net.prismarin.velocity.admin.NickDirectory;
import net.prismarin.velocity.admin.VanishRegistry;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import net.prismarin.velocity.locale.ProxyMessages;
import net.prismarin.velocity.server.TravelGate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.helpers.NOPLogger;

class PresenceTrackerTest {

    private final UUID leaderId = UUID.randomUUID();
    private final UUID memberId = UUID.randomUUID();
    private final ProxyServer proxy = mock(ProxyServer.class);
    private final Player leader = mock(Player.class);
    private final Player member = mock(Player.class);
    private final ServerInfo lobbyInfo = new ServerInfo("lobby-1", InetSocketAddress.createUnresolved("lobby", 25566));
    private final ServerInfo gameInfo = new ServerInfo("game-1", InetSocketAddress.createUnresolved("game", 25566));
    private final RegisteredServer lobby = mock(RegisteredServer.class);
    private final RegisteredServer game = mock(RegisteredServer.class);
    private final Scheduler scheduler = mock(Scheduler.class);
    private final Scheduler.TaskBuilder task = mock(Scheduler.TaskBuilder.class);
    @TempDir
    Path folder;

    private final List<String> turnedAway = new ArrayList<>();
    private SocialContext context;
    private SocialStore store;
    private PartyManager parties;
    private PartyService party;
    private FriendService friends;
    private PresenceTracker tracker;

    @BeforeEach
    void setUp() {
        when(lobby.getServerInfo()).thenReturn(lobbyInfo);
        when(game.getServerInfo()).thenReturn(gameInfo);
        online(leader, leaderId, "Leon", lobby, lobbyInfo);
        online(member, memberId, "Alex", game, gameInfo);
        ConnectionRequestBuilder.Result landed = mock(ConnectionRequestBuilder.Result.class);
        when(landed.isSuccessful()).thenReturn(true);
        ConnectionRequestBuilder request = mock(ConnectionRequestBuilder.class);
        when(request.connect()).thenReturn(CompletableFuture.completedFuture(landed));
        when(member.createConnectionRequest(lobby)).thenReturn(request);
        when(task.delay(anyLong(), any())).thenReturn(task);
        when(scheduler.buildTask(any(), any(Runnable.class))).thenReturn(task);
        when(proxy.getScheduler()).thenReturn(scheduler);

        ServerDirectory directory = mock(ServerDirectory.class);
        when(directory.byName("lobby-1")).thenReturn(Optional.of(new NetworkServer("lobby-1", "Lobby 1",
                "localhost", 25566, NetworkServer.GROUP_LOBBY, Map.of())));
        SocialSettings settings = followingIntoLobbies(SocialSettings.standard());
        VanishRegistry vanish = new VanishRegistry();
        PlayerLocaleRegistry locales = new PlayerLocaleRegistry();
        store = new SocialStore(new JsonFileDocumentStore(folder));
        context = new SocialContext(new Object(), proxy, NOPLogger.NOP_LOGGER, null,
                new ProxyMessages(new Keys(), Locale.ENGLISH, locales), settings, store, vanish,
                new NickDirectory(null), new ModerationChannel(vanish, locales), Runnable::run, false, true, false,
                false);
        parties = new PartyManager(settings.party().defaults());
        assertTrue(parties.invite(leaderId, memberId, 8, 0L, 60_000L).ok());
        assertTrue(parties.accept(memberId, leaderId, uuid -> 8, 0L).ok());
        party = new PartyService(context, parties, directory, mock(ServerStatusService.class));
        friends = new FriendService(context);
        tracker = new PresenceTracker(context, friends, party, new MessageService(context), null);
    }

    @Test
    void aLeaderBroughtBackToALobbyWithoutAnOldServerTakesHisPartyAlong() {
        context.announce(leaderId);

        tracker.onConnected(new ServerPostConnectEvent(leader, null));

        verify(member).createConnectionRequest(lobby);
    }

    @Test
    void aLeaderSwitchingServersTakesHisPartyAlong() {
        context.announce(leaderId);

        tracker.onConnected(new ServerPostConnectEvent(leader, game));

        verify(member).createConnectionRequest(lobby);
    }

    @Test
    void theFirstServerAfterTheLoginMovesNobody() {
        tracker.onConnected(new ServerPostConnectEvent(leader, null));

        verify(member, never()).createConnectionRequest(any());
    }

    private void closed(UUID forPlayer) {
        context.gateWith(new TravelGate() {
            @Override
            public boolean turnedAway(Player player, QueueTarget target) {
                boolean refused = player.getUniqueId().equals(forPlayer) && target.name().equals("lobby-1");
                if (refused) {
                    turnedAway.add(player.getUsername());
                }
                return refused;
            }
        });
    }

    @Test
    void aMemberWithoutAccessDoesNotFollowIntoAMaintenanceAndIsToldOnce() {
        context.announce(leaderId);
        closed(memberId);

        tracker.onConnected(new ServerPostConnectEvent(leader, game));
        assertEquals(SocialResult.UNCHANGED, party.warp(leader).join());

        verify(member, never()).createConnectionRequest(any());
        verify(member, never()).sendMessage(any(Component.class));
        assertEquals(List.of("Alex", "Alex"), turnedAway);
        verify(leader).sendMessage(Component.text("party.warp-maintenance"));
        verify(leader, never()).sendMessage(Component.text("party.warp-nobody"));
    }

    @Test
    void aWarpThatMovesNobodySaysThatAllAreThere() {
        when(member.getCurrentServer()).thenAnswer(call -> leader.getCurrentServer());
        closed(memberId);

        assertEquals(SocialResult.UNCHANGED, party.warp(leader).join());

        verify(leader).sendMessage(Component.text("party.warp-nobody"));
        assertEquals(List.of(), turnedAway);
    }

    @Test
    void aMemberWithAccessFollowsIntoAMaintenance() {
        context.announce(leaderId);
        closed(leaderId);

        tracker.onConnected(new ServerPostConnectEvent(leader, game));

        verify(member).createConnectionRequest(lobby);
        assertEquals(List.of(), turnedAway);
    }

    @Test
    void aJumpToAFriendInAMaintenanceOnlyShowsTheMaintenance() {
        context.announce(leaderId);
        store.change(memberId, profile -> profile.withFriend(leaderId, 1L));
        closed(memberId);

        assertEquals(SocialResult.UNAVAILABLE, friends.jump(member, leaderId).join());

        verify(member, never()).createConnectionRequest(any());
        verify(member, never()).sendMessage(any(Component.class));
        assertEquals(List.of("Alex"), turnedAway);
        context.gateWith(TravelGate.OPEN);
        assertEquals(SocialResult.SUCCESS, friends.jump(member, leaderId).join());
        verify(member).createConnectionRequest(lobby);
    }

    @Test
    void anOldAbsenceDoesNotEndTheNextOneEarly() {
        List<Runnable> timers = new ArrayList<>();
        when(scheduler.buildTask(any(), any(Runnable.class))).thenAnswer(call -> {
            timers.add(call.getArgument(1));
            return task;
        });

        party.disconnected(member);
        party.reconnected(member);
        party.disconnected(member);
        when(proxy.getPlayer(memberId)).thenReturn(Optional.empty());

        timers.getFirst().run();
        assertTrue(parties.partyOf(memberId).isPresent());
        timers.get(1).run();
        assertTrue(parties.partyOf(memberId).isEmpty());
    }

    private void online(Player player, UUID uuid, String name, RegisteredServer on, ServerInfo info) {
        ServerConnection connection = mock(ServerConnection.class);
        when(connection.getServer()).thenReturn(on);
        when(connection.getServerInfo()).thenReturn(info);
        when(player.getUniqueId()).thenReturn(uuid);
        when(player.getUsername()).thenReturn(name);
        when(player.isActive()).thenReturn(true);
        when(player.getCurrentServer()).thenReturn(Optional.of(connection));
        when(proxy.getPlayer(uuid)).thenReturn(Optional.of(player));
    }

    private static SocialSettings followingIntoLobbies(SocialSettings standard) {
        SocialSettings.Party party = standard.party();
        return new SocialSettings(standard.friends(), new SocialSettings.Party(party.maxSize(),
                party.sizePermissions(), party.inviteExpirySeconds(), party.defaults(), party.offlineGraceSeconds(),
                party.follow(), true, party.followSkipGroups(), party.commands(), party.chatCommands(),
                party.subCommands()), standard.messages(), standard.clans(), standard.defaults(),
                standard.warnings());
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

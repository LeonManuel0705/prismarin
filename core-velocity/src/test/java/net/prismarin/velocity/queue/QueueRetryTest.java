// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.queue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.gson.JsonParser;
import com.velocitypowered.api.event.EventManager;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.event.player.ServerPreConnectEvent;
import com.velocitypowered.api.proxy.ConnectionRequestBuilder;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.proxy.server.ServerInfo;
import com.velocitypowered.api.scheduler.Scheduler;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.queue.QueueLeftEvent;
import net.prismarin.api.queue.QueuePosition;
import net.prismarin.api.queue.QueueResult;
import net.prismarin.api.queue.QueueStatus;
import net.prismarin.api.queue.QueueTarget;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.api.social.Party;
import net.prismarin.api.social.PartyMember;
import net.prismarin.api.social.PartyRole;
import net.prismarin.api.social.PartyService;
import net.prismarin.api.social.PartySettings;
import net.prismarin.api.social.SocialApi;
import net.prismarin.shared.event.SimpleEventBus;
import net.prismarin.shared.messaging.LocalMessageBus;
import net.prismarin.shared.queue.QueuedTeleports;
import net.prismarin.shared.status.NetworkStatusService;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import net.prismarin.velocity.locale.ProxyMessages;
import net.prismarin.velocity.server.LobbyRescue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.helpers.NOPLogger;

class QueueRetryTest {

    private static final QueueTarget GAME = QueueTarget.server("game");
    private static final long NOW = 7_000_000L;
    private static final long SENT_EXPIRY = NOW + 60_000L;

    @TempDir
    Path directory;

    private final UUID uuid = UUID.randomUUID();
    private final Player player = mock(Player.class);
    private final ProxyServer proxy = mock(ProxyServer.class);
    private final RegisteredServer game = server("game");
    private final RegisteredServer lobby = server("lobby");
    private final AtomicReference<Optional<ServerConnection>> connected = new AtomicReference<>(Optional.empty());
    private final ProxyMessages messages = new ProxyMessages(new Keys(), Locale.ENGLISH, new PlayerLocaleRegistry());
    private final AtomicLong time = new AtomicLong(NOW);
    private final Clock clock = new Clock() {
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return Instant.ofEpochMilli(time.get());
        }
    };
    private final List<QueueLeftEvent> left = new ArrayList<>();
    private final List<Runnable> tasks = new ArrayList<>();
    private final UUID mateId = UUID.randomUUID();
    private final Player mate = mock(Player.class);
    private final AtomicReference<Optional<ServerConnection>> mateOn = new AtomicReference<>(Optional.empty());
    private JsonFileDocumentStore documents;
    private QueueManager queue;

    @BeforeEach
    void setUp() {
        when(proxy.getServer("game")).thenReturn(Optional.of(game));
        when(proxy.getPlayer(uuid)).thenReturn(Optional.of(player));
        when(player.getUniqueId()).thenReturn(uuid);
        when(player.getUsername()).thenReturn("Steve");
        when(player.getCurrentServer()).thenAnswer(invocation -> connected.get());
        ConnectionRequestBuilder.Result full = result(ConnectionRequestBuilder.Status.SERVER_DISCONNECTED);
        ConnectionRequestBuilder request = mock(ConnectionRequestBuilder.class);
        when(request.connect()).thenReturn(CompletableFuture.completedFuture(full));
        when(player.createConnectionRequest(game)).thenReturn(request);

        documents = new JsonFileDocumentStore(directory.resolve("storage"));
        queue = start(QueueSettings.standard());
        documents.save(QueuedTeleports.COLLECTION, uuid.toString(), "{\"kind\":\"warp\",\"name\":\"arena\","
                + "\"target\":\"server:game\",\"cost\":25,\"currency\":\"coins\",\"expires\":" + SENT_EXPIRY + "}");
    }

    @AfterEach
    void tearDown() {
        SocialApi.unregister();
    }

    private QueueManager start(QueueSettings settings) {
        ServerDirectory servers = mock(ServerDirectory.class);
        SimpleEventBus events = new SimpleEventBus();
        events.subscribe(QueueLeftEvent.class, left::add);
        QueueManager manager = new QueueManager(new Object(), proxy, NOPLogger.NOP_LOGGER, servers,
                new NetworkStatusService(servers, new LocalMessageBus("proxy"), Runnable::run),
                messages, events, settings, directory.resolve(QueueSettings.FILE_NAME), clock);
        new QueuedTeleportSync(documents, Runnable::run, NOPLogger.NOP_LOGGER, clock).attach(events, manager);
        return manager;
    }

    private QueueManager running(QueueSettings settings) {
        Scheduler scheduler = mock(Scheduler.class);
        Scheduler.TaskBuilder task = mock(Scheduler.TaskBuilder.class, RETURNS_SELF);
        when(proxy.getScheduler()).thenReturn(scheduler);
        when(scheduler.buildTask(any(), any(Runnable.class))).thenAnswer(invocation -> {
            tasks.add(invocation.getArgument(1));
            return task;
        });
        when(proxy.getEventManager()).thenReturn(mock(EventManager.class));
        ServerDirectory probed = mock(ServerDirectory.class);
        when(probed.servers()).thenReturn(List.of(new NetworkServer("game", "Game", "localhost", 25566, "game",
                Map.of())));
        SimpleEventBus events = new SimpleEventBus();
        events.subscribe(QueueLeftEvent.class, left::add);
        QueueManager manager = new QueueManager(new Object(), proxy, NOPLogger.NOP_LOGGER,
                mock(ServerDirectory.class), new NetworkStatusService(probed, new LocalMessageBus("proxy"), ping -> {
                }), messages, events, settings, directory.resolve(QueueSettings.FILE_NAME), clock);
        new QueuedTeleportSync(documents, Runnable::run, NOPLogger.NOP_LOGGER, clock).attach(events, manager);
        manager.start(null, group -> true);
        return manager;
    }

    private void tick() {
        tasks.getFirst().run();
    }

    private ConnectionRequestBuilder partyWithMate(ConnectionRequestBuilder.Status mateResult) {
        when(proxy.getPlayer(mateId)).thenReturn(Optional.of(mate));
        when(mate.getUniqueId()).thenReturn(mateId);
        when(mate.getUsername()).thenReturn("Alex");
        ServerConnection onLobby = connection("lobby");
        mateOn.set(Optional.of(onLobby));
        when(mate.getCurrentServer()).thenAnswer(invocation -> mateOn.get());
        ConnectionRequestBuilder.Result answer = result(mateResult);
        ConnectionRequestBuilder request = mock(ConnectionRequestBuilder.class);
        when(request.connect()).thenReturn(CompletableFuture.completedFuture(answer));
        when(mate.createConnectionRequest(game)).thenReturn(request);
        PartyService parties = mock(PartyService.class);
        Party party = new Party(UUID.randomUUID(), uuid, List.of(new PartyMember(uuid, "Steve", PartyRole.LEADER),
                new PartyMember(mateId, "Alex", PartyRole.MEMBER)), Set.of(), PartySettings.DEFAULT);
        when(parties.partyOf(uuid)).thenReturn(Optional.of(party));
        when(parties.partyOf(mateId)).thenReturn(Optional.of(party));
        SocialApi.register(null, parties);
        return request;
    }

    private String warpWrittenAt(long written) {
        return "{\"kind\":\"warp\",\"name\":\"arena\",\"target\":\"server:game\",\"cost\":25,"
                + "\"currency\":\"coins\",\"expires\":" + (written + QueuedTeleports.QUEUED_MILLIS)
                + ",\"written\":" + written + "}";
    }

    @Test
    void anExpectedMovePassesTheQueueThatWouldHoldThePlayerOnHisServer() {
        queue = running(QueueSettings.standard());
        queue.pause(GAME, "Leon").join();
        ServerConnection onLobby = connection("lobby");
        connected.set(Optional.of(onLobby));
        ServerPreConnectEvent held = new ServerPreConnectEvent(player, game, lobby);
        ServerPreConnectEvent expected = new ServerPreConnectEvent(player, game, lobby);

        queue.onPreConnect(held);
        queue.expectMove(uuid, "game");
        queue.onPreConnect(expected);

        assertFalse(held.getResult().isAllowed());
        assertTrue(expected.getResult().isAllowed());
    }

    @Test
    void theNameOfAPlayerIsKeptOnlyWhileHisPlaceIs() {
        queue = running(QueueSettings.standard());
        queue.pause(GAME, "Leon").join();
        ServerConnection onLobby = connection("lobby");
        connected.set(Optional.of(onLobby));
        queue.join(uuid, GAME).join();
        queue.onDisconnect(new DisconnectEvent(player, DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN));
        when(proxy.getPlayer(uuid)).thenReturn(Optional.empty());
        tick();
        assertEquals("Steve", queue.nameOf(uuid));
        assertEquals("Steve", queue.shownTo(mateId, uuid));

        queue.leave(uuid).join();
        tick();

        assertEquals(uuid.toString().substring(0, 8), queue.nameOf(uuid));
        assertEquals(uuid.toString().substring(0, 8), queue.shownTo(mateId, uuid));
    }

    @Test
    void aForcedMoveKeepsThePlaceAndAnOwnSwitchGivesItUp() {
        queue = running(QueueSettings.standard());
        queue.pause(GAME, "Leon").join();
        ServerConnection onLobby = connection("lobby");
        ServerConnection onOther = connection("survival");
        connected.set(Optional.of(onLobby));
        queue.join(uuid, GAME).join();

        queue.expectMove(uuid, "survival");
        connected.set(Optional.of(onOther));
        queue.onPostConnect(new ServerPostConnectEvent(player, lobby));
        assertEquals(1, queue.positions(uuid).join().size());
        assertTrue(left.isEmpty());
        connected.set(Optional.of(onLobby));
        queue.onPostConnect(new ServerPostConnectEvent(player, game));

        assertTrue(queue.positions(uuid).join().isEmpty());
        assertEquals(List.of(QueueLeftEvent.Reason.SWITCHED_SERVER),
                left.stream().map(QueueLeftEvent::reason).toList());
    }

    @Test
    void aForcedMoveOntoTheServerHeWaitsForEndsTheWait() {
        queue = running(QueueSettings.standard());
        queue.pause(GAME, "Leon").join();
        ServerConnection onLobby = connection("lobby");
        ServerConnection onGame = connection("game");
        connected.set(Optional.of(onLobby));
        queue.join(uuid, GAME).join();

        queue.expectMove(uuid, "game");
        connected.set(Optional.of(onGame));
        queue.onPostConnect(new ServerPostConnectEvent(player, lobby));

        assertTrue(queue.positions(uuid).join().isEmpty());
    }

    @Test
    void aPlaceThatRunsOutOnAProxyHeLeftKeepsTheWarpOfHisNewSession() {
        queue = running(QueueSettings.standard());
        queue.join(uuid, GAME).join();
        queue.onDisconnect(new DisconnectEvent(player, DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN));
        when(proxy.getPlayer(uuid)).thenReturn(Optional.empty());
        time.set(NOW + 20_000L);
        String fresh = warpWrittenAt(time.get());
        documents.save(QueuedTeleports.COLLECTION, uuid.toString(), fresh);

        time.set(NOW + QueueSettings.standard().graceMillis() + 1_000L);
        tick();

        assertEquals(List.of(QueueLeftEvent.Reason.DISCONNECTED), left.stream().map(QueueLeftEvent::reason).toList());
        assertTrue(queue.positions(uuid).join().isEmpty());
        assertEquals(Optional.of(fresh), documents.find(QueuedTeleports.COLLECTION, uuid.toString()));
    }

    @Test
    void aPlaceThatRunsOutAfterHeDroppedDuringTheSendKeepsTheWarpOfHisNewSession() {
        queue = running(QueueSettings.standard());
        CompletableFuture<ConnectionRequestBuilder.Result> connecting = connecting();
        assertEquals(QueueStatus.SENT, queue.join(uuid, GAME).join().status());
        queue.onDisconnect(new DisconnectEvent(player, DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN));
        when(proxy.getPlayer(uuid)).thenReturn(Optional.empty());
        tick();
        connecting.complete(result(ConnectionRequestBuilder.Status.SERVER_DISCONNECTED));
        assertEquals(1, queue.positions(uuid).join().size());
        time.set(NOW + 20_000L);
        String fresh = warpWrittenAt(time.get());
        documents.save(QueuedTeleports.COLLECTION, uuid.toString(), fresh);

        time.set(NOW + QueueSettings.standard().graceMillis() + 1_000L);
        tick();

        assertEquals(List.of(QueueLeftEvent.Reason.DISCONNECTED), left.stream().map(QueueLeftEvent::reason).toList());
        assertEquals(Optional.of(fresh), documents.find(QueuedTeleports.COLLECTION, uuid.toString()));
    }

    @Test
    void aPlaceThatRunsOutStillRemovesAWarpWhoseServerClockRunsAFewSecondsAhead() {
        queue = running(QueueSettings.standard());
        queue.join(uuid, GAME).join();
        documents.save(QueuedTeleports.COLLECTION, uuid.toString(), warpWrittenAt(NOW + 2_000L));
        queue.onDisconnect(new DisconnectEvent(player, DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN));
        when(proxy.getPlayer(uuid)).thenReturn(Optional.empty());

        time.set(NOW + QueueSettings.standard().graceMillis() + 1_000L);
        tick();

        assertEquals(List.of(QueueLeftEvent.Reason.DISCONNECTED), left.stream().map(QueueLeftEvent::reason).toList());
        assertEquals(Optional.empty(), expires());
    }

    @Test
    void aPlaceThatRunsOutStillRemovesTheWarpFromBeforeTheDisconnect() {
        queue = running(QueueSettings.standard());
        queue.join(uuid, GAME).join();
        documents.save(QueuedTeleports.COLLECTION, uuid.toString(), warpWrittenAt(NOW - 1_000L));
        queue.onDisconnect(new DisconnectEvent(player, DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN));
        when(proxy.getPlayer(uuid)).thenReturn(Optional.empty());

        time.set(NOW + QueueSettings.standard().graceMillis() + 1_000L);
        tick();

        assertEquals(List.of(QueueLeftEvent.Reason.DISCONNECTED), left.stream().map(QueueLeftEvent::reason).toList());
        assertEquals(Optional.empty(), expires());
    }

    @Test
    void aRefusedSendTellsTheMembersWhoStayedBehindThatTheUnitKeepsItsPlace() {
        queue = running(QueueSettings.standard());
        partyWithMate(ConnectionRequestBuilder.Status.SERVER_DISCONNECTED);

        assertEquals(QueueStatus.SENT, queue.join(uuid, GAME).join().status());

        verify(player).sendMessage(Component.text("queue.send-failed"));
        verify(mate).sendMessage(Component.text("queue.send-failed"));
        verify(mate, never()).sendMessage(Component.text("queue.connect-failed"));
        assertEquals(List.of(mateId), queue.positions(uuid).join().getFirst().party());
    }

    @Test
    void aMemberAlreadyOnTheServerHearsNothingWhenOnlyTheLeaderWasRefused() {
        queue = running(QueueSettings.standard());
        ConnectionRequestBuilder moving = partyWithMate(ConnectionRequestBuilder.Status.SUCCESS);
        ServerConnection onGame = connection("game");
        ConnectionRequestBuilder.Result arrived = result(ConnectionRequestBuilder.Status.SUCCESS);
        when(moving.connect()).thenAnswer(invocation -> {
            mateOn.set(Optional.of(onGame));
            return CompletableFuture.completedFuture(arrived);
        });

        queue.join(uuid, GAME).join();

        verify(player).sendMessage(Component.text("queue.send-failed"));
        verify(mate, never()).sendMessage(Component.text("queue.send-failed"));
    }

    @Test
    void aMemberWhoCouldNotFollowHisLeaderHearsThatHeStayedBehind() {
        queue = running(QueueSettings.standard());
        partyWithMate(ConnectionRequestBuilder.Status.SERVER_DISCONNECTED);
        ConnectionRequestBuilder.Result success = result(ConnectionRequestBuilder.Status.SUCCESS);
        ConnectionRequestBuilder landing = mock(ConnectionRequestBuilder.class);
        when(landing.connect()).thenReturn(CompletableFuture.completedFuture(success));
        when(player.createConnectionRequest(game)).thenReturn(landing);

        assertEquals(QueueStatus.SENT, queue.join(uuid, GAME).join().status());

        verify(mate).sendMessage(Component.text("queue.connect-failed"));
        verify(player, never()).sendMessage(Component.text("queue.connect-failed"));
        assertTrue(queue.positions(mateId).join().isEmpty());
    }

    @Test
    void aMemberWhoFollowsHisRescuedLeaderToTheLobbyKeepsHisPlace() {
        queue = running(QueueSettings.standard());
        partyWithMate(ConnectionRequestBuilder.Status.SUCCESS);
        queue.join(uuid, GAME).join();
        assertEquals(List.of(mateId), queue.positions(uuid).join().getFirst().party());
        connected.set(Optional.of(connection("lobby")));
        mateOn.set(Optional.of(connection("lobby")));

        queue.onPostConnect(new ServerPostConnectEvent(mate, game));

        verify(mate, never()).sendMessage(Component.text("queue.left-switch"));
        assertEquals(List.of(mateId), queue.positions(uuid).join().getFirst().party());

        mateOn.set(Optional.of(connection("hub")));
        queue.onPostConnect(new ServerPostConnectEvent(mate, lobby));

        verify(mate).sendMessage(Component.text("queue.left-switch"));
        assertTrue(queue.positions(mateId).join().isEmpty());
    }

    private QueueSettings settings(String yaml) throws IOException {
        Path file = directory.resolve("custom-" + QueueSettings.FILE_NAME);
        Files.writeString(file, yaml);
        return QueueSettings.load(file);
    }

    @Test
    void aSendTheServerRefusedKeepsTheWarpValidWhileThePlayerWaits() {
        QueueResult answer = queue.join(uuid, GAME).join();

        assertEquals(QueueStatus.SENT, answer.status());
        verify(player).sendMessage(Component.text("queue.send-failed"));
        assertEquals(1, queue.positions(uuid).join().size());
        assertEquals(Optional.of(NOW + QueuedTeleports.QUEUED_MILLIS), expires());
    }

    @Test
    void leavingTheQueueAfterwardsStillRemovesTheWarp() {
        queue.join(uuid, GAME).join();

        assertTrue(queue.leave(uuid).join());
        assertEquals(Optional.empty(), expires());
    }

    @Test
    void theLastFailedSendRemovesTheWarp() {
        queue.join(uuid, GAME).join();
        queue.sendNext(GAME).join();
        assertEquals(Optional.of(NOW + QueuedTeleports.QUEUED_MILLIS), expires());

        queue.sendNext(GAME).join();

        assertEquals(0, queue.positions(uuid).join().size());
        assertEquals(Optional.empty(), expires());
    }

    @Test
    void aPlayerWhoseOldConnectionIsGoneReturnsToALobbyAndKeepsHisPlace() {
        when(player.isActive()).thenReturn(true);
        ServerConnection onLobby = connection("lobby");
        ConnectionRequestBuilder.Result landed = result(ConnectionRequestBuilder.Status.SUCCESS);
        ConnectionRequestBuilder back = mock(ConnectionRequestBuilder.class);
        when(back.connect()).thenAnswer(invocation -> {
            connected.set(Optional.of(onLobby));
            return CompletableFuture.completedFuture(landed);
        });
        when(player.createConnectionRequest(lobby)).thenReturn(back);
        queue.rescueWith(new LobbyRescue((who, refusedBy) -> "game".equals(refusedBy) ? Optional.of(lobby)
                : Optional.empty(), messages));

        assertEquals(QueueStatus.SENT, queue.join(uuid, GAME).join().status());

        verify(back).connect();
        verify(player, never()).disconnect(any());

        queue.onPostConnect(new ServerPostConnectEvent(player, null));

        verify(player, never()).sendMessage(Component.text("queue.reconnected"));
        verify(player, never()).sendMessage(Component.text("queue.left-switch"));
        assertEquals(1, queue.positions(uuid).join().size());
        assertEquals(Optional.of(NOW + QueuedTeleports.QUEUED_MILLIS), expires());

        queue.sendNext(GAME).join();

        verify(player, times(2)).createConnectionRequest(game);
        verify(player).createConnectionRequest(lobby);
        assertEquals(1, queue.positions(uuid).join().size());
    }

    @Test
    void aPlayerStillOnHisOldServerIsLeftWhereHeIs() {
        when(player.isActive()).thenReturn(true);
        connected.set(Optional.of(connection("lobby")));
        queue.rescueWith(new LobbyRescue((who, refusedBy) -> Optional.of(lobby), messages));

        queue.join(uuid, GAME).join();

        verify(player, never()).createConnectionRequest(lobby);
        verify(player, never()).disconnect(any());
        verify(player).sendMessage(Component.text("queue.send-failed"));
        assertEquals(1, queue.positions(uuid).join().size());
    }

    @Test
    void withoutAReachableLobbyTheStrandedPlayerIsDisconnectedWithAReason() {
        when(player.isActive()).thenReturn(true);
        queue.rescueWith(new LobbyRescue((who, refusedBy) -> Optional.empty(), messages));

        queue.join(uuid, GAME).join();

        verify(player).disconnect(Component.text(LobbyRescue.NO_LOBBY));
    }

    @Test
    void aSendThatMeetsAnotherConnectStillRunningWaitsWithoutCountingAnAttempt() {
        ConnectionRequestBuilder busy = busy();
        int retries = QueueSettings.standard().maxSendAttempts() + 1;

        assertEquals(QueueStatus.SENT, queue.join(uuid, GAME).join().status());
        for (int attempt = 0; attempt < retries; attempt++) {
            queue.sendNext(GAME).join();
        }

        verify(busy, times(retries + 1)).connect();
        verify(player, never()).sendMessage(Component.text("queue.sending"));
        verify(player, never()).sendMessage(Component.text("queue.send-failed"));
        verify(player, never()).sendMessage(Component.text("queue.left-failed"));
        assertEquals(1, queue.positions(uuid).join().size());
        assertEquals(Optional.of(NOW + QueuedTeleports.QUEUED_MILLIS), expires());
    }

    @Test
    void aRetryAfterABusySendStaysQuietUntilASendReallyFails() {
        ConnectionRequestBuilder busy = busy();
        queue.join(uuid, GAME).join();
        queue.sendNext(GAME).join();
        queue.sendNext(GAME).join();
        verify(player, never()).sendMessage(Component.text("queue.sending"));

        ConnectionRequestBuilder.Result full = result(ConnectionRequestBuilder.Status.SERVER_DISCONNECTED);
        when(busy.connect()).thenReturn(CompletableFuture.completedFuture(full));
        queue.sendNext(GAME).join();
        verify(player, never()).sendMessage(Component.text("queue.sending"));
        verify(player).sendMessage(Component.text("queue.send-failed"));

        queue.sendNext(GAME).join();
        verify(player).sendMessage(Component.text("queue.sending"));
        verify(busy, times(5)).connect();
    }

    @Test
    void aBusyRetryOfAPlayerWaitingInAnotherQueueTooKeepsBothPlacesUnderSeveralQueues() throws IOException {
        queue = start(settings("one-queue-per-player: false\n"));
        RegisteredServer other = server("other");
        when(proxy.getServer("other")).thenReturn(Optional.of(other));
        busy();

        assertEquals(QueueStatus.SENT, queue.join(uuid, GAME).join().status());
        assertTrue(queue.joinable("other", false).join());
        assertEquals(QueueStatus.QUEUED, queue.join(uuid, QueueTarget.server("other")).join().status());
        queue.sendNext(GAME).join();

        verify(player, never()).sendMessage(Component.text("queue.left-failed"));
        assertTrue(left.isEmpty());
        assertEquals(List.of(GAME, QueueTarget.server("other")),
                queue.positions(uuid).join().stream().map(QueuePosition::target).toList());
        assertEquals(Optional.of(NOW + QueuedTeleports.QUEUED_MILLIS), expires());
    }

    @Test
    void aPartyMemberWhoAsksForHisQueueAgainKeepsHisPlaceAndHisWarp() throws IOException {
        queue = start(settings("party:\n  members-queue-alone: false\n"));
        when(proxy.getServer("lobby")).thenReturn(Optional.of(lobby));
        queue.join(uuid, GAME).join();
        assertEquals(Optional.of(NOW + QueuedTeleports.QUEUED_MILLIS), expires());
        UUID leader = UUID.randomUUID();
        PartyService parties = mock(PartyService.class);
        when(parties.partyOf(uuid)).thenReturn(Optional.of(new Party(UUID.randomUUID(), leader,
                List.of(new PartyMember(leader, "Alex", PartyRole.LEADER),
                        new PartyMember(uuid, "Steve", PartyRole.MEMBER)), Set.of(), PartySettings.DEFAULT)));
        SocialApi.register(null, parties);

        QueueResult again = queue.join(uuid, GAME).join();

        assertEquals(QueueStatus.ALREADY_QUEUED, again.status());
        verify(player, never()).sendMessage(Component.text("queue.not-leader"));
        verify(player).sendMessage(Component.text("queue.already"));
        assertEquals(1, queue.positions(uuid).join().size());
        assertEquals(Optional.of(NOW + QueuedTeleports.QUEUED_MILLIS), expires());
        assertEquals(QueueStatus.NOT_LEADER, queue.join(uuid, QueueTarget.server("lobby")).join().status());
    }

    @Test
    void aSecondJoinWhileTheSendIsConnectingKeepsOnePlaceAndTheWarpWhenTheSendMeetsAnotherConnect() {
        CompletableFuture<ConnectionRequestBuilder.Result> connecting = connecting();
        assertEquals(QueueStatus.SENT, queue.join(uuid, GAME).join().status());

        QueueResult again = queue.join(uuid, GAME).join();

        assertEquals(QueueStatus.ALREADY_QUEUED, again.status());
        assertEquals(1, again.position().orElseThrow().position());
        verify(player).sendMessage(Component.text("queue.already"));
        assertTrue(queue.positions(uuid).join().isEmpty());
        assertEquals(Optional.of(NOW + QueuedTeleports.QUEUED_MILLIS), expires());

        connecting.complete(result(ConnectionRequestBuilder.Status.CONNECTION_IN_PROGRESS));

        verify(player, never()).sendMessage(Component.text("queue.left-failed"));
        assertEquals(1, queue.positions(uuid).join().size());
        assertEquals(Optional.of(NOW + QueuedTeleports.QUEUED_MILLIS), expires());
    }

    @Test
    void aSecondJoinWhileTheSendIsConnectingLeavesTheWarpToTheLanding() {
        CompletableFuture<ConnectionRequestBuilder.Result> connecting = connecting();
        queue.join(uuid, GAME).join();
        assertEquals(QueueStatus.ALREADY_QUEUED, queue.join(uuid, GAME).join().status());

        connecting.complete(result(ConnectionRequestBuilder.Status.SUCCESS));

        assertTrue(queue.positions(uuid).join().isEmpty());
        assertEquals(Optional.of(NOW + QueuedTeleports.QUEUED_MILLIS), expires());
    }

    @Test
    void aJoinElsewhereWhileTheSendIsConnectingGivesThisPlaceUpForTheOtherQueue() {
        RegisteredServer other = server("other");
        when(proxy.getServer("other")).thenReturn(Optional.of(other));
        CompletableFuture<ConnectionRequestBuilder.Result> connecting = connecting();
        assertEquals(QueueStatus.SENT, queue.join(uuid, GAME).join().status());
        assertTrue(queue.joinable("other", false).join());
        assertEquals(QueueStatus.QUEUED, queue.join(uuid, QueueTarget.server("other")).join().status());

        connecting.complete(result(ConnectionRequestBuilder.Status.CONNECTION_IN_PROGRESS));

        verify(player).sendMessage(Component.text("queue.left-other"));
        verify(player, never()).sendMessage(Component.text("queue.left-failed"));
        assertEquals(List.of(QueueTarget.server("other")),
                queue.positions(uuid).join().stream().map(QueuePosition::target).toList());
        assertEquals(Optional.empty(), expires());
    }

    @Test
    void aPlayerWhoReconnectsAfterABusySendHearsTheNextSendAgain() {
        Scheduler scheduler = mock(Scheduler.class);
        Scheduler.TaskBuilder task = mock(Scheduler.TaskBuilder.class);
        when(proxy.getScheduler()).thenReturn(scheduler);
        when(scheduler.buildTask(any(), any(Runnable.class))).thenReturn(task);
        busy();
        queue.join(uuid, GAME).join();
        queue.sendNext(GAME).join();
        verify(player, never()).sendMessage(Component.text("queue.sending"));

        queue.onDisconnect(new DisconnectEvent(player, DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN));
        queue.onPostConnect(new ServerPostConnectEvent(player, null));
        verify(player).sendMessage(Component.text("queue.reconnected"));
        queue.sendNext(GAME).join();

        verify(player).sendMessage(Component.text("queue.sending"));
    }

    @Test
    void aRefusedJoinRemovesOnlyTheWarpThroughThatTarget() {
        assertEquals(QueueStatus.UNKNOWN_TARGET, queue.join(uuid, QueueTarget.server("nowhere")).join().status());
        assertEquals(Optional.of(SENT_EXPIRY), expires());

        connected.set(Optional.of(connection("game")));

        assertEquals(QueueStatus.ALREADY_THERE, queue.join(uuid, GAME).join().status());
        assertEquals(Optional.empty(), expires());
    }

    private CompletableFuture<ConnectionRequestBuilder.Result> connecting() {
        CompletableFuture<ConnectionRequestBuilder.Result> connecting = new CompletableFuture<>();
        ConnectionRequestBuilder request = mock(ConnectionRequestBuilder.class);
        when(request.connect()).thenReturn(connecting);
        when(player.createConnectionRequest(game)).thenReturn(request);
        return connecting;
    }

    private ConnectionRequestBuilder busy() {
        ConnectionRequestBuilder.Result inProgress = result(ConnectionRequestBuilder.Status.CONNECTION_IN_PROGRESS);
        ConnectionRequestBuilder busy = mock(ConnectionRequestBuilder.class);
        when(busy.connect()).thenReturn(CompletableFuture.completedFuture(inProgress));
        when(player.createConnectionRequest(game)).thenReturn(busy);
        return busy;
    }

    private static RegisteredServer server(String name) {
        RegisteredServer server = mock(RegisteredServer.class);
        when(server.getServerInfo()).thenReturn(new ServerInfo(name, InetSocketAddress.createUnresolved(name, 25566)));
        return server;
    }

    private static ServerConnection connection(String name) {
        ServerConnection connection = mock(ServerConnection.class);
        when(connection.getServerInfo()).thenReturn(new ServerInfo(name, InetSocketAddress.createUnresolved(name,
                25565)));
        return connection;
    }

    private static ConnectionRequestBuilder.Result result(ConnectionRequestBuilder.Status status) {
        ConnectionRequestBuilder.Result result = mock(ConnectionRequestBuilder.Result.class);
        when(result.getStatus()).thenReturn(status);
        when(result.isSuccessful()).thenReturn(status == ConnectionRequestBuilder.Status.SUCCESS);
        return result;
    }

    private Optional<Long> expires() {
        return documents.find(QueuedTeleports.COLLECTION, uuid.toString())
                .map(json -> JsonParser.parseString(json).getAsJsonObject().get(QueuedTeleports.EXPIRES).getAsLong());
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

package net.prismarin.velocity.queue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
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
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.queue.QueueLeftEvent;
import net.prismarin.api.queue.QueuePosition;
import net.prismarin.api.queue.QueueResult;
import net.prismarin.api.queue.QueueStatus;
import net.prismarin.api.queue.QueueTarget;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.api.social.Party;
import net.prismarin.api.social.PartyMember;
import net.prismarin.api.social.PartyRole;
import net.prismarin.api.social.PartyService;
import net.prismarin.api.social.PartySettings;
import net.prismarin.api.social.SocialApi;
import net.prismarin.shared.event.SimpleEventBus;
import net.prismarin.shared.messaging.LocalMessageBus;
import net.prismarin.shared.status.NetworkStatusService;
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

    @TempDir
    Path directory;

    private final UUID uuid = UUID.randomUUID();
    private final Player player = mock(Player.class);
    private final ProxyServer proxy = mock(ProxyServer.class);
    private final RegisteredServer game = server("game");
    private final RegisteredServer lobby = server("lobby");
    private final AtomicReference<Optional<ServerConnection>> connected = new AtomicReference<>(Optional.empty());
    private final ProxyMessages messages = new ProxyMessages(new Keys(), Locale.ENGLISH, new PlayerLocaleRegistry());
    private final Clock clock = Clock.fixed(Instant.ofEpochMilli(NOW), ZoneOffset.UTC);
    private final List<QueueLeftEvent> left = new ArrayList<>();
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

        queue = start(QueueSettings.standard());
    }

    @AfterEach
    void tearDown() {
        SocialApi.unregister();
    }

    private QueueManager start(QueueSettings settings) {
        ServerDirectory servers = mock(ServerDirectory.class);
        SimpleEventBus events = new SimpleEventBus();
        events.subscribe(QueueLeftEvent.class, left::add);
        return new QueueManager(new Object(), proxy, NOPLogger.NOP_LOGGER, servers,
                new NetworkStatusService(servers, new LocalMessageBus("proxy"), Runnable::run),
                messages, events, settings, directory.resolve(QueueSettings.FILE_NAME), clock);
    }

    private QueueSettings settings(String yaml) throws IOException {
        Path file = directory.resolve("custom-" + QueueSettings.FILE_NAME);
        Files.writeString(file, yaml);
        return QueueSettings.load(file);
    }

    @Test
    void aSendTheServerRefusedKeepsThePlaceForAnotherTry() {
        QueueResult answer = queue.join(uuid, GAME).join();

        assertEquals(QueueStatus.SENT, answer.status());
        verify(player).sendMessage(Component.text("queue.send-failed"));
        assertEquals(1, queue.positions(uuid).join().size());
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
    }

    @Test
    void aPartyMemberWhoAsksForHisQueueAgainKeepsHisPlace() throws IOException {
        queue = start(settings("party:\n  members-queue-alone: false\n"));
        when(proxy.getServer("lobby")).thenReturn(Optional.of(lobby));
        queue.join(uuid, GAME).join();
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
        assertEquals(QueueStatus.NOT_LEADER, queue.join(uuid, QueueTarget.server("lobby")).join().status());
    }

    @Test
    void aSecondJoinWhileTheSendIsConnectingKeepsOnePlaceWhenTheSendMeetsAnotherConnect() {
        CompletableFuture<ConnectionRequestBuilder.Result> connecting = connecting();
        assertEquals(QueueStatus.SENT, queue.join(uuid, GAME).join().status());

        QueueResult again = queue.join(uuid, GAME).join();

        assertEquals(QueueStatus.ALREADY_QUEUED, again.status());
        assertEquals(1, again.position().orElseThrow().position());
        verify(player).sendMessage(Component.text("queue.already"));
        verify(player).createConnectionRequest(game);
        assertTrue(queue.positions(uuid).join().isEmpty());

        connecting.complete(result(ConnectionRequestBuilder.Status.CONNECTION_IN_PROGRESS));

        verify(player, never()).sendMessage(Component.text("queue.left-failed"));
        assertEquals(1, queue.positions(uuid).join().size());
    }

    @Test
    void aSecondJoinWhileTheSendIsConnectingLeavesNoPlaceBehindAfterTheLanding() {
        CompletableFuture<ConnectionRequestBuilder.Result> connecting = connecting();
        queue.join(uuid, GAME).join();
        assertEquals(QueueStatus.ALREADY_QUEUED, queue.join(uuid, GAME).join().status());

        connecting.complete(result(ConnectionRequestBuilder.Status.SUCCESS));

        verify(player).createConnectionRequest(game);
        verify(player, never()).sendMessage(Component.text("queue.left-failed"));
        verify(player, never()).sendMessage(Component.text("queue.left-other"));
        assertTrue(queue.positions(uuid).join().isEmpty());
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

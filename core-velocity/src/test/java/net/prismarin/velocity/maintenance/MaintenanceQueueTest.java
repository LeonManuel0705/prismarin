// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Answers.RETURNS_SELF;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.player.ServerPreConnectEvent;
import com.velocitypowered.api.proxy.ConnectionRequestBuilder;
import com.velocitypowered.api.scheduler.Scheduler;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.api.brand.Branding;
import net.prismarin.api.queue.QueueLeftEvent;
import net.prismarin.api.queue.QueueLeftEvent.Reason;
import net.prismarin.api.queue.QueueResult;
import net.prismarin.api.queue.QueueStatus;
import net.prismarin.api.queue.QueueTarget;
import net.prismarin.api.server.NetworkConnector;
import net.prismarin.api.social.Party;
import net.prismarin.api.social.PartyMember;
import net.prismarin.api.social.PartyRole;
import net.prismarin.api.social.PartyService;
import net.prismarin.api.social.PartySettings;
import net.prismarin.api.social.SocialApi;
import net.prismarin.shared.locale.BrandingTags;
import net.prismarin.shared.locale.YamlLocaleService;
import net.prismarin.shared.messaging.LocalMessageBus;
import net.prismarin.shared.status.Heartbeat;
import net.prismarin.shared.status.NetworkStatusService;
import net.prismarin.shared.status.QueueingConnector;
import net.prismarin.shared.status.SelectingConnector;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import net.prismarin.velocity.locale.ProxyMessages;
import net.prismarin.velocity.queue.QueueManager;
import net.prismarin.velocity.queue.QueueSettings;
import net.prismarin.velocity.server.TravelGate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.helpers.NOPLogger;

class MaintenanceQueueTest {

    private static final MaintenanceTarget SERVER = MaintenanceTarget.server("bw-1");
    private static final MaintenanceTarget GROUP = MaintenanceTarget.group("bedwars");
    private static final QueueTarget ONE = QueueTarget.server("bw-1");
    private static final QueueTarget BEDWARS = QueueTarget.group("bedwars");
    private static final String BYPASS = "prismarin.maintenance.bypass";

    @TempDir
    Path folder;

    private final TestClock clock = new TestClock();
    private final LocalMessageBus bus = new LocalMessageBus("test");
    private final List<Runnable> tasks = new ArrayList<>();
    private final List<QueueLeftEvent> left = new ArrayList<>();
    private TestProxy proxy;
    private QueueManager queue;

    @BeforeEach
    void setUp() {
        proxy = new TestProxy(folder.resolve("a"), new TestDocuments(new JsonFileDocumentStore(
                folder.resolve("data"))), bus, clock).start();
        Scheduler scheduler = mock(Scheduler.class);
        when(scheduler.buildTask(any(), any(Runnable.class))).thenAnswer(call -> {
            tasks.add(call.getArgument(1));
            return mock(Scheduler.TaskBuilder.class, RETURNS_SELF);
        });
        when(proxy.server.getScheduler()).thenReturn(scheduler);
        proxy.events.subscribe(QueueLeftEvent.class, left::add);
        queue = queue(new NetworkStatusService(TestProxy.directory(), bus, ping -> { }));
    }

    private QueueManager queue(NetworkStatusService status) {
        ProxyMessages messages = new ProxyMessages(new YamlLocaleService(folder.resolve("queue"), "en",
                BrandingTags.formatter(Branding.DEFAULT)), Locale.ENGLISH, new PlayerLocaleRegistry());
        QueueManager created = new QueueManager(new Object(), proxy.server, NOPLogger.NOP_LOGGER,
                TestProxy.directory(), status, messages, proxy.events, QueueSettings.standard(),
                folder.resolve(QueueSettings.FILE_NAME), clock);
        tasks.clear();
        created.start(proxy.module.gate(), group -> true);
        return created;
    }

    private NetworkStatusService running(Map<String, Integer> players) {
        NetworkStatusService status = new NetworkStatusService(TestProxy.directory(), bus, Runnable::run, clock,
                (host, port, timeout) -> {
                    throw new IllegalStateException("no server here");
                });
        players.forEach((server, count) -> status.publish(new Heartbeat(server, count, 20, 20D, 1D, 0L, 0L, 0L, "",
                clock.millis(), "WAITING", "")));
        return status;
    }

    @AfterEach
    void tearDown() {
        SocialApi.unregister();
    }

    private void tick() {
        tasks.getFirst().run();
    }

    private void close(MaintenanceTarget target, String reason, Duration length) {
        long now = clock.millis();
        proxy.module.service().open(new MaintenanceOrder(target, "", reason, now,
                length == null ? 0L : now + length.toMillis()), MaintenanceActor.named("Leon")).join();
    }

    private QueueStatus join(TestPlayer player, QueueTarget target) {
        return queue.join(player.id, target).join().status();
    }

    private boolean waits(TestPlayer player) {
        return !queue.positions(player.id).join().isEmpty();
    }

    private List<Reason> reasons() {
        return left.stream().map(QueueLeftEvent::reason).toList();
    }

    private static void party(TestPlayer leader, TestPlayer mate) {
        PartyService parties = mock(PartyService.class);
        Party party = new Party(UUID.randomUUID(), leader.id, List.of(
                new PartyMember(leader.id, leader.name, PartyRole.LEADER),
                new PartyMember(mate.id, mate.name, PartyRole.MEMBER)), Set.of(), PartySettings.DEFAULT);
        when(parties.partyOf(leader.id)).thenReturn(Optional.of(party));
        when(parties.partyOf(mate.id)).thenReturn(Optional.of(party));
        SocialApi.register(null, parties);
    }

    @Test
    void aClosedServerAnswersWithReasonAndEndInsteadOfAPlace() {
        TestPlayer player = proxy.join("Steve", "lobby");
        close(SERVER, "Update", Duration.ofHours(2));

        assertEquals(QueueStatus.MAINTENANCE, join(player, ONE));

        assertFalse(waits(player));
        assertEquals("lobby", player.on());
        List<String> heard = player.heard();
        assertEquals(1, heard.size(), heard.toString());
        assertTrue(heard.getFirst().contains("bw-1 is under maintenance."), heard.toString());
        assertTrue(heard.getFirst().contains("Reason: Update"), heard.toString());
        assertTrue(heard.getFirst().contains("Until: 14:00 (2 h left)"), heard.toString());
    }

    @Test
    void aClosedGroupAnswersForItselfAndForEachOfItsServers() {
        TestPlayer player = proxy.join("Steve", "lobby");
        close(GROUP, "", null);

        assertEquals(QueueStatus.MAINTENANCE, join(player, BEDWARS));
        assertTrue(player.heard().getFirst().contains("Group bedwars is under maintenance."));
        assertEquals(QueueStatus.MAINTENANCE, join(player, ONE));
        assertTrue(player.heard().getFirst().contains("bw-1 is under maintenance."));
        assertEquals(QueueStatus.SENT, join(player, QueueTarget.server("survival")));
    }

    @Test
    void aGroupWhoseServersAreAllClosedOneByOneIsClosedToo() {
        TestPlayer player = proxy.join("Steve", "lobby");
        close(SERVER, "", Duration.ofHours(3));
        close(MaintenanceTarget.server("bw-2"), "Second", Duration.ofHours(1));

        assertEquals(QueueStatus.MAINTENANCE, join(player, BEDWARS));

        String heard = player.heard().getFirst();
        assertTrue(heard.contains("Group bedwars is under maintenance."), heard);
        assertTrue(heard.contains("Until: 13:00 (1 h left)"), heard);
    }

    @Test
    void theMaintenanceComesBeforeAFullServerAndAPausedQueue() {
        TestPlayer player = proxy.join("Steve", "lobby");
        TestPlayer builder = proxy.join("Bob", "lobby", BYPASS);
        queue.joinable("bw-1", false).join();
        queue.joinable("bw-2", false).join();
        queue.pause(BEDWARS, "Leon").join();
        close(GROUP, "", null);

        assertEquals(QueueStatus.MAINTENANCE, join(player, BEDWARS));
        assertEquals(QueueStatus.SENT, join(builder, BEDWARS));

        assertFalse(waits(builder));
        assertEquals("bw-1", builder.on());
        assertEquals("lobby", player.on());
    }

    @Test
    void accessToOneServerOfAClosedGroupLeadsStraightToThatServer() {
        TestPlayer tester = proxy.join("Bob", "lobby");
        close(GROUP, "", null);
        proxy.module.service().grant("Bob", Optional.of(tester.id),
                Optional.of(MaintenanceTarget.server("bw-2")), "Leon").join();

        assertEquals(QueueStatus.SENT, join(tester, BEDWARS));

        assertEquals("bw-2", tester.on());
        assertEquals(QueueStatus.MAINTENANCE, join(tester, ONE));
    }

    @Test
    void whoeverWaitsWhenItStartsLeavesTheQueueWithAMessage() {
        TestPlayer player = proxy.join("Steve", "lobby");
        TestPlayer builder = proxy.join("Bob", "lobby", BYPASS);
        TestPlayer elsewhere = proxy.join("Alex", "lobby");
        QueueTarget survival = QueueTarget.server("survival");
        for (QueueTarget target : List.of(BEDWARS, ONE, survival)) {
            queue.pause(target, "Leon").join();
        }
        join(player, BEDWARS);
        join(builder, ONE);
        join(elsewhere, survival);
        List.of(player, builder, elsewhere).forEach(TestPlayer::heard);

        close(GROUP, "Update", null);
        tick();

        assertFalse(waits(player));
        assertFalse(waits(builder));
        assertTrue(waits(elsewhere));
        assertEquals(List.of(Reason.MAINTENANCE, Reason.MAINTENANCE), reasons());
        List<String> heard = player.heard();
        assertEquals(1, heard.size(), heard.toString());
        assertTrue(heard.getFirst().contains("Group bedwars is now under maintenance, so you left the queue."),
                heard.toString());
        assertTrue(heard.getFirst().contains("Reason: Update"), heard.toString());
        heard = builder.heard();
        assertEquals(1, heard.size(), heard.toString());
        assertTrue(heard.getFirst().contains("bw-1 is now under maintenance and has no queue. You may join directly."),
                heard.toString());
        assertEquals(List.of(), elsewhere.heard());
    }

    @Test
    void thePartyOfWhoeverWaitedHearsItToo() {
        TestPlayer leader = proxy.join("Steve", "lobby");
        TestPlayer mate = proxy.join("Alex", "lobby");
        party(leader, mate);
        queue.pause(ONE, "Leon").join();
        join(leader, ONE);
        assertTrue(waits(mate));
        mate.heard();

        close(SERVER, "", null);
        tick();

        assertFalse(waits(mate));
        assertTrue(mate.heard().getFirst().contains("so you left the queue."));
        assertEquals(List.of(mate.id), left.getFirst().party());
    }

    @Test
    void aGroupWithAnOpenServerKeepsItsQueueAndNeverPicksTheClosedOne() {
        TestPlayer player = proxy.join("Steve", "lobby");
        TestPlayer builder = proxy.join("Bob", "lobby", BYPASS, "prismarin.queue.bypass");
        queue.joinable("bw-2", false).join();
        close(SERVER, "", null);

        assertEquals(QueueStatus.QUEUED, join(player, BEDWARS));
        assertEquals(QueueStatus.SENT, join(builder, BEDWARS));
        assertEquals("bw-2", builder.on());
        tick();
        assertTrue(waits(player));
        assertEquals("lobby", player.on());

        queue.joinable("bw-2", true).join();
        tick();
        assertEquals("bw-2", player.on());
    }

    @Test
    void theLastServerOfAGroupThatClosesEndsTheQueue() {
        TestPlayer player = proxy.join("Steve", "lobby");
        queue.pause(BEDWARS, "Leon").join();
        join(player, BEDWARS);
        close(SERVER, "", null);
        tick();
        assertTrue(waits(player));

        close(MaintenanceTarget.server("bw-2"), "", null);
        tick();

        assertFalse(waits(player));
    }

    @Test
    void afterTheEndPlayersWaitAgainAndNobodyIsStuck() {
        TestPlayer player = proxy.join("Steve", "lobby");
        queue.pause(ONE, "Leon").join();
        join(player, ONE);
        close(SERVER, "", null);
        tick();

        proxy.module.service().end(SERVER, "Leon").join();
        tick();
        assertFalse(waits(player));
        assertEquals(QueueStatus.QUEUED, join(player, ONE));
        queue.resume(ONE, "Leon").join();
        tick();

        assertEquals("bw-1", player.on());
        assertEquals(List.of(Reason.MAINTENANCE), reasons());
    }

    @Test
    void aSendThatNeverAnsweredDoesNotBringThePlaceBack() {
        TestPlayer player = proxy.join("Steve", "lobby");
        proxy.holdConnections = true;
        assertEquals(QueueStatus.SENT, join(player, ONE));

        close(SERVER, "", null);
        clock.advance(Duration.ofSeconds(31));
        tick();

        assertFalse(waits(player));
        assertEquals(List.of(Reason.MAINTENANCE), reasons());
    }

    @Test
    void whoeverIsOfflineLosesThePlaceWithoutAWord() {
        TestPlayer player = proxy.join("Steve", "lobby");
        queue.pause(ONE, "Leon").join();
        join(player, ONE);
        player.disconnected = "";
        queue.onDisconnect(new DisconnectEvent(player.player, DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN));
        player.heard();

        close(SERVER, "", null);
        tick();

        assertFalse(waits(player));
        assertEquals(List.of(), player.heard());
    }

    @Test
    void whoeverTheClosedNetworkSentAwayKeepsNoPlaceButStaffDoes() {
        TestPlayer player = proxy.join("Steve", "lobby");
        TestPlayer staff = proxy.join("Bob", "lobby", BYPASS);
        queue.pause(ONE, "Leon").join();
        join(player, ONE);
        join(staff, ONE);
        close(MaintenanceTarget.NETWORK, "", null);
        tick();
        assertTrue(waits(player));

        for (TestPlayer gone : List.of(player, staff)) {
            gone.disconnected = "";
            queue.onDisconnect(new DisconnectEvent(gone.player, DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN));
        }

        assertFalse(waits(player));
        assertTrue(waits(staff));
    }

    @Test
    void theNextPlayerIsNeverForcedOntoAClosedServer() {
        TestPlayer player = proxy.join("Steve", "lobby");
        queue.pause(BEDWARS, "Leon").join();
        join(player, BEDWARS);
        close(SERVER, "", null);

        assertEquals(Optional.of(player.id), queue.sendNext(BEDWARS).join());

        assertEquals("bw-2", player.on());
    }

    @Test
    void withoutTheQueueModuleTheAnswerIsTheSame() {
        TestPlayer player = proxy.join("Steve", "lobby");
        TestPlayer builder = proxy.join("Bob", "lobby", BYPASS);
        NetworkConnector direct = mock(NetworkConnector.class);
        when(direct.connect(any(), any())).thenReturn(CompletableFuture.completedFuture(true));
        QueueingConnector connector = new QueueingConnector(direct, TestProxy.directory(), Optional::empty,
                proxy.module.gate()::turnedAway);
        close(SERVER, "Update", null);

        QueueResult refused = connector.travel(player.id, ONE).join();
        QueueResult sent = connector.travel(builder.id, ONE).join();

        assertEquals(QueueStatus.MAINTENANCE, refused.status());
        assertEquals(1, player.heard().size());
        assertEquals(QueueStatus.SENT, sent.status());
    }

    @Test
    void aServerThatIsAboutToCloseHasNoQueueAnyMore() {
        TestPlayer player = proxy.join("Steve", "lobby");
        TestPlayer builder = proxy.join("Bob", "lobby", BYPASS);
        queue.pause(ONE, "Leon").join();
        join(player, ONE);
        join(builder, ONE);
        proxy.on(SERVER, Duration.ofMinutes(11), null);
        tick();
        assertTrue(waits(player));
        List.of(player, builder).forEach(TestPlayer::heard);

        clock.advance(Duration.ofMinutes(1));
        tick();

        assertFalse(waits(player));
        assertFalse(waits(builder));
        assertEquals(List.of(Reason.MAINTENANCE, Reason.MAINTENANCE), reasons());
        assertTrue(player.heard().getFirst().contains(
                "bw-1 closes for maintenance in 10 min, so you left the queue."));
        assertTrue(builder.heard().getFirst().contains(
                "bw-1 closes for maintenance in 10 min and has no queue any more. You may join directly."));

        assertEquals(QueueStatus.MAINTENANCE, join(player, ONE));
        assertTrue(player.heard().getFirst().contains("so you can no longer join."));
        assertEquals(QueueStatus.SENT, join(builder, ONE));
        assertEquals("bw-1", builder.on());
        join(player, BEDWARS);
        assertTrue(waits(player) || "bw-2".equals(player.on()));
    }

    private void plugin(String server, boolean closed) {
        assertTrue(proxy.module.service().setServer(server, closed, "Plugin").join());
    }

    @Test
    void aClosureByAPluginOnlyHoldsTheQueue() {
        TestPlayer before = proxy.join("Steve", "lobby");
        TestPlayer after = proxy.join("Alex", "lobby");
        queue.pause(ONE, "Leon").join();
        join(before, ONE);
        plugin("bw-1", true);
        queue.resume(ONE, "Leon").join();
        tick();
        assertEquals(QueueStatus.QUEUED, join(after, ONE));
        clock.advance(Duration.ofMinutes(5));
        tick();
        assertTrue(waits(before));
        assertTrue(waits(after));
        assertEquals("lobby", before.on());
        assertEquals("lobby", after.on());

        plugin("bw-1", false);
        tick();

        assertEquals("bw-1", before.on());
        assertEquals("bw-1", after.on());
        assertEquals(List.of(), reasons());
        assertTrue(before.heard().stream().noneMatch(line -> line.contains("maintenance")));
    }

    @Test
    void whoeverSkipsTheQueueHearsThatAPluginClosedTheServer() {
        TestPlayer player = proxy.join("Steve", "lobby", "prismarin.queue.bypass");
        TestPlayer builder = proxy.join("Bob", "lobby", "prismarin.queue.bypass", BYPASS);
        plugin("bw-1", true);
        plugin("bw-2", true);

        assertEquals(QueueStatus.MAINTENANCE, join(player, ONE));
        assertEquals(QueueStatus.SENT, join(builder, BEDWARS));

        List<String> heard = player.heard();
        assertEquals(1, heard.size(), heard.toString());
        assertTrue(heard.getFirst().endsWith("bw-1 is under maintenance."), heard.toString());
        assertEquals("bw-1", builder.on());
    }

    @Test
    void whenAPluginAndAMaintenanceCloseTheSameServerTheMaintenanceCounts() {
        TestPlayer player = proxy.join("Steve", "lobby");
        queue.pause(ONE, "Leon").join();
        join(player, ONE);
        plugin("bw-1", true);
        tick();
        assertTrue(waits(player));
        player.heard();

        close(GROUP, "Update", Duration.ofHours(1));
        tick();

        assertFalse(waits(player));
        assertEquals(List.of(Reason.MAINTENANCE), reasons());
        assertEquals(QueueStatus.MAINTENANCE, join(player, ONE));
        for (String heard : player.heard()) {
            assertTrue(heard.contains("Reason: Update"), heard);
            assertTrue(heard.contains("Until: 13:00 (1 h left)"), heard);
        }
    }

    @Test
    void aGroupWithOneMaintenanceAndOneClosureByAPluginStillHasItsQueue() {
        TestPlayer player = proxy.join("Steve", "lobby");
        close(SERVER, "", null);
        plugin("bw-2", true);

        assertEquals(QueueStatus.QUEUED, join(player, BEDWARS));
        tick();
        assertTrue(waits(player));
        plugin("bw-2", false);
        tick();

        assertEquals("bw-2", player.on());
    }

    @Test
    void ofSeveralMaintenancesTheOneThatEndsLastIsShown() {
        TestPlayer player = proxy.join("Steve", "lobby");
        close(SERVER, "Short", Duration.ofHours(1));
        close(GROUP, "Long", Duration.ofHours(3));

        assertEquals(QueueStatus.MAINTENANCE, join(player, ONE));

        String heard = player.heard().getFirst();
        assertTrue(heard.contains("Reason: Long"), heard);
        assertTrue(heard.contains("Until: 15:00 (3 h left)"), heard);
    }

    @Test
    void aGroupWithoutAServerThatRunsAndIsOpenHasNone() {
        queue = queue(running(Map.of("bw-1", 0)));
        TestPlayer player = proxy.join("Steve", "lobby");
        plugin("bw-1", true);
        assertEquals(QueueStatus.QUEUED, join(player, BEDWARS));
        queue.leave(player.id).join();
        plugin("bw-1", false);

        close(SERVER, "", null);

        assertEquals(QueueStatus.NO_SERVER, join(player, BEDWARS));
        assertFalse(waits(player));
    }

    private TestPlayer tester(String... permissions) {
        TestPlayer tester = proxy.join("Bob", "lobby", permissions);
        proxy.module.service().grant("Bob", Optional.of(tester.id), Optional.of(SERVER), "Leon").join();
        return tester;
    }

    @Test
    void whoeverHasAccessLandsOnTheMaintenanceWhenAPluginClosedTheOthers() {
        queue = queue(running(Map.of("bw-1", 20, "bw-2", 0)));
        TestPlayer player = proxy.join("Steve", "lobby");
        TestPlayer tester = tester();
        close(SERVER, "", null);
        plugin("bw-2", true);

        assertEquals(QueueStatus.SENT, join(tester, BEDWARS));
        assertEquals(QueueStatus.QUEUED, join(player, BEDWARS));

        assertEquals("bw-1", tester.on());
        assertFalse(waits(tester));
        assertEquals("lobby", player.on());
        assertEquals(QueueStatus.QUEUED, join(tester, BEDWARS));
    }

    @Test
    void whoeverHasAccessLandsOnTheMaintenanceWhenNoOtherServerRuns() {
        queue = queue(running(Map.of("bw-1", 0)));
        TestPlayer player = proxy.join("Steve", "lobby");
        TestPlayer tester = tester();
        close(SERVER, "", null);

        assertEquals(QueueStatus.SENT, join(tester, BEDWARS));
        assertEquals(QueueStatus.NO_SERVER, join(player, BEDWARS));

        assertEquals("bw-1", tester.on());
    }

    @Test
    void whoeverMayOnlyJoinTheMaintenanceStaysOutWhileAPluginClosesItToo() {
        queue = queue(running(Map.of("bw-1", 0)));
        TestPlayer builder = proxy.join("Bob", "lobby", "prismarin.maintenance.join.build");
        proxy.module.service().open(new MaintenanceOrder(GROUP, "build", "New map", clock.millis(), 0L),
                MaintenanceActor.named("Leon")).join();
        plugin("bw-1", true);

        assertEquals(QueueStatus.NO_SERVER, join(builder, BEDWARS));
        assertEquals(QueueStatus.MAINTENANCE, join(builder, ONE));
        assertTrue(builder.heard().getLast().endsWith("bw-1 is under maintenance."));
        plugin("bw-1", false);

        assertEquals(QueueStatus.SENT, join(builder, BEDWARS));
        assertEquals("bw-1", builder.on());
    }

    @Test
    void whoeverSkipsTheQueueLandsOnTheMaintenanceAsTheSecondChoice() {
        queue = queue(running(Map.of("bw-1", 0, "bw-2", 0)));
        TestPlayer tester = tester("prismarin.queue.bypass");
        close(SERVER, "", null);

        assertEquals(QueueStatus.SENT, join(tester, BEDWARS));
        assertEquals("bw-2", tester.on());
        assertEquals(QueueStatus.SENT, join(tester, BEDWARS));
        assertEquals("bw-1", tester.on());
    }

    @Test
    void whoeverHasAccessWaitsForAFullServerThatIsOpen() {
        queue = queue(running(Map.of("bw-1", 0, "bw-2", 20)));
        TestPlayer tester = tester();
        close(SERVER, "", null);

        assertEquals(QueueStatus.QUEUED, join(tester, BEDWARS));

        assertEquals("lobby", tester.on());
    }

    private boolean refused(TestPlayer player, String server) {
        ServerPreConnectEvent event = new ServerPreConnectEvent(player.player, proxy.servers.get(server),
                player.server);
        queue.onPreConnect(event);
        return !event.getResult().isAllowed();
    }

    @Test
    void whoeverHasAccessIsNotHeldBackByAFullServerInMaintenance() {
        queue = queue(running(Map.of("bw-1", 20, "bw-2", 20)));
        TestPlayer player = proxy.join("Steve", "lobby");
        TestPlayer builder = proxy.join("Bob", "lobby", BYPASS);
        assertTrue(refused(player, "bw-1"));
        assertTrue(waits(player));
        assertTrue(refused(builder, "bw-1"));
        queue.leave(builder.id).join();

        close(SERVER, "", null);
        plugin("bw-2", true);

        assertFalse(refused(builder, "bw-1"));
        assertFalse(refused(builder, "bw-2"));
        assertFalse(waits(builder));
    }

    private void whileTheMateMoves(TestPlayer mate, Runnable meanwhile) {
        ConnectionRequestBuilder.Result landed = mock(ConnectionRequestBuilder.Result.class);
        when(landed.isSuccessful()).thenReturn(true);
        List<Runnable> once = new ArrayList<>(List.of(meanwhile));
        ConnectionRequestBuilder request = mock(ConnectionRequestBuilder.class);
        when(request.connect()).thenAnswer(call -> {
            if (!once.isEmpty()) {
                once.removeFirst().run();
            }
            mate.server = proxy.servers.get("bw-1");
            return CompletableFuture.completedFuture(landed);
        });
        when(mate.player.createConnectionRequest(any())).thenReturn(request);
    }

    @Test
    void aServerThatClosesWhileThePartyMovesIsReportedOnceToTheLeader() {
        TestPlayer leader = proxy.join("Steve", "lobby");
        TestPlayer mate = proxy.join("Alex", "lobby");
        party(leader, mate);
        queue.pause(ONE, "Leon").join();
        join(leader, ONE);
        leader.heard();
        whileTheMateMoves(mate, () -> close(SERVER, "Update", null));

        queue.resume(ONE, "Leon").join();
        tick();

        assertFalse(waits(leader));
        assertEquals("lobby", leader.on());
        List<String> heard = leader.heard().stream().filter(line -> line.contains("maintenance")).toList();
        assertEquals(1, heard.size(), heard.toString());
        assertTrue(heard.getFirst().contains("so you left the queue."), heard.toString());
        assertEquals(List.of(Reason.MAINTENANCE), reasons());
    }

    @Test
    void aServerAPluginClosesWhileThePartyMovesLeavesTheLeaderHisPlace() {
        TestPlayer leader = proxy.join("Steve", "lobby");
        TestPlayer mate = proxy.join("Alex", "lobby");
        party(leader, mate);
        queue.pause(ONE, "Leon").join();
        join(leader, ONE);
        leader.heard();
        whileTheMateMoves(mate, () -> plugin("bw-1", true));

        queue.resume(ONE, "Leon").join();
        tick();
        assertTrue(waits(leader));
        assertTrue(leader.heard().stream().noneMatch(line -> line.contains("maintenance")));
        plugin("bw-1", false);
        clock.advance(Duration.ofMinutes(1));
        tick();

        assertEquals("bw-1", leader.on());
        assertEquals(List.of(), reasons());
    }

    @Test
    void aLeaderWhoIsThereAlreadyWhenAPluginClosesTheServerIsNotPulledBackLater() {
        TestPlayer leader = proxy.join("Steve", "lobby");
        TestPlayer mate = proxy.join("Alex", "lobby");
        party(leader, mate);
        queue.pause(ONE, "Leon").join();
        join(leader, ONE);
        whileTheMateMoves(mate, () -> {
            leader.server = proxy.servers.get("bw-1");
            plugin("bw-1", true);
        });

        queue.resume(ONE, "Leon").join();
        tick();

        assertFalse(waits(leader));
        assertFalse(waits(mate));
        assertEquals(List.of(), reasons());
        leader.server = proxy.servers.get("survival");
        plugin("bw-1", false);
        clock.advance(Duration.ofMinutes(1));
        tick();
        assertEquals("survival", leader.on());
    }

    @Test
    void aLeaderWhoLeavesMeanwhileKeepsNoPlaceAfterTheGrace() {
        TestPlayer leader = proxy.join("Steve", "lobby");
        TestPlayer mate = proxy.join("Alex", "lobby");
        party(leader, mate);
        queue.pause(ONE, "Leon").join();
        join(leader, ONE);
        whileTheMateMoves(mate, () -> {
            plugin("bw-1", true);
            leader.disconnected = "";
            queue.onDisconnect(new DisconnectEvent(leader.player, DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN));
        });

        queue.resume(ONE, "Leon").join();
        tick();
        assertTrue(waits(leader));
        clock.advance(Duration.ofHours(1));
        tick();

        assertFalse(waits(leader));
        assertEquals(List.of(Reason.DISCONNECTED), reasons());
    }

    @Test
    void withoutTheQueueModuleATesterReachesTheServerHeMayJoin() {
        TestPlayer tester = proxy.join("Bob", "lobby");
        close(GROUP, "", null);
        proxy.module.service().grant("Bob", Optional.of(tester.id),
                Optional.of(MaintenanceTarget.server("bw-2")), "Leon").join();
        List<String> sent = new ArrayList<>();
        TravelGate gate = proxy.module.gate();
        QueueingConnector connector = new QueueingConnector(new SelectingConnector(TestProxy.directory(),
                running(Map.of("bw-1", 0, "bw-2", 0)), (id, server) -> {
                    sent.add(server);
                    return CompletableFuture.completedFuture(true);
                }, server -> gate.closed(server.name()), (id, server) -> gate.mayJoin(id, server.name())),
                TestProxy.directory(), Optional::empty, gate::turnedAway);

        assertEquals(QueueStatus.SENT, connector.travel(tester.id, BEDWARS).join().status());

        assertEquals(List.of("bw-2"), sent);
    }
}

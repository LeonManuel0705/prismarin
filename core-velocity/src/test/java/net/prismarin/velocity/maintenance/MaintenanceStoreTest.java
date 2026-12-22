package net.prismarin.velocity.maintenance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import net.prismarin.api.admin.MaintenanceChangedEvent;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.api.messaging.MessageBus;
import net.prismarin.shared.messaging.LocalMessageBus;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import net.prismarin.velocity.maintenance.MaintenanceCodec.Document;
import net.prismarin.velocity.maintenance.MaintenancePlan.Answer;
import net.prismarin.velocity.maintenance.MaintenancePlan.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MaintenanceStoreTest {

    private static final MaintenanceTarget SERVER = MaintenanceTarget.server("bw-1");

    @TempDir
    Path folder;

    private final TestClock clock = new TestClock();
    private final LocalMessageBus bus = new LocalMessageBus("test");
    private JsonFileDocumentStore shared;
    private TestProxy first;
    private TestProxy second;

    @BeforeEach
    void setUp() {
        shared = new JsonFileDocumentStore(folder.resolve("data"));
        first = proxy("a", bus);
        second = proxy("b", bus);
    }

    private TestProxy proxy(String name, LocalMessageBus on) {
        return new TestProxy(folder.resolve(name), new TestDocuments(shared), on, clock).start();
    }

    private MaintenanceTransition single(TestProxy proxy) {
        assertEquals(1, proxy.transitions.size(), proxy.transitions.toString());
        return proxy.transitions.getFirst();
    }

    @Test
    void aChangeReachesTheOtherProxyAtOnceWithTheSameTransition() {
        first.on(SERVER, Duration.ZERO, null);

        assertTrue(second.module.access().closed("bw-1"));
        assertEquals(single(first), single(second));
        assertEquals("Leon", single(second).actor());
        assertEquals(1, first.changes.size());
        assertEquals(1, second.changes.size());
        assertEquals(Set.of("bw-1"), second.changes.getFirst().state().servers());
    }

    @Test
    void withoutTheBusTheOtherProxyReadsItWithinHalfAMinute() {
        first = proxy("c", null);
        second = proxy("d", null);
        first.on(SERVER, Duration.ZERO, null);

        TestProxy.seconds(clock, 29, second);
        assertFalse(second.module.access().closed("bw-1"));
        TestProxy.seconds(clock, 1, second);

        assertTrue(second.module.access().closed("bw-1"));
        assertEquals(single(first), single(second));
    }

    @Test
    void twoStartsAtTheSameTimeLeaveOneMaintenance() throws Exception {
        List<Result> results = new ArrayList<>();
        try (ExecutorService threads = Executors.newFixedThreadPool(2)) {
            List<CompletableFuture<Result>> started = new ArrayList<>();
            for (TestProxy proxy : List.of(first, second)) {
                started.add(CompletableFuture.supplyAsync(() -> proxy.on(SERVER, Duration.ZERO, null), threads));
            }
            for (CompletableFuture<Result> result : started) {
                results.add(result.get());
            }
        }

        assertEquals(Set.of(Answer.STARTED, Answer.ALREADY_ACTIVE),
                Set.of(results.get(0).answer(), results.get(1).answer()));
        assertEquals(single(first), single(second));
    }

    @Test
    void aStaleProxyCannotStartWhatIsAlreadyRunning() {
        second = proxy("e", null);
        first.on(SERVER, Duration.ZERO, null);
        assertFalse(second.module.access().closed("bw-1"));

        Result result = second.on(SERVER, Duration.ZERO, null);

        assertEquals(Answer.ALREADY_ACTIVE, result.answer());
        assertTrue(second.module.access().closed("bw-1"));
        assertEquals(single(first), single(second));
    }

    @Test
    void theStateAtStartupIsNoChange() {
        first.on(SERVER, Duration.ZERO, null);
        first.on(MaintenanceTarget.NETWORK, Duration.ofMinutes(5), null);

        TestProxy late = proxy("late", bus);

        assertTrue(late.module.access().closed("bw-1"));
        assertEquals(List.of(), late.transitions);
        assertEquals(List.of(), late.changes);
    }

    @Test
    void theLastStateStaysWhileTheStorageIsDown() {
        first.on(SERVER, Duration.ZERO, null);
        first.documents.down = true;

        TestProxy.seconds(clock, 90, first);

        assertTrue(first.module.access().closed("bw-1"));
        assertThrows(RuntimeException.class, () -> first.on(MaintenanceTarget.NETWORK, Duration.ZERO, null));
        assertFalse(first.module.access().networkClosed());

        second.module.service().off(SERVER, MaintenanceActor.named("Alex")).join();
        assertTrue(first.module.access().closed("bw-1"));
        first.documents.down = false;
        TestProxy.seconds(clock, 30, first);

        assertFalse(first.module.access().closed("bw-1"));
        assertEquals(List.of("started server:bw-1", "ended server:bw-1"), first.transitionTypes());
    }

    @Test
    void aDamagedDocumentIsNeitherAnOpenNetworkNorOverwritten() {
        first.on(MaintenanceTarget.NETWORK, Duration.ZERO, null);
        shared.save("maintenance", "state", "{\"revision\":7}x");

        TestProxy.seconds(clock, 30, first);

        assertTrue(first.module.access().networkClosed());
        assertThrows(RuntimeException.class,
                () -> first.module.service().off(MaintenanceTarget.NETWORK, MaintenanceActor.named("Leon")).join());
        assertTrue(shared.find("maintenance", "state").orElseThrow().contains("7"));
    }

    private MaintenanceBook stored() {
        return MaintenanceCodec.read(shared.find("maintenance", "state").orElse(null)).book();
    }

    private static String document(MaintenanceBook book) {
        return MaintenanceCodec.encode(book, Document.NONE);
    }

    private void theKnownStateReturns(Runnable restore) {
        first.on(SERVER, Duration.ZERO, null);
        long known = stored().revision();
        restore.run();

        TestProxy.seconds(clock, 31, first, second);

        for (TestProxy proxy : List.of(first, second)) {
            assertEquals(Set.of("bw-1"), proxy.module.service().current().servers());
            assertEquals(List.of("started server:bw-1"), proxy.transitionTypes());
            assertEquals(1, proxy.changes.size());
        }
        assertEquals(known + 1L, stored().revision());
        assertEquals(Set.of("bw-1"), stored().state().servers());
        assertTrue(first.warned("The last known state was written back, closed are: server:bw-1"));
        assertFalse(second.warned("written back"));
    }

    @Test
    void aMissingDocumentDoesNotOpenAClosedServer() {
        theKnownStateReturns(() -> shared.delete("maintenance", "state"));
    }

    @Test
    void anOlderStateFromARestoredBackupDoesNotOpenAClosedServer() {
        theKnownStateReturns(() -> shared.save("maintenance", "state", document(MaintenanceBook.EMPTY)));
    }

    @Test
    void anotherStateWithTheSameRevisionLosesAgainstTheKnownOne() {
        theKnownStateReturns(() -> {
            MaintenanceBook other = MaintenancePlan.block(MaintenanceBook.EMPTY, MaintenanceTarget.server("survival"),
                    "API", clock.millis()).book();
            shared.save("maintenance", "state", document(other.at(stored().revision())));
        });
    }

    @Test
    void aBackupFromAMaintenanceDoesNotCloseTheNetworkAgain() {
        first.on(MaintenanceTarget.NETWORK, Duration.ZERO, null);
        String backup = shared.find("maintenance", "state").orElseThrow();
        first.module.service().off(MaintenanceTarget.NETWORK, MaintenanceActor.named("Leon")).join();
        TestPlayer player = first.join("Steve", "survival");
        shared.save("maintenance", "state", backup);

        TestProxy.seconds(clock, 60, first);

        assertFalse(first.module.access().networkClosed());
        assertNull(player.disconnected);
        assertFalse(stored().state().network());
    }

    @Test
    void aCommandAfterARestoreStartsFromTheKnownState() {
        first.on(SERVER, Duration.ZERO, null);
        shared.delete("maintenance", "state");

        assertTrue(first.module.service().setServer("survival", true, "API").join());

        assertEquals(Set.of("bw-1", "survival"), stored().state().servers());
        assertEquals(Set.of("bw-1", "survival"), second.module.service().current().servers());
        assertEquals(List.of("started server:bw-1", "started server:survival"), second.transitionTypes());
    }

    private TestProxy again(boolean down) {
        TestProxy again = new TestProxy(folder.resolve("a"), new TestDocuments(shared), bus, clock);
        again.documents.down = down;
        return again.start();
    }

    @Test
    void aStartWithoutTheStorageKeepsTheLastKnownStateAndRemovesNobody() {
        first.on(MaintenanceTarget.NETWORK, Duration.ZERO, null);
        TestProxy again = again(true);
        TestPlayer player = again.join("Steve", "survival");

        assertTrue(again.module.access().networkClosed());
        assertTrue(again.warned("the last one it knew, closed are: network"));
        TestProxy.seconds(clock, 63, again);
        assertNull(player.disconnected);
        assertEquals(List.of(), player.heard());

        again.documents.down = false;
        TestProxy.seconds(clock, 2, again);
        TestProxy.seconds(clock, 1, again);
        assertTrue(player.heard().getFirst().contains("You will be disconnected in 9 s."));
        TestProxy.seconds(clock, 8, again);
        assertNull(player.disconnected);
        TestProxy.seconds(clock, 1, again);

        assertNotNull(player.disconnected);
    }

    @Test
    void anEndThatPassesWithoutTheStorageOpensTheNetwork() {
        first.on(MaintenanceTarget.NETWORK, Duration.ZERO, Duration.ofSeconds(30));
        TestProxy again = again(true);
        assertTrue(again.warned("To open it anyway, delete maintenance-state.json and restart the proxy"));

        TestProxy.seconds(clock, 29, again);
        assertTrue(again.module.access().networkClosed());
        TestProxy.seconds(clock, 1, again);
        assertFalse(again.module.access().networkClosed());

        again.documents.down = false;
        TestProxy.seconds(clock, 5, again);
        assertFalse(again.module.access().networkClosed());
        assertEquals(List.of("ended network"), again.transitionTypes());
    }

    @Test
    void aMaintenanceInTheLocalFileThatIsOverClosesNothing() {
        first.on(MaintenanceTarget.NETWORK, Duration.ZERO, Duration.ofSeconds(30));
        clock.advance(Duration.ofSeconds(30));

        TestProxy again = again(true);

        assertFalse(again.module.access().networkClosed());
        assertTrue(again.warned("the last one it knew, nothing was closed"));
    }

    @Test
    void aProxyWithoutTheModulesForgetsTheLocalFile() {
        first.on(MaintenanceTarget.NETWORK, Duration.ZERO, null);
        Path file = folder.resolve("a").resolve(MaintenanceBackup.FILE_NAME);
        assertTrue(Files.exists(file));

        new TestProxy(folder.resolve("a"), new TestDocuments(shared), bus, clock, new MaintenanceScope(false, false))
                .start();

        assertFalse(Files.exists(file));
        assertTrue(stored().state().network());
    }

    @Test
    void aStartWithoutTheStorageAndWithoutAnEarlierStateSaysThatItIsUnknown() {
        first.on(SERVER, Duration.ZERO, null);
        TestProxy fresh = new TestProxy(folder.resolve("fresh"), new TestDocuments(shared), null, clock);
        fresh.documents.down = true;
        fresh.start();

        assertFalse(fresh.module.access().closed("bw-1"));
        assertTrue(fresh.warned("it is unknown whether the network is closed and everybody can join"));
        assertThrows(RuntimeException.class, () -> fresh.on(MaintenanceTarget.NETWORK, Duration.ZERO, null));

        fresh.documents.down = false;
        TestProxy.seconds(clock, 5, fresh);

        assertTrue(fresh.module.access().closed("bw-1"));
    }

    @Test
    void aStartWithADamagedDocumentKeepsTheLastKnownStateAndTheDocument() {
        first.on(MaintenanceTarget.NETWORK, Duration.ZERO, null);
        shared.save("maintenance", "state", "{\"revision\":7}x");

        TestProxy again = again(false);
        TestProxy.seconds(clock, 30, again);

        assertTrue(again.module.access().networkClosed());
        assertEquals("{\"revision\":7}x", shared.find("maintenance", "state").orElseThrow());
    }

    @Test
    void aReadableStorageWinsAgainstTheLocalFileAtTheStart() {
        first.on(SERVER, Duration.ZERO, null);
        String closed = shared.find("maintenance", "state").orElseThrow();
        first.documents.down = true;
        second.module.service().off(SERVER, MaintenanceActor.named("Alex")).join();
        String open = shared.find("maintenance", "state").orElseThrow();

        TestProxy behind = again(false);
        assertFalse(behind.module.access().closed("bw-1"));
        assertFalse(behind.warned("older than the last one"));

        behind.on(MaintenanceTarget.NETWORK, Duration.ZERO, null);
        shared.save("maintenance", "state", open);
        TestProxy ahead = again(false);
        assertFalse(ahead.module.access().networkClosed());
        assertTrue(ahead.warned("older than the last one this proxy knew, using the one in the storage."
                + " Closed were: network"));
        assertNotEquals(closed, open);
    }

    @Test
    void aBrokenItemInTheListsIsSkippedAndTheRestCounts() {
        shared.save("maintenance", "state", "{\"revision\":4,\"entries\":[{\"id\":\"x\",\"target\":\"network\","
                + "\"active\":true}],\"access\":[{\"name\":\"Steve\",\"uuid\":\"broken\"},{\"name\":\"Alex\"}],"
                + "\"log\":[{\"type\":\"moved\"}]}");

        TestProxy third = proxy("c", bus);

        assertTrue(third.module.access().networkClosed());
        assertEquals(List.of("Alex"), third.module.service().book().access().stream().map(MaintenanceGrant::name)
                .toList());
        assertTrue(third.warned("Skipped a broken item in the maintenance state, access:"));
        assertTrue(third.warned("Skipped a broken item in the maintenance state, log:"));
    }

    @Test
    void theStateOfANewerVersionIsFollowedButNeverWritten() {
        String newer = "{\"version\":2,\"revision\":4,\"entries\":[{\"id\":\"x\",\"target\":\"network\","
                + "\"active\":true},{\"id\":\"y\",\"target\":\"world:nether\"}],\"rounds\":3}";
        shared.save("maintenance", "state", newer);

        TestProxy.seconds(clock, 30, first);

        assertTrue(first.module.access().networkClosed());
        assertTrue(first.warned("written by a newer PRISMARIN"));
        assertThrows(RuntimeException.class,
                () -> first.module.service().off(MaintenanceTarget.NETWORK, MaintenanceActor.named("Leon")).join());
        assertEquals(newer, shared.find("maintenance", "state").orElseThrow());
    }

    @Test
    void aStateThatChangesBetweenTwoAttemptsIsDecidedByTheLastOne() {
        first.documents.beforeUpdate = () -> second.on(SERVER, Duration.ZERO, null);

        Result result = first.on(SERVER, Duration.ZERO, null);

        assertEquals(Answer.ALREADY_ACTIVE, result.answer());
        assertEquals(single(second), single(first));
        assertEquals(1L, stored().revision());
    }

    @Test
    void aChangeThatWasSavedAlthoughTheAnswerGotLostIsNoFailure() {
        first.documents.failAfterWrite = true;

        assertEquals(Answer.STARTED, first.on(SERVER, Duration.ZERO, null).answer());

        assertEquals(single(first), single(second));
        first.documents.failWrites = true;
        assertThrows(RuntimeException.class, () -> first.on(MaintenanceTarget.NETWORK, Duration.ZERO, null));
        assertFalse(first.module.access().networkClosed());
    }

    @Test
    void aBusThatCannotBeSubscribedDoesNotStopTheRest() {
        MessageBus broken = mock(MessageBus.class);
        doThrow(new IllegalStateException("no connection")).when(broken).subscribe(any(), any());
        TestProxy alone = new TestProxy(folder.resolve("alone"), new TestDocuments(shared), broken, clock).start();
        first.on(MaintenanceTarget.NETWORK, Duration.ZERO, null);

        TestProxy.seconds(clock, 30, alone);

        assertTrue(alone.module.access().networkClosed());
        assertTrue(alone.warned("they are read every 30 s instead"));
    }

    private static void eventually(BooleanSupplier condition) throws InterruptedException {
        for (int round = 0; round < 500 && !condition.getAsBoolean(); round++) {
            Thread.sleep(10L);
        }
        assertTrue(condition.getAsBoolean());
    }

    @Test
    void aHandlerThatWaitsForAMaintenanceCallBlocksNothing() throws Exception {
        try (ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor()) {
            first.threads = threads;
            ProxyMaintenance service = first.module.service();
            first.events.subscribe(MaintenanceChangedEvent.class, event -> {
                if (event.state().network()) {
                    service.setNetwork(false, "Handler").join();
                }
            });

            assertTrue(service.setNetwork(true, "API").get(5, TimeUnit.SECONDS));

            eventually(() -> first.changes.size() == 2);
            assertEquals(List.of(true, false), first.changes.stream().map(event -> event.state().network()).toList());
            assertFalse(first.module.access().networkClosed());
        }
    }

    @Test
    void aSlowHandlerDelaysOnlyTheEventsAndTheyKeepTheirOrder() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        try (ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor()) {
            first.threads = threads;
            ProxyMaintenance service = first.module.service();
            first.events.subscribe(MaintenanceChangedEvent.class, event -> {
                try {
                    release.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });

            for (int round = 0; round < 3; round++) {
                assertTrue(service.setServer("bw-1", true, "API").get(5, TimeUnit.SECONDS));
                assertTrue(service.setServer("bw-1", false, "API").get(5, TimeUnit.SECONDS));
            }
            assertFalse(first.module.access().closed("bw-1"));
            release.countDown();

            eventually(() -> first.changes.size() == 6);
            assertEquals(List.of("started server:bw-1", "ended server:bw-1", "started server:bw-1",
                    "ended server:bw-1", "started server:bw-1", "ended server:bw-1"), first.transitionTypes());
        }
    }

    @Test
    void aHandlerThatFailsDoesNotTurnASavedChangeIntoAFailure() {
        first.events.subscribe(MaintenanceTransition.class, event -> {
            throw new NoClassDefFoundError("gone");
        });

        assertTrue(first.module.service().setNetwork(true, "API").join());

        assertTrue(second.module.access().networkClosed());
        assertEquals(1, first.changes.size());
    }

    @Test
    void anAnswerThatWaitsForALaterCallDoesNotStopTheCalls() throws Exception {
        CountDownLatch begin = new CountDownLatch(1);
        try (ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor()) {
            first.threads = task -> threads.execute(() -> {
                try {
                    begin.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                task.run();
            });
            ProxyMaintenance service = first.module.service();
            CompletableFuture<Result> opened = service.open(new MaintenanceOrder(SERVER, "", "", clock.millis(), 0L),
                    MaintenanceActor.named("Leon"));
            CompletableFuture<Result> ended = service.off(SERVER, MaintenanceActor.named("Leon"));
            CompletableFuture<Answer> answer = opened.thenApply(result ->
                    ended.orTimeout(5, TimeUnit.SECONDS).join().answer());
            begin.countDown();

            assertEquals(Answer.ENDED, answer.get(10, TimeUnit.SECONDS));
        }
    }

    @Test
    void callsRunInTheOrderTheyWereMade() throws Exception {
        try (ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor()) {
            first.threads = threads;
            ProxyMaintenance service = first.module.service();
            CompletableFuture<Boolean> last = CompletableFuture.completedFuture(true);
            for (int round = 0; round < 50; round++) {
                service.setNetwork(true, "API");
                last = service.setNetwork(false, "API");
            }

            assertTrue(last.get(10, TimeUnit.SECONDS));

            assertFalse(first.module.access().networkClosed());
            assertFalse(stored().state().network());
        }
    }

    @Test
    void aModuleThatIsOffHidesItsPartButKeepsItInTheStorage() {
        TestProxy servers = new TestProxy(folder.resolve("servers"), new TestDocuments(shared), bus, clock,
                new MaintenanceScope(false, true)).start();
        first.on(MaintenanceTarget.NETWORK, Duration.ZERO, null);
        first.on(SERVER, Duration.ZERO, null);

        assertFalse(servers.module.access().networkClosed());
        assertTrue(servers.module.access().closed("bw-1"));
        assertEquals(List.of("started server:bw-1"), servers.transitionTypes());

        servers.module.service().off(SERVER, MaintenanceActor.named("Leon")).join();

        assertTrue(first.module.access().networkClosed());
        assertFalse(first.module.access().closed("bw-1"));
    }

    @Test
    void theOwnAnnouncementAndOldOnesAreNotReadAgain() {
        first.on(SERVER, Duration.ZERO, null);
        first.documents.down = true;

        bus.publish(MaintenanceStore.CHANNEL, "{\"origin\":\"x\",\"revision\":1}");
        bus.publish(MaintenanceStore.CHANNEL, "nonsense");

        assertTrue(first.module.access().closed("bw-1"));
    }
}

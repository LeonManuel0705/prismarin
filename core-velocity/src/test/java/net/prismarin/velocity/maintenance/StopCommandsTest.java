// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.prismarin.api.admin.MaintenanceSchedule;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.api.messaging.MessageBus;
import net.prismarin.shared.admin.AuditLog;
import net.prismarin.shared.maintenance.StopJob;
import net.prismarin.shared.maintenance.StopJob.State;
import net.prismarin.shared.maintenance.StopJobs;
import net.prismarin.shared.maintenance.StopWire;
import net.prismarin.shared.messaging.LocalMessageBus;
import net.prismarin.shared.network.MaintenanceWire;
import net.prismarin.shared.storage.DocumentStore;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StopCommandsTest {

    private static final MaintenanceTarget SERVER = MaintenanceTarget.server("bw-1");
    private static final MaintenanceTarget GROUP = MaintenanceTarget.group("bedwars");
    private static final String YAML = """
            timezone: UTC
            stop-commands:
              network: save-all
              group:bedwars: [save-all, stop]
              server:bw-2: restart
            """;

    private static final String UNREAD = "The answers to the stop commands could not be read";

    @TempDir
    Path folder;

    private final TestClock clock = new TestClock();
    private final LocalMessageBus storageBus = new LocalMessageBus("proxies");
    private final LocalMessageBus redis = new LocalMessageBus("redis");
    private final List<String> published = new ArrayList<>();
    private JsonFileDocumentStore shared;
    private StopJobs jobs;
    private TestProxy proxy;

    @BeforeEach
    void setUp() {
        shared = new JsonFileDocumentStore(folder.resolve("data"));
        jobs = new StopJobs(shared);
        proxy = proxy("a", storageBus, redis).start();
    }

    private TestProxy proxy(String name, LocalMessageBus storage, LocalMessageBus backends) {
        TestProxy created = new TestProxy(folder.resolve(name), new TestDocuments(shared), storage, clock);
        created.backends = backends;
        created.yaml = YAML;
        return created;
    }

    private List<String> offered() {
        return TestProxy.SERVERS.stream().flatMap(server -> jobs.find(server).stream())
                .map(job -> job.server() + " " + job.commands()).toList();
    }

    private StopJob take(String server) {
        StopJob job = jobs.take(server, clock.millis()).orElseThrow();
        assertTrue(jobs.stands(job));
        return job;
    }

    private List<String> audited(TestProxy on, String target) {
        return on.audit.latest(target, 20).join().stream().map(AuditLog.Entry::details)
                .filter(details -> details.startsWith("stop commands")).toList();
    }

    @Test
    void theMostSpecificEntryRunsOnEachServerOfTheTarget() {
        proxy.on(MaintenanceTarget.NETWORK, Duration.ZERO, null);

        assertEquals(List.of("lobby [save-all]", "lobby-2 [save-all]", "bw-1 [save-all, stop]", "bw-2 [restart]",
                "survival [save-all]"), offered());
    }

    @Test
    void onlyTheServersOfTheTargetRunSomething() {
        proxy.on(SERVER, Duration.ZERO, null);

        assertEquals(List.of("bw-1 [save-all, stop]"), offered());
        assertEquals("Leon", jobs.find("bw-1").orElseThrow().actor());
    }

    @Test
    void aPlannedOneRunsThemAtTheStartAndNotBefore() {
        proxy.on(SERVER, Duration.ofSeconds(20), null);
        TestProxy.seconds(clock, 19, proxy);
        assertEquals(List.of(), offered());

        TestProxy.seconds(clock, 2, proxy);

        assertEquals(List.of("bw-1 [save-all, stop]"), offered());
    }

    @Test
    void twoProxiesThatSeeTheStartOfferThemOnce() {
        TestProxy second = proxy("b", storageBus, redis).start();
        List<StopJob> taken = new ArrayList<>();
        redis.subscribe(MaintenanceWire.CHANNEL, message -> {
            if (message.payloadJson().contains(MaintenanceWire.LOOK)) {
                jobs.take("bw-1", clock.millis()).ifPresent(taken::add);
            }
        });
        proxy.on(SERVER, Duration.ofSeconds(5), null);

        TestProxy.seconds(clock, 10, proxy, second);

        assertEquals(1, taken.size());
        jobs.finish(taken.getFirst(), State.DONE, "");
        TestProxy.seconds(clock, 60, proxy, second);
        assertEquals(List.of(), offered());
        assertEquals(1, audited(proxy, "server:bw-1").size());
    }

    @Test
    void whatRanIsLoggedAndTheJobIsGone() {
        proxy.on(SERVER, Duration.ZERO, null);
        jobs.finish(take("bw-1"), State.DONE, "");

        TestProxy.seconds(clock, 1, proxy);

        assertEquals(List.of("stop commands of bw-1 ran: save-all, stop"), audited(proxy, "server:bw-1"));
        assertEquals(List.of(), offered());
        assertEquals(0, proxy.warnings("stop commands"));
    }

    @Test
    void aProblemOnTheServerIsAWarning() {
        proxy.on(GROUP, Duration.ZERO, null);
        jobs.finish(take("bw-1"), State.DONE, "these are unknown there or failed: stop");
        jobs.finish(take("bw-2"), State.REFUSED, "the module netexec is off there");

        TestProxy.seconds(clock, 1, proxy);

        assertEquals(1, proxy.warnings("the stop commands of bw-1 ran, but these are unknown there or failed: stop"));
        assertEquals(1, proxy.warnings("the stop commands of bw-2 were refused: the module netexec is off there"));
        assertEquals(2, audited(proxy, "group:bedwars").size());
    }

    @Test
    void aServerThatNeverAnswersIsWithdrawnAfterHalfAMinute() {
        proxy.on(SERVER, Duration.ZERO, null);
        TestProxy.seconds(clock, 29, proxy);
        assertEquals(0, proxy.warnings("were not acknowledged"));

        TestProxy.seconds(clock, 1, proxy);

        assertEquals(1, proxy.warnings("the stop commands of bw-1 were not acknowledged"));
        assertEquals(Optional.empty(), jobs.take("bw-1", clock.millis()));
        TestProxy.seconds(clock, 60, proxy);
        assertEquals(1, audited(proxy, "server:bw-1").size());
    }

    @Test
    void aServerThatDiedAfterTakingThemDoesNotGetThemAgain() {
        proxy.on(SERVER, Duration.ZERO, null);
        TestProxy.seconds(clock, 20, proxy);
        take("bw-1");

        TestProxy.seconds(clock, 30, proxy);
        assertEquals(0, proxy.warnings("were taken but not confirmed"));
        TestProxy.seconds(clock, 1, proxy);
        assertEquals(1, proxy.warnings("were taken but not confirmed"));
        assertEquals(Optional.empty(), jobs.take("bw-1", clock.millis()));
        TestProxy.seconds(clock, 600, proxy);

        assertEquals(1, audited(proxy, "server:bw-1").size());
        assertEquals(List.of(), offered());
    }

    @Test
    void anAnswerThatComesAfterTheWarningIsStillLogged() {
        proxy.on(SERVER, Duration.ZERO, null);
        StopJob job = take("bw-1");
        TestProxy.seconds(clock, 200, proxy);
        assertEquals(1, proxy.warnings("were taken but not confirmed"));

        jobs.finish(job, State.DONE, "");
        TestProxy.seconds(clock, 10, proxy);

        assertEquals(List.of("stop commands of bw-1 ran after all: save-all, stop",
                "stop commands of bw-1 were taken but not confirmed: save-all, stop"),
                audited(proxy, "server:bw-1"));
        assertEquals(List.of(), offered());
    }

    @Test
    void anOutageWarnsOnceAndDoesNotKeepAReportedJob() {
        proxy.on(SERVER, Duration.ZERO, null);
        StopJob job = take("bw-1");
        TestProxy.seconds(clock, 40, proxy);
        assertEquals(1, proxy.warnings("were taken but not confirmed"));

        proxy.documents.down = true;
        TestProxy.seconds(clock, 700, proxy);
        assertEquals(1, proxy.warnings(UNREAD));
        proxy.documents.down = false;
        jobs.finish(job, State.DONE, "");
        TestProxy.seconds(clock, 20, proxy);

        assertEquals(1, audited(proxy, "server:bw-1").size());
    }

    @Test
    void aSecondOutageWarnsAgain() {
        proxy.on(SERVER, Duration.ZERO, null);
        for (int outage = 1; outage <= 2; outage++) {
            proxy.documents.down = true;
            TestProxy.seconds(clock, 5, proxy);
            assertEquals(outage, proxy.warnings(UNREAD));
            proxy.documents.down = false;
            TestProxy.seconds(clock, 1, proxy);
        }
    }

    private DocumentStore watched() {
        shared = new JsonFileDocumentStore(folder.resolve("watched-data"));
        jobs = new StopJobs(shared);
        DocumentStore store = spy(shared);
        proxy = new TestProxy(folder.resolve("watched"), new TestDocuments(store), new LocalMessageBus("watched"),
                clock);
        proxy.yaml = YAML;
        proxy.start();
        return store;
    }

    @Test
    void aJobThatCannotBeReadDoesNotHoldUpTheOthers() {
        DocumentStore store = watched();
        int outages = 0;
        for (String broken : List.of("bw-1", "bw-2")) {
            doThrow(new IllegalStateException("broken")).when(store).find("maintenance-jobs", broken);
            proxy.on(GROUP, Duration.ZERO, null);
            String other = broken.equals("bw-1") ? "bw-2" : "bw-1";
            jobs.finish(take(other), State.DONE, "");
            TestProxy.seconds(clock, 5, proxy);

            assertTrue(audited(proxy, "group:bedwars").getFirst().startsWith("stop commands of " + other + " ran"));
            assertEquals(++outages, proxy.warnings(UNREAD));
            doCallRealMethod().when(store).find("maintenance-jobs", broken);
            TestProxy.seconds(clock, 40, proxy);
            proxy.module.service().off(GROUP, MaintenanceActor.named("Leon")).join();
        }
    }

    @Test
    void aReportedJobIsOnlyReadEveryTenSeconds() {
        DocumentStore store = watched();
        proxy.on(SERVER, Duration.ZERO, null);
        take("bw-1");
        TestProxy.seconds(clock, 40, proxy);
        clearInvocations(store);

        TestProxy.seconds(clock, 100, proxy);

        verify(store, times(10)).find("maintenance-jobs", "bw-1");
    }

    @Test
    void whatWasCalledOffBeforeTheServerLookedNoLongerStands() {
        proxy.on(SERVER, Duration.ZERO, null);
        proxy.module.service().off(SERVER, MaintenanceActor.named("Leon")).join();
        StopJob job = jobs.take("bw-1", clock.millis()).orElseThrow();

        assertFalse(jobs.stands(job));

        jobs.finish(job, State.OVER, "");
        TestProxy.seconds(clock, 1, proxy);
        assertEquals(List.of("stop commands of bw-1 did not run, the maintenance was over: save-all, stop"),
                audited(proxy, "server:bw-1"));
    }

    @Test
    void aMaintenanceMissedCompletelyRunsNothing() {
        proxy.on(SERVER, Duration.ofSeconds(20), Duration.ofSeconds(20));
        clock.advance(Duration.ofHours(1));

        TestProxy.seconds(clock, 1, proxy);

        assertEquals(List.of(), offered());
        assertEquals(List.of("scheduled server:bw-1", "ended server:bw-1"), proxy.phaseIds());
    }

    @Test
    void aClosureByAPluginRunsNothing() {
        proxy.module.service().setServer("bw-1", true, "Reset").join();

        assertEquals(List.of(), offered());
    }

    @Test
    void whatAGameServerSchedulesRunsNothingButStillMovesPlayers() {
        TestPlayer player = proxy.join("Steve", "bw-1");
        proxy.module.service().forBackends().schedule(MaintenanceSchedule.of(SERVER), "bw-2").join();

        TestProxy.seconds(clock, 15, proxy);

        assertEquals(List.of(), offered());
        assertEquals("lobby", player.on());
        TestProxy second = proxy("b", storageBus, redis).start();
        assertTrue(second.module.service().book().entry(SERVER).orElseThrow().remote());
    }

    @Test
    void aPluginOfTheProxyThatSchedulesRunsThem() {
        proxy.module.service().schedule(MaintenanceSchedule.of(SERVER), "Reset").join();

        assertEquals(List.of("bw-1 [save-all, stop]"), offered());
    }

    @Test
    void aServerThatAlreadyRanThemUnderAnotherMaintenanceDoesNotRunThemAgain() {
        proxy.on(SERVER, Duration.ZERO, null);
        jobs.finish(take("bw-1"), State.DONE, "");
        TestProxy.seconds(clock, 1, proxy);

        proxy.on(GROUP, Duration.ZERO, null);

        assertEquals(List.of("bw-2 [restart]"), offered());
        proxy.module.service().off(SERVER, MaintenanceActor.named("Leon")).join();
        proxy.on(SERVER, Duration.ZERO, null);
        assertEquals(List.of("bw-2 [restart]"), offered());
    }

    @Test
    void aNewMaintenanceRunsThemAgain() {
        for (int round = 0; round < 2; round++) {
            proxy.on(SERVER, Duration.ZERO, null);
            assertEquals(List.of("bw-1 [save-all, stop]"), offered());
            jobs.finish(take("bw-1"), State.DONE, "");
            TestProxy.seconds(clock, 1, proxy);
            proxy.module.service().off(SERVER, MaintenanceActor.named("Leon")).join();
        }
        assertEquals(2, audited(proxy, "server:bw-1").size());
    }

    @Test
    void withoutRedisAndWithoutASharedStorageOneLineSaysSo() {
        TestProxy alone = proxy("alone", null, null).start();

        alone.on(GROUP, Duration.ZERO, null);
        TestProxy.seconds(clock, 40, alone);

        assertEquals(1, alone.warnings("The stop commands for the maintenance of group:bedwars do not run"));
        assertEquals(List.of(), offered());
        assertEquals(List.of(), audited(alone, "group:bedwars"));
    }

    @Test
    void withOnlyRedisTheyGoOverTheirOwnChannelAndWaitForTheAnswer() {
        redis.subscribe(StopWire.CHANNEL, message -> published.add(message.payloadJson()));
        TestProxy alone = proxy("alone", null, redis).start();

        alone.on(GROUP, Duration.ZERO, null);

        assertEquals(2, published.size());
        StopJob first = StopWire.decode(published.getFirst());
        assertEquals("bw-1", first.server());
        assertEquals(State.PENDING, first.state());
        assertEquals(List.of(), offered());
        redis.publish(StopWire.CHANNEL, StopWire.encode(first.with(State.DONE, "")));
        redis.publish(StopWire.CHANNEL, StopWire.encode(first.with(State.DONE, "")));
        assertEquals(List.of("stop commands of bw-1 ran: save-all, stop"), audited(alone, "group:bedwars"));
        TestProxy.seconds(clock, 31, alone);
        assertEquals(1, alone.warnings("the stop commands of bw-2 were not acknowledged"));
        assertEquals(2, audited(alone, "group:bedwars").size());
    }

    @Test
    void overRedisTheyExpireWithTheWaitAndALateAnswerStillCounts() {
        redis.subscribe(StopWire.CHANNEL, message -> published.add(message.payloadJson()));
        TestProxy alone = proxy("alone", null, redis).start();
        alone.on(GROUP, Duration.ZERO, null);
        StopJob first = StopWire.decode(published.getFirst());
        StopJob second = StopWire.decode(published.getLast());
        assertEquals(clock.millis() + StopCommands.ANSWER_MILLIS, first.expires());
        TestProxy.seconds(clock, 31, alone);
        assertEquals(2, alone.warnings("were not acknowledged"));

        clock.advance(Duration.ofSeconds(1));
        redis.publish(StopWire.CHANNEL, StopWire.encode(first.with(State.DONE, "")));
        redis.publish(StopWire.CHANNEL, StopWire.encode(second.with(State.REFUSED, "they came too late")));

        assertEquals("stop commands of bw-1 ran after all: save-all, stop",
                audited(alone, "group:bedwars").getFirst());
        assertEquals(3, audited(alone, "group:bedwars").size());
    }

    @Test
    void withoutASharedStorageTheWaitForALateAnswerEndsQuietly() {
        TestProxy alone = proxy("alone", null, redis).start();
        alone.on(SERVER, Duration.ZERO, null);
        TestProxy.seconds(clock, 31, alone);
        assertEquals(1, alone.warnings("were not acknowledged"));

        clock.advance(Duration.ofMillis(StopCommands.WATCH_MILLIS));
        TestProxy.seconds(clock, 3, alone);

        assertEquals(0, alone.warnings(UNREAD));
    }

    @Test
    void aBusThatCannotBeSubscribedDoesNotStopTheModule() {
        MessageBus broken = mock(MessageBus.class);
        doThrow(new IllegalStateException("no connection")).when(broken).subscribe(any(), any());
        TestProxy alone = proxy("alone", null, null);
        alone.backends = broken;

        alone.start();
        alone.on(SERVER, Duration.ZERO, null);

        assertEquals(1, alone.warnings("The answers of the game servers to stop commands cannot be received"));
        assertTrue(alone.module.access().closed("bw-1"));
    }

    @Test
    void theCommandNeverTravelsInTheNews() {
        redis.subscribe(MaintenanceWire.CHANNEL, message -> published.add(message.payloadJson()));

        proxy.on(GROUP, Duration.ZERO, null);

        assertTrue(published.stream().anyMatch(message -> message.contains(MaintenanceWire.LOOK)));
        assertTrue(published.stream().noneMatch(message -> message.contains("save-all")
                || message.contains("restart")));
    }

    @Test
    void aClaimThatCannotBeWrittenRunsNothing() {
        proxy.on(SERVER, Duration.ofSeconds(5), null);
        TestProxy.seconds(clock, 4, proxy);
        proxy.events.subscribe(MaintenanceTransition.class, transition -> proxy.documents.failWrites = true);

        TestProxy.seconds(clock, 2, proxy);

        assertEquals(1, proxy.warnings("they could not be claimed"));
        assertEquals(List.of(), offered());
    }
}

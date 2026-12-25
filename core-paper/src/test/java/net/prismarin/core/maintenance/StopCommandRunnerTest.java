// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.maintenance;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.prismarin.shared.maintenance.StopJob;
import net.prismarin.shared.maintenance.StopJob.State;
import net.prismarin.shared.maintenance.StopJobs;
import net.prismarin.shared.storage.DocumentStore;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StopCommandRunnerTest {

    private static final long NOW = 1_000_000L;

    @TempDir
    Path folder;

    private final List<String> ran = new ArrayList<>();
    private final List<String> unknown = new ArrayList<>();
    private final List<String> logged = new ArrayList<>();
    private final Logger logger = Logger.getAnonymousLogger();
    private JsonFileDocumentStore documents;
    private StopJobs jobs;

    @BeforeEach
    void setUp() {
        documents = new JsonFileDocumentStore(folder);
        jobs = new StopJobs(documents);
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                logged.add(record.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
    }

    private StopCommandRunner runner(StopJobs from, boolean allowed) {
        return new StopCommandRunner("BW-1", from, allowed, job -> {
            ran.addAll(job.commands());
            return CompletableFuture.completedFuture(unknown);
        }, Runnable::run, Clock.fixed(Instant.ofEpochMilli(NOW), ZoneOffset.UTC), logger);
    }

    private static StopJob job(String maintenance, String server) {
        return StopJob.pending(maintenance, server, List.of("save-all", "stop"), "Leon", NOW + 120_000L);
    }

    private void active(String maintenance, boolean active) {
        documents.save(StopJobs.STATE_COLLECTION, StopJobs.STATE_DOCUMENT, "{\"entries\":[{\"id\":\"" + maintenance
                + "\",\"active\":" + active + ",\"claims\":[\"stop:bw-1\"]}]}");
    }

    private State state() {
        return jobs.find("bw-1").orElseThrow().state();
    }

    private static void ticks(StopCommandRunner runner, int count) {
        for (int tick = 0; tick < count; tick++) {
            runner.tick();
        }
    }

    @Test
    void aSignalRunsTheJobAtOnceAndOnlyOnce() {
        StopCommandRunner runner = runner(jobs, true);
        active("m-1", true);
        jobs.offer(job("m-1", "bw-1"));
        runner.tick();
        assertEquals(List.of(), ran);

        runner.look();
        runner.tick();
        assertEquals(List.of("save-all", "stop"), ran);
        runner.look();
        ticks(runner, 40);
        StopCommandRunner restarted = runner(jobs, true);
        restarted.look();
        ticks(restarted, 20);

        assertEquals(List.of("save-all", "stop"), ran);
        assertEquals(State.DONE, state());
    }

    @Test
    void withoutASignalTheStorageIsReadEveryTenSeconds() {
        StopCommandRunner runner = runner(jobs, true);
        active("m-1", true);
        jobs.offer(job("m-1", "bw-1"));

        ticks(runner, StopCommandRunner.POLL_TICKS - 1);
        assertEquals(List.of(), ran);
        ticks(runner, 1);

        assertEquals(List.of("save-all", "stop"), ran);
    }

    @Test
    void aMaintenanceThatIsOverRunsNothing() {
        StopCommandRunner runner = runner(jobs, true);
        active("m-1", false);
        jobs.offer(job("m-1", "bw-1"));

        runner.look();
        runner.tick();

        assertEquals(List.of(), ran);
        assertEquals(State.OVER, state());
    }

    @Test
    void aJobWithoutItsMaintenanceIsNotBelieved() {
        StopCommandRunner runner = runner(jobs, true);
        active("another", true);
        jobs.offer(job("m-1", "bw-1"));

        runner.look();
        runner.tick();

        assertEquals(List.of(), ran);
        assertEquals(State.OVER, state());
    }

    @Test
    void withoutTheModuleTheServerRefuses() {
        StopCommandRunner runner = runner(jobs, false);
        active("m-1", true);
        jobs.offer(job("m-1", "bw-1"));

        runner.look();
        runner.tick();

        assertEquals(List.of(), ran);
        assertEquals(State.REFUSED, state());
        assertEquals("the module netexec is off there", jobs.find("bw-1").orElseThrow().note());
    }

    @Test
    void aCommandTheServerDoesNotKnowIsReported() {
        unknown.add("stop");
        StopCommandRunner runner = runner(jobs, true);
        active("m-1", true);
        jobs.offer(job("m-1", "bw-1"));

        runner.look();
        runner.tick();

        assertEquals("these are unknown there or failed: stop", jobs.find("bw-1").orElseThrow().note());
    }

    @Test
    void theJobOfAnotherServerStaysWhereItIs() {
        StopCommandRunner runner = runner(jobs, true);
        jobs.offer(job("m-1", "bw-2"));

        runner.look();
        runner.tick();

        assertEquals(List.of(), ran);
        assertEquals(Optional.of(State.PENDING), jobs.find("bw-2").map(StopJob::state));
    }

    @Test
    void aStorageThatCannotBeReadIsReportedOnceAndTriedAgain() {
        AtomicBoolean down = new AtomicBoolean(true);
        DocumentStore shaky = (DocumentStore) Proxy.newProxyInstance(DocumentStore.class.getClassLoader(),
                new Class<?>[]{DocumentStore.class}, (proxy, method, arguments) -> {
                    if (down.get()) {
                        throw new IllegalStateException("storage is down");
                    }
                    return method.invoke(documents, arguments);
                });
        StopCommandRunner runner = runner(new StopJobs(shaky), true);
        active("m-1", true);
        jobs.offer(job("m-1", "bw-1"));

        ticks(runner, 3 * StopCommandRunner.POLL_TICKS);
        assertEquals(List.of("The stop commands of a maintenance could not be read, trying again"), logged);
        down.set(false);
        ticks(runner, StopCommandRunner.POLL_TICKS);

        assertEquals(List.of("save-all", "stop"), ran);
    }

    @Test
    void overRedisTheSameMaintenanceRunsOnceAndIsAnswered() {
        StopCommandRunner runner = runner(null, true);
        List<StopJob> answers = new ArrayList<>();

        runner.received(job("m-1", "bw-1"), answers::add);
        runner.received(job("m-1", "bw-1"), answers::add);
        runner.received(job("m-1", "bw-2"), answers::add);
        runner.received(job("m-3", "bw-1").with(State.DONE, ""), answers::add);

        assertEquals(List.of("save-all", "stop"), ran);
        assertEquals(List.of(job("m-1", "bw-1").with(State.DONE, "")), answers);
        runner.received(job("m-2", "bw-1"), answers::add);
        assertEquals(4, ran.size());
    }

    @Test
    void overRedisWhatComesTooLateIsRefusedAndNeverRuns() {
        StopCommandRunner runner = runner(null, true);
        List<StopJob> answers = new ArrayList<>();
        StopJob late = StopJob.pending("m-1", "bw-1", List.of("stop"), "Leon", NOW);

        runner.received(late, answers::add);

        assertEquals(List.of(), ran);
        assertEquals(List.of(late.with(State.REFUSED, "they came too late, or the clock there is wrong")), answers);
        assertEquals(1, logged.size());
        runner.received(StopJob.pending("m-2", "bw-1", List.of("stop"), "Leon", NOW + 1L), answers::add);
        assertEquals(List.of("stop"), ran);
    }

    @Test
    void overRedisAServerWithoutTheModuleRefuses() {
        List<StopJob> answers = new ArrayList<>();

        runner(null, false).received(job("m-1", "bw-1"), answers::add);

        assertEquals(List.of(), ran);
        assertEquals(State.REFUSED, answers.getFirst().state());
    }
}

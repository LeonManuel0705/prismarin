// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.maintenance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.UnaryOperator;
import net.prismarin.shared.maintenance.StopJob.State;
import net.prismarin.shared.storage.DocumentStore;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StopJobsTest {

    private static final long NOW = 1_000_000L;

    @TempDir
    Path folder;

    private JsonFileDocumentStore documents;
    private StopJobs jobs;

    @BeforeEach
    void setUp() {
        documents = new JsonFileDocumentStore(folder);
        jobs = new StopJobs(documents);
    }

    private static StopJob job(String maintenance) {
        return StopJob.pending(maintenance, "BW-1", List.of("save-all", "stop"), "Leon", NOW + 120_000L);
    }

    private void state(String entries) {
        documents.save(StopJobs.STATE_COLLECTION, StopJobs.STATE_DOCUMENT, "{\"entries\":[" + entries + "]}");
    }

    @Test
    void aJobIsTakenOnce() {
        jobs.offer(job("m-1"));

        assertEquals(Optional.of(job("m-1").with(State.TAKEN, "")), jobs.take("bw-1", NOW));
        assertEquals(Optional.empty(), jobs.take("bw-1", NOW));
        assertEquals(Optional.empty(), jobs.take("bw-2", NOW));
    }

    private StopJobs between(Runnable attempts) {
        AtomicReference<Runnable> between = new AtomicReference<>(attempts);
        return new StopJobs((DocumentStore) Proxy.newProxyInstance(DocumentStore.class.getClassLoader(),
                new Class<?>[]{DocumentStore.class}, (proxy, method, arguments) -> {
                    if (method.getName().equals("update")) {
                        documents.find((String) arguments[0], (String) arguments[1])
                                .ifPresent(((UnaryOperator<String>) arguments[2])::apply);
                        between.getAndSet(() -> { }).run();
                    }
                    return method.invoke(documents, arguments);
                }));
    }

    @Test
    void aJobThatTwoTakeAtTheSameTimeGoesToOneOfThem() {
        jobs.offer(job("m-1"));
        List<StopJob> first = new ArrayList<>();

        Optional<StopJob> second = between(() -> jobs.take("bw-1", NOW).ifPresent(first::add)).take("bw-1", NOW);

        assertEquals(1, first.size());
        assertEquals(Optional.empty(), second);
        jobs.offer(job("m-2"));
        assertEquals(Optional.of(job("m-2").with(State.TAKEN, "")), between(() -> { }).take("bw-1", NOW));
    }

    @Test
    void aJobThatIsTooOldIsNotTaken() {
        jobs.offer(job("m-1"));

        assertEquals(Optional.empty(), jobs.take("bw-1", NOW + 120_000L));
    }

    @Test
    void aWithdrawnJobCannotBeTakenAndATakenOneNotWithdrawn() {
        jobs.offer(job("m-1"));
        assertFalse(jobs.withdraw("m-2", "bw-1"));
        assertTrue(jobs.withdraw("m-1", "bw-1"));
        assertEquals(Optional.empty(), jobs.take("bw-1", NOW));

        jobs.offer(job("m-1"));
        jobs.take("bw-1", NOW);
        assertFalse(jobs.withdraw("m-1", "bw-1"));
    }

    @Test
    void anAnswerOnlyCountsForTheJobThatWasTaken() {
        jobs.offer(job("m-1"));
        jobs.finish(job("m-1"), State.DONE, "");
        assertEquals(State.PENDING, jobs.find("bw-1").orElseThrow().state());
        jobs.take("bw-1", NOW);
        jobs.finish(job("m-2"), State.DONE, "");
        assertEquals(State.TAKEN, jobs.find("bw-1").orElseThrow().state());

        jobs.finish(job("m-1"), State.DONE, "note");

        assertEquals(job("m-1").with(State.DONE, "note"), jobs.find("bw-1").orElseThrow());
        jobs.remove(job("m-1").with(State.DONE, "note"));
        assertEquals(Optional.empty(), jobs.find("bw-1"));
    }

    @Test
    void aJobOnlyStandsWithAnActiveMaintenanceThatClaimedThisServer() {
        String claimed = "\"claims\":[\"stop:bw-1\"]";
        assertFalse(jobs.stands(job("m-1")));
        state("{\"id\":\"m-1\",\"active\":true," + claimed + "}");
        assertTrue(jobs.stands(job("m-1")));
        assertFalse(jobs.stands(job("m-2")));
        state("{\"id\":\"m-1\",\"active\":false," + claimed + "}");
        assertFalse(jobs.stands(job("m-1")));
        state("{\"id\":\"m-1\",\"active\":true,\"claims\":[\"stop:bw-2\"]}");
        assertFalse(jobs.stands(job("m-1")));
        state("{\"id\":\"m-1\",\"active\":true}");
        assertFalse(jobs.stands(job("m-1")));
        state("");
        assertFalse(jobs.stands(job("m-1")));
    }

    @Test
    void theWireKeepsEveryField() {
        StopJob job = job("m-1").with(State.REFUSED, "off");

        assertEquals(job, StopWire.decode(StopWire.encode(job)));
        assertThrows(RuntimeException.class, () -> StopWire.decode("{\"state\":\"later\"}"));
    }

    @Test
    void aBrokenDocumentIsNoJob() {
        documents.save(StopJobs.COLLECTION, "bw-1", "{\"maintenance\":\"m-1\"}");

        assertEquals(Optional.empty(), jobs.find("bw-1"));
        assertEquals(Optional.empty(), jobs.take("bw-1", NOW));
    }
}

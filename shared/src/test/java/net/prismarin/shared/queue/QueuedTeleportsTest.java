// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.queue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import net.prismarin.api.queue.QueueTarget;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class QueuedTeleportsTest {

    private static final String TO_SURVIVAL = "{\"kind\":\"home\",\"name\":\"base\",\"target\":\"server:survival-2\","
            + "\"expires\":1000}";

    @TempDir
    Path directory;

    private JsonFileDocumentStore documents;
    private final UUID player = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        documents = new JsonFileDocumentStore(directory);
    }

    @Test
    void leavingTheQueueOfTheTargetRemovesThePendingTeleport() {
        documents.save(QueuedTeleports.COLLECTION, player.toString(), TO_SURVIVAL);

        assertTrue(QueuedTeleports.cancel(documents, player, QueueTarget.server("Survival-2")));
        assertEquals(Optional.empty(), documents.find(QueuedTeleports.COLLECTION, player.toString()));
        assertFalse(QueuedTeleports.cancel(documents, player, QueueTarget.server("survival-2")));
    }

    @Test
    void aPlaceGivenUpBeforeTheTeleportWasWrittenLeavesItAlone() {
        String fresh = "{\"kind\":\"home\",\"name\":\"base\",\"target\":\"server:survival-2\","
                + "\"expires\":900000,\"written\":300000}";
        documents.save(QueuedTeleports.COLLECTION, player.toString(), fresh);

        assertFalse(QueuedTeleports.cancel(documents, player, QueueTarget.server("survival-2"), 299_999L));
        assertEquals(Optional.of(fresh), documents.find(QueuedTeleports.COLLECTION, player.toString()));
        assertTrue(QueuedTeleports.cancel(documents, player, QueueTarget.server("survival-2"), 300_000L));
        assertEquals(Optional.empty(), documents.find(QueuedTeleports.COLLECTION, player.toString()));
    }

    @Test
    void aTeleportWithoutWriteTimeCountsAsOld() {
        documents.save(QueuedTeleports.COLLECTION, player.toString(), TO_SURVIVAL);

        assertEquals(0L, QueuedTeleports.written(TO_SURVIVAL));
        assertTrue(QueuedTeleports.cancel(documents, player, QueueTarget.server("survival-2"), 1L));
    }

    @Test
    void anExtendedTeleportKeepsItsWriteTime() {
        documents.save(QueuedTeleports.COLLECTION, player.toString(), "{\"kind\":\"home\",\"name\":\"base\","
                + "\"target\":\"server:survival-2\",\"expires\":1000,\"written\":400}");

        assertTrue(QueuedTeleports.extend(documents, player, QueueTarget.server("survival-2"), 500L));
        assertEquals(400L, QueuedTeleports.written(
                documents.find(QueuedTeleports.COLLECTION, player.toString()).orElseThrow()));
    }

    @Test
    void leavingAnotherQueueKeepsIt() {
        documents.save(QueuedTeleports.COLLECTION, player.toString(), TO_SURVIVAL);

        assertFalse(QueuedTeleports.cancel(documents, player, QueueTarget.group("survival-2")));
        assertFalse(QueuedTeleports.cancel(documents, player, QueueTarget.server("lobby-1")));
        assertFalse(QueuedTeleports.cancel(documents, UUID.randomUUID(), QueueTarget.server("survival-2")));
        assertEquals(Optional.of(TO_SURVIVAL), documents.find(QueuedTeleports.COLLECTION, player.toString()));
    }

    @Test
    void aRetryOfTheSameQueueKeepsTheTeleportValid() {
        documents.save(QueuedTeleports.COLLECTION, player.toString(), TO_SURVIVAL);

        assertTrue(QueuedTeleports.extend(documents, player, QueueTarget.server("Survival-2"), 500L));
        String stored = documents.find(QueuedTeleports.COLLECTION, player.toString()).orElseThrow();
        assertEquals("{\"kind\":\"home\",\"name\":\"base\",\"target\":\"server:survival-2\","
                + "\"expires\":600500}", stored);
        assertTrue(QueuedTeleports.extend(documents, player, QueueTarget.server("survival-2"), 100L));
        assertEquals(Optional.of(stored), documents.find(QueuedTeleports.COLLECTION, player.toString()));
    }

    @Test
    void aTeleportThatRanOutWhileThePlayerWaitedStaysExpired() {
        documents.save(QueuedTeleports.COLLECTION, player.toString(), TO_SURVIVAL);

        assertFalse(QueuedTeleports.extend(documents, player, QueueTarget.server("survival-2"), 1000L));
        assertFalse(QueuedTeleports.extend(documents, player, QueueTarget.server("survival-2"), 5000L));
        assertEquals(Optional.of(TO_SURVIVAL), documents.find(QueuedTeleports.COLLECTION, player.toString()));
        assertTrue(QueuedTeleports.extend(documents, player, QueueTarget.server("survival-2"), 999L));
    }

    @Test
    void anotherQueueOrNoTeleportIsNotExtended() {
        documents.save(QueuedTeleports.COLLECTION, player.toString(), TO_SURVIVAL);

        assertFalse(QueuedTeleports.extend(documents, player, QueueTarget.group("survival-2"), 500L));
        assertFalse(QueuedTeleports.extend(documents, player, QueueTarget.server("lobby-1"), 500L));
        assertEquals(Optional.of(TO_SURVIVAL), documents.find(QueuedTeleports.COLLECTION, player.toString()));
        UUID nobody = UUID.randomUUID();
        assertFalse(QueuedTeleports.extend(documents, nobody, QueueTarget.server("survival-2"), 500L));
        assertEquals(Optional.empty(), documents.find(QueuedTeleports.COLLECTION, nobody.toString()));
        documents.save(QueuedTeleports.COLLECTION, nobody.toString(), "not json");
        assertFalse(QueuedTeleports.extend(documents, nobody, QueueTarget.server("survival-2"), 500L));
        assertEquals(Optional.of("not json"), documents.find(QueuedTeleports.COLLECTION, nobody.toString()));
        documents.save(QueuedTeleports.COLLECTION, nobody.toString(), "{\"target\":\"server:survival-2\"}");
        assertFalse(QueuedTeleports.extend(documents, nobody, QueueTarget.server("survival-2"), 500L));
    }

    @Test
    void anUnreadableTeleportGoesWithAnyQueue() {
        assertTrue(QueuedTeleports.through("not json", QueueTarget.group("bedwars")));
        assertTrue(QueuedTeleports.through("{\"target\":\"planet:mars\"}", QueueTarget.group("bedwars")));
        assertTrue(QueuedTeleports.through("{\"target\":7}", QueueTarget.group("bedwars")));
        assertTrue(QueuedTeleports.through("[]", QueueTarget.group("bedwars")));
        assertTrue(QueuedTeleports.through("{\"target\":\"group:Survival\"}", QueueTarget.group("survival")));
        assertFalse(QueuedTeleports.through("{\"target\":\"group:survival\"}", QueueTarget.server("survival")));
    }
}

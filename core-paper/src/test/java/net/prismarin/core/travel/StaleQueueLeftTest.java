// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.travel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import net.prismarin.api.queue.QueueLeftEvent;
import net.prismarin.api.queue.QueueTarget;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.api.teleport.TeleportKind;
import net.prismarin.shared.queue.QueuedTeleports;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StaleQueueLeftTest {

    private static final NetworkLocation ARENA = new NetworkLocation("game", "world", 0.5, 64, 0.5, 0f, 0f);
    private static final TravelSettings PAID = new TravelSettings(3, 30, true, true, 25L, "coins");
    private static final QueueTarget GAME = QueueTarget.server("game");
    private static final long WRITTEN = 9_000_000L;

    @TempDir
    Path directory;

    private JsonFileDocumentStore documents;
    private PendingTeleports pendings;
    private final UUID player = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        documents = new JsonFileDocumentStore(directory);
        pendings = new PendingTeleports(documents);
    }

    @Test
    void aWrittenTeleportRemembersWhenItWasWritten() {
        long before = System.currentTimeMillis();
        pendings.write(player, warp(before + 60_000L));
        long after = System.currentTimeMillis();

        long written = QueuedTeleports.written(stored());
        assertTrue(written >= before && written <= after, Long.toString(written));
        assertTrue(pendings.extend(player, before + 600_000L));
        assertEquals(written, QueuedTeleports.written(stored()));
    }

    @Test
    void aPlaceThatRanOutBeforeTheTeleportWasWrittenDoesNotRemoveIt() {
        long gone = System.currentTimeMillis() - 1_000L;
        pendings.write(player, warp(gone + 600_000L));

        assertFalse(QueuedTeleports.cancel(documents, player, GAME, gone));
        assertTrue(pendings.find(player).isPresent());
        assertTrue(QueuedTeleports.cancel(documents, player, GAME, Long.MAX_VALUE));
        assertEquals(Optional.empty(), pendings.find(player));
    }

    @Test
    void aDisconnectReportedForAPlayerWhoIsOnThisServerIsStale() {
        assertEquals(OptionalLong.empty(), TravelService.dropsPending(QueueLeftEvent.Reason.DISCONNECTED, true, true,
                OptionalLong.of(WRITTEN)));
        assertEquals(OptionalLong.empty(), TravelService.dropsPending(QueueLeftEvent.Reason.DISCONNECTED, true, true,
                OptionalLong.empty()));
    }

    @Test
    void theServerAPlayerIsOnDropsHisTeleportThroughTheQueueAndThatOfTheMembersLeavingWithHim() {
        for (QueueLeftEvent.Reason reason : QueueLeftEvent.Reason.values()) {
            assertEquals(OptionalLong.of(Long.MAX_VALUE), TravelService.dropsPending(reason, false, true,
                    OptionalLong.empty()), reason.id());
            if (reason != QueueLeftEvent.Reason.DISCONNECTED) {
                assertEquals(OptionalLong.of(Long.MAX_VALUE), TravelService.dropsPending(reason, true, true,
                        OptionalLong.of(WRITTEN)), reason.id());
            }
        }
    }

    @Test
    void aServerThePlayerIsNotOnDropsOnlyTheTeleportItWrote() {
        for (QueueLeftEvent.Reason reason : QueueLeftEvent.Reason.values()) {
            assertEquals(OptionalLong.of(WRITTEN), TravelService.dropsPending(reason, true, false,
                    OptionalLong.of(WRITTEN)), reason.id());
            assertEquals(OptionalLong.of(WRITTEN), TravelService.dropsPending(reason, false, false,
                    OptionalLong.of(WRITTEN)), reason.id());
            assertEquals(OptionalLong.empty(), TravelService.dropsPending(reason, true, false,
                    OptionalLong.empty()), reason.id());
        }
    }

    @Test
    void theCutoffOfTheWritingServerSparesATeleportAnotherServerWroteLater() {
        pendings.write(player, warp(WRITTEN + 600_000L), WRITTEN);

        assertTrue(pendings.cancel(player, GAME, WRITTEN));
        pendings.write(player, warp(WRITTEN + 600_000L), WRITTEN + 1L);
        assertFalse(pendings.cancel(player, GAME, WRITTEN));
        assertEquals(WRITTEN + 1L, QueuedTeleports.written(stored()));
    }

    private PendingTeleport warp(long expiresAt) {
        return PendingTeleport.to(TeleportKind.WARP, "arena", ArrivalText.PLAIN, ARENA, PAID, expiresAt);
    }

    private String stored() {
        return documents.find(PendingTeleports.COLLECTION, player.toString()).orElseThrow();
    }
}

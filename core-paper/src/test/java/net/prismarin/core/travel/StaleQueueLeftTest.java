package net.prismarin.core.travel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Optional;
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
        assertFalse(TravelService.dropsPending(QueueLeftEvent.Reason.DISCONNECTED, true, true));
        assertFalse(TravelService.dropsPending(QueueLeftEvent.Reason.DISCONNECTED, true, false));
        assertTrue(TravelService.dropsPending(QueueLeftEvent.Reason.DISCONNECTED, false, true));
        assertFalse(TravelService.dropsPending(QueueLeftEvent.Reason.DISCONNECTED, false, false));
    }

    @Test
    void otherReasonsStillDropTheTeleportOfAPlayerHereOrWrittenHere() {
        for (QueueLeftEvent.Reason reason : QueueLeftEvent.Reason.values()) {
            if (reason == QueueLeftEvent.Reason.DISCONNECTED) {
                continue;
            }
            assertTrue(TravelService.dropsPending(reason, true, false), reason.id());
            assertTrue(TravelService.dropsPending(reason, false, true), reason.id());
            assertFalse(TravelService.dropsPending(reason, false, false), reason.id());
        }
    }

    private PendingTeleport warp(long expiresAt) {
        return PendingTeleport.to(TeleportKind.WARP, "arena", ArrivalText.PLAIN, ARENA, PAID, expiresAt);
    }

    private String stored() {
        return documents.find(PendingTeleports.COLLECTION, player.toString()).orElseThrow();
    }
}

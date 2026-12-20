package net.prismarin.core.travel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import net.prismarin.api.queue.QueueTarget;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.api.teleport.TeleportKind;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PendingTeleportsTest {

    private static final NetworkLocation HOME = new NetworkLocation("survival-1", "world", 12.5, 70, -4.25, 180f,
            12.5f);
    private static final TravelSettings PAID = new TravelSettings(3, 30, true, true, 50L, "gems");
    private static final long NOW = 1_000_000L;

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
    void aPendingTeleportSurvivesTheStorage() {
        PendingTeleport pending = PendingTeleport.to(TeleportKind.HOME, "base", HOME, PAID, NOW + 60_000L);

        pendings.write(player, pending);

        assertEquals(Optional.of(pending), pendings.find(player));
        assertEquals(QueueTarget.server("survival-1"), pending.target());
        assertEquals(50L, pending.cost());
        assertEquals("gems", pending.currency());
        assertEquals(30, pending.cooldownSeconds());
    }

    @Test
    void onlyTheTargetServerTakesItAndOnlyOnce() {
        pendings.write(player, PendingTeleport.to(TeleportKind.HOME, "base", HOME, PAID, NOW + 60_000L));

        assertEquals(Optional.empty(), pendings.take(player, "lobby", "lobby", NOW));
        assertTrue(pendings.find(player).isPresent());
        Optional<PendingTeleport> taken = pendings.take(player, "Survival-1", "survival", NOW);
        assertEquals(Optional.of("base"), taken.map(PendingTeleport::name));
        assertEquals(Optional.empty(), pendings.take(player, "survival-1", "survival", NOW));
        assertEquals(Optional.empty(), pendings.find(player));
    }

    @Test
    void aSpawnTeleportArrivesOnAnyServerOfTheGroup() {
        pendings.write(player, PendingTeleport.toSpawn(TeleportKind.SPAWN, "", QueueTarget.group("survival"),
                TravelSettings.defaults("coins"), NOW + 60_000L));

        assertEquals(Optional.empty(), pendings.take(player, "lobby", "lobby", NOW));
        PendingTeleport taken = pendings.take(player, "survival-7", "survival", NOW).orElseThrow();
        assertEquals(Optional.empty(), taken.location());
        assertEquals(TeleportKind.SPAWN, taken.kind());
    }

    @Test
    void anExpiredTeleportIsDroppedOnRead() {
        pendings.write(player, PendingTeleport.to(TeleportKind.HOME, "base", HOME, PAID, NOW + 60_000L));

        assertEquals(Optional.empty(), pendings.take(player, "survival-1", "survival", NOW + 60_000L));
        assertEquals(Optional.empty(), pendings.find(player));
    }

    @Test
    void aQueuedTeleportWaitsLongerButNothingComesBack() {
        assertFalse(pendings.extend(player, NOW + PendingTeleports.QUEUED_MILLIS));
        assertEquals(Optional.empty(), pendings.find(player));

        pendings.write(player, PendingTeleport.to(TeleportKind.HOME, "base", HOME, PAID, NOW + 60_000L));
        assertTrue(pendings.extend(player, NOW + PendingTeleports.QUEUED_MILLIS));
        assertEquals(NOW + PendingTeleports.QUEUED_MILLIS, pendings.find(player).orElseThrow().expiresAt());
        assertTrue(pendings.take(player, "survival-1", "survival", NOW + 300_000L).isPresent());
    }

    @Test
    void leavingAQueueCancelsOnlyTheTeleportThroughIt() {
        pendings.write(player, PendingTeleport.to(TeleportKind.HOME, "base", HOME, PAID, NOW + 60_000L));

        assertFalse(pendings.cancel(player, QueueTarget.group("survival")));
        assertFalse(pendings.cancel(player, QueueTarget.server("lobby")));
        assertTrue(pendings.find(player).isPresent());
        assertTrue(pendings.cancel(player, QueueTarget.server("Survival-1")));
        assertEquals(Optional.empty(), pendings.find(player));
        assertFalse(pendings.cancel(player, QueueTarget.server("survival-1")));
    }

    @Test
    void brokenDocumentsAreIgnored() {
        documents.save(PendingTeleports.COLLECTION, player.toString(), "{\"kind\":\"bed\",\"target\":\"server:x\"}");
        assertEquals(Optional.empty(), pendings.take(player, "x", "default", NOW));
        assertEquals(Optional.empty(), documents.find(PendingTeleports.COLLECTION, player.toString()));
        documents.save(PendingTeleports.COLLECTION, player.toString(), "not json");
        assertEquals(Optional.empty(), pendings.find(player));
        pendings.delete(player);
        assertEquals(Optional.empty(), documents.find(PendingTeleports.COLLECTION, player.toString()));
    }
}

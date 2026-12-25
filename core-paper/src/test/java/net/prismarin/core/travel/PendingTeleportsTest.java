// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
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
import net.prismarin.shared.queue.QueuedTeleports;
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
        PendingTeleport pending = base();

        pendings.write(player, pending);

        assertEquals(Optional.of(pending), pendings.find(player));
        assertEquals(QueueTarget.server("survival-1"), pending.target());
        assertEquals(50L, pending.cost());
        assertEquals("gems", pending.currency());
        assertEquals(30, pending.cooldownSeconds());
    }

    @Test
    void theArrivalTextTravelsWithTheTeleport() {
        PendingTeleport warp = PendingTeleport.to(TeleportKind.WARP, "market",
                ArrivalText.shown("<gold>Market</gold>"), HOME, PAID, NOW + 60_000L);
        pendings.write(player, warp);
        assertEquals(Optional.of(ArrivalText.shown("<gold>Market</gold>")),
                pendings.find(player).map(PendingTeleport::arrival));

        PendingTeleport home = PendingTeleport.to(TeleportKind.HOME, "base", ArrivalText.ownedBy("Steve"), HOME,
                PAID.free(), NOW + 60_000L);
        pendings.write(player, home);
        PendingTeleport found = pendings.find(player).orElseThrow();
        assertEquals(ArrivalText.ownedBy("Steve"), found.arrival());
        assertEquals("teleport.arrived.home-other", found.arrival().key(found.kind()));
        assertEquals(0L, found.cost());
        assertEquals(ArrivalText.ownedBy("Steve"), found.expiringAt(NOW + 1L).arrival());
    }

    @Test
    void anOldTeleportWithoutArrivalTextStaysPlain() {
        documents.save(PendingTeleports.COLLECTION, player.toString(), "{\"kind\":\"home\",\"name\":\"base\","
                + "\"target\":\"server:survival-1\",\"expires\":" + (NOW + 60_000L) + "}");

        assertEquals(Optional.of(ArrivalText.PLAIN), pendings.find(player).map(PendingTeleport::arrival));
    }

    @Test
    void onlyTheTargetServerTakesItAndOnlyOnce() {
        pendings.write(player, base());

        assertEquals(Optional.empty(), pendings.take(player, "lobby", "lobby", NOW));
        assertTrue(pendings.find(player).isPresent());
        Optional<PendingTeleport> taken = pendings.take(player, "Survival-1", "survival", NOW);
        assertEquals(Optional.of("base"), taken.map(PendingTeleport::name));
        assertEquals(Optional.empty(), pendings.take(player, "survival-1", "survival", NOW));
        assertEquals(Optional.empty(), pendings.find(player));
    }

    @Test
    void aSpawnTeleportArrivesOnAnyServerOfTheGroup() {
        pendings.write(player, PendingTeleport.toSpawn(TeleportKind.SPAWN, "", ArrivalText.PLAIN,
                QueueTarget.group("survival"), TravelSettings.defaults("coins"), NOW + 60_000L));

        assertEquals(Optional.empty(), pendings.take(player, "lobby", "lobby", NOW));
        PendingTeleport taken = pendings.take(player, "survival-7", "survival", NOW).orElseThrow();
        assertEquals(Optional.empty(), taken.location());
        assertEquals(TeleportKind.SPAWN, taken.kind());
    }

    @Test
    void anExpiredTeleportIsDroppedOnRead() {
        pendings.write(player, base());

        assertEquals(Optional.empty(), pendings.take(player, "survival-1", "survival", NOW + 60_000L));
        assertEquals(Optional.empty(), pendings.find(player));
    }

    @Test
    void aQueuedTeleportWaitsLongerButNothingComesBack() {
        assertFalse(pendings.extend(player, NOW + PendingTeleports.QUEUED_MILLIS));
        assertEquals(Optional.empty(), pendings.find(player));

        pendings.write(player, base());
        assertTrue(pendings.extend(player, NOW + PendingTeleports.QUEUED_MILLIS));
        assertEquals(NOW + PendingTeleports.QUEUED_MILLIS, pendings.find(player).orElseThrow().expiresAt());
        assertTrue(pendings.take(player, "survival-1", "survival", NOW + 300_000L).isPresent());
    }

    @Test
    void theProxyKeepsATeleportValidWhileThePlayerWaitsForAnotherTry() {
        pendings.write(player, base());

        assertTrue(QueuedTeleports.extend(documents, player, QueueTarget.server("survival-1"), NOW));
        assertEquals(Optional.of(base().expiringAt(NOW + PendingTeleports.QUEUED_MILLIS)), pendings.find(player));
        assertTrue(pendings.take(player, "survival-1", "survival", NOW + 300_000L).isPresent());
    }

    @Test
    void theUnsafeFlagOfTheSourceTravelsWithTheTeleport() {
        QueueTarget survival = QueueTarget.group("survival");
        TravelRequest spawn = new TravelRequest(TeleportKind.SPAWN, "", new TravelRequest.ServerSpawn(survival),
                PAID, PlaceRules.EVERYWHERE, "", true, null, ArrivalText.PLAIN);
        pendings.write(player, PendingTeleport.of(spawn, survival, PAID, NOW + 60_000L));

        PendingTeleport found = pendings.find(player).orElseThrow();
        assertTrue(found.unsafe());
        assertEquals(Optional.empty(), found.location());
        assertEquals(survival, found.target());
        assertEquals(TeleportKind.SPAWN, found.kind());
        assertTrue(found.expiringAt(NOW + 1L).unsafe());

        TravelRequest home = new TravelRequest(TeleportKind.HOME, "base", new TravelRequest.Exact(HOME), PAID, null,
                null, false, null, ArrivalText.ownedBy("Steve"));
        pendings.write(player, PendingTeleport.of(home, QueueTarget.server("survival-1"), PAID.free(),
                NOW + 60_000L));

        found = pendings.find(player).orElseThrow();
        assertFalse(found.unsafe());
        assertEquals(Optional.of(HOME), found.location());
        assertEquals(0L, found.cost());
        assertEquals(ArrivalText.ownedBy("Steve"), found.arrival());
        assertFalse(documents.find(PendingTeleports.COLLECTION, player.toString()).orElseThrow().contains("unsafe"));
    }

    @Test
    void leavingAQueueCancelsOnlyTheTeleportThroughIt() {
        pendings.write(player, base());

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

    private static PendingTeleport base() {
        return PendingTeleport.to(TeleportKind.HOME, "base", ArrivalText.PLAIN, HOME, PAID, NOW + 60_000L);
    }
}

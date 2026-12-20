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
    void leavingAnotherQueueKeepsIt() {
        documents.save(QueuedTeleports.COLLECTION, player.toString(), TO_SURVIVAL);

        assertFalse(QueuedTeleports.cancel(documents, player, QueueTarget.group("survival-2")));
        assertFalse(QueuedTeleports.cancel(documents, player, QueueTarget.server("lobby-1")));
        assertFalse(QueuedTeleports.cancel(documents, UUID.randomUUID(), QueueTarget.server("survival-2")));
        assertEquals(Optional.of(TO_SURVIVAL), documents.find(QueuedTeleports.COLLECTION, player.toString()));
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

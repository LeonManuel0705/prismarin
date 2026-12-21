package net.prismarin.core.travel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.UUID;
import net.prismarin.api.queue.QueueTarget;
import org.junit.jupiter.api.Test;

class PendingWritesTest {

    private static final long NOW = 1_000_000L;

    private final PendingWrites written = new PendingWrites();
    private final UUID player = UUID.randomUUID();

    @Test
    void theSourceServerKnowsTheQueueOfItsTeleport() {
        written.remember(player, QueueTarget.server("survival-1"), NOW + 60_000L, NOW);

        assertTrue(written.through(player, QueueTarget.server("Survival-1"), NOW));
        assertFalse(written.through(player, QueueTarget.group("survival-1"), NOW));
        assertFalse(written.through(player, QueueTarget.server("lobby"), NOW));
        assertFalse(written.through(UUID.randomUUID(), QueueTarget.server("survival-1"), NOW));
    }

    @Test
    void anExpiredOrForgottenTeleportIsNoLongerOurs() {
        written.remember(player, QueueTarget.group("survival"), NOW + 60_000L, NOW);

        assertTrue(written.through(player, QueueTarget.group("survival"), NOW + 59_999L));
        assertFalse(written.through(player, QueueTarget.group("survival"), NOW + 60_000L));
        assertFalse(written.through(player, QueueTarget.group("survival"), NOW));

        written.remember(player, QueueTarget.group("survival"), NOW + 60_000L, NOW);
        written.forget(player);
        assertFalse(written.through(player, QueueTarget.group("survival"), NOW));
    }

    @Test
    void waitingInTheQueueKeepsItLonger() {
        written.extend(player, NOW + PendingTeleports.QUEUED_MILLIS);
        assertFalse(written.through(player, QueueTarget.group("survival"), NOW));

        written.remember(player, QueueTarget.group("survival"), NOW + 60_000L, NOW);
        written.extend(player, NOW + PendingTeleports.QUEUED_MILLIS);
        assertTrue(written.through(player, QueueTarget.group("survival"), NOW + 300_000L));
    }

    @Test
    void onlyATeleportWaitingInItsQueueCountsAsQueued() {
        written.remember(player, QueueTarget.server("survival-1"), NOW + 60_000L, NOW);
        assertEquals(Optional.empty(), written.queued(player, NOW));

        written.extend(player, NOW + PendingTeleports.QUEUED_MILLIS);
        assertEquals(Optional.of(QueueTarget.server("survival-1")), written.queued(player, NOW));
        assertEquals(Optional.empty(), written.queued(UUID.randomUUID(), NOW));
        assertEquals(Optional.empty(), written.queued(player, NOW + PendingTeleports.QUEUED_MILLIS));

        written.remember(player, QueueTarget.group("survival"), NOW + 60_000L, NOW);
        written.extend(player, NOW + PendingTeleports.QUEUED_MILLIS);
        written.remember(player, QueueTarget.group("skyblock"), NOW + 60_000L, NOW);
        assertEquals(Optional.empty(), written.queued(player, NOW));
        written.extend(player, NOW + PendingTeleports.QUEUED_MILLIS);
        written.forget(player);
        assertEquals(Optional.empty(), written.queued(player, NOW));
    }

    @Test
    void aNewTeleportReplacesTheOldOne() {
        written.remember(player, QueueTarget.server("survival-1"), NOW + 60_000L, NOW);
        written.remember(player, QueueTarget.group("skyblock"), NOW + 60_000L, NOW);

        assertFalse(written.through(player, QueueTarget.server("survival-1"), NOW));
        assertTrue(written.through(player, QueueTarget.group("skyblock"), NOW));
        written.clear();
        assertFalse(written.through(player, QueueTarget.group("skyblock"), NOW));
    }
}

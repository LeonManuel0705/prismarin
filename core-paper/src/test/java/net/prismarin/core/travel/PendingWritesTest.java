// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.travel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.OptionalLong;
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

        assertEquals(OptionalLong.of(NOW), written.through(player, QueueTarget.server("Survival-1"), NOW + 1L));
        assertFalse(written.through(player, QueueTarget.group("survival-1"), NOW).isPresent());
        assertFalse(written.through(player, QueueTarget.server("lobby"), NOW).isPresent());
        assertFalse(written.through(UUID.randomUUID(), QueueTarget.server("survival-1"), NOW).isPresent());
    }

    @Test
    void anExpiredOrForgottenTeleportIsNoLongerOurs() {
        written.remember(player, QueueTarget.group("survival"), NOW + 60_000L, NOW);

        assertTrue(written.through(player, QueueTarget.group("survival"), NOW + 59_999L).isPresent());
        assertFalse(written.through(player, QueueTarget.group("survival"), NOW + 60_000L).isPresent());
        assertFalse(written.through(player, QueueTarget.group("survival"), NOW).isPresent());

        written.remember(player, QueueTarget.group("survival"), NOW + 60_000L, NOW);
        written.forget(player);
        assertFalse(written.through(player, QueueTarget.group("survival"), NOW).isPresent());
    }

    @Test
    void waitingInTheQueueKeepsItLonger() {
        written.extend(player, NOW + PendingTeleports.QUEUED_MILLIS);
        assertFalse(written.through(player, QueueTarget.group("survival"), NOW).isPresent());

        written.remember(player, QueueTarget.group("survival"), NOW + 60_000L, NOW);
        written.extend(player, NOW + PendingTeleports.QUEUED_MILLIS);
        assertEquals(OptionalLong.of(NOW), written.through(player, QueueTarget.group("survival"), NOW + 300_000L));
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

        assertFalse(written.through(player, QueueTarget.server("survival-1"), NOW).isPresent());
        assertTrue(written.through(player, QueueTarget.group("skyblock"), NOW).isPresent());
        written.clear();
        assertFalse(written.through(player, QueueTarget.group("skyblock"), NOW).isPresent());
    }
}

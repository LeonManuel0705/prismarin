// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.mention;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class MentionApiTest {

    private static final class FakeMentions implements MentionService {

        private final Set<UUID> off = new HashSet<>();

        @Override
        public boolean enabled(UUID player) {
            return !off.contains(player);
        }

        @Override
        public CompletableFuture<Void> setEnabled(UUID player, boolean enabled) {
            if (enabled) {
                off.remove(player);
            } else {
                off.add(player);
            }
            return CompletableFuture.completedFuture(null);
        }
    }

    @AfterEach
    void tearDown() {
        MentionApi.unregister();
    }

    @Test
    void theHolderIsEmptyUntilRegistered() {
        assertTrue(MentionApi.service().isEmpty());

        FakeMentions mentions = new FakeMentions();
        MentionApi.register(mentions);

        assertSame(mentions, MentionApi.service().orElseThrow());
        MentionApi.unregister();
        assertTrue(MentionApi.service().isEmpty());
    }

    @Test
    void toggleAnswersWithTheNewState() {
        FakeMentions mentions = new FakeMentions();
        UUID player = UUID.randomUUID();

        assertFalse(mentions.toggle(player).join());
        assertFalse(mentions.enabled(player));
        assertTrue(mentions.toggle(player).join());
        assertTrue(mentions.enabled(player));
    }

    @Test
    void theEventCarriesTheMentionAndCanStopIt() {
        UUID sender = UUID.randomUUID();
        UUID target = UUID.randomUUID();

        MentionEvent event = new MentionEvent(sender, target, "hi @Leon", false, true, true);

        assertEquals(sender, event.sender());
        assertEquals(target, event.target());
        assertEquals("hi @Leon", event.message());
        assertFalse(event.everyone());
        assertTrue(event.hidden());
        assertTrue(event.ping());
        assertFalse(event.isCancelled());
        event.ping(false);
        event.setCancelled(true);
        assertFalse(event.ping());
        assertTrue(event.isCancelled());
        assertThrows(NullPointerException.class, () -> new MentionEvent(sender, null, "hi", false, false, true));
        assertThrows(NullPointerException.class, () -> new MentionEvent(sender, target, null, false, false, true));
    }
}

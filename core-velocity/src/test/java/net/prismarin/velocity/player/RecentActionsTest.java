// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.player;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class RecentActionsTest {

    private final RecentActions actions = new RecentActions();
    private final UUID steve = UUID.randomUUID();
    private final UUID alex = UUID.randomUUID();

    @Test
    void theRestOfTheWaitIsKnownUntilItIsOver() {
        assertEquals(0L, actions.left(steve, 1_000L, 500L));
        actions.add(steve, 1_000L, 500L);
        assertEquals(500L, actions.left(steve, 1_000L, 500L));
        assertEquals(1L, actions.left(steve, 1_499L, 500L));
        assertEquals(0L, actions.left(steve, 1_500L, 500L));
        assertEquals(0L, actions.left(alex, 1_000L, 500L));
        actions.remove(steve);
        assertEquals(0L, actions.left(steve, 1_000L, 500L));
    }

    @Test
    void whatIsOverIsForgottenWithTheNextAction() {
        for (int player = 0; player < 50; player++) {
            actions.add(UUID.randomUUID(), 1_000L, 500L);
        }
        actions.add(steve, 1_200L, 500L);
        assertEquals(51, actions.size());

        actions.add(alex, 1_500L, 500L);

        assertEquals(2, actions.size());
        assertEquals(200L, actions.left(steve, 1_500L, 500L));
    }
}

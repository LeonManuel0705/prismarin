// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.profile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LoginSessionsTest {

    private final UUID player = UUID.randomUUID();
    private final List<UUID> unloaded = new ArrayList<>();
    private final LoginSessions sessions = new LoginSessions(unloaded::add);

    private void join() {
        sessions.started(player);
        sessions.joined(player);
    }

    @Test
    void theProfileGoesOnceWhenThePlayerLeaves() {
        join();
        assertEquals(List.of(), unloaded);

        assertTrue(sessions.quit(player));
        sessions.closed(player);

        assertEquals(List.of(player), unloaded);
    }

    @Test
    void aRefusedLoginOrAConnectionLostBeforeTheJoinUnloads() {
        sessions.started(player);
        sessions.refused(player);
        assertEquals(1, unloaded.size());

        sessions.started(player);
        sessions.closed(player);
        assertEquals(2, unloaded.size());
    }

    @Test
    void aSecondLoginThatIsRefusedLeavesTheFirstPlayerAlone() {
        join();

        sessions.started(player);
        sessions.refused(player);
        sessions.started(player);
        sessions.closed(player);
        assertEquals(List.of(), unloaded);

        assertTrue(sessions.quit(player));
        sessions.closed(player);
        assertEquals(1, unloaded.size());
    }

    @Test
    void aSecondLoginThatReplacesTheFirstKeepsTheProfile() {
        join();

        sessions.started(player);
        assertFalse(sessions.quit(player));
        sessions.closed(player);
        sessions.joined(player);
        assertEquals(List.of(), unloaded);

        assertTrue(sessions.quit(player));
        assertEquals(1, unloaded.size());
    }

    @Test
    void theOldConnectionMayCloseAfterTheNewLoginJoined() {
        join();
        sessions.started(player);
        assertFalse(sessions.quit(player));
        sessions.joined(player);

        sessions.closed(player);

        assertEquals(List.of(), unloaded);
    }
}

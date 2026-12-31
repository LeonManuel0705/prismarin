// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.display;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

class TurnsTest {

    private final Turns turns = new Turns(10);
    private final List<Player> online = new ArrayList<>();
    private long joined;

    private Player join() {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(new UUID(0L, joined++));
        online.add(player);
        return player;
    }

    @Test
    void everyoneHasOneTurnInARoundAndNoTurnHasThemAll() {
        for (int i = 0; i < 35; i++) {
            join();
        }
        List<Player> seen = new ArrayList<>();
        for (int tick = 0; tick < 10; tick++) {
            List<? extends Player> turn = turns.next(online);
            assertTrue(turn.size() <= 4, turn.size() + " in one turn");
            seen.addAll(turn);
        }
        assertEquals(35, seen.size());
        assertEquals(new HashSet<>(online), new HashSet<>(seen));
    }

    @Test
    void joinsAndQuitsMoveNobodysTurn() {
        Player first = join();
        Player second = join();
        List<Integer> served = new ArrayList<>();
        for (int tick = 0; tick < 40; tick++) {
            if (turns.next(online).contains(second)) {
                served.add(tick);
            }
            if (tick == 5) {
                online.remove(first);
            } else if (tick == 15) {
                join();
            }
        }
        assertEquals(List.of(1, 11, 21, 31), served);
    }

    @Test
    void aRoundNeedsASlot() {
        assertThrows(IllegalArgumentException.class, () -> new Turns(0));
    }
}

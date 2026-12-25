// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.listener;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class JumpFlightTest {

    private final JumpFlight jumps = new JumpFlight();
    private final UUID player = UUID.randomUUID();

    @Test
    void flightAnotherPluginGaveIsNeverTouched() {
        assertFalse(jumps.grant(player, true));
        assertFalse(jumps.owns(player, true));
        assertFalse(jumps.jump(player, true, false));
        assertFalse(jumps.release(player, true, false));
    }

    @Test
    void theLobbyOnlyTakesBackWhatItGave() {
        assertTrue(jumps.grant(player, false));
        assertTrue(jumps.owns(player, true));
        assertTrue(jumps.release(player, true, false));
        assertFalse(jumps.release(player, true, false));
    }

    @Test
    void aDoubleJumpUsesUpTheGrantedFlight() {
        jumps.grant(player, false);

        assertTrue(jumps.jump(player, true, false));
        assertFalse(jumps.owns(player, true));
        assertFalse(jumps.jump(player, true, false));
    }

    @Test
    void flightPrismarinGivesElsewhereIsNoDoubleJumpButStaysOurs() {
        jumps.grant(player, false);

        assertFalse(jumps.jump(player, true, true));
        assertTrue(jumps.owns(player, true));
    }

    @Test
    void vanishOfAnotherPluginFliesWithTheGrantedFlightAndLeavesItOurs() {
        assertTrue(JumpFlight.otherVanish(false, false, true, false));
        assertFalse(JumpFlight.otherVanish(false, true, true, true));
        assertFalse(JumpFlight.otherVanish(true, false, true, false));
        assertFalse(JumpFlight.otherVanish(false, false, false, false));
        jumps.grant(player, false);

        assertTrue(jumps.owns(player, true));
        assertTrue(jumps.release(player, true, JumpFlight.prismarinFlight(false, false, false)));
    }

    @Test
    void leavingTakesBackTheGrantedFlightUnlessPrismarinGivesFlightOtherwise() {
        jumps.grant(player, false);
        assertTrue(jumps.release(player, true, JumpFlight.prismarinFlight(false, false, false)));

        jumps.grant(player, false);
        assertFalse(jumps.release(player, true, JumpFlight.prismarinFlight(true, false, false)));
        assertFalse(jumps.owns(player, true));

        jumps.grant(player, false);
        assertFalse(jumps.release(player, true, JumpFlight.prismarinFlight(false, true, true)));
        jumps.grant(player, false);
        assertTrue(jumps.release(player, true, JumpFlight.prismarinFlight(false, true, false)));
    }

    @Test
    void flightTakenByAnotherPluginIsNoLongerOurs() {
        jumps.grant(player, false);
        jumps.lost(player, false);

        assertFalse(jumps.owns(player, true));
        assertFalse(jumps.jump(player, true, false));
        jumps.grant(player, false);
        jumps.lost(player, true);
        assertTrue(jumps.owns(player, true));
    }

    @Test
    void flightFromVanishOfAnotherPluginIsFree() {
        assertTrue(JumpFlight.free(false, false, true, false));
        assertTrue(JumpFlight.free(false, false, true, true));
    }

    @Test
    void prismarinVanishGivesFreeFlightOnlyWhenItsFlightIsOn() {
        assertTrue(JumpFlight.free(false, true, true, true));
        assertFalse(JumpFlight.free(false, true, true, false));
    }

    @Test
    void flyGrantsAreFreeAndVisiblePlayersWithoutGrantAreNot() {
        assertTrue(JumpFlight.free(true, false, false, false));
        assertFalse(JumpFlight.free(false, false, false, true));
    }

    @Test
    void leavingForgetsThePlayer() {
        jumps.grant(player, false);
        jumps.forget(player);

        assertFalse(jumps.owns(player, true));
    }
}

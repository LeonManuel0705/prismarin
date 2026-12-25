// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.parkour;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ParkourGuardTest {

    @Test
    void pearlsAndChorusFruitAreBlocked() {
        assertEquals(ParkourGuard.Verdict.BLOCK, ParkourGuard.teleport("ENDER_PEARL", true, 12.0));
        assertEquals(ParkourGuard.Verdict.BLOCK, ParkourGuard.teleport("CONSUMABLE_EFFECT", true, 3.0));
        assertEquals(ParkourGuard.Verdict.BLOCK, ParkourGuard.teleport("CHORUS_FRUIT", true, 3.0));
    }

    @Test
    void smallServerCorrectionsKeepTheRun() {
        assertEquals(ParkourGuard.Verdict.ALLOW, ParkourGuard.teleport("UNKNOWN", true, 0.4));
        assertEquals(ParkourGuard.Verdict.ALLOW, ParkourGuard.teleport("UNKNOWN", true, ParkourGuard.CORRECTION_RANGE));
        assertEquals(ParkourGuard.Verdict.CANCEL, ParkourGuard.teleport("UNKNOWN", true, 30.0));
        assertEquals(ParkourGuard.Verdict.CANCEL, ParkourGuard.teleport("UNKNOWN", false, 0.0));
    }

    @Test
    void everyOtherTeleportEndsTheRun() {
        for (String cause : new String[] {"COMMAND", "PLUGIN", "NETHER_PORTAL", "END_PORTAL", "END_GATEWAY",
                "SPECTATE", "DISMOUNT", "EXIT_BED"}) {
            assertEquals(ParkourGuard.Verdict.CANCEL, ParkourGuard.teleport(cause, true, 1.0), cause);
        }
        assertEquals(ParkourGuard.Verdict.CANCEL, ParkourGuard.teleport(null, true, 1.0));
    }

    @Test
    void theFallLimitNeverLiesAboveAPlate() {
        double none = Double.NEGATIVE_INFINITY;

        assertEquals(-64.0, ParkourGuard.fallLimit(-64.0, none, none, 70.0));
        assertEquals(0.0, ParkourGuard.fallLimit(-64.0, 0.0, none, 70.0));
        assertEquals(55.0, ParkourGuard.fallLimit(-64.0, 0.0, 55.0, 70.0));
        assertEquals(20.0, ParkourGuard.fallLimit(-64.0, 20.0, 5.0, 70.0));
        assertEquals(62.0, ParkourGuard.fallLimit(-64.0, 0.0, 80.0, 62.0));
    }
}

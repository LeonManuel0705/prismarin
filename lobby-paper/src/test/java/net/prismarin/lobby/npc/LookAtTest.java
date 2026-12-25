// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.npc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LookAtTest {

    private static final float DELTA = 0.001f;

    @Test
    void yawFollowsTheMinecraftCompass() {
        assertEquals(0.0f, LookAt.towards(0.0, 0.0, 5.0).yaw(), DELTA);
        assertEquals(90.0f, LookAt.towards(-5.0, 0.0, 0.0).yaw(), DELTA);
        assertEquals(-90.0f, LookAt.towards(5.0, 0.0, 0.0).yaw(), DELTA);
        assertEquals(180.0f, Math.abs(LookAt.towards(0.0, 0.0, -5.0).yaw()), DELTA);
        assertEquals(-45.0f, LookAt.towards(3.0, 0.0, 3.0).yaw(), DELTA);
    }

    @Test
    void pitchLooksDownAtSmallerPlayers() {
        assertEquals(45.0f, LookAt.towards(0.0, -2.0, 2.0).pitch(), DELTA);
        assertEquals(-45.0f, LookAt.towards(2.0, 2.0, 0.0).pitch(), DELTA);
        assertEquals(-90.0f, LookAt.towards(0.0, 5.0, 0.0).pitch(), DELTA);
        assertEquals(0.0f, LookAt.towards(4.0, 0.0, -1.0).pitch(), DELTA);
    }

    @Test
    void anglesStayInTheirRange() {
        LookAt.Angles angles = new LookAt.Angles(540.0f, 120.0f);

        assertEquals(-180.0f, angles.yaw(), DELTA);
        assertEquals(90.0f, angles.pitch(), DELTA);
        assertEquals(-90.0f, new LookAt.Angles(270.0f, -91.0f).yaw(), DELTA);
        assertEquals(-90.0f, new LookAt.Angles(270.0f, -91.0f).pitch(), DELTA);
    }

    @Test
    void tinyTurnsAreSkipped() {
        LookAt.Angles from = new LookAt.Angles(10.0f, 0.0f);

        assertFalse(LookAt.turned(from, new LookAt.Angles(10.5f, 0.4f)));
        assertTrue(LookAt.turned(from, new LookAt.Angles(12.0f, 0.0f)));
        assertTrue(LookAt.turned(from, new LookAt.Angles(10.0f, -3.0f)));
        assertTrue(LookAt.turned(new LookAt.Angles(179.0f, 0.0f), new LookAt.Angles(-179.0f, 0.0f)));
        assertFalse(LookAt.turned(new LookAt.Angles(179.6f, 0.0f), new LookAt.Angles(-179.8f, 0.0f)));
        assertTrue(LookAt.turned(null, from));
    }

    @Test
    void onlyPlayersInsideTheRadiusCount() {
        assertTrue(LookAt.within(3.0, 4.0, 0.0, 5.0));
        assertFalse(LookAt.within(3.0, 4.0, 0.1, 5.0));
        assertTrue(LookAt.within(0.0, 0.0, 0.0, 1.0));
    }
}

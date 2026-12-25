// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.jumppad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class JumpPadMathTest {

    private static final double DELTA = 1.0e-9;
    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000004");
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-000000000005");

    @Test
    void theYawPicksTheMinecraftDirection() {
        assertLaunch(0.0, 1.0, 2.0, JumpPadMath.launch(0.0f, 2.0, 1.0));
        assertLaunch(-2.0, 1.0, 0.0, JumpPadMath.launch(90.0f, 2.0, 1.0));
        assertLaunch(0.0, 1.0, -2.0, JumpPadMath.launch(180.0f, 2.0, 1.0));
        assertLaunch(2.0, 1.0, 0.0, JumpPadMath.launch(-90.0f, 2.0, 1.0));
        double diagonal = Math.sqrt(2.0) / 2.0;
        assertLaunch(-diagonal, 0.5, diagonal, JumpPadMath.launch(45.0f, 1.0, 0.5));
    }

    @Test
    void speedsStayInsideWhatClientsAccept() {
        JumpPadMath.Launch launch = JumpPadMath.launch(0.0f, 50.0, -3.0);

        assertLaunch(0.0, 0.0, JumpPadMath.MAX_SPEED, launch);
        assertEquals(0.0, JumpPadMath.limit(Double.NaN));
        assertEquals(JumpPadMath.MAX_SPEED, JumpPadMath.limit(Double.MAX_VALUE));
        assertEquals(1.5, JumpPadMath.limit(1.5));
    }

    @Test
    void padsAndCombinationsLaunchWithTheirOwnValues() {
        JumpPad pad = new JumpPad("Spawn", "lobby", 1, 64, 1, 180.0f, JumpPadStyle.DEFAULT.withLaunch(2.0, 1.2));
        JumpPadCombination slime = new JumpPadCombination("slime", true, "light_weighted_pressure_plate",
                "minecraft:slime_block", JumpPadStyle.DEFAULT.withLaunch(1.0, 0.8));

        assertEquals("spawn", pad.id());
        assertLaunch(0.0, 1.2, -2.0, pad.launch());
        assertLaunch(1.0, 0.8, 0.0, slime.launch(-90.0f));
        assertEquals("LIGHT_WEIGHTED_PRESSURE_PLATE", slime.plate());
        assertEquals("SLIME_BLOCK", slime.block());
    }

    @Test
    void aPlayerWaitsForTheCooldownBetweenLaunches() {
        JumpPadCooldowns cooldowns = new JumpPadCooldowns(Duration.ofMillis(800), Duration.ofSeconds(10));

        assertTrue(cooldowns.ready(PLAYER, 1_000L));
        cooldowns.launched(PLAYER, 1_000L);
        assertFalse(cooldowns.ready(PLAYER, 1_500L));
        assertTrue(cooldowns.ready(OTHER, 1_500L));
        assertTrue(cooldowns.ready(PLAYER, 1_800L));
        cooldowns.hold(OTHER, 2_000L);
        assertFalse(cooldowns.ready(OTHER, 2_100L));
        cooldowns.forget(OTHER);
        assertTrue(cooldowns.ready(OTHER, 2_100L));
    }

    @Test
    void onlyTheLandingAfterALaunchIsFree() {
        JumpPadCooldowns cooldowns = new JumpPadCooldowns(Duration.ofMillis(800), Duration.ofSeconds(10));

        assertFalse(cooldowns.absorbFall(PLAYER, 1_000L));
        cooldowns.launched(PLAYER, 1_000L);
        assertTrue(cooldowns.absorbFall(PLAYER, 4_000L));
        assertFalse(cooldowns.absorbFall(PLAYER, 4_100L));
        cooldowns.launched(PLAYER, 5_000L);
        assertFalse(cooldowns.absorbFall(PLAYER, 15_001L));
        cooldowns.hold(OTHER, 5_000L);
        assertFalse(cooldowns.absorbFall(OTHER, 5_500L));
    }

    @Test
    void particlesTakeANameAndACount() {
        assertEquals(new ParticleSpec("cloud", 20), ParticleSpec.parse("cloud").orElseThrow());
        assertEquals(new ParticleSpec("end_rod", 35), ParticleSpec.parse("minecraft:END_ROD 35").orElseThrow());
        assertTrue(ParticleSpec.parse("none").isEmpty());
        assertTrue(ParticleSpec.parse("  ").isEmpty());
        for (String broken : new String[] {"cloud 0", "cloud 5000", "cloud many", "two words here", "Not-A-Name!"}) {
            assertThrowsIllegal(broken);
        }
    }

    private static void assertThrowsIllegal(String raw) {
        try {
            ParticleSpec.parse(raw);
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("'" + raw + "' should be refused");
    }

    private static void assertLaunch(double x, double y, double z, JumpPadMath.Launch launch) {
        assertEquals(x, launch.x(), DELTA);
        assertEquals(y, launch.y(), DELTA);
        assertEquals(z, launch.z(), DELTA);
    }
}

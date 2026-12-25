// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.parkour;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ParkourEffectsTest {

    private static final List<String> BLOCKED = ParkourEffects.DEFAULT_BLOCKED;

    @Test
    void speedStaysAllowedByDefault() {
        assertEquals(List.of("jump_boost", "levitation", "slow_falling"), BLOCKED);
        assertFalse(BLOCKED.contains("speed"));
    }

    @Test
    void namesAreNormalised() {
        assertEquals(Optional.of("jump_boost"), ParkourEffects.normalize("minecraft:JUMP_BOOST"));
        assertEquals(Optional.of("slow_falling"), ParkourEffects.normalize(" Slow Falling "));
        assertEquals(Optional.of("myplugin:glide"), ParkourEffects.normalize("MyPlugin:Glide"));
        assertEquals(Optional.empty(), ParkourEffects.normalize("jump boost!"));
        assertEquals(Optional.empty(), ParkourEffects.normalize(""));
        assertEquals(Optional.empty(), ParkourEffects.normalize(null));
        assertEquals("levitation", ParkourEffects.key("minecraft", "LEVITATION"));
        assertEquals("myplugin:glide", ParkourEffects.key("MyPlugin", "glide"));
    }

    @Test
    void aBlockedEffectKeepsARunFromStarting() {
        assertEquals(Optional.of("levitation"),
                ParkourEffects.firstBlocked(BLOCKED, List.of("speed", "levitation", "jump_boost")));
        assertEquals(Optional.empty(), ParkourEffects.firstBlocked(BLOCKED, List.of("speed", "night_vision")));
        assertEquals(Optional.empty(), ParkourEffects.firstBlocked(List.of(), List.of("jump_boost")));
    }

    @Test
    void gainingABlockedEffectEndsTheRun() {
        assertTrue(ParkourEffects.endsRun("ADDED", "jump_boost", BLOCKED));
        assertTrue(ParkourEffects.endsRun("CHANGED", "slow_falling", BLOCKED));
        assertFalse(ParkourEffects.endsRun("REMOVED", "jump_boost", BLOCKED));
        assertFalse(ParkourEffects.endsRun("CLEARED", "levitation", BLOCKED));
        assertFalse(ParkourEffects.endsRun("ADDED", "speed", BLOCKED));
        assertFalse(ParkourEffects.endsRun(null, "jump_boost", BLOCKED));
    }
}

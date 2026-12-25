// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.npc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class NpcClicksTest {

    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-000000000002");

    private NpcClicks clicks;

    @BeforeEach
    void setUp() {
        clicks = new NpcClicks();
        clicks.cooldown(500L);
    }

    @Test
    void aSecondClickWithinTheCooldownIsIgnored() {
        assertTrue(clicks.tryClick(PLAYER, 1_000L));
        assertFalse(clicks.tryClick(PLAYER, 1_000L));
        assertFalse(clicks.tryClick(PLAYER, 1_499L));
        assertTrue(clicks.tryClick(PLAYER, 1_500L));
    }

    @Test
    void playersHaveTheirOwnCooldown() {
        assertTrue(clicks.tryClick(PLAYER, 1_000L));
        assertTrue(clicks.tryClick(OTHER, 1_100L));
        assertFalse(clicks.tryClick(OTHER, 1_200L));
    }

    @Test
    void theHotbarIgnoresTheClickThatHitAnNpc() {
        assertFalse(clicks.justClicked(PLAYER, 1_000L));
        clicks.tryClick(PLAYER, 1_000L);
        assertTrue(clicks.justClicked(PLAYER, 1_050L));
        assertFalse(clicks.justClicked(PLAYER, 1_000L + NpcClicks.GUARD_MILLIS));
        assertFalse(clicks.tryClick(PLAYER, 1_300L));
        assertTrue(clicks.justClicked(PLAYER, 1_400L));
        assertFalse(clicks.justClicked(OTHER, 1_400L));
    }

    @Test
    void theCooldownStaysInItsRange() {
        clicks.cooldown(0L);
        assertEquals(NpcClicks.MIN_COOLDOWN_MILLIS, clicks.cooldownMillis());
        assertTrue(clicks.tryClick(PLAYER, 0L));
        assertFalse(clicks.tryClick(PLAYER, 150L));
        assertTrue(clicks.tryClick(PLAYER, 250L));
        clicks.cooldown(60_000L);
        assertEquals(NpcClicks.MAX_COOLDOWN_MILLIS, clicks.cooldownMillis());
    }

    @Test
    void forgettingAPlayerResetsHisClicks() {
        clicks.tryClick(PLAYER, 1_000L);
        clicks.forget(PLAYER);
        assertFalse(clicks.justClicked(PLAYER, 1_010L));
        assertTrue(clicks.tryClick(PLAYER, 1_020L));
        clicks.clear();
        assertTrue(clicks.tryClick(PLAYER, 1_030L));
    }
}

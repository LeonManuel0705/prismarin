// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.playtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.UUID;
import net.prismarin.api.playtime.Playtime;
import org.junit.jupiter.api.Test;

class PlaytimePlaceholdersTest {

    private final UUID leon = UUID.randomUUID();
    private final UUID tim = UUID.randomUUID();
    private final FakePlaytime playtime = new FakePlaytime().total(leon, 4_500L).session(leon, 1_200L, true);
    private final PlaytimePlaceholders placeholders = new PlaytimePlaceholders(playtime,
            (player, seconds) -> seconds + " seconds");

    @Test
    void theTotalComesReadableAndAsPlainSeconds() {
        assertEquals("4500 seconds", placeholders.resolve(leon, "playtime"));
        assertEquals("4500", placeholders.resolve(leon, "playtime_seconds"));
    }

    @Test
    void theSessionAndTheAfkStateOfThisServer() {
        assertEquals("1200 seconds", placeholders.resolve(leon, "playtime_session"));
        assertEquals("true", placeholders.resolve(leon, "afk"));
    }

    @Test
    void todayTheAfkTimeAndTheStreak() {
        UUID mia = UUID.randomUUID();
        FakePlaytime fake = new FakePlaytime()
                .playtime(new Playtime(mia, 9_000L, 0L, 0L, 1_800L, 3_600L, 600L, Map.of()))
                .streak(mia, 3_000L, System.currentTimeMillis() - 7_200_000L);
        PlaytimePlaceholders own = new PlaytimePlaceholders(fake, (player, seconds) -> seconds + " seconds");

        assertEquals("3600 seconds", own.resolve(mia, "playtime_today"));
        assertEquals("3600", own.resolve(mia, "playtime_today_seconds"));
        assertEquals("1800 seconds", own.resolve(mia, "playtime_afk"));
        assertEquals("600 seconds", own.resolve(mia, "playtime_afk_today"));
        assertTrue(own.resolve(mia, "playtime_streak").startsWith("72"), own.resolve(mia, "playtime_streak"));
        assertEquals("3000 seconds", own.resolve(mia, "playtime_session"));
    }

    @Test
    void playersWithoutDataShowZero() {
        assertEquals("0 seconds", placeholders.resolve(tim, "playtime"));
        assertEquals("0", placeholders.resolve(tim, "playtime_seconds"));
        assertEquals("0 seconds", placeholders.resolve(tim, "playtime_session"));
        assertEquals("false", placeholders.resolve(tim, "afk"));
        assertEquals("0 seconds", placeholders.resolve(tim, "playtime_today"));
        assertEquals("0 seconds", placeholders.resolve(tim, "playtime_streak"));
        assertEquals("0", placeholders.resolve(null, "playtime_seconds"));
        assertEquals("false", placeholders.resolve(null, "afk"));
    }

    @Test
    void onlyTheOwnKeysAreClaimed() {
        assertTrue(PlaytimePlaceholders.candidate("playtime"));
        assertTrue(PlaytimePlaceholders.candidate("afk"));
        assertTrue(PlaytimePlaceholders.candidate("playtime_today"));
        assertTrue(PlaytimePlaceholders.candidate("playtime_streak"));
        assertFalse(PlaytimePlaceholders.candidate("playtime_hours"));
        assertFalse(PlaytimePlaceholders.candidate("stat_playtime.total"));
        assertNull(placeholders.resolve(leon, "playtime_hours"));
    }
}

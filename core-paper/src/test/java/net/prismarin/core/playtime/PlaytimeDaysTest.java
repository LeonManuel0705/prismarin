// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.playtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.UUID;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PlaytimeDaysTest {

    @TempDir
    Path directory;

    private final UUID leon = UUID.randomUUID();

    @Test
    void secondsAddUpWithinOneDay() {
        PlaytimeDays days = new PlaytimeDays(new JsonFileDocumentStore(directory));

        days.add(leon, new PlaytimeDays.Write("2026-11-16", 60L, 0L, 1_000L, 2_000L, false));
        PlaytimeDays.Day day = days.add(leon, new PlaytimeDays.Write("2026-11-16", 30L, 20L, 1_000L, 3_000L, false));

        assertEquals(90L, day.played("2026-11-16"));
        assertEquals(20L, day.afk("2026-11-16"));
        assertEquals(3_000L, day.active());
        assertEquals(day, days.load(leon));
    }

    @Test
    void aNewDayStartsAtZero() {
        PlaytimeDays days = new PlaytimeDays(new JsonFileDocumentStore(directory));
        days.add(leon, new PlaytimeDays.Write("2026-11-15", 600L, 60L, 1_000L, 2_000L, false));

        PlaytimeDays.Day day = days.add(leon, new PlaytimeDays.Write("2026-11-16", 10L, 0L, 1_000L, 2_500L, false));

        assertEquals(10L, day.played("2026-11-16"));
        assertEquals(0L, day.afk("2026-11-16"));
        assertEquals(0L, day.played("2026-11-17"));
    }

    @Test
    void writesWithoutAStreakKeepTheStoredOne() {
        PlaytimeDays days = new PlaytimeDays(new JsonFileDocumentStore(directory));
        days.add(leon, new PlaytimeDays.Write("2026-11-16", 60L, 0L, 1_000L, 5_000L, false));
        days.notified(leon, 1_000L, 120L);

        PlaytimeDays.Day day = days.add(leon, new PlaytimeDays.Write("2026-11-16", 5L, 0L, 0L, 0L, false));

        assertEquals(1_000L, day.streak());
        assertEquals(5_000L, day.active());
        assertEquals(120L, day.notified());
    }

    @Test
    void aNewStreakForgetsTheRemindersOfTheOldOne() {
        PlaytimeDays days = new PlaytimeDays(new JsonFileDocumentStore(directory));
        days.add(leon, new PlaytimeDays.Write("2026-11-16", 60L, 0L, 1_000L, 5_000L, false));
        days.notified(leon, 1_000L, 180L);
        days.notified(leon, 999L, 240L);
        days.notified(leon, 1_000L, 120L);

        assertEquals(180L, days.load(leon).notified());
        PlaytimeDays.Day day = days.add(leon, new PlaytimeDays.Write("2026-11-16", 1L, 0L, 9_000L, 9_000L, false));
        assertEquals(0L, day.notified());
        assertEquals(9_000L, day.streak());
    }

    @Test
    void anUnknownPlayerHasNothing() {
        PlaytimeDays days = new PlaytimeDays(new JsonFileDocumentStore(directory));

        assertEquals(PlaytimeDays.Day.NONE.played(), days.load(leon).played());
        assertEquals(0L, days.load(leon).played("2026-11-16"));
    }

    @Test
    void warningKickAndKeysAreRemembered() {
        PlaytimeDays days = new PlaytimeDays(new JsonFileDocumentStore(directory));

        days.warned(leon, "streak:1000");
        days.kicked(leon, "streak:1000");
        days.add(leon, new PlaytimeDays.Write("2026-11-16", 1L, 0L, 0L, 0L, true));
        days.add(leon, new PlaytimeDays.Write("2026-11-16", 1L, 0L, 0L, 0L, false));

        PlaytimeDays.Day day = days.load(leon);
        assertEquals("streak:1000", day.warned());
        assertEquals("streak:1000", day.kicked());
        assertTrue(day.keys());
    }
}

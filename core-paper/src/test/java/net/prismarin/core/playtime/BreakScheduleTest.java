// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.playtime;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

class BreakScheduleTest {

    private final PlaytimeSettings.Breaks breaks = PlaytimeSettings.Breaks.DEFAULT;

    @Test
    void nothingIsDueBeforeTheFirstReminder() {
        assertEquals(OptionalLong.empty(), BreakSchedule.due(breaks, 0L, 0L));
        assertEquals(OptionalLong.empty(), BreakSchedule.due(breaks, 119L, 0L));
    }

    @Test
    void everyStageComesOnce() {
        assertEquals(OptionalLong.of(120L), BreakSchedule.due(breaks, 120L, 0L));
        assertEquals(OptionalLong.empty(), BreakSchedule.due(breaks, 150L, 120L));
        assertEquals(OptionalLong.of(180L), BreakSchedule.due(breaks, 181L, 120L));
        assertEquals(OptionalLong.of(240L), BreakSchedule.due(breaks, 240L, 180L));
    }

    @Test
    void afterTheLastStageItRepeats() {
        assertEquals(OptionalLong.empty(), BreakSchedule.due(breaks, 269L, 240L));
        assertEquals(OptionalLong.of(270L), BreakSchedule.due(breaks, 270L, 240L));
        assertEquals(OptionalLong.of(330L), BreakSchedule.due(breaks, 345L, 300L));
        assertEquals(PlaytimeSettings.STRONG, BreakSchedule.message(breaks, 330L));
    }

    @Test
    void aLateJoinShowsOnlyTheNewestStage() {
        assertEquals(OptionalLong.of(180L), BreakSchedule.due(breaks, 200L, 0L));
        assertEquals(PlaytimeSettings.STRONG, BreakSchedule.message(breaks, 180L));
        assertEquals(PlaytimeSettings.GENTLE, BreakSchedule.message(breaks, 120L));
    }

    @Test
    void withoutRepeatTheLastStageStaysTheLast() {
        PlaytimeSettings.Breaks once = new PlaytimeSettings.Breaks(true, 15, Map.of(60L, "x"), 0);

        assertEquals(OptionalLong.of(60L), BreakSchedule.due(once, 500L, 0L));
        assertEquals(OptionalLong.empty(), BreakSchedule.due(once, 500L, 60L));
    }

    @Test
    void switchedOffOrEmptyNeverReminds() {
        assertEquals(OptionalLong.empty(), BreakSchedule.due(new PlaytimeSettings.Breaks(false, 15,
                breaks.reminders(), 30), 300L, 0L));
        assertEquals(OptionalLong.empty(), BreakSchedule.due(new PlaytimeSettings.Breaks(true, 15, Map.of(), 30),
                300L, 0L));
    }

    @Test
    void theKickWarnsOnceAndThenSendsOff() {
        assertEquals(BreakSchedule.Kick.NONE, BreakSchedule.kick(3_000L, 60L, 5, false));
        assertEquals(BreakSchedule.Kick.WARN, BreakSchedule.kick(3_300L, 60L, 5, false));
        assertEquals(BreakSchedule.Kick.NONE, BreakSchedule.kick(3_300L, 60L, 5, true));
        assertEquals(BreakSchedule.Kick.KICK, BreakSchedule.kick(3_600L, 60L, 5, true));
        assertEquals(BreakSchedule.Kick.KICK, BreakSchedule.kick(3_600L, 60L, 0, false));
    }

    @Test
    void aWarningLongerThanTheLimitIsSkipped() {
        assertEquals(BreakSchedule.Kick.NONE, BreakSchedule.kick(1L, 5L, 10, false));
        assertEquals(BreakSchedule.Kick.NONE, BreakSchedule.kick(10L, 0L, 5, false));
    }

    @Test
    void aLimitAlreadyPassedWarnsFirstAndKicksAfterTheGrace() {
        long now = 1_000_000L;

        assertEquals(BreakSchedule.Kick.LATE_WARN, BreakSchedule.kick(7_400L, 120L, 5, false, 0L, now, false,
                false));
        assertEquals(BreakSchedule.Kick.NONE, BreakSchedule.kick(7_400L, 120L, 5, true,
                now + BreakSchedule.LATE_GRACE_MILLIS, now, false, false));
        assertEquals(BreakSchedule.Kick.KICK, BreakSchedule.kick(7_460L, 120L, 5, true,
                now + BreakSchedule.LATE_GRACE_MILLIS, now + BreakSchedule.LATE_GRACE_MILLIS, false, false));
    }

    @Test
    void onlyAKickOfTheSameStretchMakesAJoinARejoin() {
        assertEquals(BreakSchedule.Kick.REJOIN, BreakSchedule.kick(7_300L, 120L, 5, true, 0L, 0L, true, true));
        assertEquals(BreakSchedule.Kick.KICK, BreakSchedule.kick(7_300L, 120L, 5, true, 0L, 0L, true, false));
        assertEquals(BreakSchedule.Kick.LATE_WARN, BreakSchedule.kick(7_300L, 120L, 5, false, 0L, 0L, true,
                false));
        assertEquals(BreakSchedule.Kick.NONE, BreakSchedule.kick(60L, 120L, 5, false, 0L, 0L, true, true));
    }
}

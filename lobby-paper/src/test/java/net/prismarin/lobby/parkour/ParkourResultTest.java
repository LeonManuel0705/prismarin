// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.parkour;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

class ParkourResultTest {

    @Test
    void theFirstFinishIsABestTimeAndARecord() {
        ParkourResult result = ParkourResult.of(42_000L, 0L, 0L, OptionalLong.empty());

        assertTrue(result.firstCompletion());
        assertTrue(result.personalBest());
        assertTrue(result.courseRecord());
        assertEquals(OptionalLong.empty(), result.previousBest());
        assertEquals(42_000L, result.best());
        assertEquals(0L, result.difference());
    }

    @Test
    void aFasterTimeIsANewBest() {
        ParkourResult result = ParkourResult.of(40_000L, 42_500L, 3L, OptionalLong.of(39_000L));

        assertFalse(result.firstCompletion());
        assertTrue(result.personalBest());
        assertFalse(result.courseRecord());
        assertEquals(OptionalLong.of(42_500L), result.previousBest());
        assertEquals(40_000L, result.best());
        assertEquals(2_500L, result.difference());
    }

    @Test
    void aSlowerOrEqualTimeIsNoBest() {
        ParkourResult slower = ParkourResult.of(45_000L, 42_000L, 5L, OptionalLong.of(42_000L));
        ParkourResult equal = ParkourResult.of(42_000L, 42_000L, 5L, OptionalLong.of(42_000L));

        assertFalse(slower.personalBest());
        assertFalse(slower.courseRecord());
        assertEquals(42_000L, slower.best());
        assertEquals(3_000L, slower.difference());
        assertFalse(equal.personalBest());
        assertFalse(equal.courseRecord());
    }

    @Test
    void beatingTheRecordIsACourseRecord() {
        ParkourResult result = ParkourResult.of(38_999L, 41_000L, 2L, OptionalLong.of(39_000L));

        assertTrue(result.courseRecord());
        assertTrue(result.personalBest());
    }

    @Test
    void aStoredBestWithoutCountedFinishesIsNoFirstFinish() {
        assertFalse(ParkourResult.of(30_000L, 31_000L, 0L, OptionalLong.empty()).firstCompletion());
        assertThrows(IllegalArgumentException.class, () -> ParkourResult.of(0L, 0L, 0L, OptionalLong.empty()));
    }
}

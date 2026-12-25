// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.parkour;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ParkourTimesTest {

    @Test
    void timesShowMinutesSecondsAndMilliseconds() {
        assertEquals("0:00.000", ParkourTimes.format(0L));
        assertEquals("0:00.050", ParkourTimes.format(50L));
        assertEquals("0:09.999", ParkourTimes.format(9_999L));
        assertEquals("1:23.456", ParkourTimes.format(83_456L));
        assertEquals("59:59.999", ParkourTimes.format(3_599_999L));
        assertEquals("1:02:03.456", ParkourTimes.format(3_723_456L));
        assertEquals("0:00.000", ParkourTimes.format(-5L));
    }

    @Test
    void theLiveClockShowsTenths() {
        assertEquals("0:00.0", ParkourTimes.live(0L));
        assertEquals("0:00.9", ParkourTimes.live(999L));
        assertEquals("1:23.4", ParkourTimes.live(83_456L));
        assertEquals("1:02:03.4", ParkourTimes.live(3_723_456L));
    }
}

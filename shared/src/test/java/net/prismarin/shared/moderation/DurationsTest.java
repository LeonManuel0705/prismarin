// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.moderation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class DurationsTest {

    @Test
    void parsesSingleAndCombinedUnits() {
        assertEquals(Optional.of(Duration.ofMinutes(30)), Durations.parse("30m"));
        assertEquals(Optional.of(Duration.ofDays(7)), Durations.parse("1w"));
        assertEquals(Optional.of(Duration.ofDays(1).plusHours(12)), Durations.parse("1d12h"));
        assertEquals(Optional.of(Duration.ofDays(365)), Durations.parse("1Y"));
    }

    @Test
    void rejectsReasonsAndGarbage() {
        assertTrue(Durations.parse("hacking").isEmpty());
        assertTrue(Durations.parse("10").isEmpty());
        assertTrue(Durations.parse("5m spam").isEmpty());
        assertTrue(Durations.parse("0m").isEmpty());
        assertTrue(Durations.parse("").isEmpty());
    }

    @Test
    void numbersTooLargeForADurationAreCappedInsteadOfThrown() {
        Optional<Duration> longest = Optional.of(Durations.MAXIMUM);
        assertEquals(longest, Durations.parse("99999999999999999999d"));
        assertEquals(longest, Durations.parse("9999999999999999y"));
        assertEquals(longest, Durations.parse("1000000000y"));
        assertEquals(longest, Durations.parse("9223372036854775807s9223372036854775807s"));
        assertEquals(longest, Durations.parse("1000y9223372036854775807s"));
        assertEquals(Optional.of(Duration.ofDays(36_500)), Durations.parse("100y"));
    }

    @Test
    void durationsLongerThanAThousandYearsAreCappedAtAThousandYears() {
        assertEquals(Optional.of(Duration.ofDays(365_000)), Durations.parse("1000y"));
        assertEquals(Optional.of(Durations.MAXIMUM), Durations.parse("1001y"));
        assertEquals(Optional.of(Durations.MAXIMUM), Durations.parse("2000y"));
        assertEquals(Optional.of(Durations.MAXIMUM), Durations.parse("292471200y"));
    }

    @Test
    void anExpiryNeverOverflowsPastTheLargestTime() {
        long now = 1_800_000_000_000L;
        assertEquals(now + 60_000L, Durations.after(now, Duration.ofMinutes(1)));
        assertEquals(Long.MAX_VALUE, Durations.after(now, ChronoUnit.FOREVER.getDuration()));
        assertEquals(Long.MAX_VALUE, Durations.after(now, Duration.ofMillis(Long.MAX_VALUE - 1L)));
        assertEquals(now, Durations.after(now, Duration.ofMinutes(-5)));
    }

    @Test
    void millisSaturateInsteadOfThrowing() {
        assertEquals(90_000L, Durations.millis(Duration.ofSeconds(90)));
        assertEquals(Long.MAX_VALUE, Durations.millis(ChronoUnit.FOREVER.getDuration()));
        assertEquals(Long.MIN_VALUE, Durations.millis(ChronoUnit.FOREVER.getDuration().negated()));
    }

    @Test
    void formatsRemainingTime() {
        assertEquals("2d 3h", Durations.format(Duration.ofDays(2).plusHours(3).toMillis()));
        assertEquals("1h 5m", Durations.format(Duration.ofMinutes(65).toMillis()));
        assertEquals("1m", Durations.format(10_000L));
    }
}

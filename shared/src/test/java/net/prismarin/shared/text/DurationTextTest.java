// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.text;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DurationTextTest {

    private static final Map<String, String> GERMAN = Map.ofEntries(
            Map.entry("separator", " "), Map.entry("year", "1 Jahr"), Map.entry("years", "%count% Jahre"),
            Map.entry("day", "1 Tag"), Map.entry("days", "%count% Tage"), Map.entry("hour", "1 Stunde"),
            Map.entry("hours", "%count% Stunden"), Map.entry("minute", "1 Minute"),
            Map.entry("minutes", "%count% Minuten"), Map.entry("second", "1 Sekunde"),
            Map.entry("seconds", "%count% Sekunden"));

    private static String german(Duration duration) {
        return DurationText.format(duration.toMillis(), GERMAN::get);
    }

    @Test
    void showsAtMostTwoNeighbouringUnits() {
        assertEquals("30 Tage", german(Duration.ofDays(30)));
        assertEquals("1 Tag 6 Stunden", german(Duration.ofHours(30)));
        assertEquals("1 Jahr", german(Duration.ofDays(365).plusHours(3)));
        assertEquals("2 Stunden 1 Minute", german(Duration.ofMinutes(121).plusSeconds(5)));
        assertEquals("1 Tag", german(Duration.ofDays(1).plusMinutes(5)));
        assertEquals("45 Sekunden", german(Duration.ofSeconds(45)));
    }

    @Test
    void neverShowsLessThanOneSecond() {
        assertEquals("1 Sekunde", german(Duration.ZERO));
        assertEquals(List.of(new DurationText.Part(DurationText.Unit.SECOND, 1)), DurationText.parts(-5L));
    }

    @Test
    void minutesAndSecondsOfARemainingTimeAreRoundedUp() {
        assertEquals("1 Stunde 20 Minuten", german(rounded(Duration.ofMinutes(79).plusMillis(1))));
        assertEquals("1 Stunde 20 Minuten", german(rounded(Duration.ofMinutes(80))));
        assertEquals("1 Tag", german(rounded(Duration.ofDays(1).minusMinutes(1).plusMillis(1))));
        assertEquals("7 Minuten 5 Sekunden", german(rounded(Duration.ofMinutes(7).plusMillis(4_001))));
        assertEquals("5 Sekunden", german(rounded(Duration.ofMillis(4_001))));
    }

    @Test
    void hoursAndDaysOfARemainingTimeAreRoundedToTheNearest() {
        assertEquals("1 Tag", german(rounded(Duration.ofDays(1).plusMinutes(1))));
        assertEquals("1 Tag", german(rounded(Duration.ofDays(1).plusMinutes(30).minusMillis(1))));
        assertEquals("1 Tag 1 Stunde", german(rounded(Duration.ofDays(1).plusMinutes(30))));
        assertEquals("2 Tage 3 Stunden", german(rounded(Duration.ofHours(51).minusSeconds(1))));
        assertEquals("2 Tage", german(rounded(Duration.ofHours(47).plusMinutes(30))));
        assertEquals("1 Jahr", german(rounded(Duration.ofDays(365).plusHours(12).minusMillis(1))));
        assertEquals("1 Jahr 1 Tag", german(rounded(Duration.ofDays(365).plusHours(12))));
    }

    @Test
    void aTextThatStaysOnTheScreenHasNoSeconds() {
        assertEquals("8 Minuten", german(minutes(Duration.ofMinutes(7).plusMillis(1))));
        assertEquals("1 Stunde 20 Minuten", german(minutes(Duration.ofMinutes(79).plusSeconds(1))));
        assertEquals("1 Tag", german(minutes(Duration.ofDays(1).plusMinutes(30).minusMillis(1))));
        assertEquals("1 Tag 1 Stunde", german(minutes(Duration.ofDays(1).plusMinutes(30))));
        assertEquals("1 Minute", german(minutes(Duration.ofSeconds(3))));
        assertEquals("1 Minute", german(minutes(Duration.ZERO)));
    }

    @Test
    void aTimeAfterTheWordInHasUnitsOfItsOwn() {
        Map<String, String> texts = Map.of("separator", " ", "in.days", "%count% Tagen", "in.hours", "%count% Stunden",
                "in.day", "%count% Tag");
        assertEquals("2 Tagen 3 Stunden", DurationText.formatAfterIn(Duration.ofHours(51).toMillis(), texts::get));
        assertEquals("1 Tag", DurationText.formatAfterIn(Duration.ofDays(1).toMillis(), texts::get));
    }

    private static Duration minutes(Duration left) {
        return Duration.ofMillis(DurationText.roundedToMinutes(left.toMillis()));
    }

    private static Duration rounded(Duration left) {
        return Duration.ofMillis(DurationText.rounded(left.toMillis()));
    }

    @Test
    void compactUnitsServeTheAuditLog() {
        assertEquals("30d", DurationText.compact(Duration.ofDays(30).toMillis()));
        assertEquals("1h 30m", DurationText.compact(Duration.ofMinutes(90).toMillis()));
    }
}

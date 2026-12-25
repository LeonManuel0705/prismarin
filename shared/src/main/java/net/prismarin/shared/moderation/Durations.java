// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.moderation;

import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Durations {

    public static final Duration MAXIMUM = Duration.ofDays(365L * 1000L);

    private static final Pattern PART = Pattern.compile("(\\d+)([smhdwy])");

    private Durations() {
        throw new AssertionError();
    }

    public static Optional<Duration> parse(String text) {
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }
        String lower = text.toLowerCase(Locale.ROOT);
        Matcher matcher = PART.matcher(lower);
        Duration total = Duration.ZERO;
        int end = 0;
        while (matcher.find()) {
            if (matcher.start() != end) {
                return Optional.empty();
            }
            total = capped(total.plus(capped(part(matcher.group(1), matcher.group(2)))));
            end = matcher.end();
        }
        return end == lower.length() && !total.isZero() ? Optional.of(total) : Optional.empty();
    }

    private static Duration part(String digits, String unit) {
        try {
            long amount = Long.parseLong(digits);
            return switch (unit) {
                case "s" -> Duration.ofSeconds(amount);
                case "m" -> Duration.ofMinutes(amount);
                case "h" -> Duration.ofHours(amount);
                case "d" -> Duration.ofDays(amount);
                case "w" -> Duration.ofDays(Math.multiplyExact(amount, 7L));
                default -> Duration.ofDays(Math.multiplyExact(amount, 365L));
            };
        } catch (NumberFormatException | ArithmeticException e) {
            return MAXIMUM;
        }
    }

    private static Duration capped(Duration duration) {
        return duration.compareTo(MAXIMUM) > 0 ? MAXIMUM : duration;
    }

    public static long millis(Duration duration) {
        try {
            return duration.toMillis();
        } catch (ArithmeticException e) {
            return duration.isNegative() ? Long.MIN_VALUE : Long.MAX_VALUE;
        }
    }

    public static long after(long start, Duration duration) {
        long millis = millis(duration);
        if (millis <= 0L) {
            return start;
        }
        return millis > Long.MAX_VALUE - start ? Long.MAX_VALUE : start + millis;
    }

    public static String format(long millis) {
        Duration remaining = Duration.ofMillis(Math.max(0L, millis));
        long days = remaining.toDays();
        long hours = remaining.toHoursPart();
        long minutes = remaining.toMinutesPart();
        if (days > 0) {
            return days + "d " + hours + "h";
        }
        if (hours > 0) {
            return hours + "h " + minutes + "m";
        }
        return Math.max(1L, minutes) + "m";
    }
}

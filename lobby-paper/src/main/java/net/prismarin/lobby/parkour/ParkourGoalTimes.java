// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.parkour;

import java.util.Locale;
import java.util.OptionalLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ParkourGoalTimes {

    private static final Pattern MILLIS = Pattern.compile("\\d{1,10}");
    private static final Pattern UNITS = Pattern.compile(
            "(?:(\\d{1,3})h)?(?:(\\d{1,5})m(?!s))?(?:(\\d{1,7})(?:\\.(\\d{1,3}))?s)?(?:(\\d{1,9})ms)?");

    private ParkourGoalTimes() {
        throw new AssertionError();
    }

    public static OptionalLong parse(String raw) {
        if (raw == null) {
            return OptionalLong.empty();
        }
        String text = raw.strip().toLowerCase(Locale.ROOT).replace(" ", "");
        if (text.isEmpty()) {
            return OptionalLong.empty();
        }
        if (MILLIS.matcher(text).matches()) {
            return positive(Long.parseLong(text));
        }
        Matcher units = UNITS.matcher(text);
        if (!units.matches() || units.group(1) == null && units.group(2) == null && units.group(3) == null
                && units.group(5) == null) {
            return OptionalLong.empty();
        }
        long millis = part(units.group(1), 3_600_000L) + part(units.group(2), 60_000L) + part(units.group(3), 1_000L)
                + fraction(units.group(4)) + part(units.group(5), 1L);
        return positive(millis);
    }

    private static long part(String digits, long factor) {
        return digits == null ? 0L : Long.parseLong(digits) * factor;
    }

    private static long fraction(String digits) {
        if (digits == null) {
            return 0L;
        }
        String padded = (digits + "00").substring(0, 3);
        return Long.parseLong(padded);
    }

    private static OptionalLong positive(long millis) {
        return millis > 0L ? OptionalLong.of(millis) : OptionalLong.empty();
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.parkour;

import java.util.Locale;
import net.prismarin.api.stats.StatFormat;

public final class ParkourTimes {

    private ParkourTimes() {
        throw new AssertionError();
    }

    public static String format(long millis) {
        return StatFormat.MILLIS.format(Math.max(0L, millis), Locale.ROOT);
    }

    public static String live(long millis) {
        String full = format(millis);
        return full.substring(0, full.length() - 2);
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.network;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class UptimeFormatTest {

    @Test
    void uptimeIsFormattedCompactly() {
        assertEquals("0m", UptimeFormat.compact(30));
        assertEquals("5m", UptimeFormat.compact(300));
        assertEquals("2h 3m", UptimeFormat.compact(7380));
        assertEquals("3d 4h", UptimeFormat.compact(3 * 86_400 + 4 * 3_600 + 59));
    }
}

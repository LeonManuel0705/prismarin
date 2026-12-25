// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class AlertMonitorTest {

    @Test
    void theWindowCoversTheNextLookOfEveryProxyButNotTheNextOutage() {
        assertEquals(Duration.ofSeconds(8), AlertMonitor.window(5));
        assertEquals(Duration.ofMillis(22_500), AlertMonitor.window(15));
        for (int interval = 5; interval <= 600; interval++) {
            Duration window = AlertMonitor.window(interval);
            assertTrue(window.compareTo(Duration.ofSeconds(interval + 3L)) >= 0, window.toString());
            assertTrue(window.compareTo(Duration.ofSeconds(2L * interval - 2L)) <= 0, window.toString());
        }
    }
}

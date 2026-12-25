// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.travel;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;
import net.prismarin.api.teleport.TeleportKind;
import org.junit.jupiter.api.Test;

class CooldownsTest {

    private static final class MovingClock extends Clock {

        private long millis = 1_000_000L;

        void advance(Duration duration) {
            millis += duration.toMillis();
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return Instant.ofEpochMilli(millis);
        }

        @Override
        public long millis() {
            return millis;
        }
    }

    @Test
    void aCooldownRunsPerPlayerAndKind() {
        MovingClock clock = new MovingClock();
        Cooldowns cooldowns = new Cooldowns(clock);
        UUID leon = UUID.randomUUID();
        UUID tim = UUID.randomUUID();

        cooldowns.start(leon, TeleportKind.HOME, Duration.ofSeconds(30));

        assertEquals(Duration.ofSeconds(30), cooldowns.remaining(leon, TeleportKind.HOME));
        assertEquals(Duration.ZERO, cooldowns.remaining(leon, TeleportKind.WARP));
        assertEquals(Duration.ZERO, cooldowns.remaining(tim, TeleportKind.HOME));
        clock.advance(Duration.ofSeconds(20));
        assertEquals(Duration.ofSeconds(10), cooldowns.remaining(leon, TeleportKind.HOME));
        clock.advance(Duration.ofSeconds(10));
        assertEquals(Duration.ZERO, cooldowns.remaining(leon, TeleportKind.HOME));
    }

    @Test
    void zeroStartsNothingAndClearForgets() {
        Cooldowns cooldowns = new Cooldowns(new MovingClock());
        UUID leon = UUID.randomUUID();

        cooldowns.start(leon, TeleportKind.HOME, Duration.ZERO);
        assertEquals(Duration.ZERO, cooldowns.remaining(leon, TeleportKind.HOME));
        cooldowns.start(leon, TeleportKind.SPAWN, Duration.ofMinutes(1));
        cooldowns.clear(leon);
        assertEquals(Duration.ZERO, cooldowns.remaining(leon, TeleportKind.SPAWN));
    }

    @Test
    void remainingTimeReadsShort() {
        assertEquals("1s", Cooldowns.text(Duration.ofMillis(200)));
        assertEquals("45s", Cooldowns.text(Duration.ofSeconds(45)));
        assertEquals("2m", Cooldowns.text(Duration.ofMinutes(2)));
        assertEquals("2m 5s", Cooldowns.text(Duration.ofSeconds(125)));
        assertEquals("1h 3m", Cooldowns.text(Duration.ofMinutes(63)));
        assertEquals("2h", Cooldowns.text(Duration.ofHours(2)));
    }

    @Test
    void leavingDropsOnlyTheFinishedCooldowns() {
        MovingClock clock = new MovingClock();
        Cooldowns cooldowns = new Cooldowns(clock);
        UUID leon = UUID.randomUUID();
        UUID tim = UUID.randomUUID();
        cooldowns.start(leon, TeleportKind.HOME, Duration.ofSeconds(10));
        cooldowns.start(leon, TeleportKind.WARP, Duration.ofMinutes(5));
        cooldowns.start(tim, TeleportKind.HOME, Duration.ofSeconds(10));
        clock.advance(Duration.ofSeconds(20));

        cooldowns.dropExpired(leon);

        assertEquals(2, cooldowns.size());
        assertEquals(Duration.ofSeconds(280), cooldowns.remaining(leon, TeleportKind.WARP));
        assertEquals(Duration.ZERO, cooldowns.remaining(tim, TeleportKind.HOME));
        assertEquals(1, cooldowns.size());
    }
}

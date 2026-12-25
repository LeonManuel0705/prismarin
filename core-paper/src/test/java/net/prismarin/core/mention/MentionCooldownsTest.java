// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.mention;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MentionCooldownsTest {

    private static final Duration COOLDOWN = Duration.ofSeconds(3);

    private final UUID writer = UUID.randomUUID();
    private final UUID target = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();
    private final MovingClock clock = new MovingClock();
    private final MentionCooldowns cooldowns = new MentionCooldowns(clock);

    @Test
    void aPingOnlyBlocksTheSameWriterAndTarget() {
        assertTrue(cooldowns.ready(writer, target));

        cooldowns.mark(writer, target, COOLDOWN);

        assertFalse(cooldowns.ready(writer, target));
        assertTrue(cooldowns.ready(writer, other));
        assertTrue(cooldowns.ready(other, target));
        assertTrue(cooldowns.ready(target, writer));
    }

    @Test
    void theCooldownEndsAfterItsTime() {
        cooldowns.mark(writer, target, COOLDOWN);

        clock.advance(2_999L);
        assertFalse(cooldowns.ready(writer, target));
        clock.advance(1L);
        assertTrue(cooldowns.ready(writer, target));
    }

    @Test
    void aNewPingStartsTheCooldownAgain() {
        cooldowns.mark(writer, target, COOLDOWN);
        clock.advance(3_000L);
        cooldowns.mark(writer, target, COOLDOWN);

        clock.advance(2_000L);
        assertFalse(cooldowns.ready(writer, target));
    }

    @Test
    void zeroTurnsTheCooldownOff() {
        cooldowns.mark(writer, target, Duration.ZERO);

        assertTrue(cooldowns.ready(writer, target));
    }

    @Test
    void manyPairsStayCorrectWhileOldOnesAreDropped() {
        for (int index = 0; index < 600; index++) {
            cooldowns.mark(UUID.randomUUID(), target, COOLDOWN);
        }
        clock.advance(3_000L);
        cooldowns.mark(writer, target, COOLDOWN);

        assertFalse(cooldowns.ready(writer, target));
        assertTrue(cooldowns.ready(other, target));
    }

    @Test
    void aPlayerWhoLeavesIsForgottenInBothDirections() {
        cooldowns.mark(writer, target, COOLDOWN);
        cooldowns.mark(other, writer, COOLDOWN);
        cooldowns.mark(other, target, COOLDOWN);

        cooldowns.forget(writer);

        assertTrue(cooldowns.ready(writer, target));
        assertTrue(cooldowns.ready(other, writer));
        assertFalse(cooldowns.ready(other, target));

        cooldowns.clear();
        assertTrue(cooldowns.ready(other, target));
    }

    private static final class MovingClock extends Clock {

        private long millis = 1_000_000L;

        void advance(long amount) {
            millis += amount;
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
}

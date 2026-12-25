// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.playtime;

import net.prismarin.api.reward.Reward;

public record PlaytimeMilestone(long hours, Reward reward) {

    public static final long MAX_HOURS = 1_000_000L;

    public PlaytimeMilestone {
        if (hours < 1L || hours > MAX_HOURS) {
            throw new IllegalArgumentException("a milestone needs 1 to " + MAX_HOURS + " hours, not " + hours);
        }
        reward = reward == null ? Reward.EMPTY : reward;
    }

    public long seconds() {
        return hours * 3_600L;
    }

    public boolean reachedBy(long seconds) {
        return seconds >= seconds();
    }
}

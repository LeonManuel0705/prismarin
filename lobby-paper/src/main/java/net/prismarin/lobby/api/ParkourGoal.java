// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.api;

import java.util.Objects;
import net.prismarin.api.reward.Reward;

public record ParkourGoal(long timeMillis, Reward reward) {

    public ParkourGoal {
        if (timeMillis < 1L) {
            throw new IllegalArgumentException("a goal time is at least 1 ms");
        }
        reward = Objects.requireNonNullElse(reward, Reward.EMPTY);
    }

    public boolean reachedBy(long time) {
        return time > 0L && time <= timeMillis;
    }
}

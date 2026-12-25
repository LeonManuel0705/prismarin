// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.reward;

import java.util.Objects;
import java.util.UUID;

public record DailyStatus(UUID player, int streak, int bestStreak, long claims, boolean claimable, long lastClaim,
                          long nextReset, int nextStreak) {

    public DailyStatus {
        Objects.requireNonNull(player, "player");
    }
}

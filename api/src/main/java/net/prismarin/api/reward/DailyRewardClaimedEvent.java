// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.reward;

import java.util.Objects;
import java.util.UUID;
import net.prismarin.api.event.PrismarinEvent;

public record DailyRewardClaimedEvent(UUID player, DailyClaim claim) implements PrismarinEvent {

    public DailyRewardClaimedEvent {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(claim, "claim");
    }
}

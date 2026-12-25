// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.api;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.OptionalDouble;
import net.prismarin.api.admin.NoticeText;
import net.prismarin.api.reward.Reward;

public record ParkourCourseInfo(String id, NoticeText name, String world, int checkpoints, boolean ready,
                                boolean hologram, OptionalDouble fallY, Reward firstReward, Reward bestReward,
                                Duration bestCooldown, List<ParkourGoal> goals, String bestTimeKey,
                                String completionsKey) {

    public ParkourCourseInfo {
        Objects.requireNonNull(id, "id");
        name = name == null ? NoticeText.of(id) : name;
        Objects.requireNonNull(world, "world");
        checkpoints = Math.max(0, checkpoints);
        fallY = Objects.requireNonNullElse(fallY, OptionalDouble.empty());
        firstReward = Objects.requireNonNullElse(firstReward, Reward.EMPTY);
        bestReward = Objects.requireNonNullElse(bestReward, Reward.EMPTY);
        bestCooldown = Objects.requireNonNullElse(bestCooldown, Duration.ZERO);
        goals = goals == null ? List.of() : List.copyOf(goals);
        Objects.requireNonNull(bestTimeKey, "bestTimeKey");
        Objects.requireNonNull(completionsKey, "completionsKey");
    }
}

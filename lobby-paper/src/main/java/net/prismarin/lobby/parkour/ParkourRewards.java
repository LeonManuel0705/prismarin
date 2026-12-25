// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.parkour;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import net.prismarin.api.reward.Reward;
import net.prismarin.lobby.api.ParkourGoal;

public record ParkourRewards(Reward first, Reward best, Duration bestCooldown, List<ParkourGoal> goals) {

    public static final Duration DEFAULT_BEST_COOLDOWN = Duration.ofHours(24);
    public static final Duration MIN_BEST_COOLDOWN = Duration.ofHours(1);
    public static final Duration MAX_BEST_COOLDOWN = Duration.ofHours(8_760);
    public static final ParkourRewards NONE = new ParkourRewards(Reward.EMPTY, Reward.EMPTY, DEFAULT_BEST_COOLDOWN,
            List.of());

    public ParkourRewards {
        first = Objects.requireNonNullElse(first, Reward.EMPTY);
        best = Objects.requireNonNullElse(best, Reward.EMPTY);
        bestCooldown = bestCooldown == null ? DEFAULT_BEST_COOLDOWN : clamp(bestCooldown);
        goals = sorted(goals);
    }

    public List<ParkourGoal> reached(long time) {
        return goals.stream().filter(goal -> goal.reachedBy(time)).toList();
    }

    public ParkourRewardLedger.Request request(Optional<ParkourResult> result, long time) {
        boolean wantsBest = !best.isEmpty() && result.filter(found -> !found.firstCompletion())
                .filter(ParkourResult::personalBest).isPresent();
        List<Long> times = reached(time).stream().filter(goal -> !goal.reward().isEmpty())
                .map(ParkourGoal::timeMillis).toList();
        return new ParkourRewardLedger.Request(wantsBest, times);
    }

    public Reward reward(boolean firstCompletion, ParkourRewardLedger.Claim claim) {
        Reward total = firstCompletion ? first : Reward.EMPTY;
        if (claim.best()) {
            total = total.plus(best);
        }
        for (ParkourGoal goal : goals) {
            if (claim.goals().contains(goal.timeMillis())) {
                total = total.plus(goal.reward());
            }
        }
        return total;
    }

    public boolean isEmpty() {
        return first.isEmpty() && best.isEmpty() && goals.stream().allMatch(goal -> goal.reward().isEmpty());
    }

    private static Duration clamp(Duration cooldown) {
        if (cooldown.compareTo(MIN_BEST_COOLDOWN) < 0) {
            return MIN_BEST_COOLDOWN;
        }
        return cooldown.compareTo(MAX_BEST_COOLDOWN) > 0 ? MAX_BEST_COOLDOWN : cooldown;
    }

    private static List<ParkourGoal> sorted(List<ParkourGoal> goals) {
        if (goals == null || goals.isEmpty()) {
            return List.of();
        }
        List<ParkourGoal> unique = new ArrayList<>();
        goals.stream().filter(Objects::nonNull).sorted(Comparator.comparingLong(ParkourGoal::timeMillis))
                .forEach(goal -> {
                    if (unique.isEmpty() || unique.getLast().timeMillis() != goal.timeMillis()) {
                        unique.add(goal);
                    }
                });
        return List.copyOf(unique);
    }
}

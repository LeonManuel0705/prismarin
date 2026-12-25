// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.playtime;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.prismarin.api.playtime.PlaytimeMilestone;

public final class PlaytimeMilestones {

    private PlaytimeMilestones() {
        throw new AssertionError();
    }

    public static List<PlaytimeMilestone> due(Collection<PlaytimeMilestone> milestones, long seconds,
                                              Set<Long> reached) {
        if (milestones == null || milestones.isEmpty()) {
            return List.of();
        }
        Set<Long> known = reached == null ? Set.of() : reached;
        return milestones.stream()
                .filter(milestone -> milestone.reachedBy(seconds))
                .filter(milestone -> !known.contains(milestone.hours()))
                .sorted(Comparator.comparingLong(PlaytimeMilestone::hours))
                .toList();
    }

    public static Optional<PlaytimeMilestone> next(Collection<PlaytimeMilestone> milestones, long seconds) {
        if (milestones == null || milestones.isEmpty()) {
            return Optional.empty();
        }
        return milestones.stream()
                .filter(milestone -> !milestone.reachedBy(seconds))
                .min(Comparator.comparingLong(PlaytimeMilestone::hours));
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.playtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.prismarin.api.playtime.PlaytimeMilestone;
import net.prismarin.api.reward.Reward;
import org.junit.jupiter.api.Test;

class PlaytimeMilestonesTest {

    private static final long HOUR = 3_600L;

    private static final List<PlaytimeMilestone> MILESTONES = List.of(milestone(50L), milestone(1L),
            milestone(100L), milestone(10L));

    private static PlaytimeMilestone milestone(long hours) {
        return new PlaytimeMilestone(hours, Reward.currency("coins", hours * 10L));
    }

    private static List<Long> hours(List<PlaytimeMilestone> milestones) {
        return milestones.stream().map(PlaytimeMilestone::hours).toList();
    }

    @Test
    void severalMilestonesCrossedAtOnceComeLowestFirst() {
        assertEquals(List.of(1L, 10L, 50L), hours(PlaytimeMilestones.due(MILESTONES, 60L * HOUR, Set.of())));
    }

    @Test
    void reachedMilestonesAreNeverDueAgain() {
        assertEquals(List.of(10L), hours(PlaytimeMilestones.due(MILESTONES, 12L * HOUR, Set.of(1L))));
        assertTrue(PlaytimeMilestones.due(MILESTONES, 12L * HOUR, Set.of(1L, 10L)).isEmpty());
    }

    @Test
    void aMilestoneAddedLaterIsDueForPlayersPastIt() {
        assertEquals(List.of(1L), hours(PlaytimeMilestones.due(MILESTONES, 30L * HOUR, Set.of(10L))));
    }

    @Test
    void theExactSecondCountsAndOneSecondLessDoesNot() {
        assertEquals(List.of(1L), hours(PlaytimeMilestones.due(MILESTONES, HOUR, Set.of())));
        assertTrue(PlaytimeMilestones.due(MILESTONES, HOUR - 1L, Set.of()).isEmpty());
    }

    @Test
    void noMilestonesMeansNothingIsDue() {
        assertTrue(PlaytimeMilestones.due(List.of(), 1_000L * HOUR, Set.of()).isEmpty());
        assertTrue(PlaytimeMilestones.due(null, 1_000L * HOUR, null).isEmpty());
        assertEquals(List.of(1L), hours(PlaytimeMilestones.due(MILESTONES, HOUR, null)));
    }

    @Test
    void theNextMilestoneIsTheSmallestNotReachedYet() {
        assertEquals(Optional.of(1L), PlaytimeMilestones.next(MILESTONES, 0L).map(PlaytimeMilestone::hours));
        assertEquals(Optional.of(50L), PlaytimeMilestones.next(MILESTONES, 10L * HOUR).map(PlaytimeMilestone::hours));
        assertEquals(Optional.empty(), PlaytimeMilestones.next(MILESTONES, 100L * HOUR));
        assertEquals(Optional.empty(), PlaytimeMilestones.next(List.of(), 0L));
    }
}

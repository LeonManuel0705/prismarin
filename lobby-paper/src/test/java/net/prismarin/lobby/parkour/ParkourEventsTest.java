// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.parkour;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalLong;
import java.util.UUID;
import net.prismarin.api.reward.Reward;
import net.prismarin.lobby.api.ParkourCancelEvent;
import net.prismarin.lobby.api.ParkourCheckpointEvent;
import net.prismarin.lobby.api.ParkourCourseInfo;
import net.prismarin.lobby.api.ParkourFinishEvent;
import net.prismarin.lobby.api.ParkourGoal;
import net.prismarin.lobby.api.ParkourRunInfo;
import net.prismarin.lobby.api.ParkourStartEvent;
import org.junit.jupiter.api.Test;

class ParkourEventsTest {

    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000003");

    @Test
    void startsCanBeCancelled() {
        ParkourStartEvent event = new ParkourStartEvent(PLAYER, "jungle", true);

        assertFalse(event.isCancelled());
        event.setCancelled(true);
        assertTrue(event.isCancelled());
        assertTrue(event.restart());
        assertThrows(NullPointerException.class, () -> new ParkourStartEvent(PLAYER, null, false));
    }

    @Test
    void theFinishRewardCanBeReplaced() {
        List<Long> goals = new ArrayList<>(List.of(60_000L, 90_000L));
        ParkourFinishEvent event = new ParkourFinishEvent(PLAYER, "jungle", 61_000L, OptionalLong.of(65_000L), true,
                false, false, true, goals, Reward.experience(5L));
        goals.clear();

        event.reward(Reward.currency("coins", 30L));
        assertEquals(Reward.currency("coins", 30L), event.reward());
        event.reward(null);
        assertEquals(Reward.EMPTY, event.reward());
        assertEquals(OptionalLong.of(65_000L), event.previousBest());
        assertTrue(event.bestRewarded());
        assertEquals(List.of(60_000L, 90_000L), event.reachedGoals());
        ParkourFinishEvent plain = new ParkourFinishEvent(PLAYER, "jungle", 1L, null, true, true, true, false, null,
                null);
        assertEquals(OptionalLong.empty(), plain.previousBest());
        assertEquals(List.of(), plain.reachedGoals());
    }

    @Test
    void checkpointsStayInsideTheCourse() {
        assertEquals(2, new ParkourCheckpointEvent(PLAYER, "jungle", 2, 3, 5_000L).checkpoint());
        assertThrows(IllegalArgumentException.class, () -> new ParkourCheckpointEvent(PLAYER, "jungle", 4, 3, 0L));
        assertThrows(IllegalArgumentException.class, () -> new ParkourCheckpointEvent(PLAYER, "jungle", 0, 3, 0L));
        assertEquals(0L, new ParkourCancelEvent(PLAYER, "jungle", ParkourCancelEvent.Reason.QUIT, -4L)
                .elapsedMillis());
    }

    @Test
    void infoRecordsNormaliseTheirFields() {
        ParkourCourseInfo info = new ParkourCourseInfo("jungle", null, "lobby", -1, true, true, null, null, null,
                null, null, "parkour.jungle", "parkour.jungle.completions");

        assertEquals("jungle", info.name().template(null));
        assertEquals(0, info.checkpoints());
        assertEquals(OptionalDouble.empty(), info.fallY());
        assertEquals(Reward.EMPTY, info.firstReward());
        assertEquals(Duration.ZERO, info.bestCooldown());
        assertEquals(List.of(), info.goals());
        assertTrue(new ParkourGoal(45_000L, Reward.EMPTY).reachedBy(45_000L));
        assertFalse(new ParkourGoal(45_000L, Reward.EMPTY).reachedBy(45_001L));
        assertThrows(IllegalArgumentException.class, () -> new ParkourGoal(0L, Reward.EMPTY));
        assertEquals(3, new ParkourRunInfo(PLAYER, "jungle", 3, 1, -1L, false).checkpoints());
    }
}

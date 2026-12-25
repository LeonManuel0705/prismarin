// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.parkour;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import net.prismarin.lobby.api.ParkourCancelEvent;
import net.prismarin.lobby.api.ParkourRunInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ParkourRunTest {

    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final ParkourPoint START = new ParkourPoint(0, 64, 0, 0.0f);
    private static final ParkourPoint FIRST = new ParkourPoint(0, 66, 5, 0.0f);
    private static final ParkourPoint SECOND = new ParkourPoint(0, 68, 10, 90.0f);
    private static final ParkourPoint FINISH = new ParkourPoint(0, 70, 15, 0.0f);
    private static final ParkourCourse COURSE = ParkourCourse.create("jungle", "lobby")
            .withStart(START).withCheckpoint(FIRST).withCheckpoint(SECOND).withFinish(FINISH);

    private final AtomicLong clock = new AtomicLong(10_000L);
    private ParkourTracker tracker;

    @BeforeEach
    void setUp() {
        tracker = new ParkourTracker(clock::get);
    }

    @Test
    void theClockStartsWhenThePlayerStepsOffTheStartPlate() {
        ParkourRun run = tracker.start(PLAYER, COURSE, 50.0);

        assertTrue(run.atStart());
        clock.addAndGet(3_000L);
        assertEquals(0L, run.elapsed(clock.get()));
        assertEquals(ParkourRun.Touch.HOLD, run.touchStart(clock.get()));
        clock.addAndGet(500L);
        run.leftStart(clock.get());
        clock.addAndGet(1_250L);

        assertFalse(run.atStart());
        assertEquals(1_250L, run.elapsed(clock.get()));
        assertEquals(ParkourRun.Touch.HOLD, run.touchStart(clock.get()));
        assertEquals(0L, run.elapsed(clock.get()));
    }

    @Test
    void checkpointsOnlyCountInOrder() {
        ParkourRun run = tracker.start(PLAYER, COURSE, 50.0);
        run.leftStart(clock.get());

        assertEquals(ParkourRun.Touch.SKIPPED, run.touchCheckpoint(2));
        assertEquals(1, run.missing());
        assertEquals(ParkourRun.Touch.CHECKPOINT, run.touchCheckpoint(1));
        assertEquals(ParkourRun.Touch.ALREADY, run.touchCheckpoint(1));
        assertEquals(ParkourRun.Touch.CHECKPOINT, run.touchCheckpoint(2));
        assertEquals(ParkourRun.Touch.ALREADY, run.touchCheckpoint(1));
        assertEquals(2, run.reached());
    }

    @Test
    void theFinishNeedsEveryCheckpoint() {
        ParkourRun run = tracker.start(PLAYER, COURSE, 50.0);
        run.leftStart(clock.get());
        run.touchCheckpoint(1);
        clock.addAndGet(4_000L);

        assertEquals(ParkourRun.Touch.INCOMPLETE, run.touchFinish(clock.get()));
        assertEquals(2, run.missing());
        run.touchCheckpoint(2);
        clock.addAndGet(2_345L);
        assertEquals(ParkourRun.Touch.FINISHED, run.touchFinish(clock.get()));
        clock.addAndGet(10_000L);

        assertTrue(run.finished());
        assertEquals(6_345L, run.time());
        assertEquals(6_345L, run.elapsed(clock.get()));
        assertEquals(ParkourRun.Touch.ALREADY, run.touchFinish(clock.get()));
        assertEquals(ParkourRun.Touch.ALREADY, run.touchStart(clock.get()));
        assertFalse(run.below(0.0));
    }

    @Test
    void aCourseWithoutCheckpointsFinishesRightAway() {
        ParkourCourse sprint = ParkourCourse.create("sprint", "lobby").withStart(START).withFinish(FINISH);
        ParkourRun run = tracker.start(PLAYER, sprint, 0.0);

        assertEquals(ParkourRun.Touch.FINISHED, run.touchFinish(clock.get()));
        assertEquals(1L, run.time());
    }

    @Test
    void fallingGoesBackToTheLastCheckpointOrTheStart() {
        ParkourRun run = tracker.start(PLAYER, COURSE, 60.0);

        assertTrue(run.below(59.9));
        assertFalse(run.below(60.0));
        assertEquals(START, run.respawn());
        run.touchCheckpoint(1);
        assertEquals(FIRST, run.respawn());
        run.touchCheckpoint(2);
        assertEquals(SECOND, run.respawn());
    }

    @Test
    void theStartPlateRestartsARunThatReachedACheckpoint() {
        ParkourRun run = tracker.start(PLAYER, COURSE, 50.0);
        run.leftStart(clock.get());
        run.touchCheckpoint(1);
        clock.addAndGet(5_000L);

        assertEquals(ParkourRun.Touch.RESTART, run.touchStart(clock.get()));
        assertEquals(1, run.reached());
        run.restart(clock.get());

        assertEquals(0, run.reached());
        assertTrue(run.atStart());
        assertEquals(0L, run.elapsed(clock.get()));
    }

    @Test
    void cancellingNamesTheReasonAndTheTimeSoFar() {
        tracker.start(PLAYER, COURSE, 50.0).leftStart(clock.get());
        clock.addAndGet(7_500L);

        Optional<ParkourCancelEvent> cancelled = tracker.cancel(PLAYER, ParkourCancelEvent.Reason.TELEPORT);

        assertEquals(Optional.of(new ParkourCancelEvent(PLAYER, "jungle", ParkourCancelEvent.Reason.TELEPORT,
                7_500L)), cancelled);
        assertFalse(tracker.running(PLAYER));
        assertEquals(Optional.empty(), tracker.cancel(PLAYER, ParkourCancelEvent.Reason.QUIT));
        for (ParkourCancelEvent.Reason reason : ParkourCancelEvent.Reason.values()) {
            tracker.start(OTHER, COURSE, 50.0);
            assertEquals(reason, tracker.cancel(OTHER, reason).orElseThrow().reason());
        }
        assertEquals(List.of("left", "flight", "riptide", "effect", "gamemode", "teleport", "world", "death", "quit",
                "other-course", "course-changed", "shutdown", "plugin"),
                Arrays.stream(ParkourCancelEvent.Reason.values()).map(ParkourCancelEvent.Reason::id).toList());
    }

    @Test
    void aNewRunReplacesTheOldOneAndOnlyThatRunFinishes() {
        ParkourRun first = tracker.start(PLAYER, COURSE, 50.0);
        ParkourRun second = tracker.start(PLAYER, COURSE, 50.0);

        assertEquals(Optional.empty(), tracker.finish(PLAYER, first));
        assertEquals(List.of(second), tracker.runs("jungle"));
        assertEquals(Optional.of(second), tracker.finish(PLAYER, second));
        assertTrue(tracker.isEmpty());
    }

    @Test
    void theInfoShowsProgressAndTime() {
        ParkourRun run = tracker.start(PLAYER, COURSE, 50.0);
        run.leftStart(clock.get());
        run.touchCheckpoint(1);
        clock.addAndGet(2_000L);

        assertEquals(Optional.of(new ParkourRunInfo(PLAYER, "jungle", 1, 2, 2_000L, false)), tracker.info(PLAYER));
        assertEquals(Optional.empty(), tracker.info(OTHER));
    }

    @Test
    void onlyReadyCoursesCanBeRun() {
        ParkourCourse unfinished = ParkourCourse.create("open", "lobby").withStart(START);

        assertThrows(IllegalArgumentException.class, () -> tracker.start(PLAYER, unfinished, 0.0));
        assertFalse(tracker.running(PLAYER));
    }
}

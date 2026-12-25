// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.parkour;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import net.prismarin.api.stats.StatKeys;
import org.junit.jupiter.api.Test;

class ParkourCourseTest {

    private static final ParkourPoint START = new ParkourPoint(0, 64, 0, 0.0f);
    private static final ParkourPoint FIRST = new ParkourPoint(3, 65, 0, 0.0f);
    private static final ParkourPoint SECOND = new ParkourPoint(6, 66, 0, 0.0f);
    private static final ParkourPoint FINISH = new ParkourPoint(9, 67, 0, 0.0f);

    @Test
    void idsAndStatKeysFollowTheStatRules() {
        assertTrue(ParkourCourse.validId("jungle-2"));
        assertTrue(ParkourCourse.validId("Jungle"));
        assertFalse(ParkourCourse.validId("-jungle"));
        assertFalse(ParkourCourse.validId("jungle.run"));
        assertFalse(ParkourCourse.validId("a".repeat(33)));
        assertThrows(IllegalArgumentException.class, () -> ParkourCourse.create("x y", "lobby"));

        String longest = "a".repeat(32);
        ParkourCourse course = ParkourCourse.create(longest, "lobby");
        assertTrue(StatKeys.valid(course.bestTimeKey()));
        assertTrue(StatKeys.valid(course.completionsKey()));
        assertEquals(ParkourCourse.GAME, StatKeys.game(course.completionsKey()));
        assertEquals("parkour.jungle", ParkourCourse.bestTimeKey("Jungle"));
    }

    @Test
    void platesKnowTheirRole() {
        ParkourCourse course = ParkourCourse.create("jungle", "lobby").withStart(START).withCheckpoint(FIRST)
                .withCheckpoint(SECOND).withFinish(FINISH);

        assertEquals(Optional.of(new ParkourCourse.Role(ParkourCourse.Role.Kind.START, 0)),
                course.role(new ParkourPoint(0, 64, 0, 180.0f)));
        assertEquals(Optional.of(new ParkourCourse.Role(ParkourCourse.Role.Kind.CHECKPOINT, 2)), course.role(SECOND));
        assertEquals(Optional.of(new ParkourCourse.Role(ParkourCourse.Role.Kind.FINISH, 0)), course.role(FINISH));
        assertEquals(Optional.empty(), course.role(new ParkourPoint(1, 1, 1, 0.0f)));
        assertEquals(List.of(START, FIRST, SECOND, FINISH), course.plates());
        assertEquals(OptionalDouble.of(64.0), course.lowestPlate());
        assertEquals(Optional.of(FIRST), course.checkpoint(1));
        assertEquals(Optional.empty(), course.checkpoint(3));
    }

    @Test
    void removingACheckpointMovesTheLaterOnesUp() {
        ParkourCourse course = ParkourCourse.create("jungle", "lobby").withCheckpoint(FIRST).withCheckpoint(SECOND);

        assertEquals(List.of(SECOND), course.withoutCheckpoint(1).checkpoints());
        assertThrows(IllegalArgumentException.class, () -> course.withoutCheckpoint(3));
        assertFalse(course.ready());
        assertFalse(course.named());
    }

    @Test
    void theIndexOnlyHoldsReadyCourses() {
        ParkourCourse ready = ParkourCourse.create("jungle", "lobby").withStart(START).withCheckpoint(FIRST)
                .withFinish(FINISH);
        ParkourCourse open = ParkourCourse.create("open", "lobby").withStart(SECOND);
        ParkourCourse shared = ParkourCourse.create("tower", "lobby").withStart(FINISH)
                .withFinish(new ParkourPoint(20, 80, 0, 0.0f));

        ParkourPlates plates = ParkourPlates.of(List.of(ready, open, shared));

        assertEquals(List.of(new ParkourPlates.Plate("jungle",
                new ParkourCourse.Role(ParkourCourse.Role.Kind.CHECKPOINT, 1))), plates.at("lobby", 3, 65, 0));
        assertEquals(List.of(), plates.at("lobby", 6, 66, 0));
        assertEquals(2, plates.at("lobby", 9, 67, 0).size());
        assertEquals(List.of(), plates.at("other", 3, 65, 0));
        assertTrue(ParkourPlates.of(List.of(open)).isEmpty());
        assertTrue(ParkourPlates.EMPTY.at("lobby", 0, 64, 0).isEmpty());
    }

    @Test
    void negativeCoordinatesDoNotCollide() {
        ParkourCourse course = ParkourCourse.create("deep", "lobby")
                .withStart(new ParkourPoint(-1, -64, -1, 0.0f))
                .withFinish(new ParkourPoint(1, -64, 1, 0.0f));

        ParkourPlates plates = ParkourPlates.of(List.of(course));

        assertEquals(1, plates.at("lobby", -1, -64, -1).size());
        assertEquals(1, plates.at("lobby", 1, -64, 1).size());
        assertEquals(List.of(), plates.at("lobby", -1, -64, 1));
    }

    @Test
    void pointsKeepTheirFacingInOneTurn() {
        assertEquals(-90.0f, new ParkourPoint(0, 0, 0, 270.0f).yaw());
        assertEquals(45.5f, new ParkourPoint(0, 0, 0, 45.54f).yaw());
        assertEquals(0.0f, new ParkourPoint(0, 0, 0, Float.NaN).yaw());
        assertTrue(START.samePlate(new ParkourPoint(0, 64, 0, 90.0f)));
    }
}

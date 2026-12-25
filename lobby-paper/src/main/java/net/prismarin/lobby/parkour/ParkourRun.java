// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.parkour;

import java.util.Objects;
import java.util.UUID;

public final class ParkourRun {

    public enum Touch {
        HOLD,
        RESTART,
        CHECKPOINT,
        ALREADY,
        SKIPPED,
        FINISHED,
        INCOMPLETE
    }

    private final UUID player;
    private final ParkourCourse course;
    private final double fallLimit;
    private long startedAt;
    private boolean atStart;
    private int reached;
    private long time;
    private boolean finished;

    public ParkourRun(UUID player, ParkourCourse course, double fallLimit, long now) {
        this.player = Objects.requireNonNull(player, "player");
        this.course = Objects.requireNonNull(course, "course");
        if (!course.ready()) {
            throw new IllegalArgumentException(course.id() + " has no start or no finish");
        }
        this.fallLimit = fallLimit;
        restart(now);
    }

    public UUID player() {
        return player;
    }

    public ParkourCourse course() {
        return course;
    }

    public double fallLimit() {
        return fallLimit;
    }

    public boolean atStart() {
        return atStart;
    }

    public int reached() {
        return reached;
    }

    public int missing() {
        return reached + 1;
    }

    public boolean finished() {
        return finished;
    }

    public long time() {
        return time;
    }

    public long elapsed(long now) {
        if (finished) {
            return time;
        }
        return atStart ? 0L : Math.max(0L, now - startedAt);
    }

    public void restart(long now) {
        reached = 0;
        atStart = true;
        startedAt = now;
        finished = false;
        time = 0L;
    }

    public void leftStart(long now) {
        if (atStart && !finished) {
            atStart = false;
            startedAt = now;
        }
    }

    public Touch touchStart(long now) {
        if (finished) {
            return Touch.ALREADY;
        }
        if (reached > 0) {
            return Touch.RESTART;
        }
        atStart = true;
        startedAt = now;
        return Touch.HOLD;
    }

    public Touch touchCheckpoint(int number) {
        if (finished || number <= reached) {
            return Touch.ALREADY;
        }
        if (number > reached + 1) {
            return Touch.SKIPPED;
        }
        reached = number;
        atStart = false;
        return Touch.CHECKPOINT;
    }

    public Touch touchFinish(long now) {
        if (finished) {
            return Touch.ALREADY;
        }
        if (reached < course.size()) {
            return Touch.INCOMPLETE;
        }
        time = Math.max(1L, now - startedAt);
        finished = true;
        atStart = false;
        return Touch.FINISHED;
    }

    public boolean below(double y) {
        return !finished && y < fallLimit;
    }

    public ParkourPoint respawn() {
        return reached == 0 ? course.start().orElseThrow() : course.checkpoints().get(reached - 1);
    }
}

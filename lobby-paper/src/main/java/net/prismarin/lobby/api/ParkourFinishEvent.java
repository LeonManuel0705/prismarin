// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.api;

import java.util.List;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.UUID;
import net.prismarin.api.event.PrismarinEvent;
import net.prismarin.api.reward.Reward;

public final class ParkourFinishEvent implements PrismarinEvent {

    private final UUID player;
    private final String course;
    private final long timeMillis;
    private final OptionalLong previousBest;
    private final boolean personalBest;
    private final boolean courseRecord;
    private final boolean firstCompletion;
    private final boolean bestRewarded;
    private final List<Long> reachedGoals;
    private volatile Reward reward;

    public ParkourFinishEvent(UUID player, String course, long timeMillis, OptionalLong previousBest,
                              boolean personalBest, boolean courseRecord, boolean firstCompletion,
                              boolean bestRewarded, List<Long> reachedGoals, Reward reward) {
        this.player = Objects.requireNonNull(player, "player");
        this.course = Objects.requireNonNull(course, "course");
        this.timeMillis = Math.max(0L, timeMillis);
        this.previousBest = Objects.requireNonNullElse(previousBest, OptionalLong.empty());
        this.personalBest = personalBest;
        this.courseRecord = courseRecord;
        this.firstCompletion = firstCompletion;
        this.bestRewarded = bestRewarded;
        this.reachedGoals = reachedGoals == null ? List.of() : List.copyOf(reachedGoals);
        this.reward = reward == null ? Reward.EMPTY : reward;
    }

    public UUID player() {
        return player;
    }

    public String course() {
        return course;
    }

    public long timeMillis() {
        return timeMillis;
    }

    public OptionalLong previousBest() {
        return previousBest;
    }

    public boolean personalBest() {
        return personalBest;
    }

    public boolean courseRecord() {
        return courseRecord;
    }

    public boolean firstCompletion() {
        return firstCompletion;
    }

    public boolean bestRewarded() {
        return bestRewarded;
    }

    public List<Long> reachedGoals() {
        return reachedGoals;
    }

    public Reward reward() {
        return reward;
    }

    public void reward(Reward value) {
        reward = value == null ? Reward.EMPTY : value;
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.playtime;

import java.util.Objects;
import java.util.UUID;
import net.prismarin.api.event.Cancellable;
import net.prismarin.api.event.PrismarinEvent;
import net.prismarin.api.reward.Reward;

public final class PlaytimeMilestoneEvent implements PrismarinEvent, Cancellable {

    private final UUID player;
    private final PlaytimeMilestone milestone;
    private final long total;
    private volatile Reward reward;
    private volatile boolean cancelled;

    public PlaytimeMilestoneEvent(UUID player, PlaytimeMilestone milestone, long total) {
        this.player = Objects.requireNonNull(player, "player");
        this.milestone = Objects.requireNonNull(milestone, "milestone");
        this.total = Math.max(0L, total);
        this.reward = milestone.reward();
    }

    public UUID player() {
        return player;
    }

    public PlaytimeMilestone milestone() {
        return milestone;
    }

    public long hours() {
        return milestone.hours();
    }

    public long total() {
        return total;
    }

    public Reward reward() {
        return reward;
    }

    public void reward(Reward value) {
        reward = value == null ? Reward.EMPTY : value;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancelled) {
        this.cancelled = cancelled;
    }
}

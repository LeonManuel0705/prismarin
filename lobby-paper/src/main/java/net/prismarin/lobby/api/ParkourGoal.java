package net.prismarin.lobby.api;

import java.util.Objects;
import net.prismarin.api.reward.Reward;

public record ParkourGoal(long timeMillis, Reward reward) {

    public ParkourGoal {
        if (timeMillis < 1L) {
            throw new IllegalArgumentException("a goal time is at least 1 ms");
        }
        reward = Objects.requireNonNullElse(reward, Reward.EMPTY);
    }

    public boolean reachedBy(long time) {
        return time > 0L && time <= timeMillis;
    }
}

package net.prismarin.lobby.api;

import java.util.Objects;
import java.util.UUID;

public record ParkourRunInfo(UUID player, String course, int checkpoint, int checkpoints, long elapsedMillis,
                             boolean atStart) {

    public ParkourRunInfo {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(course, "course");
        checkpoint = Math.max(0, checkpoint);
        checkpoints = Math.max(checkpoint, checkpoints);
        elapsedMillis = Math.max(0L, elapsedMillis);
    }
}

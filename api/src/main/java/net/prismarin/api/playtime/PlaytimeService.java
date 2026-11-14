package net.prismarin.api.playtime;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface PlaytimeService {

    String GAME = "playtime";

    String TOTAL = "playtime.total";

    CompletableFuture<Playtime> playtime(UUID player);

    Optional<Playtime> cached(UUID player);

    CompletableFuture<OptionalInt> rank(UUID player);

    Optional<PlaytimeSession> session(UUID player);

    boolean afk(UUID player);

    void markActive(UUID player);

    String group();

    Optional<String> groupKey(String group);

    List<PlaytimeMilestone> milestones();

    CompletableFuture<Set<Long>> reachedMilestones(UUID player);

    Duration afkAfter();

    boolean countsAfk();
}

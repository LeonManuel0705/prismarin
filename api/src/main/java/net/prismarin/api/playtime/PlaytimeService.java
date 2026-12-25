// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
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

    String AFK = "playtime.afk";

    String SETTING_BREAKS = "playtime-breaks";

    String SETTING_KICK = "playtime-kick";

    CompletableFuture<Playtime> playtime(UUID player);

    Optional<Playtime> cached(UUID player);

    CompletableFuture<OptionalInt> rank(UUID player);

    Optional<PlaytimeSession> session(UUID player);

    boolean afk(UUID player);

    void markActive(UUID player);

    void markActive(UUID player, ActivityKind kind);

    String group();

    Optional<String> groupKey(String group);

    List<PlaytimeMilestone> milestones();

    CompletableFuture<Set<Long>> reachedMilestones(UUID player);

    Duration afkAfter();

    int requiredKinds();

    Set<ActivityKind> countedKinds();

    boolean breakReminders(UUID player);

    CompletableFuture<Void> setBreakReminders(UUID player, boolean enabled);

    OptionalInt kickAfter(UUID player);

    CompletableFuture<Void> setKickAfter(UUID player, OptionalInt minutes);

    List<Integer> kickOptions();
}

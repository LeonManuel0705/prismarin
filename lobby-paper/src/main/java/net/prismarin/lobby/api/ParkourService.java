// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.api;

import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.prismarin.api.stats.LeaderboardEntry;
import net.prismarin.api.stats.StatPeriod;

public interface ParkourService {

    List<ParkourCourseInfo> courses();

    Optional<ParkourCourseInfo> course(String id);

    Optional<ParkourRunInfo> run(UUID player);

    default boolean running(UUID player) {
        return run(player).isPresent();
    }

    boolean cancel(UUID player);

    CompletableFuture<OptionalLong> bestTime(UUID player, String course);

    CompletableFuture<List<LeaderboardEntry>> bestTimes(String course, StatPeriod period, int size);

    Optional<LeaderboardEntry> record(String course);
}

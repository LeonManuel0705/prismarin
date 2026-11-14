package net.prismarin.lobby.api;

import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.prismarin.api.stats.LeaderboardEntry;
import net.prismarin.api.stats.StatPeriod;
import org.bukkit.entity.Player;

public interface ParkourService {

    List<ParkourCourseInfo> courses();

    Optional<ParkourCourseInfo> course(String id);

    Optional<ParkourRunInfo> run(UUID player);

    default boolean running(UUID player) {
        return run(player).isPresent();
    }

    boolean cancel(Player player);

    CompletableFuture<OptionalLong> bestTime(UUID player, String course);

    CompletableFuture<List<LeaderboardEntry>> bestTimes(String course, StatPeriod period, int size);

    Optional<LeaderboardEntry> record(String course);
}

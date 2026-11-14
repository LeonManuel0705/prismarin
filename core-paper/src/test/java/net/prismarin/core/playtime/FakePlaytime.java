package net.prismarin.core.playtime;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.prismarin.api.playtime.Playtime;
import net.prismarin.api.playtime.PlaytimeMilestone;
import net.prismarin.api.playtime.PlaytimeService;
import net.prismarin.api.playtime.PlaytimeSession;

public final class FakePlaytime implements PlaytimeService {

    private final Map<UUID, Playtime> totals = new HashMap<>();
    private final Map<UUID, PlaytimeSession> sessions = new HashMap<>();

    public FakePlaytime total(UUID player, long seconds) {
        totals.put(player, new Playtime(player, seconds, seconds, seconds, Map.of()));
        return this;
    }

    public FakePlaytime session(UUID player, long played, boolean afk) {
        sessions.put(player, new PlaytimeSession(player, 0L, played, 0L, afk, 0L));
        return this;
    }

    @Override
    public CompletableFuture<Playtime> playtime(UUID player) {
        return CompletableFuture.completedFuture(totals.getOrDefault(player, Playtime.none(player)));
    }

    @Override
    public Optional<Playtime> cached(UUID player) {
        return Optional.ofNullable(totals.get(player));
    }

    @Override
    public CompletableFuture<OptionalInt> rank(UUID player) {
        return CompletableFuture.completedFuture(OptionalInt.empty());
    }

    @Override
    public Optional<PlaytimeSession> session(UUID player) {
        return Optional.ofNullable(sessions.get(player));
    }

    @Override
    public boolean afk(UUID player) {
        return session(player).map(PlaytimeSession::afk).orElse(false);
    }

    @Override
    public void markActive(UUID player) {
        session(player).ifPresent(found -> sessions.put(player, new PlaytimeSession(player, found.startedAt(),
                found.playedSeconds(), found.afkSeconds(), false, found.lastActivity())));
    }

    @Override
    public String group() {
        return "lobby";
    }

    @Override
    public Optional<String> groupKey(String group) {
        return PlaytimeKeys.group(group);
    }

    @Override
    public List<PlaytimeMilestone> milestones() {
        return List.of();
    }

    @Override
    public CompletableFuture<Set<Long>> reachedMilestones(UUID player) {
        return CompletableFuture.completedFuture(Set.of());
    }

    @Override
    public Duration afkAfter() {
        return Duration.ofMinutes(5);
    }

    @Override
    public boolean countsAfk() {
        return false;
    }
}

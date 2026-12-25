// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.playtime;

import java.time.Duration;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.prismarin.api.playtime.ActivityKind;
import net.prismarin.api.playtime.Playtime;
import net.prismarin.api.playtime.PlaytimeMilestone;
import net.prismarin.api.playtime.PlaytimeService;
import net.prismarin.api.playtime.PlaytimeSession;

public final class FakePlaytime implements PlaytimeService {

    private final Map<UUID, Playtime> totals = new HashMap<>();
    private final Map<UUID, PlaytimeSession> sessions = new HashMap<>();
    private final Map<UUID, Boolean> breaks = new HashMap<>();
    private final Map<UUID, Integer> kicks = new HashMap<>();

    public FakePlaytime total(UUID player, long seconds) {
        totals.put(player, new Playtime(player, seconds, seconds, seconds, Map.of()));
        return this;
    }

    public FakePlaytime playtime(Playtime playtime) {
        totals.put(playtime.player(), playtime);
        return this;
    }

    public FakePlaytime streak(UUID player, long played, long streakStartedAt) {
        sessions.put(player, new PlaytimeSession(player, streakStartedAt, played, 0L, false, streakStartedAt,
                streakStartedAt));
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
    public void markActive(UUID player, ActivityKind kind) {
        markActive(player);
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
    public int requiredKinds() {
        return 2;
    }

    @Override
    public Set<ActivityKind> countedKinds() {
        return EnumSet.allOf(ActivityKind.class);
    }

    @Override
    public boolean breakReminders(UUID player) {
        return breaks.getOrDefault(player, true);
    }

    @Override
    public CompletableFuture<Void> setBreakReminders(UUID player, boolean enabled) {
        breaks.put(player, enabled);
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public OptionalInt kickAfter(UUID player) {
        Integer minutes = kicks.get(player);
        return minutes == null ? OptionalInt.empty() : OptionalInt.of(minutes);
    }

    @Override
    public CompletableFuture<Void> setKickAfter(UUID player, OptionalInt minutes) {
        if (minutes.isPresent()) {
            kicks.put(player, minutes.getAsInt());
        } else {
            kicks.remove(player);
        }
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public List<Integer> kickOptions() {
        return List.of(60, 120, 180, 240);
    }
}

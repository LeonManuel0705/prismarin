// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.parkour;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import net.prismarin.lobby.api.ParkourCancelEvent;
import net.prismarin.lobby.api.ParkourRunInfo;

public final class ParkourTracker {

    public static final LongSupplier SYSTEM_CLOCK = () -> System.nanoTime() / 1_000_000L;

    private final LongSupplier clock;
    private final Map<UUID, ParkourRun> runs = new ConcurrentHashMap<>();

    public ParkourTracker(LongSupplier clock) {
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public long now() {
        return clock.getAsLong();
    }

    public Optional<ParkourRun> run(UUID player) {
        return player == null ? Optional.empty() : Optional.ofNullable(runs.get(player));
    }

    public boolean running(UUID player) {
        return player != null && runs.containsKey(player);
    }

    public List<ParkourRun> runs() {
        return List.copyOf(runs.values());
    }

    public List<ParkourRun> runs(String course) {
        return runs.values().stream().filter(run -> run.course().id().equals(course)).toList();
    }

    public boolean isEmpty() {
        return runs.isEmpty();
    }

    public ParkourRun start(UUID player, ParkourCourse course, double fallLimit) {
        ParkourRun run = new ParkourRun(player, course, fallLimit, now());
        runs.put(player, run);
        return run;
    }

    public Optional<ParkourRun> finish(UUID player, ParkourRun run) {
        return runs.remove(player, run) ? Optional.of(run) : Optional.empty();
    }

    public Optional<ParkourCancelEvent> cancel(UUID player, ParkourCancelEvent.Reason reason) {
        ParkourRun run = player == null ? null : runs.remove(player);
        if (run == null) {
            return Optional.empty();
        }
        return Optional.of(new ParkourCancelEvent(player, run.course().id(), reason, run.elapsed(now())));
    }

    public Optional<ParkourRunInfo> info(UUID player) {
        return run(player).map(run -> new ParkourRunInfo(player, run.course().id(), run.reached(),
                run.course().size(), run.elapsed(now()), run.atStart()));
    }
}

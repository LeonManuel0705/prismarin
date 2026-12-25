// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.parkour;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;
import net.prismarin.shared.storage.DocumentStore;

public final class ParkourRewardLedger {

    public static final String COLLECTION = "parkour-rewards";

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    public record Request(boolean best, List<Long> goals) {

        public static final Request NONE = new Request(false, List.of());

        public Request {
            goals = positive(goals);
        }

        public boolean isEmpty() {
            return !best && goals.isEmpty();
        }
    }

    public record Claim(boolean best, long bestAgainAt, List<Long> goals) {

        public static final Claim NONE = new Claim(false, 0L, List.of());

        public Claim {
            goals = positive(goals);
        }

        public boolean isEmpty() {
            return !best && goals.isEmpty();
        }
    }

    private static final class Stored {

        String player;
        String name;
        Map<String, Course> courses;
    }

    private static final class Course {

        Long best;
        Map<String, Long> goals;
    }

    private final DocumentStore documents;
    private final LongSupplier clock;

    public ParkourRewardLedger(DocumentStore documents, LongSupplier clock) {
        this.documents = Objects.requireNonNull(documents, "documents");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public Claim claim(UUID player, String name, String course, Request request, Duration cooldown) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(course, "course");
        if (request == null || request.isEmpty()) {
            return Claim.NONE;
        }
        long now = clock.getAsLong();
        long wait = Math.max(0L, cooldown == null ? 0L : cooldown.toMillis());
        AtomicReference<Claim> claimed = new AtomicReference<>(Claim.NONE);
        documents.update(COLLECTION, player.toString(), current -> {
            Stored stored = decode(current, player);
            Course entry = stored.courses.computeIfAbsent(course, id -> new Course());
            entry.goals = entry.goals == null ? new LinkedHashMap<>() : new LinkedHashMap<>(entry.goals);
            boolean best = false;
            long againAt = 0L;
            if (request.best()) {
                if (entry.best == null || now - entry.best >= wait) {
                    entry.best = now;
                    best = true;
                } else {
                    againAt = entry.best + wait;
                }
            }
            List<Long> goals = new ArrayList<>();
            for (long goal : request.goals()) {
                if (entry.goals.putIfAbsent(Long.toString(goal), now) == null) {
                    goals.add(goal);
                }
            }
            claimed.set(new Claim(best, againAt, goals));
            if (!best && goals.isEmpty()) {
                return null;
            }
            if (name != null && !name.isBlank()) {
                stored.name = name;
            }
            return GSON.toJson(stored);
        });
        return claimed.get();
    }

    public OptionalLong lastBestReward(UUID player, String course) {
        Course entry = decode(documents.find(COLLECTION, player.toString()).orElse(null), player).courses.get(course);
        return entry == null || entry.best == null ? OptionalLong.empty() : OptionalLong.of(entry.best);
    }

    public Set<Long> reachedGoals(UUID player, String course) {
        Course entry = decode(documents.find(COLLECTION, player.toString()).orElse(null), player).courses.get(course);
        Set<Long> goals = new TreeSet<>();
        if (entry == null || entry.goals == null) {
            return goals;
        }
        for (String key : entry.goals.keySet()) {
            try {
                long value = Long.parseLong(key.strip());
                if (value > 0L) {
                    goals.add(value);
                }
            } catch (NumberFormatException e) {
                continue;
            }
        }
        return goals;
    }

    private static List<Long> positive(Collection<Long> values) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        return List.copyOf(new TreeSet<>(values.stream().filter(value -> value != null && value > 0L).toList()));
    }

    private static Stored decode(String json, UUID player) {
        Stored stored = null;
        if (json != null && !json.isBlank()) {
            try {
                stored = GSON.fromJson(json, Stored.class);
            } catch (JsonParseException e) {
                stored = null;
            }
        }
        if (stored == null) {
            stored = new Stored();
        }
        stored.player = player.toString();
        stored.name = stored.name == null ? "" : stored.name;
        stored.courses = stored.courses == null ? new LinkedHashMap<>() : new LinkedHashMap<>(stored.courses);
        stored.courses.values().removeIf(Objects::isNull);
        return stored;
    }
}

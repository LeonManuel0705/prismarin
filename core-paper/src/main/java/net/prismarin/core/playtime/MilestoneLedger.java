// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.playtime;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.prismarin.shared.storage.DocumentStore;

public final class MilestoneLedger {

    public static final String COLLECTION = "playtime-milestones";

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private static final class Stored {

        String player;
        String name;
        Map<String, Long> reached;
    }

    private final DocumentStore documents;
    private final Clock clock;

    public MilestoneLedger(DocumentStore documents, Clock clock) {
        this.documents = Objects.requireNonNull(documents, "documents");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public Set<Long> reached(UUID player) {
        Objects.requireNonNull(player, "player");
        return hours(decode(documents.find(COLLECTION, player.toString()).orElse(null), player));
    }

    public List<Long> claim(UUID player, String name, Collection<Long> hours) {
        Objects.requireNonNull(player, "player");
        if (hours == null || hours.isEmpty()) {
            return List.of();
        }
        Set<Long> wanted = new TreeSet<>();
        for (Long value : hours) {
            if (value != null && value > 0L) {
                wanted.add(value);
            }
        }
        if (wanted.isEmpty()) {
            return List.of();
        }
        long now = clock.millis();
        AtomicReference<List<Long>> claimed = new AtomicReference<>(List.of());
        documents.update(COLLECTION, player.toString(), current -> {
            Stored stored = decode(current, player);
            Set<Long> known = hours(stored);
            List<Long> added = new ArrayList<>();
            for (long value : wanted) {
                if (!known.contains(value)) {
                    stored.reached.put(Long.toString(value), now);
                    added.add(value);
                }
            }
            claimed.set(List.copyOf(added));
            if (added.isEmpty()) {
                return null;
            }
            if (name != null && !name.isBlank()) {
                stored.name = name;
            }
            return GSON.toJson(stored);
        });
        return claimed.get();
    }

    private static Set<Long> hours(Stored stored) {
        Set<Long> hours = new TreeSet<>();
        for (String key : stored.reached.keySet()) {
            try {
                long value = Long.parseLong(key.strip());
                if (value > 0L) {
                    hours.add(value);
                }
            } catch (NumberFormatException e) {
                continue;
            }
        }
        return hours;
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
        stored.reached = stored.reached == null ? new LinkedHashMap<>() : new LinkedHashMap<>(stored.reached);
        return stored;
    }
}

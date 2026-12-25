// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.playtime;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public record Playtime(UUID player, long total, long weekly, long monthly, long afk, long today, long todayAfk,
                       Map<String, Long> groups) {

    public Playtime {
        Objects.requireNonNull(player, "player");
        total = Math.max(0L, total);
        weekly = Math.max(0L, weekly);
        monthly = Math.max(0L, monthly);
        afk = Math.max(0L, afk);
        today = Math.max(0L, today);
        todayAfk = Math.max(0L, todayAfk);
        groups = ordered(groups);
    }

    public Playtime(UUID player, long total, long weekly, long monthly, Map<String, Long> groups) {
        this(player, total, weekly, monthly, 0L, 0L, 0L, groups);
    }

    public static Playtime none(UUID player) {
        return new Playtime(player, 0L, 0L, 0L, 0L, 0L, 0L, Map.of());
    }

    public long group(String group) {
        return group == null ? 0L : groups.getOrDefault(group.strip().toLowerCase(Locale.ROOT), 0L);
    }

    public Map<String, Long> topGroups(int limit) {
        if (limit <= 0 || groups.isEmpty()) {
            return Map.of();
        }
        Map<String, Long> top = new LinkedHashMap<>();
        for (Map.Entry<String, Long> entry : groups.entrySet()) {
            if (top.size() >= limit) {
                break;
            }
            top.put(entry.getKey(), entry.getValue());
        }
        return Collections.unmodifiableMap(top);
    }

    public boolean isEmpty() {
        return total == 0L && afk == 0L && today == 0L && todayAfk == 0L && groups.isEmpty();
    }

    private static Map<String, Long> ordered(Map<String, Long> groups) {
        if (groups == null || groups.isEmpty()) {
            return Map.of();
        }
        Map<String, Long> merged = new HashMap<>();
        groups.forEach((group, seconds) -> {
            if (group != null && !group.isBlank() && seconds != null && seconds > 0L) {
                merged.merge(group.strip().toLowerCase(Locale.ROOT), seconds, Long::sum);
            }
        });
        Map<String, Long> sorted = new LinkedHashMap<>();
        merged.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed()
                        .thenComparing(Map.Entry.comparingByKey()))
                .forEach(entry -> sorted.put(entry.getKey(), entry.getValue()));
        return Collections.unmodifiableMap(sorted);
    }
}

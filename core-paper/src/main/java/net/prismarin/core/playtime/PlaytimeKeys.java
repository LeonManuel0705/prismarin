// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.playtime;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import net.prismarin.api.playtime.PlaytimeService;
import net.prismarin.api.stats.StatKeys;

public final class PlaytimeKeys {

    public static final String GAME_TEXT = "playtime.stat.game";
    public static final String TOTAL_TEXT = "playtime.stat.total";
    public static final String GROUP_TEXT = "playtime.stat.group";
    public static final String AFK_TEXT = "playtime.stat.afk";

    static final String PREFIX = PlaytimeService.GAME + ".";
    static final Set<String> RESERVED = Set.of(PlaytimeService.TOTAL.substring(PREFIX.length()),
            PlaytimeService.AFK.substring(PREFIX.length()));
    static final int MAX_GROUP = 64 - PREFIX.length();

    private static final Pattern OUTSIDE = Pattern.compile("[^a-z0-9-]+");
    private static final Pattern EDGES = Pattern.compile("^-+|-+$");

    private PlaytimeKeys() {
        throw new AssertionError();
    }

    public static Optional<String> group(String group) {
        if (group == null) {
            return Optional.empty();
        }
        String id = EDGES.matcher(OUTSIDE.matcher(group.strip().toLowerCase(Locale.ROOT)).replaceAll("-"))
                .replaceAll("");
        if (id.length() > MAX_GROUP) {
            id = EDGES.matcher(id.substring(0, MAX_GROUP)).replaceAll("");
        }
        if (id.isEmpty() || RESERVED.contains(id)) {
            return Optional.empty();
        }
        String key = PREFIX + id;
        return StatKeys.valid(key) ? Optional.of(key) : Optional.empty();
    }

    public static Optional<String> groupOf(String key) {
        if (!StatKeys.valid(key)) {
            return Optional.empty();
        }
        String normalized = StatKeys.key(key);
        if (!normalized.startsWith(PREFIX) || normalized.equals(PlaytimeService.TOTAL)
                || normalized.equals(PlaytimeService.AFK)) {
            return Optional.empty();
        }
        String group = normalized.substring(PREFIX.length());
        return group.isEmpty() ? Optional.empty() : Optional.of(group);
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.playtime;

import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.ToLongFunction;
import net.prismarin.api.playtime.Playtime;
import net.prismarin.api.playtime.PlaytimeService;
import net.prismarin.api.playtime.PlaytimeSession;

public final class PlaytimePlaceholders {

    public static final String PLAYTIME = "playtime";
    public static final String SECONDS = "playtime_seconds";
    public static final String SESSION = "playtime_session";
    public static final String TODAY = "playtime_today";
    public static final String TODAY_SECONDS = "playtime_today_seconds";
    public static final String AFK_TIME = "playtime_afk";
    public static final String AFK_TODAY = "playtime_afk_today";
    public static final String STREAK = "playtime_streak";
    public static final String AFK = "afk";

    private static final Set<String> KEYS = Set.of(PLAYTIME, SECONDS, SESSION, TODAY, TODAY_SECONDS, AFK_TIME,
            AFK_TODAY, STREAK, AFK);

    private final PlaytimeService playtime;
    private final BiFunction<UUID, Long, String> readable;

    public PlaytimePlaceholders(PlaytimeService playtime, BiFunction<UUID, Long, String> readable) {
        this.playtime = playtime;
        this.readable = readable;
    }

    public static boolean candidate(String key) {
        return KEYS.contains(key);
    }

    public String resolve(UUID player, String key) {
        return switch (key) {
            case PLAYTIME -> readable.apply(player, value(player, Playtime::total));
            case SECONDS -> Long.toString(value(player, Playtime::total));
            case SESSION -> readable.apply(player, session(player, false));
            case TODAY -> readable.apply(player, value(player, Playtime::today));
            case TODAY_SECONDS -> Long.toString(value(player, Playtime::today));
            case AFK_TIME -> readable.apply(player, value(player, Playtime::afk));
            case AFK_TODAY -> readable.apply(player, value(player, Playtime::todayAfk));
            case STREAK -> readable.apply(player, session(player, true));
            case AFK -> String.valueOf(player != null && playtime.afk(player));
            default -> null;
        };
    }

    private long value(UUID player, ToLongFunction<Playtime> field) {
        return player == null ? 0L : playtime.cached(player).map(found -> field.applyAsLong(found)).orElse(0L);
    }

    private long session(UUID player, boolean streak) {
        if (player == null) {
            return 0L;
        }
        long now = System.currentTimeMillis();
        return playtime.session(player)
                .map(found -> streak ? found.streakSeconds(now) : found.playedSeconds())
                .orElse(0L);
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.playtime;

import java.util.Map;
import java.util.OptionalLong;
import java.util.TreeMap;

public final class BreakSchedule {

    public enum Kick {
        NONE,
        WARN,
        LATE_WARN,
        KICK,
        REJOIN
    }

    public static final long LATE_GRACE_MILLIS = 60_000L;

    private BreakSchedule() {
        throw new AssertionError();
    }

    public static OptionalLong due(PlaytimeSettings.Breaks breaks, long minutes, long notified) {
        if (!breaks.enabled() || breaks.reminders().isEmpty()) {
            return OptionalLong.empty();
        }
        TreeMap<Long, String> stages = new TreeMap<>(breaks.reminders());
        Map.Entry<Long, String> reached = stages.floorEntry(minutes);
        if (reached == null) {
            return OptionalLong.empty();
        }
        long due = reached.getKey();
        long last = stages.lastKey();
        if (minutes >= last && breaks.repeatMinutes() > 0) {
            due = last + (minutes - last) / breaks.repeatMinutes() * breaks.repeatMinutes();
        }
        return due > notified ? OptionalLong.of(due) : OptionalLong.empty();
    }

    public static String message(PlaytimeSettings.Breaks breaks, long due) {
        TreeMap<Long, String> stages = new TreeMap<>(breaks.reminders());
        Map.Entry<Long, String> stage = stages.floorEntry(due);
        return stage == null ? PlaytimeSettings.GENTLE : stage.getValue();
    }

    public static Kick kick(long playedSeconds, long limitMinutes, int warningMinutes, boolean warned) {
        return kick(playedSeconds, limitMinutes, warningMinutes, warned, 0L, 0L, false, false);
    }

    public static Kick kick(long playedSeconds, long limitMinutes, int warningMinutes, boolean warned,
                            long graceUntil, long now, boolean firstCheck, boolean kickedBefore) {
        if (limitMinutes <= 0L) {
            return Kick.NONE;
        }
        long limit = limitMinutes * 60L;
        if (playedSeconds >= limit) {
            if (firstCheck && kickedBefore) {
                return Kick.REJOIN;
            }
            if (warningMinutes > 0 && !warned) {
                return Kick.LATE_WARN;
            }
            return graceUntil > now ? Kick.NONE : Kick.KICK;
        }
        if (warningMinutes > 0 && !warned && limitMinutes > warningMinutes
                && playedSeconds >= limit - warningMinutes * 60L) {
            return Kick.WARN;
        }
        return Kick.NONE;
    }
}

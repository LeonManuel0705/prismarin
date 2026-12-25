// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.playtime;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.prismarin.api.playtime.ActivityKind;
import net.prismarin.api.playtime.AfkChangedEvent;
import net.prismarin.api.playtime.PlaytimeSession;

public final class ActivityTracker {

    private static final long SECOND = 1_000L;
    private static final long NEVER = Long.MIN_VALUE;
    private static final int KINDS = ActivityKind.values().length;

    public record Rules(long afkMillis, int required, Set<ActivityKind> counted, long pauseMillis) {

        public static final Rules OFF = new Rules(0L, 1, EnumSet.allOf(ActivityKind.class), 0L);

        public Rules {
            afkMillis = Math.max(0L, afkMillis);
            counted = counted == null || counted.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(counted));
            required = Math.clamp(required, 1, Math.max(1, counted.size()));
            pauseMillis = Math.max(0L, pauseMillis);
        }

        boolean detects() {
            return afkMillis > 0L && !counted.isEmpty();
        }
    }

    public record Seconds(long active, long afk) {

        public static final Seconds NONE = new Seconds(0L, 0L);

        public Seconds {
            active = Math.max(0L, active);
            afk = Math.max(0L, afk);
        }

        public boolean empty() {
            return active == 0L && afk == 0L;
        }

        Seconds plus(Seconds other) {
            return new Seconds(active + other.active, afk + other.afk);
        }

        Seconds minus(Seconds other) {
            return new Seconds(active - other.active, afk - other.afk);
        }
    }

    public record Credit(UUID player, Seconds seconds, Seconds day, long streak, long lastActive) {

        public Credit {
            seconds = seconds == null ? Seconds.NONE : seconds;
            day = day == null ? Seconds.NONE : day;
        }

        public Credit(UUID player, Seconds seconds) {
            this(player, seconds, Seconds.NONE, 0L, 0L);
        }

        public boolean empty() {
            return seconds.empty() && day.empty();
        }
    }

    public record Drain(List<Credit> credits, List<AfkChangedEvent> changes) {

        public Drain {
            credits = List.copyOf(credits);
            changes = List.copyOf(changes);
        }
    }

    private static final class Session {

        private final long started;
        private final long[] last = new long[KINDS];
        private long forcedUntil;
        private long classified;
        private boolean afk;
        private long quietSince;
        private long quietFloor;
        private long pendingActive;
        private long pendingAfk;
        private long dayActive;
        private long dayAfk;
        private long played;
        private long idle;
        private long streak;
        private boolean masked = true;

        private Session(long now, long grace) {
            this.started = now;
            this.classified = now;
            this.forcedUntil = now + grace;
            this.streak = now;
            this.quietFloor = now;
            Arrays.fill(last, NEVER);
        }

        private Session copy() {
            Session copy = new Session(started, 0L);
            System.arraycopy(last, 0, copy.last, 0, KINDS);
            copy.forcedUntil = forcedUntil;
            copy.classified = classified;
            copy.afk = afk;
            copy.quietSince = quietSince;
            copy.quietFloor = quietFloor;
            copy.pendingActive = pendingActive;
            copy.pendingAfk = pendingAfk;
            copy.dayActive = dayActive;
            copy.dayAfk = dayAfk;
            copy.played = played;
            copy.idle = idle;
            copy.streak = streak;
            copy.masked = masked;
            return copy;
        }
    }

    private final Clock clock;
    private final Map<UUID, Session> sessions = new LinkedHashMap<>();
    private final Map<UUID, Seconds> inFlight = new HashMap<>();
    private final Map<UUID, Seconds> leftovers = new LinkedHashMap<>();
    private final Map<UUID, Seconds> dayInFlight = new HashMap<>();
    private final Map<UUID, Seconds> dayLeftovers = new LinkedHashMap<>();
    private Rules rules;

    public ActivityTracker(Clock clock, Rules rules) {
        this.clock = Objects.requireNonNull(clock, "clock");
        this.rules = rules == null ? Rules.OFF : rules;
    }

    public synchronized Rules rules() {
        return rules;
    }

    public synchronized List<AfkChangedEvent> configure(Rules fresh) {
        long now = clock.millis();
        List<AfkChangedEvent> changes = new ArrayList<>();
        sessions.forEach((player, session) -> advance(player, session, now, changes));
        rules = fresh == null ? Rules.OFF : fresh;
        sessions.forEach((player, session) -> {
            if (session.afk && active(session, now)) {
                wake(player, session, now, changes);
            }
        });
        return List.copyOf(changes);
    }

    public synchronized boolean join(UUID player) {
        Objects.requireNonNull(player, "player");
        if (sessions.containsKey(player)) {
            return false;
        }
        sessions.put(player, new Session(clock.millis(), rules.afkMillis()));
        return true;
    }

    public synchronized boolean tracked(UUID player) {
        return player != null && sessions.containsKey(player);
    }

    public synchronized Set<UUID> players() {
        return Set.copyOf(sessions.keySet());
    }

    public synchronized List<AfkChangedEvent> activity(UUID player, ActivityKind kind) {
        Session session = player == null || kind == null ? null : sessions.get(player);
        if (session == null) {
            return List.of();
        }
        long now = clock.millis();
        List<AfkChangedEvent> changes = new ArrayList<>(0);
        advance(player, session, now, changes);
        session.last[kind.ordinal()] = Math.max(session.last[kind.ordinal()], now);
        if (session.afk && active(session, now)) {
            wake(player, session, now, changes);
        }
        return changes.isEmpty() ? List.of() : List.copyOf(changes);
    }

    public synchronized List<AfkChangedEvent> activity(UUID player) {
        Session session = player == null ? null : sessions.get(player);
        if (session == null) {
            return List.of();
        }
        long now = clock.millis();
        List<AfkChangedEvent> changes = new ArrayList<>(0);
        advance(player, session, now, changes);
        session.forcedUntil = Math.max(session.forcedUntil, now + rules.afkMillis());
        if (session.afk) {
            wake(player, session, now, changes);
        }
        return changes.isEmpty() ? List.of() : List.copyOf(changes);
    }

    public synchronized List<AfkChangedEvent> tick() {
        long now = clock.millis();
        List<AfkChangedEvent> changes = new ArrayList<>(0);
        sessions.forEach((player, session) -> advance(player, session, now, changes));
        return changes.isEmpty() ? List.of() : List.copyOf(changes);
    }

    public synchronized Drain drain() {
        long now = clock.millis();
        List<AfkChangedEvent> changes = new ArrayList<>();
        List<Credit> credits = new ArrayList<>();
        sessions.forEach((player, session) -> {
            advance(player, session, now, changes);
            Credit credit = take(player, session, now);
            if (!credit.empty()) {
                credits.add(credit);
            }
        });
        Iterator<Map.Entry<UUID, Seconds>> left = leftovers.entrySet().iterator();
        while (left.hasNext()) {
            Map.Entry<UUID, Seconds> entry = left.next();
            inFlight.merge(entry.getKey(), entry.getValue(), Seconds::plus);
            credits.add(new Credit(entry.getKey(), entry.getValue()));
            left.remove();
        }
        Iterator<Map.Entry<UUID, Seconds>> days = dayLeftovers.entrySet().iterator();
        while (days.hasNext()) {
            Map.Entry<UUID, Seconds> entry = days.next();
            dayInFlight.merge(entry.getKey(), entry.getValue(), Seconds::plus);
            credits.add(new Credit(entry.getKey(), Seconds.NONE, entry.getValue(), 0L, 0L));
            days.remove();
        }
        return new Drain(credits, changes);
    }

    public synchronized Credit quit(UUID player) {
        Session session = player == null ? null : sessions.remove(player);
        if (session == null) {
            return new Credit(player, Seconds.NONE);
        }
        long now = clock.millis();
        advance(player, session, now, new ArrayList<>(0));
        return take(player, session, now);
    }

    public synchronized void confirm(UUID player, Seconds seconds) {
        settle(inFlight, player, seconds);
    }

    public synchronized void confirmDay(UUID player, Seconds seconds) {
        settle(dayInFlight, player, seconds);
    }

    public synchronized void restore(UUID player, Seconds seconds) {
        if (player == null || seconds == null || seconds.empty()) {
            return;
        }
        settle(inFlight, player, seconds);
        Session session = sessions.get(player);
        if (session != null) {
            session.pendingActive += seconds.active() * SECOND;
            session.pendingAfk += seconds.afk() * SECOND;
        } else {
            leftovers.merge(player, seconds, Seconds::plus);
        }
    }

    public synchronized void restoreDay(UUID player, Seconds seconds) {
        if (player == null || seconds == null || seconds.empty()) {
            return;
        }
        settle(dayInFlight, player, seconds);
        Session session = sessions.get(player);
        if (session != null) {
            session.dayActive += seconds.active() * SECOND;
            session.dayAfk += seconds.afk() * SECOND;
        } else {
            dayLeftovers.merge(player, seconds, Seconds::plus);
        }
    }

    public synchronized Seconds unflushed(UUID player) {
        if (player == null) {
            return Seconds.NONE;
        }
        Seconds seconds = inFlight.getOrDefault(player, Seconds.NONE)
                .plus(leftovers.getOrDefault(player, Seconds.NONE));
        Session session = sessions.get(player);
        if (session != null) {
            Session view = session.copy();
            advance(player, view, clock.millis(), null);
            seconds = seconds.plus(new Seconds(view.pendingActive / SECOND, view.pendingAfk / SECOND));
        }
        return seconds;
    }

    public synchronized Seconds unflushedDay(UUID player) {
        if (player == null) {
            return Seconds.NONE;
        }
        Seconds seconds = dayInFlight.getOrDefault(player, Seconds.NONE)
                .plus(dayLeftovers.getOrDefault(player, Seconds.NONE));
        Session session = sessions.get(player);
        if (session != null) {
            Session view = session.copy();
            advance(player, view, clock.millis(), null);
            seconds = seconds.plus(new Seconds(view.dayActive / SECOND, view.dayAfk / SECOND));
        }
        return seconds;
    }

    public synchronized boolean afk(UUID player) {
        Session session = player == null ? null : sessions.get(player);
        return session != null && (session.afk || !active(session, clock.millis()));
    }

    public synchronized Optional<PlaytimeSession> session(UUID player) {
        Session session = player == null ? null : sessions.get(player);
        if (session == null) {
            return Optional.empty();
        }
        long now = clock.millis();
        Session view = session.copy();
        advance(player, view, now, null);
        return Optional.of(new PlaytimeSession(player, view.started, view.played / SECOND, view.idle / SECOND,
                view.afk, lastActive(view, now), view.streak));
    }

    public synchronized long streak(UUID player) {
        Session session = player == null ? null : sessions.get(player);
        return session == null ? 0L : session.streak;
    }

    public synchronized long lastActive(UUID player) {
        Session session = player == null ? null : sessions.get(player);
        if (session == null) {
            return 0L;
        }
        long now = clock.millis();
        Session view = session.copy();
        advance(player, view, now, null);
        return lastActive(view, now);
    }

    public synchronized boolean continueStreak(UUID player, long start, long lastActive) {
        Session session = player == null ? null : sessions.get(player);
        if (session == null || start <= 0L || lastActive <= 0L) {
            return false;
        }
        if (session.started - lastActive >= rules.pauseMillis() || start > session.started
                || lastActive > session.started) {
            return false;
        }
        session.streak = Math.min(session.streak, start);
        session.quietFloor = Math.min(session.quietFloor, lastActive);
        session.forcedUntil = Math.min(session.forcedUntil, lastActive + rules.afkMillis());
        return true;
    }

    public synchronized boolean masked(UUID player) {
        Session session = player == null ? null : sessions.get(player);
        return session != null && session.masked;
    }

    public synchronized void unmask(UUID player) {
        Session session = player == null ? null : sessions.get(player);
        if (session != null) {
            session.masked = false;
        }
    }

    private Credit take(UUID player, Session session, long now) {
        long active = session.pendingActive / SECOND;
        long afk = session.pendingAfk / SECOND;
        session.pendingActive -= active * SECOND;
        session.pendingAfk -= afk * SECOND;
        long dayActive = session.dayActive / SECOND;
        long dayAfk = session.dayAfk / SECOND;
        session.dayActive -= dayActive * SECOND;
        session.dayAfk -= dayAfk * SECOND;
        Seconds seconds = new Seconds(active, afk);
        Seconds day = new Seconds(dayActive, dayAfk);
        if (!seconds.empty()) {
            inFlight.merge(player, seconds, Seconds::plus);
        }
        if (!day.empty()) {
            dayInFlight.merge(player, day, Seconds::plus);
        }
        return session.masked ? new Credit(player, seconds, day, 0L, 0L)
                : new Credit(player, seconds, day, session.streak, lastActive(session, now));
    }

    private static void settle(Map<UUID, Seconds> flight, UUID player, Seconds seconds) {
        if (player == null || seconds == null || seconds.empty()) {
            return;
        }
        flight.computeIfPresent(player, (key, value) -> {
            Seconds rest = value.minus(seconds);
            return rest.empty() ? null : rest;
        });
    }

    private void wake(UUID player, Session session, long now, List<AfkChangedEvent> changes) {
        session.afk = false;
        long since = session.quietSince;
        if (rules.pauseMillis() > 0L && now - since >= rules.pauseMillis()) {
            session.streak = now;
        }
        if (changes != null) {
            changes.add(new AfkChangedEvent(player, false, now - since));
        }
    }

    private void advance(UUID player, Session session, long now, List<AfkChangedEvent> changes) {
        if (now < session.classified) {
            session.classified = now;
            return;
        }
        if (!session.afk) {
            long drop = dropTime(session);
            if (drop <= now) {
                long at = Math.max(drop, session.classified);
                classify(session, at, false);
                session.afk = true;
                session.quietSince = Math.max(session.quietFloor, drop - rules.afkMillis());
                if (changes != null) {
                    changes.add(new AfkChangedEvent(player, true, now - session.quietSince));
                }
            }
        }
        classify(session, now, session.afk);
        if (session.afk && rules.pauseMillis() > 0L && now - session.quietSince >= rules.pauseMillis()) {
            session.streak = now;
        }
    }

    private boolean active(Session session, long now) {
        return now < dropTime(session);
    }

    private long dropTime(Session session) {
        if (!rules.detects()) {
            return Long.MAX_VALUE;
        }
        long[] seen = new long[rules.counted().size()];
        int index = 0;
        for (ActivityKind kind : rules.counted()) {
            seen[index++] = session.last[kind.ordinal()];
        }
        Arrays.sort(seen);
        long qualified = seen[seen.length - rules.required()];
        long byActivity = qualified == NEVER ? NEVER : qualified + rules.afkMillis();
        return Math.max(session.forcedUntil, byActivity);
    }

    private long lastActive(Session session, long now) {
        if (!rules.detects()) {
            return now;
        }
        if (session.afk) {
            return session.quietSince;
        }
        return Math.min(now, Math.max(session.quietFloor, dropTime(session) - rules.afkMillis()));
    }

    private static void classify(Session session, long until, boolean away) {
        long span = until - session.classified;
        if (span <= 0L) {
            return;
        }
        session.classified = until;
        if (away) {
            session.idle += span;
            session.pendingAfk += span;
            session.dayAfk += span;
        } else {
            session.played += span;
            session.pendingActive += span;
            session.dayActive += span;
        }
    }
}

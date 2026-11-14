package net.prismarin.core.playtime;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.prismarin.api.playtime.AfkChangedEvent;
import net.prismarin.api.playtime.PlaytimeSession;

public final class ActivityTracker {

    private static final long SECOND = 1_000L;

    public record Credit(UUID player, long seconds) {
    }

    public record Drain(List<Credit> credits, List<AfkChangedEvent> changes) {

        public Drain {
            credits = List.copyOf(credits);
            changes = List.copyOf(changes);
        }
    }

    private static final class Session {

        private final long started;
        private long lastActivity;
        private long classified;
        private boolean afk;
        private long pending;
        private long played;
        private long idle;

        private Session(long now) {
            this.started = now;
            this.lastActivity = now;
            this.classified = now;
        }

        private Session copy() {
            Session copy = new Session(started);
            copy.lastActivity = lastActivity;
            copy.classified = classified;
            copy.afk = afk;
            copy.pending = pending;
            copy.played = played;
            copy.idle = idle;
            return copy;
        }
    }

    private final Clock clock;
    private final Map<UUID, Session> sessions = new LinkedHashMap<>();
    private final Map<UUID, Long> inFlight = new HashMap<>();
    private final Map<UUID, Long> leftovers = new LinkedHashMap<>();
    private long afkMillis;
    private boolean countAfk;

    public ActivityTracker(Clock clock, long afkMillis, boolean countAfk) {
        this.clock = Objects.requireNonNull(clock, "clock");
        this.afkMillis = Math.max(0L, afkMillis);
        this.countAfk = countAfk;
    }

    public synchronized List<AfkChangedEvent> configure(long newAfkMillis, boolean newCountAfk) {
        long now = clock.millis();
        List<AfkChangedEvent> changes = new ArrayList<>();
        sessions.forEach((player, session) -> advance(player, session, now, changes));
        afkMillis = Math.max(0L, newAfkMillis);
        countAfk = newCountAfk;
        sessions.forEach((player, session) -> {
            if (session.afk && !pastThreshold(session, now)) {
                session.afk = false;
                changes.add(new AfkChangedEvent(player, false, now - session.lastActivity));
            }
        });
        return List.copyOf(changes);
    }

    public synchronized boolean join(UUID player) {
        Objects.requireNonNull(player, "player");
        if (sessions.containsKey(player)) {
            return false;
        }
        sessions.put(player, new Session(clock.millis()));
        return true;
    }

    public synchronized boolean tracked(UUID player) {
        return player != null && sessions.containsKey(player);
    }

    public synchronized Set<UUID> players() {
        return Set.copyOf(sessions.keySet());
    }

    public synchronized List<AfkChangedEvent> activity(UUID player) {
        Session session = player == null ? null : sessions.get(player);
        if (session == null) {
            return List.of();
        }
        long now = clock.millis();
        List<AfkChangedEvent> changes = new ArrayList<>(0);
        advance(player, session, now, changes);
        if (session.afk) {
            session.afk = false;
            changes.add(new AfkChangedEvent(player, false, now - session.lastActivity));
        }
        session.lastActivity = now;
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
            long seconds = session.pending / SECOND;
            if (seconds > 0L) {
                session.pending -= seconds * SECOND;
                credits.add(send(player, seconds));
            }
        });
        Iterator<Map.Entry<UUID, Long>> left = leftovers.entrySet().iterator();
        while (left.hasNext()) {
            Map.Entry<UUID, Long> entry = left.next();
            credits.add(send(entry.getKey(), entry.getValue()));
            left.remove();
        }
        return new Drain(credits, changes);
    }

    public synchronized long quit(UUID player) {
        Session session = player == null ? null : sessions.remove(player);
        if (session == null) {
            return 0L;
        }
        advance(player, session, clock.millis(), new ArrayList<>(0));
        long seconds = session.pending / SECOND;
        if (seconds > 0L) {
            send(player, seconds);
        }
        return seconds;
    }

    public synchronized void confirm(UUID player, long seconds) {
        if (player == null || seconds <= 0L) {
            return;
        }
        inFlight.computeIfPresent(player, (key, value) -> value - seconds > 0L ? value - seconds : null);
    }

    public synchronized void restore(UUID player, long seconds) {
        if (player == null || seconds <= 0L) {
            return;
        }
        confirm(player, seconds);
        Session session = sessions.get(player);
        if (session != null) {
            session.pending += seconds * SECOND;
        } else {
            leftovers.merge(player, seconds, Long::sum);
        }
    }

    public synchronized long unflushed(UUID player) {
        if (player == null) {
            return 0L;
        }
        long seconds = inFlight.getOrDefault(player, 0L) + leftovers.getOrDefault(player, 0L);
        Session session = sessions.get(player);
        if (session != null) {
            Session view = session.copy();
            advance(player, view, clock.millis(), null);
            seconds += view.pending / SECOND;
        }
        return seconds;
    }

    public synchronized boolean afk(UUID player) {
        Session session = player == null ? null : sessions.get(player);
        return session != null && (session.afk || pastThreshold(session, clock.millis()));
    }

    public synchronized Optional<PlaytimeSession> session(UUID player) {
        Session session = player == null ? null : sessions.get(player);
        if (session == null) {
            return Optional.empty();
        }
        Session view = session.copy();
        advance(player, view, clock.millis(), null);
        return Optional.of(new PlaytimeSession(player, view.started, view.played / SECOND, view.idle / SECOND,
                view.afk, view.lastActivity));
    }

    private Credit send(UUID player, long seconds) {
        inFlight.merge(player, seconds, Long::sum);
        return new Credit(player, seconds);
    }

    private void advance(UUID player, Session session, long now, List<AfkChangedEvent> changes) {
        if (now < session.classified) {
            session.classified = now;
            session.lastActivity = Math.min(session.lastActivity, now);
            return;
        }
        if (!session.afk && pastThreshold(session, now)) {
            classify(session, session.lastActivity + afkMillis, false);
            session.afk = true;
            if (changes != null) {
                changes.add(new AfkChangedEvent(player, true, now - session.lastActivity));
            }
        }
        classify(session, now, session.afk);
    }

    private void classify(Session session, long until, boolean away) {
        long span = until - session.classified;
        if (span <= 0L) {
            return;
        }
        session.classified = until;
        if (away) {
            session.idle += span;
            if (!countAfk) {
                return;
            }
        }
        session.pending += span;
        session.played += span;
    }

    private boolean pastThreshold(Session session, long now) {
        return afkMillis > 0L && now - session.lastActivity >= afkMillis;
    }
}

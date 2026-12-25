// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.compat;

import com.google.gson.JsonObject;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.proxy.Player;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;
import net.prismarin.shared.network.CommandReports;
import net.prismarin.velocity.admin.ModerationChannel;

public final class BackendCommands {

    static final long ASK_AGAIN_MILLIS = 60_000L;
    static final long ANSWER_MILLIS = 5_000L;
    static final int SILENT_QUESTIONS = 3;
    static final long SILENT_ASK_MILLIS = 60_000L;

    private record Report(Set<String> labels, long received) {
    }

    private record Question(UUID carrier, long sent) {

        boolean expired(long now) {
            return now - sent >= ANSWER_MILLIS;
        }
    }

    private record Backend(Report report, Question question, int silent, long lastSilent) {

        static final Backend NEW = new Backend(null, null, 0, 0L);

        boolean holds(long now) {
            return report != null && (question == null || !question.expired(now));
        }

        boolean waits(long now) {
            return (report != null && now - report.received() < ASK_AGAIN_MILLIS)
                    || (silent >= SILENT_QUESTIONS && now - lastSilent < SILENT_ASK_MILLIS);
        }

        Backend settle(long now) {
            if (question == null || !question.expired(now)) {
                return this;
            }
            return new Backend(null, null, silent + 1, question.sent());
        }

        Backend handOver(UUID carrier, long now) {
            if (question == null || !question.carrier().equals(carrier)) {
                return this;
            }
            return question.expired(now) ? settle(now) : new Backend(report, null, silent, lastSilent);
        }
    }

    private final ModerationChannel channel;
    private final LongSupplier clock;
    private final Set<String> watched = ConcurrentHashMap.newKeySet();
    private final Map<String, Backend> backends = new ConcurrentHashMap<>();

    public BackendCommands(ModerationChannel channel, LongSupplier clock) {
        this.channel = channel;
        this.clock = clock;
        channel.handleCommandReports(this::report);
    }

    public void watch(Collection<String> labels) {
        watched.addAll(labels);
    }

    public Set<String> watched() {
        return Set.copyOf(watched);
    }

    public boolean owned(String server, String label) {
        Backend backend = backends.get(server);
        return backend != null && backend.holds(clock.getAsLong()) && backend.report().labels().contains(label);
    }

    public Map<String, Set<String>> reports() {
        long now = clock.getAsLong();
        Map<String, Set<String>> current = new TreeMap<>();
        backends.forEach((server, backend) -> {
            if (backend.holds(now) && !backend.report().labels().isEmpty()) {
                current.put(server, new TreeSet<>(backend.report().labels()));
            }
        });
        return current;
    }

    Optional<JsonObject> query(UUID player, String server, boolean firstOnServer) {
        if (watched.isEmpty()) {
            return Optional.empty();
        }
        long now = clock.getAsLong();
        AtomicBoolean due = new AtomicBoolean();
        backends.compute(server, (name, known) -> {
            Backend backend = (known == null ? Backend.NEW : known).settle(now);
            if (backend.question() != null || (!firstOnServer && backend.waits(now))) {
                return backend;
            }
            due.set(true);
            return new Backend(backend.report(), new Question(player, now), backend.silent(), backend.lastSilent());
        });
        return due.get() ? Optional.of(CommandReports.query(player, watched)) : Optional.empty();
    }

    void report(String server, JsonObject message) {
        Set<String> labels = new TreeSet<>(CommandReports.labels(message.get("labels")));
        labels.retainAll(watched);
        backends.put(server, new Backend(new Report(Set.copyOf(labels), clock.getAsLong()), null, 0, 0L));
    }

    private void forget(UUID carrier) {
        long now = clock.getAsLong();
        backends.forEach((server, backend) -> {
            if (backend.question() != null && backend.question().carrier().equals(carrier)) {
                backends.computeIfPresent(server, (name, current) -> current.handOver(carrier, now));
            }
        });
    }

    @Subscribe
    public void onServerPostConnect(ServerPostConnectEvent event) {
        Player player = event.getPlayer();
        forget(player.getUniqueId());
        player.getCurrentServer().ifPresent(connection -> {
            boolean first = connection.getServer().getPlayersConnected().stream()
                    .allMatch(other -> other.getUniqueId().equals(player.getUniqueId()));
            query(player.getUniqueId(), connection.getServerInfo().getName(), first)
                    .ifPresent(message -> channel.sendCommandQuery(player, message));
        });
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        forget(event.getPlayer().getUniqueId());
    }
}

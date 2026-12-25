// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import com.velocitypowered.api.proxy.ConnectionRequestBuilder;
import com.velocitypowered.api.proxy.ConnectionRequestBuilder.Status;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import net.prismarin.velocity.server.LobbyBalancer;
import net.prismarin.velocity.server.LobbyRescue;
import org.slf4j.Logger;

final class MaintenanceEvictor {

    static final int MOVES_PER_SWEEP = 20;
    static final long GIVE_UP_MILLIS = 60_000L;
    static final long ANSWER_MILLIS = 15_000L;
    static final List<Long> PAUSES = List.of(5_000L, 10_000L, 20_000L);

    private record Case(Player player, MaintenanceEntry entry) {
    }

    private record Attempt(String entry, long since, Set<String> refused, int rounds, long waitsUntil) {

        private Attempt waiting(long until) {
            return new Attempt(entry, since, refused, rounds, until);
        }

        private Attempt refusedBy(String lobby) {
            Set<String> more = new HashSet<>(refused);
            more.add(lobby);
            return new Attempt(entry, since, Set.copyOf(more), rounds, 0L);
        }

        private Attempt nextRound(long now) {
            long pause = PAUSES.get(Math.min(rounds, PAUSES.size() - 1));
            return new Attempt(entry, since, Set.of(), rounds + 1, Math.min(now + pause, since + GIVE_UP_MILLIS));
        }
    }

    private final ProxyServer proxy;
    private final MaintenanceStore store;
    private final MaintenanceAccess access;
    private final MaintenanceTexts texts;
    private final LobbyBalancer lobbies;
    private final BiConsumer<UUID, String> expectMove;
    private final Supplier<MaintenanceSettings> settings;
    private final Clock clock;
    private final Logger logger;
    private final Map<String, Long> learned = new ConcurrentHashMap<>();
    private final Map<UUID, Attempt> attempts = new ConcurrentHashMap<>();

    MaintenanceEvictor(ProxyServer proxy, MaintenanceStore store, MaintenanceAccess access, MaintenanceTexts texts,
                       LobbyBalancer lobbies, BiConsumer<UUID, String> expectMove,
                       Supplier<MaintenanceSettings> settings, Clock clock, Logger logger) {
        this.proxy = proxy;
        this.store = store;
        this.access = access;
        this.texts = texts;
        this.lobbies = lobbies;
        this.expectMove = expectMove;
        this.settings = settings;
        this.clock = clock;
        this.logger = logger;
    }

    void learn(MaintenanceBook book) {
        Set<String> active = new HashSet<>();
        for (MaintenanceEntry entry : book.entries().values()) {
            if (entry.removesPlayers()) {
                active.add(entry.id());
                learned.putIfAbsent(entry.id(), clock.millis());
            }
        }
        learned.keySet().retainAll(active);
    }

    void knownAtStart(MaintenanceBook book) {
        book.entries().values().stream().filter(MaintenanceEntry::removesPlayers)
                .forEach(entry -> learned.put(entry.id(), 0L));
    }

    boolean knows(MaintenanceEntry entry) {
        return learned.containsKey(entry.id());
    }

    long deadline(MaintenanceEntry entry) {
        return learned.getOrDefault(entry.id(), clock.millis()) + settings.get().graceSeconds() * 1_000L;
    }

    boolean pending() {
        return !cases().isEmpty();
    }

    void sweep() {
        if (cases().isEmpty() || !store.refresh()) {
            return;
        }
        int moves = 0;
        for (Case found : cases()) {
            try {
                if (found.entry().target().isNetwork()) {
                    found.player().disconnect(texts.kick(found.player(), found.entry()));
                } else if (moves < MOVES_PER_SWEEP && move(found.player(), found.entry())) {
                    moves++;
                }
            } catch (RuntimeException e) {
                logger.warn("Could not take {} off a server under maintenance", found.player().getUsername(), e);
            }
        }
    }

    private List<Case> cases() {
        long now = clock.millis();
        List<Case> cases = cases(now);
        Set<UUID> affected = new HashSet<>();
        cases.forEach(found -> affected.add(found.player().getUniqueId()));
        attempts.entrySet().removeIf(attempt -> attempt.getValue().waitsUntil() <= now
                && !affected.contains(attempt.getKey()));
        return cases;
    }

    private List<Case> cases(long now) {
        List<MaintenanceEntry> due = store.current().entries().values().stream()
                .filter(entry -> entry.removesPlayers() && knows(entry) && deadline(entry) <= now)
                .sorted((left, right) -> Boolean.compare(right.target().isNetwork(), left.target().isNetwork()))
                .toList();
        if (due.isEmpty()) {
            return List.of();
        }
        List<Case> cases = new ArrayList<>();
        for (Player player : proxy.getAllPlayers()) {
            Attempt attempt = attempts.get(player.getUniqueId());
            if (attempt != null && attempt.waitsUntil() > now) {
                continue;
            }
            String server = MaintenanceNotices.server(player);
            for (MaintenanceEntry entry : due) {
                if (access.covers(entry.target(), server) && !access.allowed(player, entry, server)) {
                    cases.add(new Case(player, entry));
                    break;
                }
            }
        }
        return cases;
    }

    private boolean move(Player player, MaintenanceEntry entry) {
        UUID id = player.getUniqueId();
        long now = clock.millis();
        String from = MaintenanceNotices.server(player);
        if (from == null) {
            return false;
        }
        Attempt known = attempts.get(id);
        Attempt attempt = known == null || !known.entry().equals(entry.id())
                ? new Attempt(entry.id(), now, Set.of(), 0, 0L) : known;
        boolean late = now - attempt.since() >= GIVE_UP_MILLIS;
        Optional<RegisteredServer> lobby = late ? Optional.empty() : lobby(player, from, attempt.refused());
        if (lobby.isEmpty()) {
            boolean tried = attempt.rounds() > 0 || !attempt.refused().isEmpty();
            if (!late && tried && lobbies.mayReturn(player, from)) {
                attempts.put(id, attempt.nextRound(now));
                return false;
            }
            attempts.remove(id);
            player.disconnect(texts.kick(player, entry));
            return false;
        }
        String target = name(lobby.get());
        attempts.put(id, attempt.waiting(now + ANSWER_MILLIS));
        expectMove.accept(id, target);
        player.createConnectionRequest(lobby.get()).connect()
                .whenComplete((result, error) -> arrived(player, entry, target, result, error));
        return true;
    }

    private void arrived(Player player, MaintenanceEntry entry, String target, ConnectionRequestBuilder.Result result,
                         Throwable error) {
        UUID id = player.getUniqueId();
        Status status = error != null || result == null ? null : result.getStatus();
        if (status == Status.SUCCESS || status == Status.ALREADY_CONNECTED) {
            attempts.remove(id);
            texts.send(player, "maintenance.moved", texts.target(player, entry.target()));
            return;
        }
        Attempt attempt = attempts.computeIfPresent(id, (key, tried) -> status == Status.CONNECTION_IN_PROGRESS
                ? tried.waiting(0L) : tried.refusedBy(target));
        Set<String> refused = attempt == null ? Set.of() : attempt.refused();
        new LobbyRescue((who, server) -> lobby(who, server, refused), texts.messages(),
                who -> Optional.of(texts.kick(who, entry))).after(player, target, result, error);
    }

    boolean hasLobby(Player player, String from) {
        return lobby(player, from, Set.of()).isPresent();
    }

    private Optional<RegisteredServer> lobby(Player player, String from, Set<String> refused) {
        Set<String> exclude = new HashSet<>(refused);
        exclude.add(from);
        return lobbies.pickExcept(player, exclude).filter(found -> access.mayJoin(player, name(found)));
    }

    private static String name(RegisteredServer server) {
        return server.getServerInfo().getName();
    }
}

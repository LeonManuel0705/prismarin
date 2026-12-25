// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.travel;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

final class Flights {

    static final long MAX_MILLIS = 120_000L;

    private final Map<UUID, Flight> running = new ConcurrentHashMap<>();
    private final LongSupplier millis;

    Flights() {
        this(() -> System.nanoTime() / 1_000_000L);
    }

    Flights(LongSupplier millis) {
        this.millis = millis;
    }

    boolean flying(UUID player) {
        Flight flight = running.get(player);
        return flight != null && !flight.stale();
    }

    Optional<Flight> depart(UUID player) {
        Flight flight = new Flight(player, millis.getAsLong());
        return running.merge(player, flight, (old, fresh) -> old.stale() ? fresh : old) == flight
                ? Optional.of(flight) : Optional.empty();
    }

    void drop(UUID player) {
        running.remove(player);
    }

    void clear() {
        running.clear();
    }

    final class Flight {

        private final UUID player;
        private final long since;

        private Flight(UUID player, long since) {
            this.player = player;
            this.since = since;
        }

        void land() {
            running.remove(player, this);
        }

        private boolean stale() {
            return millis.getAsLong() - since >= MAX_MILLIS;
        }
    }
}

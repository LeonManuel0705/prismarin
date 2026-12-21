package net.prismarin.core.travel;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class Flights {

    private final Map<UUID, Flight> running = new ConcurrentHashMap<>();

    boolean flying(UUID player) {
        return running.containsKey(player);
    }

    Optional<Flight> depart(UUID player) {
        Flight flight = new Flight(player);
        return running.putIfAbsent(player, flight) == null ? Optional.of(flight) : Optional.empty();
    }

    void drop(UUID player) {
        running.remove(player);
    }

    void clear() {
        running.clear();
    }

    final class Flight {

        private final UUID player;

        private Flight(UUID player) {
            this.player = player;
        }

        void land() {
            running.remove(player, this);
        }
    }
}

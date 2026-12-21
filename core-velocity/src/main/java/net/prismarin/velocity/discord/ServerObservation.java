package net.prismarin.velocity.discord;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

public record ServerObservation(String server, boolean online, boolean onlineChanged, boolean lagging,
                                boolean lagChanged, double tps, Instant at, Instant previous,
                                Duration window) {

    public ServerObservation {
        Objects.requireNonNull(server, "server");
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(window, "window");
    }
}

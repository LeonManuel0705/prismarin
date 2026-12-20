package net.prismarin.core.travel;

import java.util.Objects;
import java.util.Optional;
import net.prismarin.api.queue.QueueTarget;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.api.teleport.TeleportKind;

public record PendingTeleport(TeleportKind kind, String name, QueueTarget target, Optional<NetworkLocation> location,
                              long cost, String currency, int cooldownSeconds, long expiresAt, ArrivalText arrival) {

    public PendingTeleport {
        Objects.requireNonNull(kind, "kind");
        name = name == null ? "" : name;
        Objects.requireNonNull(target, "target");
        location = location == null ? Optional.empty() : location;
        cost = Math.max(0L, cost);
        currency = currency == null ? "" : currency;
        cooldownSeconds = Math.max(0, cooldownSeconds);
        arrival = arrival == null ? ArrivalText.PLAIN : arrival;
    }

    public static PendingTeleport to(TeleportKind kind, String name, ArrivalText arrival, NetworkLocation location,
                                     TravelSettings settings, long expiresAt) {
        return new PendingTeleport(kind, name, QueueTarget.server(location.server()), Optional.of(location),
                settings.cost(), settings.currency(), settings.cooldownSeconds(), expiresAt, arrival);
    }

    public static PendingTeleport toSpawn(TeleportKind kind, String name, ArrivalText arrival, QueueTarget target,
                                          TravelSettings settings, long expiresAt) {
        return new PendingTeleport(kind, name, target, Optional.empty(), settings.cost(), settings.currency(),
                settings.cooldownSeconds(), expiresAt, arrival);
    }

    public boolean expired(long now) {
        return now >= expiresAt;
    }

    public boolean arrivesAt(String server, String group) {
        String own = target.isServer() ? server : group;
        return own != null && target.name().equalsIgnoreCase(own.strip());
    }

    public PendingTeleport expiringAt(long time) {
        return new PendingTeleport(kind, name, target, location, cost, currency, cooldownSeconds, time, arrival);
    }
}

package net.prismarin.api.teleport;

import java.util.Objects;
import java.util.UUID;
import net.prismarin.api.event.PrismarinEvent;

public record TeleportedEvent(UUID player, TeleportKind kind, String name, NetworkLocation location,
                              boolean switchedServer) implements PrismarinEvent {

    public TeleportedEvent {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(location, "location");
    }
}

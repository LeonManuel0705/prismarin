package net.prismarin.api.spawn;

import java.util.Objects;
import net.prismarin.api.event.PrismarinEvent;
import net.prismarin.api.teleport.NetworkLocation;

public record SpawnSetEvent(NetworkLocation spawn) implements PrismarinEvent {

    public SpawnSetEvent {
        Objects.requireNonNull(spawn, "spawn");
    }
}

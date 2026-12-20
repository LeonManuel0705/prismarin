package net.prismarin.api.spawn;

import java.util.Objects;
import net.prismarin.api.event.PrismarinEvent;

public record SpawnClearedEvent(String server, String world) implements PrismarinEvent {

    public SpawnClearedEvent {
        Objects.requireNonNull(server, "server");
        Objects.requireNonNull(world, "world");
    }
}

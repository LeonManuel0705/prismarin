package net.prismarin.api.playtime;

import java.util.Objects;
import java.util.UUID;
import net.prismarin.api.event.PrismarinEvent;

public record AfkChangedEvent(UUID player, boolean afk, long idleMillis) implements PrismarinEvent {

    public AfkChangedEvent {
        Objects.requireNonNull(player, "player");
        idleMillis = Math.max(0L, idleMillis);
    }
}

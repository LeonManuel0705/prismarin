package net.prismarin.api.warp;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.prismarin.api.event.PrismarinEvent;

public record WarpDeletedEvent(Warp warp, Optional<UUID> actor) implements PrismarinEvent {

    public WarpDeletedEvent {
        Objects.requireNonNull(warp, "warp");
        actor = actor == null ? Optional.empty() : actor;
    }
}

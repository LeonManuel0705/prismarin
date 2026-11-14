package net.prismarin.api.announcement;

import java.util.Objects;
import java.util.UUID;
import net.prismarin.api.event.PrismarinEvent;

public record AnnouncementVisibilityChangedEvent(UUID player, boolean hidden) implements PrismarinEvent {

    public AnnouncementVisibilityChangedEvent {
        Objects.requireNonNull(player, "player");
    }
}

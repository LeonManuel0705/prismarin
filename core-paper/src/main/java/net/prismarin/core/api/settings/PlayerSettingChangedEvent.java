package net.prismarin.core.api.settings;

import java.util.Objects;
import java.util.UUID;
import net.prismarin.api.event.PrismarinEvent;

public record PlayerSettingChangedEvent(UUID player, String key, String previous, String value, Source source)
        implements PrismarinEvent {

    public enum Source {
        MENU,
        API
    }

    public PlayerSettingChangedEvent {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(previous, "previous");
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(source, "source");
    }
}

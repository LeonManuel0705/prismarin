// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.profile;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;
import net.prismarin.api.event.PrismarinEvent;

public record ProfileSettingChangedEvent(UUID player, String key, String value) implements PrismarinEvent {

    public static final Pattern KEY = Pattern.compile("[a-z0-9][a-z0-9._-]{0,63}");

    public ProfileSettingChangedEvent {
        Objects.requireNonNull(player, "player");
        if (key == null || !KEY.matcher(key).matches()) {
            throw new IllegalArgumentException("setting key '" + key + "' must match " + KEY.pattern());
        }
        value = value == null ? "" : value;
    }

    public boolean removed() {
        return value.isEmpty();
    }

    public void applyTo(Map<String, String> settings) {
        if (removed()) {
            settings.remove(key);
        } else {
            settings.put(key, value);
        }
    }
}

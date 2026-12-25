// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.playtime;

import java.util.Locale;
import java.util.Optional;

public enum ActivityKind {
    KEYS("keys"),
    LOOK("look"),
    CHAT("chat"),
    COMMANDS("commands"),
    CLICKS("clicks");

    private final String id;

    ActivityKind(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static Optional<ActivityKind> byId(String id) {
        if (id == null) {
            return Optional.empty();
        }
        String normalized = id.strip().toLowerCase(Locale.ROOT);
        for (ActivityKind kind : values()) {
            if (kind.id.equals(normalized)) {
                return Optional.of(kind);
            }
        }
        return Optional.empty();
    }
}

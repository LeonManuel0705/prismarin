// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.teleport;

import java.util.Locale;
import java.util.Optional;

public enum TeleportKind {
    HOME,
    WARP,
    SPAWN;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<TeleportKind> byId(String id) {
        if (id == null) {
            return Optional.empty();
        }
        for (TeleportKind kind : values()) {
            if (kind.id().equalsIgnoreCase(id.strip())) {
                return Optional.of(kind);
            }
        }
        return Optional.empty();
    }
}

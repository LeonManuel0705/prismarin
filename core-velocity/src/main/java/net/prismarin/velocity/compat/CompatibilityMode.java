// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.compat;

import java.util.Locale;
import java.util.Optional;

public enum CompatibilityMode {
    AUTO,
    KEEP,
    OFF;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<CompatibilityMode> parse(String value) {
        if (value == null) {
            return Optional.empty();
        }
        String id = value.trim().toLowerCase(Locale.ROOT);
        // YAML 1.1 reads a bare off as the boolean false.
        if (id.equals("false") || id.equals("no")) {
            return Optional.of(OFF);
        }
        if (id.equals("true") || id.equals("yes") || id.equals("on")) {
            return Optional.of(AUTO);
        }
        for (CompatibilityMode mode : values()) {
            if (mode.id().equals(id)) {
                return Optional.of(mode);
            }
        }
        return Optional.empty();
    }
}

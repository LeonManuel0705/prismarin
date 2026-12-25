// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.home;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import net.prismarin.api.teleport.NetworkLocation;

public record Home(String name, NetworkLocation location, String icon) {

    public static final String DEFAULT_NAME = "home";
    public static final int MAX_NAME_LENGTH = 24;

    private static final Pattern NAME = Pattern.compile("[a-z0-9][a-z0-9_-]{0," + (MAX_NAME_LENGTH - 1) + "}");
    private static final Pattern ICON = Pattern.compile("[A-Z0-9_]{0,64}");

    public Home {
        name = normalize(name).orElseThrow(() -> new IllegalArgumentException(
                "a home name is 1 to " + MAX_NAME_LENGTH
                + " of a-z, 0-9, _ and -, starting with a letter or digit"));
        Objects.requireNonNull(location, "location");
        icon = icon == null ? "" : icon.strip().toUpperCase(Locale.ROOT);
        if (!ICON.matcher(icon).matches()) {
            throw new IllegalArgumentException("an icon is a material name such as RED_BED");
        }
    }

    public static Optional<String> normalize(String name) {
        if (name == null) {
            return Optional.empty();
        }
        String lower = name.strip().toLowerCase(Locale.ROOT);
        return NAME.matcher(lower).matches() ? Optional.of(lower) : Optional.empty();
    }

    public static boolean validName(String name) {
        return normalize(name).isPresent();
    }

    public boolean named(String other) {
        return normalize(other).map(name::equals).orElse(false);
    }

    public Home withName(String name) {
        return new Home(name, location, icon);
    }

    public Home withLocation(NetworkLocation location) {
        return new Home(name, location, icon);
    }

    public Home withIcon(String icon) {
        return new Home(name, location, icon);
    }
}

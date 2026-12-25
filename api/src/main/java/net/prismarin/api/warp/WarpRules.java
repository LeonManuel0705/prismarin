// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.warp;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

public record WarpRules(Mode mode, List<String> places) {

    public static final int MAX_PLACES = 64;

    private static final Pattern PLACE = Pattern.compile("\\S{1,128}");

    public enum Mode {
        WHITELIST,
        BLACKLIST;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Optional<Mode> byId(String id) {
            if (id == null) {
                return Optional.empty();
            }
            for (Mode mode : values()) {
                if (mode.id().equalsIgnoreCase(id.strip())) {
                    return Optional.of(mode);
                }
            }
            return Optional.empty();
        }
    }

    public WarpRules {
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(places, "places");
        List<String> clean = new ArrayList<>();
        for (String place : places) {
            String text = normalize(place).orElseThrow(() -> new IllegalArgumentException(
                    "a place is one word such as group:survival or survival-1/world_nether"));
            if (!clean.contains(text)) {
                clean.add(text);
            }
        }
        if (clean.size() > MAX_PLACES) {
            throw new IllegalArgumentException("a warp has at most " + MAX_PLACES + " places");
        }
        places = List.copyOf(clean);
    }

    public static Optional<String> normalize(String place) {
        if (place == null) {
            return Optional.empty();
        }
        String text = place.strip().toLowerCase(Locale.ROOT);
        return PLACE.matcher(text).matches() ? Optional.of(text) : Optional.empty();
    }

    public boolean contains(String place) {
        return normalize(place).map(places::contains).orElse(false);
    }

    public WarpRules withMode(Mode mode) {
        return new WarpRules(mode, places);
    }

    public WarpRules with(String place) {
        List<String> next = new ArrayList<>(places);
        next.add(place);
        return new WarpRules(mode, next);
    }

    public WarpRules without(String place) {
        Optional<String> text = normalize(place);
        return new WarpRules(mode, places.stream().filter(entry -> !text.map(entry::equals).orElse(false)).toList());
    }

    public WarpRules cleared() {
        return new WarpRules(mode, List.of());
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.jumppad;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

public record ParticleSpec(String name, int count) {

    public static final String NONE = "none";
    public static final int MAX_COUNT = 200;

    private static final Pattern NAME = Pattern.compile("([a-z0-9_.-]+:)?[a-z0-9_]+");

    public static Optional<ParticleSpec> parse(String raw) {
        if (raw == null || raw.isBlank() || raw.strip().equalsIgnoreCase(NONE)) {
            return Optional.empty();
        }
        String[] parts = raw.strip().split("\\s+");
        if (parts.length > 2) {
            throw new IllegalArgumentException("a particle takes a name and at most a count");
        }
        String name = parts[0].toLowerCase(Locale.ROOT);
        if (!NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("'" + parts[0] + "' is no particle name such as cloud");
        }
        if (name.startsWith("minecraft:")) {
            name = name.substring("minecraft:".length());
        }
        int count = 20;
        if (parts.length == 2) {
            if (!parts[1].matches("\\d{1,4}") || Integer.parseInt(parts[1]) < 1
                    || Integer.parseInt(parts[1]) > MAX_COUNT) {
                throw new IllegalArgumentException("the particle count must be a number from 1 to " + MAX_COUNT);
            }
            count = Integer.parseInt(parts[1]);
        }
        return Optional.of(new ParticleSpec(name, count));
    }
}

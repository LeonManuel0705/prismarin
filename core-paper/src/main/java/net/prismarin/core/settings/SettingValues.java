// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.settings;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

public final class SettingValues {

    private static final Pattern OPTION = Pattern.compile("[a-z0-9][a-z0-9._-]{0,31}");

    private SettingValues() {
        throw new AssertionError();
    }

    public static boolean validOption(String option) {
        return option != null && OPTION.matcher(option).matches();
    }

    public static List<String> clean(List<String> options) {
        if (options == null) {
            return List.of();
        }
        Set<String> kept = new LinkedHashSet<>();
        for (String option : options) {
            if (validOption(option)) {
                kept.add(option);
            }
        }
        return List.copyOf(kept);
    }

    public static String resolve(List<String> options, String stored, String fallback) {
        if (options.isEmpty()) {
            throw new IllegalArgumentException("a setting needs at least one option");
        }
        if (stored != null && options.contains(stored)) {
            return stored;
        }
        return fallback(options, fallback);
    }

    public static String fallback(List<String> options, String fallback) {
        return fallback != null && options.contains(fallback) ? fallback : options.getFirst();
    }

    public static String next(List<String> options, String current) {
        return step(options, current, 1);
    }

    public static String previous(List<String> options, String current) {
        return step(options, current, -1);
    }

    private static String step(List<String> options, String current, int direction) {
        if (options.isEmpty()) {
            throw new IllegalArgumentException("a setting needs at least one option");
        }
        int index = options.indexOf(current);
        if (index < 0) {
            return options.getFirst();
        }
        return options.get(Math.floorMod(index + direction, options.size()));
    }
}

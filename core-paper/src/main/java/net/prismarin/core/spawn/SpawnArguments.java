// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.spawn;

import java.util.List;
import java.util.Locale;
import net.prismarin.core.travel.TravelService;

public final class SpawnArguments {

    public static final String CLEAR = "clear";
    private static final List<String> CLEAR_WORDS = List.of(CLEAR, "remove");

    public enum Action {
        TELEPORT,
        TELEPORT_UNSAFE,
        SET,
        CLEAR,
        USAGE
    }

    private SpawnArguments() {
        throw new AssertionError();
    }

    public static Action spawn(String[] args) {
        if (args.length == 0) {
            return Action.TELEPORT;
        }
        return args.length == 1 && args[0].equalsIgnoreCase(TravelService.UNSAFE_FLAG) ? Action.TELEPORT_UNSAFE
                : Action.USAGE;
    }

    public static Action setspawn(String[] args) {
        if (args.length == 0) {
            return Action.SET;
        }
        return args.length == 1 && CLEAR_WORDS.contains(args[0].toLowerCase(Locale.ROOT)) ? Action.CLEAR
                : Action.USAGE;
    }

    public static List<String> setspawnSuggestions(String[] args) {
        if (args.length != 1) {
            return List.of();
        }
        return CLEAR.startsWith(args[0].toLowerCase(Locale.ROOT)) ? List.of(CLEAR) : List.of();
    }

    public static String coordinate(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }
}

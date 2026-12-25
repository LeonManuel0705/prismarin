// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.parkour;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

public final class ParkourEffects {

    public static final List<String> DEFAULT_BLOCKED = List.of("jump_boost", "levitation", "slow_falling");

    private static final String MINECRAFT = "minecraft:";
    private static final Pattern KEY = Pattern.compile("([a-z0-9_.-]+:)?[a-z0-9_./-]+");
    private static final Set<String> GAINED = Set.of("ADDED", "CHANGED");

    private ParkourEffects() {
        throw new AssertionError();
    }

    public static Optional<String> normalize(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String key = raw.strip().toLowerCase(Locale.ROOT).replace(' ', '_');
        if (key.startsWith(MINECRAFT)) {
            key = key.substring(MINECRAFT.length());
        }
        return KEY.matcher(key).matches() ? Optional.of(key) : Optional.empty();
    }

    public static String key(String namespace, String value) {
        String key = value.toLowerCase(Locale.ROOT);
        return namespace == null || namespace.equalsIgnoreCase("minecraft") ? key
                : namespace.toLowerCase(Locale.ROOT) + ":" + key;
    }

    public static Optional<String> firstBlocked(Collection<String> blocked, Collection<String> active) {
        return active.stream().filter(blocked::contains).findFirst();
    }

    public static boolean endsRun(String action, String effect, Collection<String> blocked) {
        return action != null && GAINED.contains(action) && effect != null && blocked.contains(effect);
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.config;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public record SpawnRules(Set<String> entities, Set<String> reasons) {

    public static final List<String> DEFAULT_ENTITIES = List.of("ARMOR_STAND", "MANNEQUIN");
    public static final List<String> DEFAULT_REASONS = List.of("CUSTOM", "COMMAND");
    public static final SpawnRules DEFAULT = of(DEFAULT_ENTITIES, DEFAULT_REASONS);

    private static final String MINECRAFT = "minecraft:";

    public SpawnRules {
        entities = Set.copyOf(entities);
        reasons = Set.copyOf(reasons);
    }

    public static SpawnRules of(Collection<String> entities, Collection<String> reasons) {
        return new SpawnRules(names(entities), names(reasons));
    }

    public boolean allows(String entityType, String reason) {
        return entities.contains(name(entityType)) || reasons.contains(name(reason));
    }

    public List<String> unknown(Set<String> knownEntities, Set<String> knownReasons) {
        List<String> warnings = new ArrayList<>();
        Set<String> defaults = names(DEFAULT_ENTITIES);
        entities.stream().sorted()
                .filter(entity -> !knownEntities.contains(entity) && !defaults.contains(entity))
                .forEach(entity -> warnings.add("protection.spawning.allow-entities: '" + entity
                        + "' is no entity type on this server"));
        reasons.stream().sorted()
                .filter(reason -> !knownReasons.contains(reason))
                .forEach(reason -> warnings.add("protection.spawning.allow-reasons: '" + reason
                        + "' is no spawn reason on this server"));
        return warnings;
    }

    static String name(String value) {
        String name = value.strip();
        if (name.regionMatches(true, 0, MINECRAFT, 0, MINECRAFT.length())) {
            name = name.substring(MINECRAFT.length());
        }
        return name.replace('-', '_').replace(' ', '_').toUpperCase(Locale.ROOT);
    }

    private static Set<String> names(Collection<String> values) {
        Set<String> names = new LinkedHashSet<>();
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                names.add(name(value));
            }
        }
        return names;
    }
}

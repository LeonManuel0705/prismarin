// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.util;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import org.spongepowered.configurate.ConfigurationNode;

public final class YamlKeys {

    private YamlKeys() {
        throw new AssertionError();
    }

    public static Optional<String> twice(ConfigurationNode node) {
        Set<String> names = new HashSet<>();
        for (Object key : node.childrenMap().keySet()) {
            if (!names.add(key.toString())) {
                return Optional.of(key.toString());
            }
        }
        return Optional.empty();
    }
}

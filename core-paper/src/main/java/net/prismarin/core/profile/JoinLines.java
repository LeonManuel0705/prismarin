// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.profile;

import java.util.Set;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;

public final class JoinLines {

    private static final Set<String> VANILLA_KEYS = Set.of("multiplayer.player.joined",
            "multiplayer.player.joined.renamed", "multiplayer.player.left");

    private JoinLines() {
        throw new AssertionError();
    }

    public static boolean announce(boolean hidden, Component message) {
        return !hidden && message instanceof TranslatableComponent translatable
                && VANILLA_KEYS.contains(translatable.key());
    }
}

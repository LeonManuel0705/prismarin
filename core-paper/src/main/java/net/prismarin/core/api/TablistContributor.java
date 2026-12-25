// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.api;

import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

public interface TablistContributor {

    default List<Component> header(Player viewer) {
        return List.of();
    }

    default List<Component> footer(Player viewer) {
        return List.of();
    }

    default Component prefix(Player viewer, Player target) {
        return Component.empty();
    }

    default Component afterRank(Player viewer, Player target) {
        return Component.empty();
    }

    default Component suffix(Player viewer, Player target) {
        return Component.empty();
    }
}

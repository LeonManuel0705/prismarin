// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.rank;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.entity.Player;

public interface RankFormatProvider {

    Component prefix(Player player);

    int weight(Player player);

    NamedTextColor nameColor(Player player);

    default Component ownPrefix(Player player) {
        return prefix(player);
    }

    default Component label(Player player) {
        return prefix(player);
    }

    default Component ownLabel(Player player) {
        return label(player);
    }

    default Component suffix(Player player) {
        return Component.empty();
    }

    default TextColor chatColor(Player player) {
        return null;
    }
}

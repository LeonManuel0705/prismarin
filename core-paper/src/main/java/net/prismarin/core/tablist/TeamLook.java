// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.tablist;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.scoreboard.Team;

record TeamLook(String key, Component prefix, Component suffix, NamedTextColor color) {

    boolean wornBy(Team team) {
        return prefix.equals(team.prefix()) && suffix.equals(team.suffix()) && sameColor(team);
    }

    void dress(Team team) {
        if (!prefix.equals(team.prefix())) {
            team.prefix(prefix);
        }
        if (!suffix.equals(team.suffix())) {
            team.suffix(suffix);
        }
        if (!sameColor(team)) {
            team.color(color);
        }
    }

    private boolean sameColor(Team team) {
        TextColor worn = team.hasColor() ? team.color() : null;
        return worn == null || color == null ? worn == color : worn.value() == color.value();
    }
}

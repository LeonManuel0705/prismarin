// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.tablist;

import java.util.List;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

final class NameTeams {

    private NameTeams() {
        throw new AssertionError();
    }

    // Changing a team with a player in it, addEntry and removeEntry each send his waypoint to the whole world.
    static void show(Scoreboard board, String name, TeamLook look) {
        Team current = board.getEntryTeam(name);
        boolean placed = current != null && current.getName().equals(look.key());
        if (placed && look.wornBy(current)) {
            return;
        }
        if (placed) {
            current.removeEntries(List.of(name));
        } else {
            leave(current, name);
        }
        Team team = board.getTeam(look.key());
        if (team == null) {
            team = board.registerNewTeam(look.key());
        }
        look.dress(team);
        team.addEntries(List.of(name));
    }

    static void remove(Scoreboard board, String name) {
        leave(board.getEntryTeam(name), name);
    }

    private static void leave(Team team, String name) {
        if (team == null || !TeamSortKeys.isManaged(team.getName())) {
            return;
        }
        team.removeEntries(List.of(name));
        if (team.getEntries().isEmpty()) {
            team.unregister();
        }
    }
}

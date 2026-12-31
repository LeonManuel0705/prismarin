// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.tablist;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.prismarin.core.api.TablistContributor;
import net.prismarin.core.display.DisplayParts;
import net.prismarin.core.display.PriorityRegistry;
import net.prismarin.core.rank.RankFormatProvider;
import org.bukkit.entity.Player;

final class TeamLooks {

    private final RankFormatProvider ranks;
    private final PriorityRegistry<TablistContributor> contributors;
    private final Map<UUID, Target> targets = new HashMap<>();

    TeamLooks(RankFormatProvider ranks, PriorityRegistry<TablistContributor> contributors) {
        this.ranks = ranks;
        this.contributors = contributors;
    }

    TeamLook of(Player viewer, Player target) {
        Added added = new Added(contributors.collect(contributor -> contributor.prefix(viewer, target)),
                contributors.collect(contributor -> contributor.afterRank(viewer, target)),
                contributors.collect(contributor -> contributor.suffix(viewer, target)));
        return targets.computeIfAbsent(target.getUniqueId(), uuid -> new Target(target)).look(added);
    }

    private record Added(List<Component> before, List<Component> afterRank, List<Component> after) {
    }

    private final class Target {

        private final String key;
        private final Component prefix;
        private final Component suffix;
        private final NamedTextColor color;
        private Added added;
        private TeamLook look;

        private Target(Player player) {
            key = TeamSortKeys.sortKey(ranks.weight(player), player.getName());
            prefix = ranks.prefix(player);
            suffix = ranks.suffix(player);
            color = ranks.nameColor(player);
        }

        private TeamLook look(Added wanted) {
            if (!wanted.equals(added)) {
                List<Component> suffixes = new ArrayList<>();
                suffixes.add(suffix);
                suffixes.addAll(wanted.after());
                look = new TeamLook(key, DisplayParts.prefix(wanted.before(), prefix, wanted.afterRank()),
                        DisplayParts.suffix(suffixes), color);
                added = wanted;
            }
            return look;
        }
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import com.velocitypowered.api.proxy.Player;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class MaintenanceAuthors {

    private static final int LIMIT = 200;

    private final Map<String, UUID> players = new LinkedHashMap<>();

    synchronized void remember(MaintenanceActor actor, List<MaintenanceTransition> transitions) {
        actor.player().ifPresent(player ->
                transitions.forEach(transition -> players.put(transition.id(), player)));
        while (players.size() > LIMIT) {
            players.remove(players.keySet().iterator().next());
        }
    }

    synchronized boolean wrote(Player player, MaintenanceTransition transition) {
        return player.getUniqueId().equals(players.get(transition.id()));
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.api;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.prismarin.api.event.Subscription;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

public interface LobbyNpcService {

    List<LobbyNpc> npcs();

    Optional<LobbyNpc> npc(String id);

    boolean saved(String id);

    Subscription spawn(LobbyNpc npc);

    Optional<Entity> entity(String id);

    Optional<String> npcOf(Entity entity);

    Optional<LobbyNpc.Skin> skin(Player player);

    CompletableFuture<Optional<LobbyNpc.Skin>> skin(String playerName);
}

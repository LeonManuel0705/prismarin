// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.npc;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.prismarin.api.event.Subscription;
import net.prismarin.lobby.LobbyPlugin;
import net.prismarin.lobby.api.LobbyNpc;
import net.prismarin.lobby.api.LobbyNpcService;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

@Singleton
public final class PaperLobbyNpcService implements LobbyNpcService {

    private final LobbyPlugin plugin;
    private final LobbyNpcs npcs;
    private final NpcSkins skins;

    @Inject
    public PaperLobbyNpcService(LobbyPlugin plugin, LobbyNpcs npcs, NpcSkins skins) {
        this.plugin = plugin;
        this.npcs = npcs;
        this.skins = skins;
    }

    public boolean running() {
        return npcs.running();
    }

    @Override
    public List<LobbyNpc> npcs() {
        return npcs.npcs();
    }

    @Override
    public Optional<LobbyNpc> npc(String id) {
        return npcs.npc(id);
    }

    @Override
    public boolean saved(String id) {
        return npcs.saved(id);
    }

    @Override
    public Subscription spawn(LobbyNpc npc) {
        Objects.requireNonNull(npc, "npc");
        if (!plugin.getServer().isPrimaryThread()) {
            throw new IllegalStateException("NPCs are spawned on the main thread");
        }
        NpcChecks.require(npc);
        return npcs.add(npc);
    }

    @Override
    public Optional<Entity> entity(String id) {
        return npcs.body(id);
    }

    @Override
    public Optional<String> npcOf(Entity entity) {
        return npcs.npcOf(entity);
    }

    @Override
    public Optional<LobbyNpc.Skin> skin(Player player) {
        return skins.of(Objects.requireNonNull(player, "player"));
    }

    @Override
    public CompletableFuture<Optional<LobbyNpc.Skin>> skin(String playerName) {
        return skins.fetch(playerName);
    }
}

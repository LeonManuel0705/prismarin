// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.player;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.UUID;
import net.prismarin.api.event.EventBus;
import net.prismarin.api.event.Subscription;
import net.prismarin.api.nick.NickChangedEvent;
import net.prismarin.lobby.LobbyPlugin;
import net.prismarin.lobby.world.LobbyWorlds;
import org.bukkit.entity.Player;

@Singleton
public final class NickedItems {

    private final LobbyPlugin plugin;
    private final EventBus events;
    private final LobbyWorlds worlds;
    private final LobbyPlayerSetup setup;
    private volatile Subscription changes;

    @Inject
    public NickedItems(LobbyPlugin plugin, EventBus events, LobbyWorlds worlds, LobbyPlayerSetup setup) {
        this.plugin = plugin;
        this.events = events;
        this.worlds = worlds;
        this.setup = setup;
    }

    public void start() {
        changes = events.subscribe(NickChangedEvent.class, event -> plugin.getServer().getScheduler()
                .runTask(plugin, () -> refresh(event.player())));
    }

    public void stop() {
        Subscription subscription = changes;
        if (subscription != null) {
            subscription.unsubscribe();
            changes = null;
        }
    }

    private void refresh(UUID uuid) {
        Player player = plugin.getServer().getPlayer(uuid);
        if (player != null && worlds.isLobbyWorld(player.getWorld())) {
            setup.refreshItems(player);
        }
    }
}

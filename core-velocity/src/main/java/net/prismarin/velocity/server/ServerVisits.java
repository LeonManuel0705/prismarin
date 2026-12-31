// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.server;

import com.velocitypowered.api.event.PostOrder;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

public final class ServerVisits {

    private record Visit(Player player, String server, String from) {
    }

    private final Map<UUID, Visit> visits = new ConcurrentHashMap<>();
    private final Function<UUID, Optional<Player>> online;

    public ServerVisits(Function<UUID, Optional<Player>> online) {
        this.online = online;
    }

    // Runs before every other listener of the event, so each of them reads the origin of this arrival.
    @Subscribe(order = PostOrder.FIRST)
    public void onPostConnect(ServerPostConnectEvent event) {
        Player player = event.getPlayer();
        String current = player.getCurrentServer().map(connection -> connection.getServerInfo().getName())
                .orElse("");
        String previous = name(event.getPreviousServer());
        UUID id = player.getUniqueId();
        visits.compute(id, (uuid, last) -> {
            String before = last == null || last.player() != player ? "" : last.server();
            return new Visit(player, current.isEmpty() ? before : current, previous.isEmpty() ? before : previous);
        });
        // Should the disconnect of this session have run first, nothing would ever remove this visit.
        if (online.apply(id).filter(known -> known == player).isEmpty()) {
            forget(player);
        }
    }

    @Subscribe(order = PostOrder.LAST)
    public void onDisconnect(DisconnectEvent event) {
        forget(event.getPlayer());
    }

    public String from(ServerPostConnectEvent event) {
        String previous = name(event.getPreviousServer());
        if (!previous.isEmpty()) {
            return previous;
        }
        return from(event.getPlayer());
    }

    public String from(Player player) {
        Visit visit = visits.get(player.getUniqueId());
        return visit == null || visit.player() != player ? "" : visit.from();
    }

    private void forget(Player player) {
        visits.computeIfPresent(player.getUniqueId(), (uuid, visit) -> visit.player() == player ? null : visit);
    }

    private static String name(RegisteredServer server) {
        return server == null ? "" : server.getServerInfo().getName();
    }
}

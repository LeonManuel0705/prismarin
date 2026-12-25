// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.server;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.prismarin.shared.status.SelectingConnector;
import org.slf4j.Logger;

public final class ProxyConnectorTransport implements SelectingConnector.Transport {

    private final ProxyServer proxy;
    private final LobbyRescue rescue;
    private final Logger logger;

    public ProxyConnectorTransport(ProxyServer proxy, LobbyRescue rescue, Logger logger) {
        this.proxy = proxy;
        this.rescue = rescue;
        this.logger = logger;
    }

    @Override
    public CompletableFuture<Boolean> connect(UUID playerId, String server) {
        Optional<Player> player = proxy.getPlayer(playerId);
        Optional<RegisteredServer> target = proxy.getServer(server);
        if (player.isEmpty() || target.isEmpty()) {
            return CompletableFuture.completedFuture(false);
        }
        return player.get().createConnectionRequest(target.get()).connect().handle((result, error) -> {
            if (error == null && result.isSuccessful()) {
                return true;
            }
            if (rescue != null) {
                try {
                    rescue.after(player.get(), target.get().getServerInfo().getName(), result, error);
                } catch (RuntimeException e) {
                    logger.warn("Could not bring {} back to a lobby", player.get().getUsername(), e);
                }
            }
            return false;
        });
    }
}

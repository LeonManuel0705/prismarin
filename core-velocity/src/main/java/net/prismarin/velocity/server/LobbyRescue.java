// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.server;

import com.velocitypowered.api.proxy.ConnectionRequestBuilder;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Function;
import net.kyori.adventure.text.Component;
import net.prismarin.velocity.locale.ProxyMessages;

public final class LobbyRescue {

    public static final String NO_LOBBY = "kick.no-lobby";

    private final BiFunction<Player, String, Optional<RegisteredServer>> lobbies;
    private final ProxyMessages messages;
    private final Function<Player, Optional<Component>> closed;

    public LobbyRescue(BiFunction<Player, String, Optional<RegisteredServer>> lobbies, ProxyMessages messages) {
        this(lobbies, messages, player -> Optional.empty());
    }

    public LobbyRescue(BiFunction<Player, String, Optional<RegisteredServer>> lobbies, ProxyMessages messages,
                       Function<Player, Optional<Component>> closed) {
        this.lobbies = lobbies;
        this.messages = messages;
        this.closed = closed;
    }

    public static boolean refused(ConnectionRequestBuilder.Result result, Throwable error) {
        return error != null || result == null
                || result.getStatus() == ConnectionRequestBuilder.Status.SERVER_DISCONNECTED;
    }

    // From 1.20.2 on Velocity closes the old connection as soon as the new server accepts the login, so a server
    // that refuses the player during configuration leaves him without any server, and connect() never kicks him.
    public static boolean stranded(Player player) {
        return player.isActive() && player.getCurrentServer().isEmpty();
    }

    public boolean after(Player player, String server, ConnectionRequestBuilder.Result result, Throwable error) {
        if (!refused(result, error) || !stranded(player)) {
            return false;
        }
        Optional<RegisteredServer> lobby = lobbies.apply(player, server);
        if (lobby.isEmpty()) {
            player.disconnect(noLobby(player));
            return true;
        }
        player.createConnectionRequest(lobby.get()).connect().whenComplete((landed, failure) -> {
            boolean elsewhere = failure == null && landed != null
                    && landed.getStatus() == ConnectionRequestBuilder.Status.CONNECTION_IN_PROGRESS;
            if (!elsewhere && stranded(player)) {
                player.disconnect(noLobby(player));
            }
        });
        return true;
    }

    private Component noLobby(Player player) {
        return closed.apply(player).orElseGet(() -> messages.render(player, NO_LOBBY));
    }
}

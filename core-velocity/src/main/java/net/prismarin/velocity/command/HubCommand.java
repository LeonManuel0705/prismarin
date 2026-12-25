// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.command;

import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.proxy.ConnectionRequestBuilder;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import java.util.Optional;
import java.util.function.Function;
import net.kyori.adventure.text.Component;
import net.prismarin.velocity.locale.ProxyMessages;
import net.prismarin.velocity.server.LobbyBalancer;
import net.prismarin.velocity.server.LobbyRescue;
import org.slf4j.Logger;

public final class HubCommand implements SimpleCommand {

    private final LobbyBalancer lobbies;
    private final ProxyMessages messages;
    private final LobbyRescue rescue;
    private final Logger logger;
    private final Function<Player, Optional<Component>> closed;

    public HubCommand(LobbyBalancer lobbies, ProxyMessages messages, LobbyRescue rescue, Logger logger) {
        this(lobbies, messages, rescue, logger, player -> Optional.empty());
    }

    public HubCommand(LobbyBalancer lobbies, ProxyMessages messages, LobbyRescue rescue, Logger logger,
                      Function<Player, Optional<Component>> closed) {
        this.lobbies = lobbies;
        this.messages = messages;
        this.rescue = rescue;
        this.logger = logger;
        this.closed = closed;
    }

    @Override
    public void execute(Invocation invocation) {
        if (!(invocation.source() instanceof Player player)) {
            messages.send(invocation.source(), "general.players-only");
            return;
        }
        boolean alreadyThere = player.getCurrentServer()
                .map(current -> lobbies.isLobby(current.getServerInfo().getName()))
                .orElse(false);
        if (alreadyThere) {
            messages.send(player, "hub.already-there");
            return;
        }
        Optional<RegisteredServer> lobby = lobbies.pick(player, null);
        if (lobby.isEmpty()) {
            player.sendMessage(closed.apply(player).orElseGet(() -> messages.render(player, "hub.unreachable")));
            return;
        }
        player.createConnectionRequest(lobby.get()).connect().whenComplete((result, throwable) -> {
            if (throwable == null && result != null) {
                switch (result.getStatus()) {
                    case SUCCESS -> {
                        messages.send(player, "hub.connected");
                        return;
                    }
                    case ALREADY_CONNECTED -> {
                        messages.send(player, "hub.already-there");
                        return;
                    }
                    default -> {
                    }
                }
            }
            if (!rescued(player, lobby.get().getServerInfo().getName(), result, throwable)) {
                messages.send(player, "hub.unreachable");
            }
        });
    }

    private boolean rescued(Player player, String server, ConnectionRequestBuilder.Result result, Throwable error) {
        try {
            return rescue.after(player, server, result, error);
        } catch (RuntimeException e) {
            logger.warn("Could not bring {} back to a lobby", player.getUsername(), e);
            return false;
        }
    }
}

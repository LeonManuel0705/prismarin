// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.listener;

import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.player.KickedFromServerEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.prismarin.velocity.locale.ProxyMessages;

public final class LobbyRedirectListener {

    private final BiFunction<Player, String, Optional<RegisteredServer>> lobbies;
    private final ProxyMessages messages;
    private final BiPredicate<Player, String> mayJoin;
    private final BiFunction<Player, Component, Optional<Component>> closed;

    public LobbyRedirectListener(BiFunction<Player, String, Optional<RegisteredServer>> lobbies,
                                 ProxyMessages messages) {
        this(lobbies, messages, (player, server) -> true, (player, reason) -> Optional.empty());
    }

    public LobbyRedirectListener(BiFunction<Player, String, Optional<RegisteredServer>> lobbies,
                                 ProxyMessages messages, BiPredicate<Player, String> mayJoin,
                                 BiFunction<Player, Component, Optional<Component>> closed) {
        this.lobbies = lobbies;
        this.messages = messages;
        this.mayJoin = mayJoin;
        this.closed = closed;
    }

    @Subscribe
    public void onKickedFromServer(KickedFromServerEvent event) {
        Player player = event.getPlayer();
        if (event.kickedDuringServerConnect() && player.getCurrentServer().isPresent()) {
            return;
        }
        String kickedFrom = event.getServer().getServerInfo().getName();
        Optional<RegisteredServer> lobby = lobbies.apply(player, kickedFrom);
        if (lobby.isEmpty()) {
            if (event.getResult() instanceof KickedFromServerEvent.RedirectPlayer redirect
                    && mayJoin.test(player, redirect.getServer().getServerInfo().getName())) {
                return;
            }
            closed.apply(player, event.getServerKickReason().orElse(null)).ifPresent(text ->
                    event.setResult(KickedFromServerEvent.DisconnectPlayer.create(text)));
            return;
        }
        Component message = event.getServerKickReason()
                .map(reason -> messages.render(player, "kick.redirected-reason",
                        Placeholder.component("reason", reason)))
                .orElseGet(() -> messages.render(player, "kick.redirected"));
        event.setResult(KickedFromServerEvent.RedirectPlayer.create(lobby.get(), message));
    }
}

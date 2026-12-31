// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.listener;

import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.player.KickedFromServerEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.prismarin.velocity.locale.ProxyMessages;
import net.prismarin.velocity.server.LobbyRescue;
import net.prismarin.velocity.server.RefusedServers;

public final class LobbyRedirectListener {

    private final BiFunction<Player, Set<String>, Optional<RegisteredServer>> lobbies;
    private final ProxyMessages messages;
    private final BiPredicate<Player, String> mayJoin;
    private final BiFunction<Player, Component, Optional<Component>> closed;
    private final RefusedServers refusals;

    public LobbyRedirectListener(BiFunction<Player, Set<String>, Optional<RegisteredServer>> lobbies,
                                 ProxyMessages messages, BiPredicate<Player, String> mayJoin,
                                 BiFunction<Player, Component, Optional<Component>> closed) {
        this(lobbies, messages, mayJoin, closed, new RefusedServers(System::currentTimeMillis));
    }

    LobbyRedirectListener(BiFunction<Player, Set<String>, Optional<RegisteredServer>> lobbies,
                          ProxyMessages messages, BiPredicate<Player, String> mayJoin,
                          BiFunction<Player, Component, Optional<Component>> closed, RefusedServers refusals) {
        this.lobbies = lobbies;
        this.messages = messages;
        this.mayJoin = mayJoin;
        this.closed = closed;
        this.refusals = refusals;
    }

    @Subscribe
    public void onKickedFromServer(KickedFromServerEvent event) {
        Player player = event.getPlayer();
        if (event.kickedDuringServerConnect() && player.getCurrentServer().isPresent()) {
            return;
        }
        Set<String> refused = refusals.add(player.getUniqueId(), event.getServer().getServerInfo().getName(),
                event.kickedDuringServerConnect());
        Optional<RegisteredServer> lobby = lobbies.apply(player, refused);
        if (lobby.isEmpty()) {
            withoutLobby(event, refused);
            return;
        }
        Component message = event.getServerKickReason()
                .map(reason -> messages.render(player, "kick.redirected-reason",
                        Placeholder.component("reason", reason)))
                .orElseGet(() -> messages.render(player, "kick.redirected"));
        event.setResult(KickedFromServerEvent.RedirectPlayer.create(lobby.get(), message));
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        refusals.forget(event.getPlayer().getUniqueId());
    }

    private void withoutLobby(KickedFromServerEvent event, Set<String> refused) {
        Player player = event.getPlayer();
        boolean again = false;
        if (event.getResult() instanceof KickedFromServerEvent.RedirectPlayer redirect) {
            String target = redirect.getServer().getServerInfo().getName();
            again = refused.contains(target);
            if (!again && mayJoin.test(player, target)) {
                return;
            }
        }
        Component reason = event.getServerKickReason().orElse(null);
        Component shown = closed.apply(player, reason).orElse(null);
        if (shown == null && again) {
            shown = reason != null ? reason : messages.render(player, LobbyRescue.NO_LOBBY);
        }
        if (shown != null) {
            event.setResult(KickedFromServerEvent.DisconnectPlayer.create(shown));
        }
    }
}

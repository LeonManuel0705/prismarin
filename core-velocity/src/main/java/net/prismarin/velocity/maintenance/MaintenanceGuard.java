// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import com.velocitypowered.api.event.PostOrder;
import com.velocitypowered.api.event.ResultedEvent;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.LoginEvent;
import com.velocitypowered.api.event.connection.PostLoginEvent;
import com.velocitypowered.api.event.player.PlayerChooseInitialServerEvent;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.event.player.ServerPreConnectEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.prismarin.velocity.server.LobbyBalancer;

final class MaintenanceGuard {

    private record Detour(MaintenanceEntry entry, String server) {
    }

    private final MaintenanceAccess access;
    private final MaintenanceTexts texts;
    private final LobbyBalancer lobbies;
    private final Consumer<Player> joined;
    private final Map<UUID, Detour> detours = new ConcurrentHashMap<>();

    MaintenanceGuard(MaintenanceAccess access, MaintenanceTexts texts, LobbyBalancer lobbies,
                     Consumer<Player> joined) {
        this.access = access;
        this.texts = texts;
        this.lobbies = lobbies;
        this.joined = joined;
    }

    @Subscribe
    public void onLogin(LoginEvent event) {
        if (!event.getResult().isAllowed()) {
            return;
        }
        Player player = event.getPlayer();
        access.networkClosedFor(player).ifPresent(entry ->
                event.setResult(ResultedEvent.ComponentResult.denied(texts.kick(player, entry))));
    }

    @Subscribe
    public void onPostLogin(PostLoginEvent event) {
        joined.accept(event.getPlayer());
    }

    @Subscribe(order = PostOrder.LATE)
    public void onChooseInitialServer(PlayerChooseInitialServerEvent event) {
        Player player = event.getPlayer();
        Optional<RegisteredServer> initial = event.getInitialServer();
        Optional<MaintenanceEntry> closed = initial.flatMap(server -> access.closedFor(player, name(server)));
        if (closed.isEmpty()) {
            return;
        }
        Optional<RegisteredServer> lobby = openLobby(player, Set.of(name(initial.get())));
        if (lobby.isPresent()) {
            detour(player, closed.get(), name(initial.get()));
            event.setInitialServer(lobby.get());
        } else if (closed.get().active()) {
            player.disconnect(texts.kick(player, closed.get()));
            event.setInitialServer(null);
        }
    }

    // Velocity ignores a refused connection while the player is on no server yet, so refusing alone would leave
    // the client waiting until it times out.
    @Subscribe
    public void onPreConnect(ServerPreConnectEvent event) {
        Optional<RegisteredServer> target = event.getResult().getServer();
        if (target.isEmpty()) {
            return;
        }
        Player player = event.getPlayer();
        String server = name(target.get());
        Optional<MaintenanceEntry> closed = access.closedFor(player, server);
        if (closed.isEmpty()) {
            return;
        }
        if (player.getCurrentServer().isPresent()) {
            event.setResult(ServerPreConnectEvent.ServerResult.denied());
            player.sendMessage(texts.refusal(player, closed.get(), server));
            return;
        }
        String previous = event.getPreviousServer() == null ? server : name(event.getPreviousServer());
        Optional<RegisteredServer> lobby = openLobby(player, new HashSet<>(List.of(server, previous)));
        if (lobby.isPresent()) {
            detour(player, closed.get(), server);
            event.setResult(ServerPreConnectEvent.ServerResult.allowed(lobby.get()));
        } else if (closed.get().active()) {
            event.setResult(ServerPreConnectEvent.ServerResult.denied());
            player.disconnect(texts.kick(player, closed.get()));
        }
    }

    @Subscribe
    public void onPostConnect(ServerPostConnectEvent event) {
        Player player = event.getPlayer();
        Detour detour = detours.remove(player.getUniqueId());
        if (detour != null) {
            player.sendMessage(texts.refusal(player, detour.entry(), detour.server()));
        }
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        detours.remove(event.getPlayer().getUniqueId());
    }

    Optional<Component> noLobby(Player player) {
        return noLobby(player, null);
    }

    Optional<Component> noLobby(Player player, Component serverReason) {
        return closedLobby(player).map(entry -> texts.kick(player, entry, serverReason));
    }

    Optional<Component> noHub(Player player) {
        return lobbies.closedLobby(player).flatMap(server -> access.closedFor(player, server)
                .map(entry -> texts.refusal(player, entry, server)));
    }

    private Optional<MaintenanceEntry> closedLobby(Player player) {
        return lobbies.closedLobby(player).flatMap(server -> access.closedFor(player, server));
    }

    private void detour(Player player, MaintenanceEntry entry, String server) {
        if (!lobbies.isLobby(server)) {
            detours.put(player.getUniqueId(), new Detour(entry, server));
        }
    }

    private Optional<RegisteredServer> openLobby(Player player, Set<String> exclude) {
        return lobbies.pickExcept(player, exclude).filter(lobby -> access.mayJoin(player, name(lobby)));
    }

    private static String name(RegisteredServer server) {
        return server.getServerInfo().getName();
    }
}

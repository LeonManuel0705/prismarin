package net.prismarin.velocity.server;

import com.velocitypowered.api.event.PostOrder;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ServerVisits {

    private record Visit(Player player, String server, String from) {
    }

    private final Map<UUID, Visit> visits = new ConcurrentHashMap<>();

    // Runs before every other listener of the event, so each of them reads the origin of this arrival.
    @Subscribe(order = PostOrder.FIRST)
    public void onPostConnect(ServerPostConnectEvent event) {
        Player player = event.getPlayer();
        String current = player.getCurrentServer().map(connection -> connection.getServerInfo().getName())
                .orElse("");
        String previous = name(event.getPreviousServer());
        visits.compute(player.getUniqueId(), (uuid, last) -> {
            String before = last == null || last.player() != player ? "" : last.server();
            return new Visit(player, current.isEmpty() ? before : current, previous.isEmpty() ? before : previous);
        });
    }

    @Subscribe(order = PostOrder.LAST)
    public void onDisconnect(DisconnectEvent event) {
        Player player = event.getPlayer();
        visits.computeIfPresent(player.getUniqueId(), (uuid, visit) -> visit.player() == player ? null : visit);
    }

    public String from(ServerPostConnectEvent event) {
        String previous = name(event.getPreviousServer());
        if (!previous.isEmpty()) {
            return previous;
        }
        Visit visit = visits.get(event.getPlayer().getUniqueId());
        return visit == null || visit.player() != event.getPlayer() ? "" : visit.from();
    }

    private static String name(RegisteredServer server) {
        return server == null ? "" : server.getServerInfo().getName();
    }
}

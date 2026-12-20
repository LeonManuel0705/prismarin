package net.prismarin.velocity.server;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.prismarin.shared.status.SelectingConnector;

public final class ProxyConnectorTransport implements SelectingConnector.Transport {

    private final ProxyServer proxy;
    private final LobbyRescue rescue;

    public ProxyConnectorTransport(ProxyServer proxy, LobbyRescue rescue) {
        this.proxy = proxy;
        this.rescue = rescue;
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
                rescue.after(player.get(), target.get().getServerInfo().getName(), result, error);
            }
            return false;
        });
    }
}

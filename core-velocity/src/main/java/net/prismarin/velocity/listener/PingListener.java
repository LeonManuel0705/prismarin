package net.prismarin.velocity.listener;

import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.proxy.ProxyPingEvent;
import com.velocitypowered.api.proxy.server.ServerPing;
import java.util.function.BooleanSupplier;
import net.prismarin.velocity.config.ProxyConfig;
import net.prismarin.velocity.config.ProxyConfigStore;
import net.prismarin.velocity.motd.MotdBuilder;

public final class PingListener {

    private static final int MAINTENANCE_PROTOCOL = -1;

    private final ProxyConfigStore configStore;
    private final MotdBuilder motdBuilder;
    private final BooleanSupplier maintenance;

    public PingListener(ProxyConfigStore configStore, MotdBuilder motdBuilder,
                        BooleanSupplier maintenance) {
        this.configStore = configStore;
        this.motdBuilder = motdBuilder;
        this.maintenance = maintenance;
    }

    @Subscribe
    public void onProxyPing(ProxyPingEvent event) {
        ProxyConfig config = configStore.config();
        boolean closed = maintenance.getAsBoolean();
        ServerPing.Builder builder = event.getPing().asBuilder()
                .description(motdBuilder.description(config, closed))
                .maximumPlayers(config.maxPlayers());
        if (closed) {
            builder.version(new ServerPing.Version(MAINTENANCE_PROTOCOL, config.maintenanceVersionName()));
        }
        event.setPing(builder.build());
    }
}

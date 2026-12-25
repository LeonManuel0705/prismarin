// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.listener;

import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.proxy.ProxyPingEvent;
import com.velocitypowered.api.proxy.server.ServerPing;
import com.velocitypowered.api.util.Favicon;
import java.util.Optional;
import java.util.function.Supplier;
import net.prismarin.velocity.config.ProxyConfig;
import net.prismarin.velocity.config.ProxyConfigStore;
import net.prismarin.velocity.motd.MotdBuilder;
import net.prismarin.velocity.motd.MotdValues;

public final class PingListener {

    private static final int MAINTENANCE_PROTOCOL = -1;

    private final ProxyConfigStore configStore;
    private final MotdBuilder motdBuilder;
    private final Supplier<Optional<MotdValues>> maintenance;
    private final Supplier<Optional<Favicon>> maintenanceIcon;

    public PingListener(ProxyConfigStore configStore, MotdBuilder motdBuilder,
                        Supplier<Optional<MotdValues>> maintenance, Supplier<Optional<Favicon>> maintenanceIcon) {
        this.configStore = configStore;
        this.motdBuilder = motdBuilder;
        this.maintenance = maintenance;
        this.maintenanceIcon = maintenanceIcon;
    }

    @Subscribe
    public void onProxyPing(ProxyPingEvent event) {
        ProxyConfig config = configStore.config();
        Optional<MotdValues> closed = maintenance.get();
        ServerPing.Builder builder = event.getPing().asBuilder()
                .description(closed.map(values -> motdBuilder.maintenance(config, values))
                        .orElseGet(() -> motdBuilder.description(config)))
                .maximumPlayers(config.maxPlayers());
        if (closed.isPresent()) {
            builder.version(new ServerPing.Version(MAINTENANCE_PROTOCOL, config.maintenanceVersionName()));
            maintenanceIcon.get().ifPresent(builder::favicon);
        }
        event.setPing(builder.build());
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.network;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import io.papermc.paper.event.player.PlayerServerFullCheckEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.prismarin.api.queue.QueueApi;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.core.permission.LoginPermissions;
import net.prismarin.shared.config.CoreConfig;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

@Singleton
public final class QueueBypassListener implements Listener {

    private final CoreConfig config;
    private final ServerDirectory directory;
    private final LoginPermissions permissions;

    @Inject
    public QueueBypassListener(CoreConfig config, ServerDirectory directory, LoginPermissions permissions) {
        this.config = config;
        this.directory = directory;
        this.permissions = permissions;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onFullCheck(PlayerServerFullCheckEvent event) {
        if (event.isAllowed()) {
            return;
        }
        UUID player = event.getPlayerProfile().getId();
        if (player != null && permissions.hasAny(player, bypassPermissions())) {
            event.allow(true);
        }
    }

    List<String> bypassPermissions() {
        String server = config.serverId();
        String group = directory.byName(server).map(NetworkServer::group).orElse("");
        List<String> nodes = new ArrayList<>(3);
        nodes.add(QueueApi.BYPASS_PERMISSION);
        nodes.add(QueueApi.BYPASS_PERMISSION + "." + server.toLowerCase(Locale.ROOT));
        if (!group.isEmpty()) {
            nodes.add(QueueApi.BYPASS_PERMISSION + "." + group);
        }
        return nodes;
    }
}

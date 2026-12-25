// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.travel;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.function.BiConsumer;
import java.util.logging.Level;
import net.prismarin.core.PrismarinCorePlugin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

@Singleton
public final class TravelArrivals implements Listener {

    static final long DELAY_TICKS = 10L;
    private static final BiConsumer<Player, Boolean> NOBODY = (player, first) -> { };

    private final PrismarinCorePlugin plugin;
    private final TravelService travel;
    private final PendingTeleports pendings;
    private final ExecutorService executor;
    private volatile BiConsumer<Player, Boolean> withoutArrival = NOBODY;

    @Inject
    public TravelArrivals(PrismarinCorePlugin plugin, TravelService travel, PendingTeleports pendings,
                          ExecutorService executor) {
        this.plugin = plugin;
        this.travel = travel;
        this.pendings = pendings;
        this.executor = executor;
    }

    public void joinsWithoutArrival(BiConsumer<Player, Boolean> handler) {
        withoutArrival = handler == null ? NOBODY : handler;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        boolean first = !event.getPlayer().hasPlayedBefore();
        String server = travel.serverId();
        String group = travel.group();
        CompletableFuture.supplyAsync(() -> pendings.take(uuid, server, group, System.currentTimeMillis()), executor)
                .whenComplete((pending, error) -> {
                    if (error != null) {
                        plugin.getLogger().log(Level.WARNING, "Could not read the pending teleport of " + uuid, error);
                    }
                    if (!plugin.isEnabled()) {
                        return;
                    }
                    if (error != null || pending.isEmpty()) {
                        joinedWithoutArrival(uuid, first);
                        return;
                    }
                    travel.taken(uuid);
                    plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                        Player player = plugin.getServer().getPlayer(uuid);
                        if (player != null) {
                            travel.arrive(player, pending.get());
                        }
                    }, DELAY_TICKS);
                });
    }

    private void joinedWithoutArrival(UUID uuid, boolean first) {
        BiConsumer<Player, Boolean> handler = withoutArrival;
        if (handler == NOBODY) {
            return;
        }
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            Player player = plugin.getServer().getPlayer(uuid);
            if (player != null) {
                handler.accept(player, first);
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        travel.left(event.getPlayer().getUniqueId());
    }
}

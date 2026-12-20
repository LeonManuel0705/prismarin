package net.prismarin.core.travel;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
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

    private final PrismarinCorePlugin plugin;
    private final TravelService travel;
    private final PendingTeleports pendings;
    private final ExecutorService executor;

    @Inject
    public TravelArrivals(PrismarinCorePlugin plugin, TravelService travel, PendingTeleports pendings,
                          ExecutorService executor) {
        this.plugin = plugin;
        this.travel = travel;
        this.pendings = pendings;
        this.executor = executor;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        String server = travel.serverId();
        String group = travel.group();
        CompletableFuture.supplyAsync(() -> pendings.take(uuid, server, group, System.currentTimeMillis()), executor)
                .whenComplete((pending, error) -> {
                    if (error != null) {
                        plugin.getLogger().log(Level.WARNING, "Could not read the pending teleport of " + uuid, error);
                        return;
                    }
                    if (pending.isEmpty() || !plugin.isEnabled()) {
                        return;
                    }
                    plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                        Player player = plugin.getServer().getPlayer(uuid);
                        if (player != null) {
                            travel.arrive(player, pending.get());
                        }
                    }, DELAY_TICKS);
                });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        travel.left(event.getPlayer().getUniqueId());
    }
}

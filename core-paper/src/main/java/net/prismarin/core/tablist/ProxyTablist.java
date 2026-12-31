// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.tablist;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import net.prismarin.core.CoreModules;
import net.prismarin.core.ModuleState;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.compat.Compatibility;
import net.prismarin.core.compat.CompatibilityMode;
import net.prismarin.core.moderation.ModerationChannel;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

@Singleton
public final class ProxyTablist implements Listener {

    static final long PATIENCE_TICKS = 40L;

    private final PrismarinCorePlugin plugin;
    private final TablistManager tablist;
    private final Compatibility compatibility;
    private final boolean keep;
    private String rival;
    private boolean running;
    private boolean waiting;

    @Inject
    public ProxyTablist(PrismarinCorePlugin plugin, TablistManager tablist, Compatibility compatibility,
                        ModuleState modules) {
        this.plugin = plugin;
        this.tablist = tablist;
        this.compatibility = compatibility;
        this.keep = modules.mode(CoreModules.TABLIST) == CompatibilityMode.KEEP;
    }

    public void start() {
        if (keep || !ModerationChannel.comesFromProxy(plugin.getServer())) {
            run();
        } else if (!plugin.getServer().getOnlinePlayers().isEmpty()) {
            waitForProxy();
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        waitForProxy();
    }

    public void proxySays(String installed) {
        String now = installed != null ? installed : rival == null ? "" : rival;
        if (now.equals(rival)) {
            return;
        }
        String before = rival;
        rival = now;
        if (now.isEmpty()) {
            compatibility.returned(CoreModules.TABLIST);
            run();
            if (before != null && !keep) {
                log(before + " is no longer on the proxy, the module tablist is on again");
            }
        } else if (keep) {
            compatibility.keptLater(CoreModules.TABLIST, now + " on the proxy");
        } else {
            compatibility.leftLater(CoreModules.TABLIST, now + " on the proxy");
            if (running) {
                running = false;
                tablist.leave();
            }
            log("Module tablist is off because " + now + " is installed on the proxy (set compatibility.tablist to keep"
                    + " to keep it)");
        }
    }

    // The word of the proxy comes right after the first join, a header sent before it would stay on that player's list.
    private void waitForProxy() {
        if (running || waiting || rival != null) {
            return;
        }
        waiting = true;
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (rival == null) {
                run();
            }
        }, PATIENCE_TICKS);
    }

    private void run() {
        if (!running) {
            running = true;
            tablist.start();
            tablist.refresh();
        }
    }

    private void log(String line) {
        plugin.getLogger().info(line);
    }
}

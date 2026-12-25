// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.maintenance;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.logging.Level;
import net.prismarin.api.messaging.MessageBus;
import net.prismarin.core.CoreModules;
import net.prismarin.core.ModuleState;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.social.BackendFriendService;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.maintenance.StopJob;
import net.prismarin.shared.maintenance.StopJobs;
import net.prismarin.shared.maintenance.StopWire;
import net.prismarin.shared.network.MaintenanceMirror;
import net.prismarin.shared.platform.CoreServices;
import org.bukkit.scheduler.BukkitTask;

@Singleton
public final class MaintenanceClient {

    private static final long SECOND_TICKS = 20L;

    private final PrismarinCorePlugin plugin;
    private final CoreConfig config;
    private final MessageBus bus;
    private final MaintenanceMirror mirror;
    private final boolean shared;
    private final StopCommandRunner stopCommands;
    private BukkitTask task;

    @Inject
    public MaintenanceClient(PrismarinCorePlugin plugin, CoreConfig config, CoreServices services, MessageBus bus,
                             MaintenanceMirror mirror, ModuleState modules, ExecutorService executor) {
        this.plugin = plugin;
        this.config = config;
        this.bus = bus;
        this.mirror = mirror;
        this.shared = BackendFriendService.sharedStorage(config.storageMode());
        this.stopCommands = new StopCommandRunner(config.serverId(), shared ? new StopJobs(services.documents())
                : null, modules.enabled(CoreModules.NETEXEC), this::run, executor, Clock.systemUTC(),
                plugin.getLogger());
    }

    public void start() {
        if (shared) {
            mirror.lookWith(stopCommands::look);
            task = plugin.getServer().getScheduler().runTaskTimerAsynchronously(plugin, stopCommands::tick,
                    SECOND_TICKS, SECOND_TICKS);
        }
        if (!config.redisEnabled()) {
            return;
        }
        mirror.start(bus);
        if (!shared) {
            bus.subscribe(StopWire.CHANNEL, message -> stopCommands.received(StopWire.decode(message.payloadJson()),
                    answer -> bus.publish(StopWire.CHANNEL, StopWire.encode(answer))));
        }
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    private CompletableFuture<List<String>> run(StopJob job) {
        CompletableFuture<List<String>> failed = new CompletableFuture<>();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            List<String> problems = new ArrayList<>();
            for (String command : job.commands()) {
                plugin.getLogger().info("Stop command of the maintenance by " + job.actor() + ": " + command);
                if (!dispatch(command)) {
                    problems.add(command);
                }
            }
            failed.complete(problems);
        });
        return failed;
    }

    private boolean dispatch(String command) {
        try {
            return plugin.getServer().dispatchCommand(plugin.getServer().getConsoleSender(), command);
        } catch (RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "The stop command '" + command + "' failed", e);
            return false;
        }
    }
}

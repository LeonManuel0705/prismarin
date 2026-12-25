// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import com.velocitypowered.api.proxy.ProxyServer;
import java.nio.file.Path;
import java.time.Clock;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import net.prismarin.api.admin.ReloadService;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.platform.CoreServices;
import net.prismarin.velocity.maintenance.MaintenanceTransition;
import org.slf4j.Logger;

public final class DiscordModule {

    private DiscordModule() {
        throw new AssertionError();
    }

    public static DiscordService start(Object plugin, ProxyServer proxy, Logger logger, CoreServices services,
                                       ServerDirectory directory, ReloadService reloads, Executor executor,
                                       Path dataDirectory) {
        Path file = dataDirectory.resolve(DiscordSettings.FILE_NAME);
        new DiscordMigration(dataDirectory.resolve("admin.yml"), file, DiscordWebhook::secure, logger).run();
        Clock clock = Clock.systemUTC();
        CoreConfig config = services.config();
        OnceGuard guard = new OnceGuard(OnceGuard.Mode.of(config), services.documents(), services.messageBus(),
                executor, clock, OnceGuard.Timeouts.DEFAULT, logger);
        DiscordSender sender = new DiscordSender(clock, Thread::sleep, DiscordSender.Timeouts.DEFAULT, logger);
        DiscordService service = new DiscordService(file, DiscordWebhook::secure, sender, guard,
                server -> directory.byName(server).map(NetworkServer::group), () -> config.branding().name(), clock,
                logger);
        service.start();
        services.events().subscribe(MaintenanceTransition.class, new MaintenanceAnnouncer(service::maintenance));
        reloads.register("discord", service::reload);
        proxy.getScheduler().buildTask(plugin, service::prune).delay(1, TimeUnit.MINUTES).repeat(1, TimeUnit.DAYS)
                .schedule();
        return service;
    }
}

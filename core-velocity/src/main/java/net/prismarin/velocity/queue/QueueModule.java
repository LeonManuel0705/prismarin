// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.queue;

import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.proxy.ProxyServer;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.prismarin.api.admin.ReloadService;
import net.prismarin.api.event.EventBus;
import net.prismarin.api.queue.QueueApi;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.status.NetworkStatusService;
import net.prismarin.velocity.ProxyModules;
import net.prismarin.velocity.compat.ProxyCommands;
import net.prismarin.velocity.locale.ProxyMessages;
import net.prismarin.velocity.server.TravelGate;
import net.prismarin.velocity.social.FollowPlan;
import net.prismarin.velocity.social.SocialSettings;
import org.slf4j.Logger;

public final class QueueModule {

    private QueueModule() {
        throw new AssertionError();
    }

    public static QueueManager create(Object plugin, ProxyServer proxy, Logger logger, CoreConfig config,
                                      ServerDirectory directory, NetworkStatusService status, ProxyMessages messages,
                                      EventBus events, Path dataDirectory) {
        if (!config.moduleEnabled(ProxyModules.QUEUE)) {
            return null;
        }
        Path file = dataDirectory.resolve(QueueSettings.FILE_NAME);
        QueueSettings settings = QueueSettings.load(file);
        settings.warnings().forEach(warning -> logger.warn("{}: {}", QueueSettings.FILE_NAME, warning));
        return new QueueManager(plugin, proxy, logger, directory, status, messages, events, settings, file,
                Clock.systemUTC());
    }

    public static void start(QueueManager queue, Object plugin, ProxyServer proxy, Logger logger,
                             ProxyMessages messages, TravelGate gate, SocialSettings social, ReloadService reloads,
                             ProxyCommands commands) {
        queue.start(gate, follows(social));
        QueueApi.register(queue);
        reloads.register("queue", queue::reload);
        proxy.getEventManager().register(plugin, ProxyShutdownEvent.class, event -> {
            QueueApi.unregister();
            queue.stop();
        });
        QueueSettings settings = queue.settings();
        List<String> registered = new ArrayList<>();
        registered.addAll(commands.register(ProxyModules.QUEUE, settings.commands(),
                QueueCommands.queue(queue, messages, Clock.systemUTC())).stream().limit(1).toList());
        if (settings.subCommands().on("leave")) {
            registered.addAll(commands.register(ProxyModules.QUEUE, settings.leaveCommands(),
                    QueueCommands.leaveShortcut(queue, messages)).stream().limit(1).toList());
        }
        logger.info("Queue on with party units {}, display {}, commands {}", settings.party().together(),
                settings.display().bossBar() ? "boss bar" : settings.display().actionBar() ? "action bar" : "chat",
                registered);
    }

    static Predicate<String> follows(SocialSettings social) {
        if (social == null) {
            return group -> false;
        }
        SocialSettings.Party party = social.party();
        return group -> FollowPlan.follows(party.follow(), party.followIntoLobbies(), party.followSkipGroups(), group,
                NetworkServer.GROUP_LOBBY.equalsIgnoreCase(group));
    }
}

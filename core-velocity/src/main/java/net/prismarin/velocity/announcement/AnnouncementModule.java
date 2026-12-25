// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.announcement;

import com.google.gson.JsonObject;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.Executor;
import net.prismarin.api.admin.ReloadService;
import net.prismarin.api.announcement.Announcement;
import net.prismarin.api.announcement.AnnouncementApi;
import net.prismarin.api.profile.ProfileSettingChangedEvent;
import net.prismarin.shared.network.NetworkCalls;
import net.prismarin.shared.network.NetworkEvents;
import net.prismarin.velocity.admin.AdminContext;
import net.prismarin.velocity.compat.ProxyCommands;
import org.slf4j.Logger;

public final class AnnouncementModule {

    private AnnouncementModule() {
        throw new AssertionError();
    }

    public static ProxyAnnouncementService register(Object plugin, Logger logger, AdminContext context,
                                                    ProxyCommands commands, ReloadService reloads, Executor executor,
                                                    Path dataDirectory) {
        String language = context.services().config().defaultLocale();
        Path file = dataDirectory.resolve(AnnouncementSettings.FILE_NAME);
        AnnouncementSettings settings = AnnouncementSettings.load(file, language);
        settings.problems().forEach(problem -> logger.warn("{}: {}", AnnouncementSettings.FILE_NAME, problem));
        ProxyServer proxy = context.proxy();
        AnnouncementPreferences preferences = new AnnouncementPreferences(context.services().profiles(),
                context.services().events(), language, uuid -> proxy.getPlayer(uuid).map(Player::getUsername),
                (player, change) -> relay(context, player, change), executor, logger);
        ProxyAnnouncementService service = new ProxyAnnouncementService(plugin, context, context.services().events(),
                preferences, settings, file, language, new Random(), logger);
        proxy.getEventManager().register(plugin, service);
        service.start();
        AnnouncementApi.register(service);
        reloads.register("announcements", service::reload);
        proxy.getEventManager().register(plugin, ProxyShutdownEvent.class, event -> {
            AnnouncementApi.unregister();
            service.stop();
        });
        List<String> names = commands.register(settings.commands(), AnnouncementCommands.command(service,
                context.messages(), context.services().auditService(), executor, logger));
        logger.info("Announcements on: {} of {} enabled, one every {} s in {} order, command /{}",
                settings.announcements().stream().filter(Announcement::enabled).count(),
                settings.announcements().size(), settings.intervalSeconds(), settings.order().id(),
                names.isEmpty() ? "-" : names.getFirst());
        return service;
    }

    static Optional<JsonObject> message(ProfileSettingChangedEvent change) {
        return NetworkEvents.encode(change).map(message -> {
            message.addProperty("type", NetworkCalls.EVENT);
            message.addProperty("uuid", change.player().toString());
            return message;
        });
    }

    private static void relay(AdminContext context, UUID player, ProfileSettingChangedEvent change) {
        context.proxy().getPlayer(player).ifPresent(online -> message(change)
                .ifPresent(message -> context.channel().sendSocial(online, message)));
    }
}

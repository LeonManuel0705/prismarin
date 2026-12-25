// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.announcement;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.PostLoginEvent;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.scheduler.ScheduledTask;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.prismarin.api.announcement.Announcement;
import net.prismarin.api.announcement.AnnouncementResult;
import net.prismarin.api.announcement.AnnouncementSendEvent;
import net.prismarin.api.announcement.AnnouncementSentEvent;
import net.prismarin.api.announcement.AnnouncementService;
import net.prismarin.api.announcement.AnnouncementTrigger;
import net.prismarin.api.event.EventBus;
import net.prismarin.api.event.Subscription;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.shared.announcement.AnnouncementEndpoint;
import net.prismarin.velocity.admin.AdminContext;
import org.slf4j.Logger;

public final class ProxyAnnouncementService implements AnnouncementService, AnnouncementEndpoint {

    private final Object plugin;
    private final AdminContext context;
    private final EventBus events;
    private final AnnouncementPreferences preferences;
    private final AnnouncementRegistry registry = new AnnouncementRegistry();
    private final AnnouncementRotation rotation;
    private final AnnouncementBroadcaster broadcaster;
    private final Path file;
    private final String defaultLanguage;
    private final Logger logger;
    private volatile AnnouncementSettings settings;
    private ScheduledTask task;

    public ProxyAnnouncementService(Object plugin, AdminContext context, EventBus events,
                                    AnnouncementPreferences preferences, AnnouncementSettings settings, Path file,
                                    String defaultLanguage, Random random, Logger logger) {
        this.plugin = plugin;
        this.context = context;
        this.events = events;
        this.preferences = preferences;
        this.settings = settings;
        this.file = file;
        this.defaultLanguage = defaultLanguage;
        this.logger = logger;
        this.rotation = new AnnouncementRotation(random);
        this.broadcaster = new AnnouncementBroadcaster(plugin, context.proxy(), context.messages(),
                context.directory());
        registry.configure(settings.announcements());
    }

    public AnnouncementSettings settings() {
        return settings;
    }

    public AnnouncementPreferences preferences() {
        return preferences;
    }

    public boolean fromPlugin(String id) {
        return registry.fromPlugin(id);
    }

    public int online() {
        return Math.max(0, context.proxy().getPlayerCount() - context.vanish().count());
    }

    public synchronized void start() {
        cancel();
        int interval = settings.intervalSeconds();
        task = context.proxy().getScheduler().buildTask(plugin, this::tick)
                .delay(interval, TimeUnit.SECONDS)
                .repeat(interval, TimeUnit.SECONDS)
                .schedule();
    }

    public synchronized void stop() {
        cancel();
        broadcaster.clear();
    }

    public synchronized AnnouncementSettings reload() {
        AnnouncementSettings fresh = AnnouncementSettings.load(file, defaultLanguage);
        fresh.problems().forEach(problem -> logger.warn("{}: {}", AnnouncementSettings.FILE_NAME, problem));
        int previous = settings.intervalSeconds();
        settings = fresh;
        registry.configure(fresh.announcements());
        if (previous != fresh.intervalSeconds()) {
            start();
        }
        return fresh;
    }

    public void tick() {
        try {
            AnnouncementSettings current = settings;
            List<AnnouncementTargets.Candidate> candidates = candidates(current);
            rotation.next(registry.enabled(), current, online(),
                            announcement -> AnnouncementTargets.reachesAnyone(announcement, candidates))
                    .ifPresent(announcement -> deliver(announcement, AnnouncementTrigger.ROTATION, candidates));
        } catch (RuntimeException e) {
            logger.warn("An announcement round failed", e);
        }
    }

    public AnnouncementResult sendNow(String id, AnnouncementTrigger trigger) {
        return registry.find(id)
                .map(announcement -> deliver(announcement, trigger, candidates(settings)))
                .orElseGet(() -> AnnouncementResult.of(AnnouncementResult.Status.UNKNOWN));
    }

    public Component preview(CommandSource source, Announcement announcement) {
        return broadcaster.preview(source, announcement, online());
    }

    @Override
    public List<Announcement> announcements() {
        return registry.all();
    }

    @Override
    public Optional<Announcement> announcement(String id) {
        return registry.find(id);
    }

    @Override
    public Subscription register(Announcement announcement) {
        return registry.register(announcement);
    }

    @Override
    public CompletableFuture<AnnouncementResult> send(String id) {
        return answer(() -> sendNow(id, AnnouncementTrigger.API));
    }

    @Override
    public CompletableFuture<AnnouncementResult> send(Announcement announcement) {
        Objects.requireNonNull(announcement, "announcement");
        return answer(() -> deliver(announcement, AnnouncementTrigger.API, candidates(settings)));
    }

    @Override
    public CompletableFuture<Boolean> hidden(UUID player) {
        return preferences.hidden(player);
    }

    @Override
    public CompletableFuture<Boolean> setHidden(UUID player, boolean hidden) {
        return preferences.setHidden(player, hidden);
    }

    @Override
    public CompletableFuture<Choice> choice(UUID player) {
        return CompletableFuture.completedFuture(chooser(player)
                .map(online -> new Choice(true, preferences.hides(player)))
                .orElse(Choice.UNAVAILABLE));
    }

    @Override
    public CompletableFuture<Choice> choose(UUID player, boolean hidden) {
        if (chooser(player).isEmpty()) {
            return CompletableFuture.completedFuture(Choice.UNAVAILABLE);
        }
        return preferences.setHidden(player, hidden).thenApply(changed -> new Choice(true, hidden));
    }

    private Optional<Player> chooser(UUID player) {
        AnnouncementSettings current = settings;
        return context.proxy().getPlayer(Objects.requireNonNull(player, "player"))
                .filter(online -> current.toggle().allows(online::hasPermission));
    }

    @Subscribe
    public void onPostLogin(PostLoginEvent event) {
        preferences.joined(event.getPlayer().getUniqueId());
    }

    @Subscribe
    public void onServerConnected(ServerPostConnectEvent event) {
        preferences.resync(event.getPlayer().getUniqueId());
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        UUID player = event.getPlayer().getUniqueId();
        preferences.left(player);
        broadcaster.forget(player);
    }

    AnnouncementResult deliver(Announcement announcement, AnnouncementTrigger trigger,
                               List<AnnouncementTargets.Candidate> candidates) {
        List<UUID> chosen = AnnouncementTargets.select(announcement, candidates);
        if (chosen.isEmpty()) {
            return AnnouncementResult.of(AnnouncementResult.Status.NO_RECEIVERS);
        }
        AnnouncementSendEvent event = new AnnouncementSendEvent(announcement, trigger, chosen);
        events.publish(event);
        if (event.isCancelled()) {
            return AnnouncementResult.of(AnnouncementResult.Status.CANCELLED);
        }
        List<UUID> wanted = new ArrayList<>();
        synchronized (event.recipients()) {
            for (UUID uuid : event.recipients()) {
                if (uuid != null) {
                    wanted.add(uuid);
                }
            }
        }
        Map<String, String> placeholders = new LinkedHashMap<>();
        synchronized (event.placeholders()) {
            event.placeholders().forEach((key, value) -> {
                if (key != null && value != null && AnnouncementSendEvent.PLACEHOLDER.matcher(key).matches()) {
                    placeholders.put(key, value);
                }
            });
        }
        List<Player> recipients = new ArrayList<>();
        List<UUID> reached = new ArrayList<>();
        for (UUID uuid : wanted) {
            context.proxy().getPlayer(uuid).filter(Player::isActive).ifPresent(player -> {
                recipients.add(player);
                reached.add(uuid);
            });
        }
        if (recipients.isEmpty()) {
            return AnnouncementResult.of(AnnouncementResult.Status.NO_RECEIVERS);
        }
        broadcaster.show(announcement, recipients, placeholders, online());
        events.publish(new AnnouncementSentEvent(announcement, trigger, reached));
        return AnnouncementResult.sent(reached.size());
    }

    List<AnnouncementTargets.Candidate> candidates(AnnouncementSettings current) {
        Map<String, String> groups = new HashMap<>();
        List<AnnouncementTargets.Candidate> candidates = new ArrayList<>();
        for (Player player : context.proxy().getAllPlayers()) {
            Optional<ServerConnection> connection = player.getCurrentServer();
            if (connection.isEmpty()) {
                continue;
            }
            String server = connection.get().getServerInfo().getName();
            String group = groups.computeIfAbsent(server, name -> context.directory().byName(name)
                    .map(NetworkServer::group).orElse(""));
            boolean hidden = preferences.hides(player.getUniqueId())
                    && current.toggle().allows(player::hasPermission);
            candidates.add(new AnnouncementTargets.Candidate(player.getUniqueId(), server, group,
                    player::hasPermission, hidden));
        }
        return candidates;
    }

    private static CompletableFuture<AnnouncementResult> answer(Supplier<AnnouncementResult> send) {
        try {
            return CompletableFuture.completedFuture(send.get());
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    private void cancel() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }
}

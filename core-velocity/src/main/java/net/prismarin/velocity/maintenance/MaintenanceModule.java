// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.scheduler.ScheduledTask;
import java.nio.file.Path;
import java.time.Clock;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import net.kyori.adventure.text.Component;
import net.prismarin.api.admin.MaintenanceChangedEvent;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.api.admin.ReloadService;
import net.prismarin.api.event.EventBus;
import net.prismarin.api.event.PrismarinEvent;
import net.prismarin.api.messaging.MessageBus;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.shared.admin.AuditLog;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.platform.CoreServices;
import net.prismarin.shared.storage.DocumentStore;
import net.prismarin.velocity.ProxyModules;
import net.prismarin.velocity.compat.CommandRoutes;
import net.prismarin.velocity.compat.ProxyCommands;
import net.prismarin.velocity.config.ProxyConfigStore;
import net.prismarin.velocity.locale.ProxyMessages;
import net.prismarin.velocity.motd.MotdValues;
import net.prismarin.velocity.queue.QueuedTeleportSync;
import net.prismarin.velocity.server.LobbyBalancer;
import net.prismarin.velocity.server.TravelGate;
import org.slf4j.Logger;

public final class MaintenanceModule {

    private static final List<String> COMMANDS = List.of("maintenance");

    record Setup(String proxyId, ProxyServer proxy, MaintenanceScope scope, DocumentStore documents, MessageBus bus,
                 MessageBus backends, EventBus events, AuditLog audit, ServerDirectory directory,
                 LobbyBalancer lobbies, ProxyConfigStore config, ProxyMessages messages, Path dataDirectory,
                 Executor executor, Clock clock, Logger logger) {
    }

    private final Setup setup;
    private final Path file;
    private final MaintenanceBackup backup;
    private final MaintenanceStore store;
    private final MaintenanceAccess access;
    private final MaintenanceTexts texts;
    private final MaintenanceGuard guard;
    private final TravelGate gate;
    private final MaintenanceAuthors authors = new MaintenanceAuthors();
    private final MaintenanceFeed feed;
    private final StopCommands stopCommands;
    private final MaintenanceArrivals arrivals;
    private final ProxyMaintenance service;
    private volatile MaintenanceSettings settings = MaintenanceSettings.defaults();
    private volatile BiConsumer<UUID, String> expectMove = (player, server) -> { };
    private volatile Runnable stop = () -> { };

    private MaintenanceModule(Setup setup) {
        this.setup = setup;
        this.file = setup.dataDirectory().resolve(MaintenanceSettings.FILE_NAME);
        this.backup = new MaintenanceBackup(setup.dataDirectory(), setup.logger());
        this.store = new MaintenanceStore(setup.documents(), setup.bus(), new MaintenanceMigration(setup.documents(),
                setup.config(), setup.scope(), setup.clock(), setup.logger()), backup, setup.scope(),
                setup.executor(), setup.clock(), setup.logger());
        this.access = new MaintenanceAccess(store::current, setup.directory(), this::locked);
        this.texts = new MaintenanceTexts(setup.messages(), this::settings, setup.clock());
        this.service = new ProxyMaintenance(store, setup.scope(), setup.audit(), setup.executor(),
                this::settings, authors, setup.clock(), setup.logger());
        this.guard = new MaintenanceGuard(access, texts, setup.lobbies(), service::joined);
        this.gate = new MaintenanceGate(setup.proxy(), setup.directory(), access, texts);
        this.feed = new MaintenanceFeed(setup.proxy(), store, setup.backends(), setup.proxyId(), setup.bus() != null,
                setup.clock(), setup.logger());
        this.stopCommands = new StopCommands(setup, store, access, this::settings, feed::look);
        this.arrivals = new MaintenanceArrivals(setup.clock());
        access.steer(setup.lobbies());
    }

    public static MaintenanceModule create(ProxyServer proxy, CoreConfig config, CoreServices services,
                                           ServerDirectory directory, LobbyBalancer lobbies,
                                           ProxyConfigStore proxyConfig, ProxyMessages messages, Path dataDirectory,
                                           Executor executor, Logger logger) {
        MaintenanceScope scope = MaintenanceScope.of(config);
        MessageBus bus = QueuedTeleportSync.wanted(config.storageMode()) ? services.messageBus() : null;
        MessageBus backends = config.redisEnabled() ? services.messageBus() : null;
        return create(new Setup(config.serverId(), proxy, scope, services.documents(), bus, backends,
                services.events(), services.audit(), directory, lobbies, proxyConfig, messages, dataDirectory,
                executor, Clock.systemUTC(), logger));
    }

    static MaintenanceModule create(Setup setup) {
        MaintenanceModule module = new MaintenanceModule(setup);
        if (setup.scope().any()) {
            try {
                module.reload();
            } catch (RuntimeException e) {
                setup.logger().warn("{}, using the defaults", e.getMessage());
            }
            module.store.refresh();
        } else {
            module.backup.delete();
        }
        return module;
    }

    public ProxyMaintenance service() {
        return service;
    }

    public MaintenanceAccess access() {
        return access;
    }

    public TravelGate gate() {
        return gate;
    }

    public Optional<MotdValues> motd() {
        return store.current().closing(MaintenanceTarget.NETWORK).map(texts::motd);
    }

    public Optional<Component> noLobby(Player player) {
        return guard.noLobby(player);
    }

    public Optional<Component> noLobby(Player player, Component serverReason) {
        return guard.noLobby(player, serverReason);
    }

    public Optional<Component> noHub(Player player) {
        return guard.noHub(player);
    }

    public void start(Object plugin, ProxyCommands commands, ReloadService reloads) {
        if (!setup.scope().any()) {
            return;
        }
        ProxyServer proxy = setup.proxy();
        proxy.getEventManager().register(plugin, guard);
        proxy.getEventManager().register(plugin, feed);
        proxy.getEventManager().register(plugin, arrivals);
        MaintenanceRunner runner = run();
        ScheduledTask task = proxy.getScheduler().buildTask(plugin, () -> tick(runner)).delay(1, TimeUnit.SECONDS)
                .repeat(1, TimeUnit.SECONDS).schedule();
        Runnable stopRunner = stop;
        stop = () -> {
            task.cancel();
            stopRunner.run();
        };
        register(commands, setup.scope(), command(commands), setup.logger());
        reloads.register("maintenance", this::reload);
    }

    public void moveWith(BiConsumer<UUID, String> expected) {
        expectMove = expected;
    }

    public void ready() {
        store.ready();
    }

    public void startFailed() {
        store.ready();
        if (!store.current().closing().isEmpty()) {
            setup.logger().error("PRISMARIN did not start completely. The maintenance is still enforced: {}. The cause"
                    + " is the error below", MaintenanceStore.closed(store.current()));
        }
    }

    public void stop() {
        stop.run();
    }

    void tick(MaintenanceRunner runner) {
        runner.tick();
        feed.tick();
        stopCommands.tick();
    }

    MaintenanceRunner run() {
        feed.start();
        stopCommands.start();
        MaintenanceEvictor evictor = new MaintenanceEvictor(setup.proxy(), store, access, texts,
                setup.lobbies(), (player, server) -> expectMove.accept(player, server), this::settings,
                setup.clock(), setup.logger());
        MaintenanceNotices notices = new MaintenanceNotices(setup.proxy(), store::current, access, texts, evictor,
                authors, arrivals, this::settings, setup.clock());
        if (store.loaded()) {
            evictor.knownAtStart(store.current());
        }
        store.start(new MaintenanceStore.Listener() {
            @Override
            public void learned(MaintenanceBook book) {
                evictor.learn(book);
            }

            @Override
            public void adopted(MaintenanceBook before, MaintenanceBook after,
                                List<MaintenanceTransition> transitions) {
                try {
                    notices.adopted(before, after, transitions);
                } finally {
                    publish(before, after, transitions);
                    feed.changed(transitions);
                    stopCommands.started(transitions);
                }
            }
        });
        MaintenanceRunner runner = new MaintenanceRunner(store, notices, evictor, service::audit, setup.executor(),
                setup.clock(), setup.logger());
        stop = () -> {
            runner.stop();
            notices.stop();
        };
        return runner;
    }

    MaintenanceCommand command(CommandRoutes routes) {
        return new MaintenanceCommand(service, texts, new MaintenanceReplies(texts, access, routes), this::settings,
                setup.directory(), setup.proxy(), routes, setup.clock(), setup.logger());
    }

    MaintenanceGuard guard() {
        return guard;
    }

    MaintenanceArrivals arrivals() {
        return arrivals;
    }

    MaintenanceFeed feed() {
        return feed;
    }

    private void publish(MaintenanceBook before, MaintenanceBook after, List<MaintenanceTransition> transitions) {
        for (MaintenanceTransition transition : transitions) {
            publish(transition);
            publish(transition.event());
        }
        List<String> silent = silent(before, after, transitions);
        if (!silent.isEmpty()) {
            setup.logger().warn("The maintenance changed without a start or an end this proxy heard of: {}",
                    String.join(", ", silent));
        }
        if (!before.state().equals(after.state())) {
            publish(new MaintenanceChangedEvent(after.state(),
                    transitions.isEmpty() ? "" : transitions.getLast().actor()));
        }
    }

    private void publish(PrismarinEvent event) {
        try {
            setup.events().publish(event);
        } catch (Throwable e) {
            setup.logger().warn("A listener of {} failed", event.getClass().getSimpleName(), e);
        }
    }

    private static List<String> silent(MaintenanceBook before, MaintenanceBook after,
                                       List<MaintenanceTransition> transitions) {
        Set<MaintenanceTarget> told = new HashSet<>();
        transitions.forEach(transition -> told.add(transition.target()));
        Set<MaintenanceTarget> targets = new LinkedHashSet<>();
        before.closing().forEach(entry -> targets.add(entry.target()));
        after.closing().forEach(entry -> targets.add(entry.target()));
        return targets.stream().filter(target -> !told.contains(target))
                .filter(target -> before.closing(target).isPresent() != after.closing(target).isPresent())
                .map(target -> target.id() + (after.closing(target).isPresent() ? " is closed" : " is open")).toList();
    }

    // Up to 1.1 /maintenance belonged to the network switch only. With that module off the name may be used by
    // another maintenance plugin, so it is never taken back for the server switch.
    public static List<String> register(ProxyCommands commands, MaintenanceScope scope, SimpleCommand command,
                                        Logger logger) {
        List<String> registered = scope.network() ? commands.register(ProxyModules.MAINTENANCE, COMMANDS, command)
                : commands.register(COMMANDS, command);
        if (registered.isEmpty()) {
            logger.warn("/maintenance belongs to another plugin, so PRISMARIN's maintenance has no command here."
                    + " See /prismarinproxy compat");
        }
        return registered;
    }

    private MaintenanceSettings settings() {
        return settings;
    }

    // A lobby stays open until the start: players who join the network or lose their server need a place to go.
    private boolean locked(MaintenanceEntry entry, String server) {
        long lock = settings.joinLock();
        return lock > 0L && entry.startAt() - setup.clock().millis() <= lock && !setup.lobbies().isLobby(server);
    }

    private void reload() {
        MaintenanceSettings loaded = MaintenanceSettings.load(file);
        loaded.problems().forEach(problem -> setup.logger().warn("{}: {}", MaintenanceSettings.FILE_NAME, problem));
        settings = loaded;
    }
}

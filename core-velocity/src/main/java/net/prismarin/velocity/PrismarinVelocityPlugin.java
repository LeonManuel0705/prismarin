// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity;

import com.google.inject.Inject;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.PostLoginEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.Dependency;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.ProxyServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import net.prismarin.api.PrismarinProvider;
import net.prismarin.api.PrismarinSystems;
import net.prismarin.api.announcement.AnnouncementApi;
import net.prismarin.api.joinme.JoinMeApi;
import net.prismarin.api.level.LevelApi;
import net.prismarin.api.moderation.ModerationApi;
import net.prismarin.api.player.PlayerService;
import net.prismarin.api.queue.QueueApi;
import net.prismarin.api.reward.RewardApi;
import net.prismarin.api.server.NetworkConnector;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.api.skin.SkinFaceApi;
import net.prismarin.shared.chatfilter.ChatFilterSettings;
import net.prismarin.shared.config.ConfigComments;
import net.prismarin.shared.config.ConfigLoader;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.config.PlatformSettings;
import net.prismarin.shared.level.ProfileLevelService;
import net.prismarin.shared.moderation.AltStore;
import net.prismarin.shared.moderation.DocumentAltService;
import net.prismarin.shared.platform.CoreServices;
import net.prismarin.shared.platform.StartFailure;
import net.prismarin.shared.server.YamlServerDirectory;
import net.prismarin.shared.status.NetworkStatusService;
import net.prismarin.shared.status.QueueingConnector;
import net.prismarin.shared.status.SelectingConnector;
import net.prismarin.shared.status.SimpleGameStateService;
import net.prismarin.velocity.admin.AddressKeys;
import net.prismarin.velocity.admin.AdminContext;
import net.prismarin.velocity.admin.AdminSettings;
import net.prismarin.velocity.admin.AlertMonitor;
import net.prismarin.velocity.admin.AltCommands;
import net.prismarin.velocity.admin.AltSettings;
import net.prismarin.velocity.admin.AltTracker;
import net.prismarin.velocity.admin.ChatHistory;
import net.prismarin.velocity.admin.ChatViolations;
import net.prismarin.velocity.admin.InfoCommands;
import net.prismarin.velocity.admin.ModerationChannel;
import net.prismarin.velocity.admin.ModerationChannelGuard;
import net.prismarin.velocity.admin.ModerationListener;
import net.prismarin.velocity.admin.MutedChat;
import net.prismarin.velocity.admin.OperatorRegistry;
import net.prismarin.velocity.admin.ProxyChatFilter;
import net.prismarin.velocity.admin.ProxyInfoCommand;
import net.prismarin.velocity.admin.ProxyPunishmentTemplates;
import net.prismarin.velocity.admin.ProxyRemote;
import net.prismarin.velocity.admin.ProxyReportApi;
import net.prismarin.velocity.admin.PunishmentCommands;
import net.prismarin.velocity.admin.PunishmentFlow;
import net.prismarin.velocity.admin.PunishmentSettings;
import net.prismarin.velocity.admin.ReportCommands;
import net.prismarin.velocity.admin.ReportFlow;
import net.prismarin.velocity.admin.StaffCommands;
import net.prismarin.velocity.admin.VanishRegistry;
import net.prismarin.velocity.announcement.AnnouncementModule;
import net.prismarin.velocity.command.HubCommand;
import net.prismarin.velocity.command.SendAllCommand;
import net.prismarin.velocity.compat.BackendCommands;
import net.prismarin.velocity.compat.CompatibilitySettings;
import net.prismarin.velocity.compat.Competitors;
import net.prismarin.velocity.compat.ModuleConflicts;
import net.prismarin.velocity.compat.ProxyCommands;
import net.prismarin.velocity.compat.ProxyCompatibility;
import net.prismarin.velocity.config.ProxyConfigStore;
import net.prismarin.velocity.discord.DiscordCommand;
import net.prismarin.velocity.discord.DiscordModule;
import net.prismarin.velocity.discord.DiscordService;
import net.prismarin.velocity.joinme.JoinMeModule;
import net.prismarin.velocity.library.RuntimeLibraries;
import net.prismarin.velocity.listener.LobbyRedirectListener;
import net.prismarin.velocity.listener.PingListener;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import net.prismarin.velocity.locale.ProxyMessages;
import net.prismarin.velocity.maintenance.MaintenanceModule;
import net.prismarin.velocity.maintenance.MaintenanceStandIn;
import net.prismarin.velocity.motd.MaintenanceIcon;
import net.prismarin.velocity.motd.MotdBuilder;
import net.prismarin.velocity.platform.ProxyPlatform;
import net.prismarin.velocity.player.ProxyPlayers;
import net.prismarin.velocity.queue.QueueManager;
import net.prismarin.velocity.queue.QueueModule;
import net.prismarin.velocity.queue.QueuedTeleportSync;
import net.prismarin.velocity.server.LobbyBalancer;
import net.prismarin.velocity.server.LobbyRescue;
import net.prismarin.velocity.server.ProxyConnectorTransport;
import net.prismarin.velocity.server.ProxyServerDirectory;
import net.prismarin.velocity.server.ServerVisits;
import net.prismarin.velocity.social.SocialModule;
import net.prismarin.velocity.vote.VoteModule;
import net.prismarin.velocity.social.SocialSettings;
import org.bstats.velocity.Metrics;
import org.slf4j.Logger;

@Plugin(id = "prismarin-core", name = "PrismarinCore", version = BuildConstants.VERSION, authors = {"Leon Manuel Töpper"},
        dependencies = {
                @Dependency(id = "nuvotifier", optional = true),
                @Dependency(id = "libertybans", optional = true),
                @Dependency(id = "litebans", optional = true),
                @Dependency(id = "maintenance", optional = true),
                @Dependency(id = "ajqueue", optional = true),
                @Dependency(id = "minimotd-velocity", optional = true),
                @Dependency(id = "serverlistplus", optional = true),
                @Dependency(id = "votingplugin", optional = true),
                @Dependency(id = "huskchat", optional = true),
                @Dependency(id = "partyandfriends", optional = true)})
public final class PrismarinVelocityPlugin {

    private static final long FINISH_SECONDS = 5L;

    private final ProxyServer proxy;
    private final Logger logger;
    private final Path dataDirectory;

    private ExecutorService executor;
    private CoreServices services;
    private RuntimeLibraries libraries;
    private final Metrics.Factory metricsFactory;
    private PlatformSettings platformSettings = PlatformSettings.DEFAULT;
    private CompatibilitySettings compatibilitySettings = CompatibilitySettings.DEFAULT;
    private ProxyPlatform platform;
    private DiscordService discord;
    private CoreConfig coreConfig;
    private MaintenanceModule maintenance;

    @Inject
    public PrismarinVelocityPlugin(ProxyServer proxy, Logger logger, @DataDirectory Path dataDirectory,
                                   Metrics.Factory metricsFactory) {
        this.proxy = proxy;
        this.logger = logger;
        this.dataDirectory = dataDirectory;
        this.metricsFactory = metricsFactory;
    }

    @Subscribe
    public void onProxyInitialize(ProxyInitializeEvent event) {
        ModerationChannelGuard.register(this, proxy);
        try {
            start();
        } catch (Throwable e) {
            keepMaintenance(e);
            Optional<StartFailure> reason = StartFailure.in(e);
            if (reason.isEmpty()) {
                throw e;
            }
            logger.error("{} PRISMARIN stays off until this is corrected and the proxy restarts.",
                    reason.get().getMessage());
        }
    }

    private void keepMaintenance(Throwable cause) {
        try {
            if (maintenance == null) {
                MaintenanceStandIn.guard(this, proxy, coreConfig, services == null ? null : services.documents(),
                        dataDirectory, logger);
            } else {
                maintenance.startFailed();
            }
        } catch (Throwable e) {
            cause.addSuppressed(e);
        }
    }

    private void start() {
        executor = Executors.newVirtualThreadPerTaskExecutor();
        CoreConfig configured = loadCoreConfig();
        if (compatibilitySettings.upgrade().warns()) {
            logger.warn(String.join(System.lineSeparator(), compatibilitySettings.upgrade().notice()));
        }
        compatibilitySettings.warnings().forEach(warning -> logger.warn("config.yml: {}", warning));
        ModuleConflicts conflicts = ModuleConflicts.decide(configured, compatibilitySettings,
                proxy.getPluginManager()::isLoaded);
        coreConfig = conflicts.apply(configured);
        libraries = RuntimeLibraries.create(dataDirectory.resolve("libraries"),
                path -> proxy.getPluginManager().addToClasspath(this, path), logger);
        libraries.ensure(coreConfig.redisEnabled()
                ? List.of(coreConfig.storageMode().name(), RuntimeLibraries.REDIS)
                : List.of(coreConfig.storageMode().name()));
        services = CoreServices.start(coreConfig, dataDirectory, executor);
        PlayerLocaleRegistry playerLocales = new PlayerLocaleRegistry();
        proxy.getEventManager().register(this, playerLocales);
        ProxyMessages messages = new ProxyMessages(services.locale(), Locale.forLanguageTag(coreConfig.defaultLocale()),
                playerLocales);
        platform = new ProxyPlatform(this, proxy, logger, platformSettings, coreConfig, services.locale(), messages,
                services.events(), metricsFactory);
        platform.start(BuildConstants.VERSION);
        ProxyConfigStore configStore = new ProxyConfigStore(dataDirectory.resolve("proxy.yml"));
        VanishRegistry vanish = new VanishRegistry();
        ServerVisits visits = new ServerVisits(proxy::getPlayer);
        ModerationChannel moderationChannel = new ModerationChannel(vanish, playerLocales, visits);
        Competitors.installed(Competitors.TAB_LISTS, proxy.getPluginManager()::isLoaded).ifPresent(tablist -> {
            moderationChannel.tablistRival(tablist);
            logger.info("{} is installed, so the servers leave the tab list to it (compatibility.tablist: keep in the"
                    + " config.yml of a server keeps it there)", tablist);
        });
        proxy.getEventManager().register(this, visits);
        proxy.getEventManager().register(this, vanish);
        proxy.getEventManager().register(this, moderationChannel);
        BackendCommands backendCommands = new BackendCommands(moderationChannel, System::currentTimeMillis);
        proxy.getEventManager().register(this, backendCommands);
        ProxyCommands commands = new ProxyCommands(proxy.getCommandManager(), this,
                proxy.getPluginManager()::fromInstance, backendCommands, compatibilitySettings, logger);
        ProxyCompatibility compatibility = new ProxyCompatibility(conflicts, commands, backendCommands);
        ServerDirectory directory = new ProxyServerDirectory(proxy,
                YamlServerDirectory.orDefaults(dataDirectory.resolve("servers.yml")),
                configStore.config().lobbyServer());
        LobbyBalancer lobbies = new LobbyBalancer(proxy, directory, configStore,
                coreConfig.moduleEnabled(ProxyModules.LOBBY_BALANCING));
        maintenance = MaintenanceModule.create(proxy, coreConfig, services, directory, lobbies, configStore, messages,
                dataDirectory, executor, logger);
        maintenance.start(this, commands, platform.reloads());
        discord = DiscordModule.start(this, proxy, logger, services, directory, platform.reloads(), executor,
                dataDirectory);
        LobbyRescue rescue = new LobbyRescue(lobbies::pick, messages, maintenance::noLobby);

        if (coreConfig.moduleEnabled(ProxyModules.MOTD)) {
            MaintenanceIcon icon = new MaintenanceIcon(dataDirectory, logger);
            platform.reloads().register("maintenance icon", icon::reload);
            proxy.getEventManager().register(this, new PingListener(configStore, new MotdBuilder(services.formatter()),
                    maintenance::motd, icon::icon));
        }
        if (coreConfig.moduleEnabled(ProxyModules.LOBBY_FALLBACK)) {
            proxy.getEventManager().register(this, new LobbyRedirectListener(lobbies::pickAfter, messages,
                    maintenance.access()::mayJoin, maintenance::noLobby));
        }

        if (coreConfig.moduleEnabled(ProxyModules.HUB_COMMAND)) {
            commands.register(List.of("hub", "lobby"), new HubCommand(lobbies, messages, rescue, logger,
                    maintenance::noHub));
        }
        if (coreConfig.moduleEnabled(ProxyModules.SENDALL_COMMAND)) {
            commands.register(List.of("sendall"), new SendAllCommand(proxy, messages));
        }

        NetworkStatusService networkStatus = new NetworkStatusService(directory, services.messageBus(), executor);
        lobbies.start(this, networkStatus);
        QueueManager queue = QueueModule.create(this, proxy, logger, coreConfig, directory, networkStatus, messages,
                services.events(), dataDirectory);
        NetworkConnector connector = new QueueingConnector(new SelectingConnector(directory, networkStatus,
                new ProxyConnectorTransport(proxy, rescue, logger),
                server -> maintenance.access().closed(server.name()),
                (player, server) -> maintenance.gate().mayJoin(player, server.name())), directory, QueueApi::service,
                maintenance.gate()::turnedAway);
        PrismarinProvider.register(services.prismarin(directory, networkStatus, new SimpleGameStateService(),
                connector));
        if (coreConfig.systemEnabled(PrismarinSystems.LEVELS)) {
            LevelApi.register(new ProfileLevelService(services.profiles()));
        }
        AdminContext admin = new AdminContext(proxy, services, messages, vanish, moderationChannel, connector,
                directory, networkStatus, AdminSettings.load(dataDirectory.resolve("admin.yml")), commands);
        registerAdmin(coreConfig, admin, commands, compatibility);
        ProxyRemote.register(admin, maintenance.service(), maintenance.gate(), logger);
        PlayerService players = ProxyPlayers.register(this, admin, executor);
        SocialSettings social = SocialModule.register(this, logger, coreConfig, admin, commands, executor,
                dataDirectory, rescue, maintenance.gate());
        if (coreConfig.moduleEnabled(ProxyModules.VOTES)) {
            VoteModule.register(this, logger, admin, commands, executor, dataDirectory);
        }
        if (coreConfig.moduleEnabled(ProxyModules.ANNOUNCEMENTS)) {
            AnnouncementModule.register(this, logger, admin, commands, platform.reloads(), executor, dataDirectory);
        }
        if (queue != null) {
            maintenance.moveWith(queue::expectMove);
            queue.rescueWith(rescue);
            QueueModule.start(queue, this, proxy, logger, messages,
                    maintenance.gate(), social, platform.reloads(), commands);
            if (QueuedTeleportSync.wanted(coreConfig.storageMode())) {
                new QueuedTeleportSync(services.documents(), executor, logger, Clock.systemUTC())
                        .attach(services.events(), queue);
            }
        }
        if (coreConfig.moduleEnabled(ProxyModules.JOINME)) {
            JoinMeModule.register(this, logger, admin, players, executor, dataDirectory, maintenance.gate());
        }
        maintenance.ready();
        logger.info("PRISMARIN proxy core enabled as '{}' with {}, systems {} and modules {}",
                coreConfig.serverId(), services.messageBus().getClass().getSimpleName(),
                services.enabledSystems().stream().sorted().toList(),
                ProxyModules.ALL.stream().filter(coreConfig::moduleEnabled).toList());
        logger.info(String.join(System.lineSeparator(), compatibility.summary()));
        proxy.getScheduler().buildTask(this, () -> ProxyCompatibility.silentPunishments(conflicts,
                proxy.getCommandManager()::hasCommand).ifPresent(logger::warn)).delay(30, TimeUnit.SECONDS).schedule();
    }

    private void registerAdmin(CoreConfig config, AdminContext context, ProxyCommands commands,
                               ProxyCompatibility compatibility) {
        Map<String, Map.Entry<List<String>, SimpleCommand>> available = new LinkedHashMap<>();
        available.put(ProxyModules.STAFF_CHAT, Map.entry(List.of("sc", "staffchat"), StaffCommands.staffChat(context)));
        available.put(ProxyModules.STAFF_LIST, Map.entry(context.settings().staffListCommands(),
                StaffCommands.team(context)));
        available.put(ProxyModules.FIND, Map.entry(List.of("find"), StaffCommands.find(context)));
        available.put(ProxyModules.SEND, Map.entry(List.of("send"), StaffCommands.send(context)));
        available.put(ProxyModules.GOTO, Map.entry(List.of("goto"), StaffCommands.goTo(context)));
        available.put(ProxyModules.ALERT, Map.entry(List.of("alert", "broadcast"), InfoCommands.alert(context)));
        available.put(ProxyModules.PLAYER_INFO, Map.entry(List.of("pinfo", "playerinfo"), InfoCommands.playerInfo(context)));
        available.put(ProxyModules.AUDIT, Map.entry(List.of("audit"), InfoCommands.audit(context)));
        available.put(ProxyModules.NETEXEC, Map.entry(List.of("netexec"), InfoCommands.netExec(context)));
        available.forEach((module, entry) -> {
            if (config.moduleEnabled(module)) {
                commands.register(entry.getKey(), entry.getValue());
            }
        });
        ReportFlow reports = null;
        if (config.moduleEnabled(ProxyModules.REPORTS)) {
            ChatHistory chatHistory = null;
            if (context.settings().chatEvidence().enabled()) {
                chatHistory = new ChatHistory(Clock.systemUTC(), context.settings().chatEvidence().windowMillis());
                proxy.getEventManager().register(this, chatHistory);
            }
            ReportFlow reportFlow = new ReportFlow(context, chatHistory, discord);
            reports = reportFlow;
            proxy.getEventManager().register(this, reportFlow);
            ModerationApi.registerReports(new ProxyReportApi(context, reportFlow));
            proxy.getScheduler().buildTask(this, reportFlow::releaseIdle).repeat(1, TimeUnit.MINUTES).schedule();
            commands.register(List.of("report"), ReportCommands.report(context, reportFlow));
            commands.register(List.of("reports"), ReportCommands.reports(context, reportFlow));
        }
        AddressKeys addresses = new AddressKeys(context.services().documents());
        PunishmentFlow punishmentFlow = null;
        if (config.moduleEnabled(ProxyModules.PUNISHMENTS)) {
            PunishmentFlow punishments = new PunishmentFlow(context,
                    PunishmentSettings.load(dataDirectory.resolve(PunishmentSettings.FILE_NAME)), addresses, executor);
            punishmentFlow = punishments;
            ModerationApi.registerTemplates(new ProxyPunishmentTemplates(punishments));
            proxy.getEventManager().register(this, new ModerationListener(context, punishments));
            if (Competitors.installed(Competitors.CHAT, proxy.getPluginManager()::isLoaded).isPresent()) {
                proxy.getEventManager().register(this, new MutedChat(punishments,
                        label -> proxy.getCommandManager().hasCommand(label) && !commands.ours(label),
                        MutedChat.huskChatReadsPackets(dataDirectory.getParent()),
                        proxy.getPluginManager().isLoaded("carbonchat")));
            }
            PunishmentCommands.all(context, punishments)
                    .forEach((names, command) -> commands.register(ProxyModules.PUNISHMENTS, names, command));
        } else {
            proxy.getEventManager().register(this, new Object() {
                @Subscribe
                public void onPostLogin(PostLoginEvent event) {
                    context.services().rememberName(event.getPlayer().getUniqueId(), event.getPlayer().getUsername());
                }
            });
        }
        registerModeration(config, context, commands, addresses, punishmentFlow, reports);
        OperatorRegistry operators = null;
        if (context.settings().trustBackendOperators()) {
            operators = new OperatorRegistry();
            proxy.getEventManager().register(this, operators);
            context.channel().trustOperators(operators);
            logger.info("Backend operators get all prismarin.* permissions on the proxy");
        }
        commands.register(List.of("prismarinproxy", "pproxy"), new ProxyInfoCommand(context, dataDirectory,
                proxy.getPluginManager().fromInstance(this).flatMap(container -> container.getDescription().getVersion())
                        .orElse("?"), operators, libraries::ensure, platform, compatibility,
                new DiscordCommand(discord, context.messages())));
        if (config.moduleEnabled(ProxyModules.NETWORK_ALERTS)) {
            proxy.getScheduler().buildTask(this, new AlertMonitor(context, discord))
                    .delay(30, TimeUnit.SECONDS)
                    .repeat(context.settings().alertIntervalSeconds(), TimeUnit.SECONDS)
                    .schedule();
        }
    }

    private void registerModeration(CoreConfig config, AdminContext context, ProxyCommands commands,
                                    AddressKeys addresses, PunishmentFlow punishments, ReportFlow reports) {
        if (config.moduleEnabled(ProxyModules.CHAT_FILTER)) {
            ChatViolations violations = new ChatViolations(context, punishments, reports, Clock.systemUTC());
            ProxyChatFilter chatFilter = new ProxyChatFilter(context,
                    ChatFilterSettings.load(dataDirectory.resolve(ChatFilterSettings.FILE_NAME), true), violations,
                    Clock.systemUTC());
            proxy.getEventManager().register(this, chatFilter);
            ModerationApi.registerChatFilter(chatFilter);
        }
        if (config.moduleEnabled(ProxyModules.ALTS)) {
            AltSettings settings = AltSettings.load(dataDirectory.resolve(AltSettings.FILE_NAME));
            DocumentAltService alts = new DocumentAltService(new AltStore(context.services().documents(),
                    Clock.systemUTC(), settings.maxAddresses(), settings.sharedLimit(), settings.retentionMillis()),
                    context.services().punishments(), executor);
            AltTracker tracker = new AltTracker(context, settings, alts, addresses, punishments, executor);
            proxy.getEventManager().register(this, tracker);
            ModerationApi.registerAlts(alts);
            commands.register(ProxyModules.ALTS, List.of("alts"), AltCommands.alts(context, alts));
            proxy.getScheduler().buildTask(this, tracker::prune).delay(1, TimeUnit.MINUTES)
                    .repeat(1, TimeUnit.DAYS).schedule();
        }
    }

    @Subscribe
    public void onProxyShutdown(ProxyShutdownEvent event) {
        if (maintenance != null) {
            maintenance.stop();
            maintenance = null;
        }
        if (platform != null) {
            platform.stop();
            platform = null;
        }
        PrismarinProvider.unregister();
        ModerationApi.unregister();
        RewardApi.unregister();
        JoinMeApi.unregister();
        SkinFaceApi.unregister();
        LevelApi.unregister();
        QueueApi.unregister();
        AnnouncementApi.unregister();
        ProxyRemote.unregister();
        if (discord != null) {
            discord.close();
            discord = null;
        }
        if (executor != null) {
            finish(executor);
            executor = null;
        }
        if (services != null) {
            services.close();
            services = null;
        }
    }

    // The players were disconnected just before, their last presence and audit entries are still being written.
    private void finish(ExecutorService running) {
        running.shutdown();
        try {
            if (!running.awaitTermination(FINISH_SECONDS, TimeUnit.SECONDS)) {
                logger.warn("Some work was not finished {} s after the stop, its last changes may be missing",
                        FINISH_SECONDS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private CoreConfig loadCoreConfig() {
        Path file = ConfigLoader.choose(dataDirectory.resolve("config.yml"));
        seedResource(file, "config.yml");
        CoreConfig config = ConfigLoader.load(file, ProxyModules.ALL);
        platformSettings = PlatformSettings.load(file);
        compatibilitySettings = CompatibilitySettings.load(file, ProxyModules.ALL, proxy.getPluginManager()::isLoaded,
                config::moduleEnabled);
        ConfigComments.apply(file, Map.of("modules.votes", List.of(
                "Vote rewards through NuVotifier and /vote, see votes.yml. Backends hand the rewards out."),
                "modules.announcements", List.of(
                        "Timed announcements in the language of every player and /announcements, see",
                        "announcements.yml. The bundled announcements start switched off."),
                CompatibilitySettings.SECTION, List.of(
                        "When another proxy plugin already does the same job, PRISMARIN steps back.",
                        "Per module: auto steps the whole module back while one of its competitors is installed,",
                        "keep never steps back, off switches the module off. auto-detect: false treats auto as keep.",
                        "auto also leaves the commands of friends, party, private-messages, clans and votes on a",
                        "server to a backend plugin that has the same command there.",
                        "Commands another plugin registered first are always left to it, see the startup log",
                        "and /prismarinproxy compat.")));
        return config;
    }

    private void seedResource(Path file, String resourceName) {
        try {
            Files.createDirectories(dataDirectory);
            if (Files.exists(file)) {
                return;
            }
            try (InputStream resource = getClass().getClassLoader().getResourceAsStream(resourceName)) {
                if (resource != null) {
                    Files.copy(resource, file);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

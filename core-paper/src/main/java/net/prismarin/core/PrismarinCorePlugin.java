// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core;

import com.google.inject.Guice;
import com.google.inject.Injector;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import net.prismarin.api.Prismarin;
import net.prismarin.api.PrismarinProvider;
import net.prismarin.api.PrismarinSystems;
import net.prismarin.api.economy.Currency;
import net.prismarin.api.admin.PlatformApi;
import net.prismarin.api.cosmetics.CosmeticApi;
import net.prismarin.api.cosmetics.CosmeticService;
import net.prismarin.api.economy.EconomyService;
import net.prismarin.api.joinme.JoinMeApi;
import net.prismarin.api.joinme.JoinMeService;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.nick.NickService;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.api.social.SocialApi;
import net.prismarin.api.spawn.SpawnService;
import net.prismarin.core.admin.PrismarinCommand;
import net.prismarin.core.bridge.PlaceholderBridge;
import net.prismarin.core.bridge.VaultBridge;
import net.prismarin.core.chat.AsyncChatListener;
import net.prismarin.core.chat.ChatDecorations;
import net.prismarin.core.chatfilter.PaperChatFilter;
import net.prismarin.core.command.BalanceCommand;
import net.prismarin.core.command.EconomyCommand;
import net.prismarin.core.command.LevelCommand;
import net.prismarin.core.config.CoreConfigComments;
import net.prismarin.core.config.RankDisplaySettings;
import net.prismarin.core.compat.CommandLabels;
import net.prismarin.core.compat.Compatibility;
import net.prismarin.core.compat.CompatibilityListener;
import net.prismarin.core.compat.CompatibilitySettings;
import net.prismarin.core.compat.CompatibilityUpgrade;
import net.prismarin.core.cosmetics.CosmeticsCommand;
import net.prismarin.core.cosmetics.PaperCosmetics;
import net.prismarin.core.platform.PlatformFeatures;
import net.prismarin.core.essentials.EssentialsCommands;
import net.prismarin.core.gui.ChatPrompt;
import net.prismarin.core.gui.MenuService;
import net.prismarin.core.home.HomeCommand;
import net.prismarin.core.home.HomeSettings;
import net.prismarin.core.home.PaperHomes;
import net.prismarin.core.importer.EssentialsImport;
import net.prismarin.core.warp.PaperWarps;
import net.prismarin.core.warp.WarpCommand;
import net.prismarin.core.warp.WarpSettings;
import net.prismarin.core.joinme.JoinMeCommand;
import net.prismarin.core.joinme.PaperJoinMe;
import net.prismarin.core.maintenance.MaintenanceClient;
import net.prismarin.core.maintenance.MaintenanceLabels;
import net.prismarin.core.mention.MentionCommand;
import net.prismarin.core.mention.PaperMentions;
import net.prismarin.core.moderation.ModerationChannel;
import net.prismarin.core.moderation.MuteListener;
import net.prismarin.core.moderation.NetExecListener;
import net.prismarin.core.moderation.OperatorReporter;
import net.prismarin.core.permission.PermissionSnapshots;
import net.prismarin.core.network.ArrivalTracker;
import net.prismarin.core.network.GameStateMotdListener;
import net.prismarin.core.network.HeartbeatTask;
import net.prismarin.core.network.NetworkCommand;
import net.prismarin.core.network.NetworkMenu;
import net.prismarin.core.network.PlayCommand;
import net.prismarin.core.network.QueueBypassListener;
import net.prismarin.core.nick.NickCommand;
import net.prismarin.core.nick.NickListener;
import net.prismarin.core.nick.NickManager;
import net.prismarin.core.nick.RealnameCommand;
import net.prismarin.core.nick.UnnickCommand;
import net.prismarin.core.player.PaperPlayers;
import net.prismarin.core.playtime.PaperPlaytime;
import net.prismarin.core.playtime.PlaytimeCommand;
import net.prismarin.core.profile.ConnectionListener;
import net.prismarin.core.rank.MissingLuckPermsCommand;
import net.prismarin.core.rank.RankCommand;
import net.prismarin.core.remote.BackendApis;
import net.prismarin.core.remote.CommandOwnerReporter;
import net.prismarin.core.reward.DailyCommand;
import net.prismarin.core.reward.PaperDailyRewards;
import net.prismarin.core.reward.VoteRewards;
import net.prismarin.core.scoreboard.SidebarManager;
import net.prismarin.core.settings.CoreSettings;
import net.prismarin.core.settings.PaperPlayerSettings;
import net.prismarin.core.settings.SettingsCommand;
import net.prismarin.core.social.BackendSocial;
import net.prismarin.core.social.ClanMirror;
import net.prismarin.core.social.ClanTags;
import net.prismarin.core.social.SocialClient;
import net.prismarin.core.spawn.PaperSpawns;
import net.prismarin.core.spawn.SpawnCommand;
import net.prismarin.core.spawn.SpawnSettings;
import net.prismarin.core.tablist.ProxyTablist;
import net.prismarin.core.tablist.TablistManager;
import net.prismarin.core.task.PeriodicSaveTask;
import net.prismarin.core.travel.TravelArrivals;
import net.prismarin.core.travel.TravelService;
import net.prismarin.core.travel.Warmups;
import net.prismarin.core.staff.StaffModeCommand;
import net.prismarin.core.staff.StaffModeService;
import net.prismarin.core.stats.PaperStats;
import net.prismarin.core.stats.StatsCommand;
import net.prismarin.core.vanish.InventoryInspector;
import net.prismarin.core.vanish.VanishCommand;
import net.prismarin.core.vanish.VanishListener;
import net.prismarin.shared.config.ConfigLoader;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.platform.CoreServices;
import net.prismarin.shared.platform.StartFailure;
import net.prismarin.shared.status.NetworkStatusService;
import org.bukkit.command.Command;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

public final class PrismarinCorePlugin extends JavaPlugin {

    private static final long PERMISSION_INTERVAL_TICKS = 100L;
    private static final long SAVE_INTERVAL_TICKS = 20L * 60L * 5L;
    private static final long SHUTDOWN_SAVE_TIMEOUT_SECONDS = 15L;
    private static final long HEARTBEAT_INTERVAL_TICKS = 100L;
    private static final long STATUS_INTERVAL_TICKS = 200L;

    private Path configFile;
    private Injector injector;
    private EssentialsImport essentialsImport;
    private SidebarManager sidebarManager;
    private TablistManager tablistManager;
    private BukkitTask saveTask;
    private BukkitTask heartbeatTask;
    private BukkitTask statusTask;
    private PlaceholderBridge placeholderBridge;
    private VanishListener vanishListener;
    private final List<Command> balanceCommands = new ArrayList<>();
    private NickManager nickManager;
    private PaperMentions mentions;
    private PaperStats stats;
    private PaperPlaytime playtime;
    private PaperDailyRewards dailyRewards;
    private VoteRewards voteRewards;
    private PaperJoinMe joinMe;
    private PaperCosmetics cosmetics;
    private PaperHomes homes;
    private PaperWarps warps;
    private WarpCommand warpCommand;
    private PaperSpawns spawn;
    private TravelService travel;

    @Override
    public void onLoad() {
        try {
            configFile = ConfigLoader.choose(getDataFolder().toPath().resolve("config.yml"));
        } catch (StartFailure e) {
            staysOff(e);
            return;
        }
        CoreConfig config = ConfigLoader.load(configFile, CoreModules.ALL);
        CompatibilitySettings compatibility = CompatibilitySettings.load(configFile, this::installed);
        CompatibilityUpgrade upgrade = compatibility.upgrade();
        if (upgrade.warns()) {
            getLogger().warning(String.join(System.lineSeparator(), upgrade.notice()));
        } else if (upgrade.found()) {
            getLogger().info(String.join(System.lineSeparator(), upgrade.notice()));
        }
        compatibility.warnings().forEach(warning -> getLogger().warning("config.yml: " + warning));
        if (ModuleState.compute(config, compatibility, name -> false).enabled(CoreModules.VAULT)
                && VaultBridge.available(this)) {
            boolean modern = VaultBridge.register(this,
                    Compatibility.vaultPriority(compatibility.mode(CoreModules.VAULT)));
            getLogger().info(modern
                    ? "Registered as Vault economy provider for the legacy and the VaultUnlocked API"
                    : "Registered as Vault economy provider");
        }
    }

    public Path configFile() {
        return configFile;
    }

    @Override
    public void onEnable() {
        if (configFile == null) {
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        try {
            start();
        } catch (RuntimeException e) {
            staysOff(StartFailure.in(e).orElseThrow(() -> e));
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    private void staysOff(StartFailure reason) {
        getLogger().severe(reason.getMessage()
                + " PRISMARIN stays off until this is corrected and the server restarts.");
    }

    private void start() {
        Injector created = Guice.createInjector(new CoreModule(this));
        CoreConfig config = created.getInstance(CoreConfig.class);
        CoreServices services;
        try {
            services = created.getInstance(CoreServices.class);
        } catch (RuntimeException e) {
            shutdownExecutor(created.getInstance(ExecutorService.class));
            throw e;
        }
        injector = created;
        ModuleState modules = injector.getInstance(ModuleState.class);
        Prismarin prismarin = injector.getInstance(Prismarin.class);

        PluginManager pluginManager = getServer().getPluginManager();
        if (modules.enabled(CoreModules.CHAT)) {
            pluginManager.registerEvents(injector.getInstance(AsyncChatListener.class), this);
        }
        ConnectionListener connections = injector.getInstance(ConnectionListener.class);
        pluginManager.registerEvents(connections, this);
        connections.resume();
        pluginManager.registerEvents(injector.getInstance(CompatibilityListener.class), this);
        pluginManager.registerEvents(injector.getInstance(MenuService.class), this);
        pluginManager.registerEvents(injector.getInstance(ChatPrompt.class), this);

        if (modules.enabled(CoreModules.ECONOMY_COMMANDS)) {
            registerCommand("economy", injector.getInstance(EconomyCommand.class));
            registerBalanceCommands(prismarin);
        } else {
            removeCommand("economy");
        }

        getServer().getMessenger().registerOutgoingPluginChannel(this, NetworkMenu.CHANNEL);
        if (modules.enabled(CoreModules.NETWORK_MENU)) {
            registerCommand("network", injector.getInstance(NetworkCommand.class));
        } else {
            removeCommand("network");
        }
        getServer().getMessenger().registerOutgoingPluginChannel(this, ModerationChannel.ID);
        getServer().getMessenger().registerIncomingPluginChannel(this, ModerationChannel.ID,
                injector.getInstance(ModerationChannel.class));
        pluginManager.registerEvents(injector.getInstance(OperatorReporter.class), this);
        pluginManager.registerEvents(injector.getInstance(ArrivalTracker.class), this);
        injector.getInstance(CommandOwnerReporter.class).start();
        pluginManager.registerEvents(injector.getInstance(SocialClient.class), this);
        essentialsImport = injector.getInstance(EssentialsImport.class);
        registerCommand("prismarin", injector.getInstance(PrismarinCommand.class));
        if (modules.enabled(CoreModules.MUTE_ENFORCEMENT)) {
            pluginManager.registerEvents(injector.getInstance(MuteListener.class), this);
        }
        if (modules.enabled(CoreModules.CHAT_FILTER)) {
            pluginManager.registerEvents(injector.getInstance(PaperChatFilter.class), this);
        }
        if (modules.enabled(CoreModules.MENTIONS)) {
            mentions = injector.getInstance(PaperMentions.class);
            mentions.start();
            pluginManager.registerEvents(mentions, this);
            registerCommand("mentions", injector.getInstance(MentionCommand.class));
        } else {
            removeCommand("mentions");
        }
        if (modules.enabled(CoreModules.VANISH)) {
            vanishListener = injector.getInstance(VanishListener.class);
            pluginManager.registerEvents(vanishListener, this);
            pluginManager.registerEvents(injector.getInstance(InventoryInspector.class), this);
            vanishListener.start();
            registerCommand("vanish", injector.getInstance(VanishCommand.class));
        } else {
            removeCommand("vanish");
        }
        if (modules.enabled(CoreModules.NICK)) {
            nickManager = injector.getInstance(NickManager.class);
            pluginManager.registerEvents(injector.getInstance(NickListener.class), this);
            nickManager.start();
            if (pluginManager.getPlugin("TAB") != null) {
                getLogger().info("TAB is installed. Set its sorting-types to PLACEHOLDER_HIGH_TO_LOW:%prismarin_rank_weight% "
                        + "so nicked players sort by their fake rank instead of their real LuckPerms group.");
            }
            registerCommand("nick", injector.getInstance(NickCommand.class));
            registerCommand("unnick", injector.getInstance(UnnickCommand.class));
            registerCommand("realname", injector.getInstance(RealnameCommand.class));
        } else {
            removeCommand("nick");
            removeCommand("unnick");
            removeCommand("realname");
        }
        if (modules.enabled(CoreModules.NETEXEC) && config.redisEnabled()) {
            injector.getInstance(NetExecListener.class).subscribe(services.messageBus());
        }
        if (modules.enabled(CoreModules.QUEUE)) {
            pluginManager.registerEvents(injector.getInstance(QueueBypassListener.class), this);
        }
        if (modules.enabled(CoreModules.PLAY_COMMAND)) {
            registerCommand("play", injector.getInstance(PlayCommand.class));
        } else {
            removeCommand("play");
        }
        if (modules.enabled(CoreModules.STAFF_MODE)) {
            pluginManager.registerEvents(injector.getInstance(StaffModeService.class), this);
            registerCommand("mod", injector.getInstance(StaffModeCommand.class));
        } else {
            removeCommand("mod");
        }
        if (modules.enabled(CoreModules.LEVEL_COMMANDS) && config.systemEnabled(PrismarinSystems.LEVELS)) {
            registerCommand("level", injector.getInstance(LevelCommand.class));
        } else {
            removeCommand("level");
        }
        if (modules.enabled(CoreModules.RANK_COMMANDS)) {
            registerCommand("rank", pluginManager.getPlugin("LuckPerms") != null
                    ? new RankCommand(this, injector.getInstance(LocaleService.class),
                            injector.getInstance(ProfileService.class), config)
                    : new MissingLuckPermsCommand(injector.getInstance(LocaleService.class),
                            injector.getInstance(ProfileService.class), config));
        } else {
            removeCommand("rank");
        }
        injector.getInstance(EssentialsCommands.class).install(modules.enabled(CoreModules.ESSENTIALS));
        if (modules.enabled(CoreModules.STATS)) {
            stats = injector.getInstance(PaperStats.class);
            stats.start();
            registerCommand("stats", injector.getInstance(StatsCommand.class));
        } else {
            removeCommand("stats");
        }
        if (modules.enabled(CoreModules.PLAYTIME)) {
            playtime = injector.getInstance(PaperPlaytime.class);
            playtime.start();
            registerCommand("playtime", injector.getInstance(PlaytimeCommand.class));
        } else {
            removeCommand("playtime");
        }
        PaperPlayerSettings settings = injector.getInstance(PaperPlayerSettings.class);
        settings.start();
        if (modules.enabled(CoreModules.SETTINGS)) {
            registerCommand("settings", injector.getInstance(SettingsCommand.class));
        } else {
            removeCommand("settings");
        }
        if (modules.enabled(CoreModules.DAILY_REWARDS)) {
            dailyRewards = injector.getInstance(PaperDailyRewards.class);
            dailyRewards.start();
            registerCommand("daily", injector.getInstance(DailyCommand.class));
        } else {
            removeCommand("daily");
        }
        if (modules.travelEnabled()) {
            travel = injector.getInstance(TravelService.class);
            travel.start();
            pluginManager.registerEvents(injector.getInstance(Warmups.class), this);
            pluginManager.registerEvents(injector.getInstance(TravelArrivals.class), this);
        }
        if (modules.enabled(CoreModules.HOMES)) {
            homes = injector.getInstance(PaperHomes.class);
            homes.start();
            pluginManager.registerEvents(homes, this);
            HomeCommand homeCommand = injector.getInstance(HomeCommand.class);
            for (String name : HomeSettings.COMMANDS) {
                if (homes.settings().command(name)) {
                    registerCommand(name, homeCommand);
                } else {
                    removeCommand(name);
                }
            }
        } else {
            HomeSettings.COMMANDS.forEach(this::removeCommand);
        }
        if (modules.enabled(CoreModules.WARPS)) {
            warps = injector.getInstance(PaperWarps.class);
            warps.start();
            warpCommand = injector.getInstance(WarpCommand.class);
            pluginManager.registerEvents(warpCommand, this);
            for (String name : WarpSettings.COMMANDS) {
                if (warps.settings().command(name)) {
                    registerCommand(name, warpCommand);
                } else {
                    removeCommand(name);
                }
            }
        } else {
            WarpSettings.COMMANDS.forEach(this::removeCommand);
        }
        if (modules.enabled(CoreModules.SPAWN)) {
            spawn = injector.getInstance(PaperSpawns.class);
            spawn.start();
            pluginManager.registerEvents(spawn, this);
            SpawnCommand spawnCommand = injector.getInstance(SpawnCommand.class);
            for (String name : SpawnSettings.COMMANDS) {
                if (spawn.settings().command(name)) {
                    registerCommand(name, spawnCommand);
                } else {
                    removeCommand(name);
                }
            }
            PluginCommand setSpawn = getCommand("setspawn");
            if (setSpawn != null) {
                setSpawn.setPermission(pluginManager.getPlugin("PrismarinLobby") == null ? SpawnService.PERMISSION_SET
                        : SpawnService.PERMISSION_SET + ";" + SpawnCommand.LOBBY_PERMISSION);
            }
        } else {
            SpawnSettings.COMMANDS.forEach(this::removeCommand);
        }
        if (config.systemEnabled(PrismarinSystems.NETWORK_STATUS)) {
            pluginManager.registerEvents(injector.getInstance(GameStateMotdListener.class), this);
            NetworkStatusService status = injector.getInstance(NetworkStatusService.class);
            heartbeatTask = getServer().getScheduler()
                    .runTaskTimer(this, injector.getInstance(HeartbeatTask.class), 20L, HEARTBEAT_INTERVAL_TICKS);
            statusTask = getServer().getScheduler()
                    .runTaskTimerAsynchronously(this, () -> status.refresh(), 40L, STATUS_INTERVAL_TICKS);
        }

        if (modules.enabled(CoreModules.SIDEBAR)) {
            sidebarManager = injector.getInstance(SidebarManager.class);
            sidebarManager.start();
        }
        if (modules.enabled(CoreModules.TABLIST)) {
            tablistManager = injector.getInstance(TablistManager.class);
            ProxyTablist proxyTablist = injector.getInstance(ProxyTablist.class);
            injector.getInstance(ModerationChannel.class).handleTablist(proxyTablist::proxySays);
            pluginManager.registerEvents(proxyTablist, this);
            proxyTablist.start();
        }
        injector.getInstance(ModerationChannel.class).askAgain();
        PermissionSnapshots permissions = injector.getInstance(PermissionSnapshots.class);
        getServer().getScheduler().runTaskTimer(this, () -> getServer().getOnlinePlayers().forEach(permissions::refresh),
                PERMISSION_INTERVAL_TICKS, PERMISSION_INTERVAL_TICKS);
        saveTask = getServer().getScheduler()
                .runTaskTimer(this, injector.getInstance(PeriodicSaveTask.class), SAVE_INTERVAL_TICKS, SAVE_INTERVAL_TICKS);

        CoreApi.register(injector);
        PrismarinProvider.register(prismarin);
        injector.getInstance(PaperApis.class).register();
        getServer().getServicesManager().register(Prismarin.class, prismarin, this, ServicePriority.Normal);
        if (nickManager != null) {
            getServer().getServicesManager().register(NickService.class, nickManager, this, ServicePriority.Normal);
        }
        injector.getInstance(CoreSettings.class).register();
        injector.getInstance(BackendSocial.class).register();
        registerClanTags();
        injector.getInstance(BackendApis.class).register(nickManager);
        injector.getInstance(MaintenanceClient.class).start();
        if (modules.enabled(CoreModules.VOTE_REWARDS)) {
            voteRewards = injector.getInstance(VoteRewards.class);
            voteRewards.start();
        }
        if (modules.enabled(CoreModules.JOINME)) {
            joinMe = injector.getInstance(PaperJoinMe.class);
            joinMe.start();
            JoinMeApi.register(joinMe);
            getServer().getServicesManager().register(JoinMeService.class, joinMe, this, ServicePriority.Normal);
            registerCommand("joinme", injector.getInstance(JoinMeCommand.class));
        } else {
            removeCommand("joinme");
        }
        if (modules.enabled(CoreModules.COSMETICS)) {
            cosmetics = injector.getInstance(PaperCosmetics.class);
            cosmetics.start();
            CosmeticApi.register(cosmetics);
            getServer().getServicesManager().register(CosmeticService.class, cosmetics, this, ServicePriority.Normal);
            registerCommand("cosmetics", injector.getInstance(CosmeticsCommand.class));
        } else {
            removeCommand("cosmetics");
        }
        injector.getInstance(PaperPlayers.class).enable();
        if (modules.enabled(CoreModules.PLACEHOLDER_API) && pluginManager.getPlugin("PlaceholderAPI") != null) {
            placeholderBridge = PlaceholderBridge.enable(prismarin, nickManager, services.formatter(),
                    injector.getInstance(MaintenanceLabels.class), getPluginMeta().getVersion());
            getLogger().info("Registered PlaceholderAPI expansion %prismarin_...%");
        }
        injector.getInstance(RankDisplaySettings.class);
        injector.getInstance(PlatformFeatures.class).start();
        if (mentions != null) {
            PlatformApi.reloads().ifPresent(reloads -> reloads.register("mentions", mentions::reload));
        }
        if (joinMe != null) {
            PlatformApi.reloads().ifPresent(reloads -> reloads.register("joinme", joinMe::reload));
        }
        if (cosmetics != null) {
            PlatformApi.reloads().ifPresent(reloads -> reloads.register("cosmetics", cosmetics::reload));
        }
        if (playtime != null) {
            PlatformApi.reloads().ifPresent(reloads -> reloads.register("playtime", playtime::reload));
        }
        if (homes != null) {
            PlatformApi.reloads().ifPresent(reloads -> reloads.register("homes", homes::reload));
        }
        if (warps != null) {
            PlatformApi.reloads().ifPresent(reloads -> reloads.register("warps", warps::reload));
        }
        if (spawn != null) {
            PlatformApi.reloads().ifPresent(reloads -> reloads.register("spawn", spawn::reload));
        }
        PlatformApi.reloads().ifPresent(reloads -> reloads.register("settings", settings::reload));
        CoreConfigComments.apply(configFile);
        getLogger().info("Enabled as '" + config.serverId() + "' with systems " + prismarin.enabledSystems().stream()
                .sorted().toList() + " and modules " + modules.enabledModules());
        modules.disabledReasons().forEach((module, reason) -> {
            if (config.moduleEnabled(module)) {
                getLogger().info("Module " + module + " is off because " + reason);
            }
        });
    }

    @Override
    public void onDisable() {
        if (essentialsImport != null) {
            essentialsImport.stop();
            essentialsImport = null;
        }
        for (Command command : balanceCommands) {
            CommandLabels.unregister(getServer().getCommandMap(), command);
        }
        balanceCommands.clear();
        if (placeholderBridge != null) {
            placeholderBridge.disable();
            placeholderBridge = null;
        }
        if (cosmetics != null) {
            CosmeticApi.unregister();
            cosmetics.stop();
            cosmetics = null;
        }
        getServer().getServicesManager().unregisterAll(this);
        if (injector != null) {
            injector.getInstance(CoreSettings.class).unregister();
        }
        SocialApi.unregister();
        PaperApis.unregister();
        if (injector != null) {
            injector.getInstance(PlatformFeatures.class).stop();
        }
        if (injector != null) {
            injector.getInstance(PaperPlayers.class).disable();
            injector.getInstance(BackendApis.class).unregister();
            injector.getInstance(MaintenanceClient.class).stop();
        }
        PrismarinProvider.unregister();
        CoreApi.unregister();
        for (BukkitTask task : new BukkitTask[]{heartbeatTask, statusTask}) {
            if (task != null) {
                task.cancel();
            }
        }
        heartbeatTask = null;
        statusTask = null;
        if (vanishListener != null) {
            vanishListener.stop();
            vanishListener = null;
        }
        if (nickManager != null) {
            nickManager.stop();
            nickManager = null;
        }
        if (mentions != null) {
            mentions.stop();
            mentions = null;
        }
        if (voteRewards != null) {
            voteRewards.stop();
            voteRewards = null;
        }
        if (joinMe != null) {
            JoinMeApi.unregister();
            joinMe.stop();
            joinMe = null;
        }
        if (dailyRewards != null) {
            dailyRewards.stop();
            dailyRewards = null;
        }
        if (homes != null) {
            homes.stop();
            homes = null;
        }
        if (warps != null) {
            warps.stop();
            warps = null;
        }
        if (warpCommand != null) {
            warpCommand.stop();
            warpCommand = null;
        }
        if (spawn != null) {
            spawn.stop();
            spawn = null;
        }
        if (travel != null) {
            travel.stop();
            travel = null;
        }
        if (injector != null) {
            injector.getInstance(ChatPrompt.class).stop();
        }
        if (playtime != null) {
            playtime.stop();
            playtime = null;
        }
        if (stats != null) {
            stats.stop();
            stats = null;
        }
        getServer().getMessenger().unregisterOutgoingPluginChannel(this);
        if (saveTask != null) {
            saveTask.cancel();
            saveTask = null;
        }
        if (tablistManager != null) {
            tablistManager.stop();
            tablistManager = null;
        }
        if (sidebarManager != null) {
            sidebarManager.stop();
            sidebarManager = null;
        }
        if (injector != null) {
            flushProfiles(injector.getInstance(ProfileService.class));
            shutdownExecutor(injector.getInstance(ExecutorService.class));
            injector.getInstance(CoreServices.class).close();
            injector = null;
        }
    }

    private void registerClanTags() {
        ClanTags tags = injector.getInstance(ClanTags.class);
        TablistManager tablist = injector.getInstance(TablistManager.class);
        tablist.register(tags.tablist(), 0);
        injector.getInstance(ChatDecorations.class).register(tags.chat(), 0);
        injector.getInstance(ClanMirror.class).onChange(() -> getServer().getScheduler().runTask(this, () -> {
            if (tablistManager != null) {
                tablistManager.refresh();
            }
        }));
    }

    private void shutdownExecutor(ExecutorService executor) {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(SHUTDOWN_SAVE_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            executor.shutdownNow();
        }
    }

    private void flushProfiles(ProfileService profiles) {
        CompletableFuture<?>[] pending = getServer().getOnlinePlayers().stream()
                .map(player -> profiles.unload(player.getUniqueId()))
                .toArray(CompletableFuture[]::new);
        if (pending.length == 0) {
            return;
        }
        try {
            CompletableFuture.allOf(pending).get(SHUTDOWN_SAVE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            getLogger().warning("Interrupted while saving " + pending.length + " profiles on shutdown");
        } catch (ExecutionException | TimeoutException e) {
            getLogger().warning("Could not save all profiles on shutdown: " + e.getMessage());
        }
    }

    private void registerBalanceCommands(Prismarin prismarin) {
        if (!prismarin.systemEnabled(PrismarinSystems.ECONOMY)) {
            return;
        }
        EconomyService economy = prismarin.economy();
        List<BalanceCommand> commands = new ArrayList<>();
        commands.add(balanceCommand("balance", List.of("bal"), null));
        for (Currency currency : economy.currencies()) {
            commands.add(balanceCommand(currency.id(), List.of(), currency));
        }
        String prefix = getName().toLowerCase(Locale.ROOT);
        for (BalanceCommand command : commands) {
            Command existing = getServer().getCommandMap().getCommand(command.getName());
            if (existing != null) {
                getLogger().info("/" + command.getName() + " belongs to another plugin, the balance stays available as /"
                        + prefix + ":" + command.getName());
            }
            getServer().getCommandMap().register(prefix, command);
            balanceCommands.add(command);
        }
    }

    private BalanceCommand balanceCommand(String name, List<String> aliases, Currency currency) {
        return new BalanceCommand(name, aliases, currency, this, injector.getInstance(ProfileService.class),
                injector.getInstance(Prismarin.class).economy(), injector.getInstance(LocaleService.class),
                injector.getInstance(CoreConfig.class));
    }

    public void refreshImported() {
        if (homes != null) {
            homes.refresh();
        }
        if (warps != null) {
            warps.refresh();
        }
        if (spawn != null) {
            spawn.reload();
        }
    }

    public boolean installed(String name) {
        return getServer().getPluginManager().getPlugin(name) != null;
    }

    private void removeCommand(String name) {
        PluginCommand command = getCommand(name);
        if (command == null) {
            return;
        }
        CommandLabels.unregister(getServer().getCommandMap(), command);
    }

    private void registerCommand(String name, TabExecutor executor) {
        PluginCommand command = getCommand(name);
        if (command == null) {
            throw new IllegalStateException("command " + name + " is missing from plugin.yml");
        }
        command.setExecutor(executor);
        command.setTabCompleter(executor);
    }
}

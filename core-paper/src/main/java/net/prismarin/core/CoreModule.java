// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core;

import com.google.inject.AbstractModule;
import com.google.inject.Provider;
import com.google.inject.Provides;
import com.google.inject.Singleton;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.prismarin.api.Prismarin;
import net.prismarin.api.brand.Branding;
import net.prismarin.api.economy.EconomyService;
import net.prismarin.api.event.EventBus;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.messaging.MessageBus;
import net.prismarin.api.nick.NickService;
import net.prismarin.api.player.PlayerService;
import net.prismarin.api.player.RankSources;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.api.queue.QueueApi;
import net.prismarin.api.server.NetworkConnector;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.core.compat.CompatibilitySettings;
import net.prismarin.core.config.GameStateSettings;
import net.prismarin.core.config.RankDisplayHolder;
import net.prismarin.core.config.RankDisplaySettings;
import net.prismarin.shared.config.PlatformSettings;
import net.prismarin.core.config.MenuSettings;
import net.prismarin.core.config.VanishSettings;
import net.prismarin.core.home.HomeStore;
import net.prismarin.core.importer.ImportHost;
import net.prismarin.core.importer.ImportLedger;
import net.prismarin.core.importer.PaperImportHost;
import net.prismarin.core.spawn.SpawnStore;
import net.prismarin.core.network.PaperConnectorTransport;
import net.prismarin.core.nick.FakeRankFormat;
import net.prismarin.core.nick.NickManager;
import net.prismarin.core.nick.NickRankFormatProvider;
import net.prismarin.core.nick.NickRegistry;
import net.prismarin.core.nick.NickSettings;
import net.prismarin.core.nick.NickStore;
import net.prismarin.core.permission.PermissionSnapshots;
import net.prismarin.core.player.PaperPlayerService;
import net.prismarin.core.playtime.PlaytimeSettings;
import net.prismarin.core.rank.DefaultRankFormatProvider;
import net.prismarin.core.rank.ExternalRankFormatProvider;
import net.prismarin.core.rank.LuckPermsRankFormatProvider;
import net.prismarin.core.rank.RankDisplayProvider;
import net.prismarin.core.rank.RankFormatProvider;
import net.prismarin.core.reward.DailyRewardSettings;
import net.prismarin.core.stats.StatsSettings;
import net.prismarin.core.travel.PendingTeleports;
import net.prismarin.core.warp.WarpStore;
import net.prismarin.shared.chatfilter.ChatFilterSettings;
import net.prismarin.shared.config.ConfigLoader;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.network.MaintenanceMirror;
import net.prismarin.shared.platform.CoreServices;
import net.prismarin.shared.server.YamlServerDirectory;
import net.prismarin.shared.status.NetworkStatusService;
import net.prismarin.shared.status.QueueingConnector;
import net.prismarin.shared.status.SelectingConnector;
import net.prismarin.shared.status.SimpleGameStateService;
import net.prismarin.shared.storage.ProfileRepository;
import net.prismarin.shared.text.TextFormatter;

public final class CoreModule extends AbstractModule {

    private final PrismarinCorePlugin plugin;

    public CoreModule(PrismarinCorePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    protected void configure() {
        bind(PrismarinCorePlugin.class).toInstance(plugin);
        bind(NickService.class).to(NickManager.class);
        bind(PlayerService.class).to(PaperPlayerService.class);
        bind(ImportHost.class).to(PaperImportHost.class);
    }

    @Provides
    @Singleton
    CoreConfig config() {
        return ConfigLoader.load(configPath(), CoreModules.ALL);
    }

    @Provides
    @Singleton
    CoreServices coreServices(CoreConfig config, ExecutorService executor) {
        return CoreServices.start(config, dataDirectory(), executor);
    }

    @Provides
    @Singleton
    CompatibilitySettings compatibilitySettings(CoreConfig config) {
        return CompatibilitySettings.load(configPath(), plugin::installed);
    }

    @Provides
    @Singleton
    ModuleState moduleState(CoreConfig config, CompatibilitySettings compatibility) {
        return ModuleState.compute(config, compatibility, plugin::installed);
    }

    @Provides
    @Singleton
    MenuSettings menuSettings(CoreConfig config) {
        return MenuSettings.load(configPath());
    }

    @Provides
    Branding branding(CoreConfig config) {
        return config.branding();
    }

    @Provides
    LocaleService localeService(CoreServices services) {
        return services.locale();
    }

    @Provides
    ProfileRepository profileRepository(CoreServices services) {
        return services.repository();
    }

    @Provides
    ProfileService profileService(CoreServices services) {
        return services.profiles();
    }

    @Provides
    EconomyService economyService(CoreServices services) {
        return services.economy();
    }

    @Provides
    MessageBus messageBus(CoreServices services) {
        return services.messageBus();
    }

    @Provides
    EventBus eventBus(CoreServices services) {
        return services.events();
    }

    @Provides
    TextFormatter textFormatter(CoreServices services) {
        return services.formatter();
    }

    @Provides
    @Singleton
    ServerDirectory serverDirectory() {
        return new YamlServerDirectory(dataDirectory().resolve("servers.yml"));
    }

    @Provides
    @Singleton
    NetworkStatusService networkStatus(ServerDirectory directory, MessageBus messageBus, ExecutorService executor) {
        return new NetworkStatusService(directory, messageBus, executor);
    }

    @Provides
    @Singleton
    MaintenanceMirror maintenanceMirror(CoreConfig config, CoreServices services) {
        return new MaintenanceMirror(event -> {
            if (plugin.isEnabled()) {
                plugin.getServer().getScheduler().runTask(plugin, () -> services.events().publish(event));
            }
        }, config.redisEnabled(), Clock.systemUTC());
    }

    @Provides
    @Singleton
    GameStateSettings gameStateSettings(CoreConfig config) {
        return GameStateSettings.load(configPath());
    }

    @Provides
    @Singleton
    VanishSettings vanishSettings(CoreConfig config) {
        return VanishSettings.load(configPath());
    }

    @Provides
    @Singleton
    NickSettings nickSettings() {
        return NickSettings.load(dataDirectory().resolve(NickSettings.FILE_NAME));
    }

    @Provides
    @Singleton
    ChatFilterSettings chatFilterSettings() {
        return ChatFilterSettings.load(dataDirectory().resolve(ChatFilterSettings.FILE_NAME), false);
    }

    @Provides
    @Singleton
    StatsSettings statsSettings() {
        return StatsSettings.load(dataDirectory().resolve(StatsSettings.FILE_NAME));
    }

    @Provides
    @Singleton
    DailyRewardSettings dailyRewardSettings() {
        return DailyRewardSettings.load(dataDirectory().resolve(DailyRewardSettings.FILE_NAME));
    }

    @Provides
    @Singleton
    PlaytimeSettings playtimeSettings(CoreConfig config) {
        return PlaytimeSettings.load(dataDirectory().resolve(PlaytimeSettings.FILE_NAME),
                config.primaryCurrency().id());
    }

    @Provides
    @Singleton
    NickStore nickStore(CoreServices services) {
        return new NickStore(services.documents());
    }

    @Provides
    @Singleton
    HomeStore homeStore(CoreServices services) {
        return new HomeStore(services.documents());
    }

    @Provides
    @Singleton
    PendingTeleports pendingTeleports(CoreServices services) {
        return new PendingTeleports(services.documents());
    }

    @Provides
    @Singleton
    WarpStore warpStore(CoreServices services) {
        return new WarpStore(services.documents());
    }

    @Provides
    @Singleton
    SpawnStore spawnStore(CoreServices services) {
        return new SpawnStore(services.documents());
    }

    @Provides
    @Singleton
    ImportLedger importLedger(CoreServices services) {
        return new ImportLedger(services.documents());
    }

    @Provides
    @Singleton
    SimpleGameStateService gameStateService() {
        return new SimpleGameStateService();
    }

    @Provides
    @Singleton
    QueueingConnector queueingConnector(ServerDirectory directory, NetworkStatusService status, ModuleState modules,
                                        MaintenanceMirror maintenance) {
        boolean queue = modules.enabled(CoreModules.QUEUE);
        return new QueueingConnector(new SelectingConnector(directory, status, new PaperConnectorTransport(plugin),
                server -> maintenance.current().closing(server.name(), server.group()).isPresent()), directory,
                () -> queue ? QueueApi.service() : Optional.empty());
    }

    @Provides
    @Singleton
    NetworkConnector networkConnector(QueueingConnector connector) {
        return connector;
    }

    @Provides
    @Singleton
    Prismarin prismarin(CoreServices services, ServerDirectory directory, NetworkStatusService status,
                        SimpleGameStateService gameState, NetworkConnector connector) {
        return services.prismarin(directory, status, gameState, connector);
    }

    @Provides
    MiniMessage miniMessage(CoreServices services) {
        return services.formatter().miniMessage();
    }

    @Provides
    @Singleton
    ExecutorService executorService() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }

    @Provides
    @Singleton
    RankFormatProvider rankFormatProvider(LocaleService localeService, CoreServices services,
                                          PermissionSnapshots snapshots, ProfileService profiles,
                                          ModuleState modules, NickRegistry nicks,
                                          Provider<FakeRankFormat> fakeRank, RankDisplayHolder display) {
        DefaultRankFormatProvider fallback = new DefaultRankFormatProvider(localeService, snapshots, profiles);
        RankFormatProvider base = plugin.getServer().getPluginManager().getPlugin("LuckPerms") != null
                ? new LuckPermsRankFormatProvider(services.formatter(), fallback, () -> display.get().luckPermsMeta())
                : fallback;
        RankFormatProvider real = new ExternalRankFormatProvider(base, RankSources.global());
        RankFormatProvider shown = modules.enabled(CoreModules.NICK)
                ? new NickRankFormatProvider(real, nicks, fakeRank)
                : real;
        return new RankDisplayProvider(shown, display, services.formatter());
    }

    @Provides
    @Singleton
    RankDisplayHolder rankDisplayHolder(CoreConfig config) {
        return new RankDisplayHolder(configPath(), RankDisplaySettings.load(configPath()));
    }

    @Provides
    RankDisplaySettings rankDisplaySettings(RankDisplayHolder holder) {
        return holder.get();
    }

    @Provides
    @Singleton
    PlatformSettings platformSettings(CoreConfig config) {
        return PlatformSettings.load(configPath());
    }

    private Path dataDirectory() {
        return plugin.getDataFolder().toPath();
    }

    private Path configPath() {
        return dataDirectory().resolve("config.yml");
    }
}

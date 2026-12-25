// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core;

import com.google.inject.Inject;
import com.google.inject.Provider;
import com.google.inject.Singleton;
import net.prismarin.api.home.HomeApi;
import net.prismarin.api.home.HomeService;
import net.prismarin.api.level.LevelApi;
import net.prismarin.api.level.LevelService;
import net.prismarin.api.mention.MentionApi;
import net.prismarin.api.mention.MentionService;
import net.prismarin.api.moderation.ChatFilterService;
import net.prismarin.api.moderation.ModerationApi;
import net.prismarin.api.playtime.PlaytimeApi;
import net.prismarin.api.playtime.PlaytimeService;
import net.prismarin.api.reward.DailyRewardService;
import net.prismarin.api.reward.RewardApi;
import net.prismarin.api.spawn.SpawnApi;
import net.prismarin.api.spawn.SpawnService;
import net.prismarin.api.staff.StaffModeApi;
import net.prismarin.api.staff.StaffModeService;
import net.prismarin.api.stats.StatsApi;
import net.prismarin.api.stats.StatsService;
import net.prismarin.api.vanish.VanishApi;
import net.prismarin.api.vanish.VanishService;
import net.prismarin.api.warp.WarpApi;
import net.prismarin.api.warp.WarpService;
import net.prismarin.core.api.ChatService;
import net.prismarin.core.api.LobbySpawnService;
import net.prismarin.core.api.SidebarService;
import net.prismarin.core.api.TablistService;
import net.prismarin.core.api.settings.PlayerSettingsService;
import net.prismarin.core.chat.ChatDecorations;
import net.prismarin.core.chatfilter.PaperChatFilter;
import net.prismarin.core.gui.MenuService;
import net.prismarin.core.gui.MenuStyle;
import net.prismarin.core.home.PaperHomes;
import net.prismarin.core.level.PaperLevels;
import net.prismarin.core.mention.MentionPreferences;
import net.prismarin.core.playtime.PaperPlaytime;
import net.prismarin.core.reward.PaperDailyRewards;
import net.prismarin.core.scoreboard.SidebarManager;
import net.prismarin.core.settings.PaperPlayerSettings;
import net.prismarin.core.spawn.LobbySpawnRegistry;
import net.prismarin.core.spawn.PaperSpawns;
import net.prismarin.core.staff.PaperStaffModeService;
import net.prismarin.core.stats.PaperStats;
import net.prismarin.core.tablist.TablistManager;
import net.prismarin.core.vanish.PaperVanishService;
import net.prismarin.core.warp.PaperWarps;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.ServicesManager;

@Singleton
public final class PaperApis {

    private final PrismarinCorePlugin plugin;
    private final ModuleState modules;
    private final PaperLevels levels;
    private final Provider<PaperVanishService> vanish;
    private final Provider<PaperStaffModeService> staffMode;
    private final Provider<SidebarManager> sidebar;
    private final Provider<TablistManager> tablist;
    private final Provider<ChatDecorations> chat;
    private final Provider<PaperChatFilter> chatFilter;
    private final MenuService menus;
    private final MenuStyle menuStyle;
    private final Provider<PaperStats> stats;
    private final Provider<PaperDailyRewards> daily;
    private final Provider<MentionPreferences> mentions;
    private final Provider<PaperPlaytime> playtime;
    private final PaperPlayerSettings settings;
    private final Provider<PaperHomes> homes;
    private final Provider<PaperWarps> warps;
    private final Provider<PaperSpawns> spawns;
    private final LobbySpawnRegistry lobbySpawns;

    @Inject
    public PaperApis(PrismarinCorePlugin plugin, ModuleState modules, PaperLevels levels,
                     Provider<PaperVanishService> vanish, Provider<PaperStaffModeService> staffMode,
                     Provider<SidebarManager> sidebar, Provider<TablistManager> tablist,
                     Provider<ChatDecorations> chat, Provider<PaperChatFilter> chatFilter, MenuService menus,
                     MenuStyle menuStyle, Provider<PaperStats> stats, Provider<PaperDailyRewards> daily,
                     Provider<MentionPreferences> mentions,
                     Provider<PaperPlaytime> playtime, PaperPlayerSettings settings,
                     Provider<PaperHomes> homes,
                     Provider<PaperWarps> warps, Provider<PaperSpawns> spawns,
                     LobbySpawnRegistry lobbySpawns) {
        this.plugin = plugin;
        this.modules = modules;
        this.levels = levels;
        this.vanish = vanish;
        this.staffMode = staffMode;
        this.sidebar = sidebar;
        this.tablist = tablist;
        this.chat = chat;
        this.chatFilter = chatFilter;
        this.menus = menus;
        this.menuStyle = menuStyle;
        this.stats = stats;
        this.daily = daily;
        this.mentions = mentions;
        this.playtime = playtime;
        this.settings = settings;
        this.homes = homes;
        this.warps = warps;
        this.spawns = spawns;
        this.lobbySpawns = lobbySpawns;
    }

    public void register() {
        ServicesManager services = plugin.getServer().getServicesManager();
        levels.service().ifPresent(service -> {
            LevelApi.register(service);
            services.register(LevelService.class, service, plugin, ServicePriority.Normal);
        });
        if (modules.enabled(CoreModules.VANISH)) {
            VanishService service = vanish.get();
            VanishApi.register(service);
            services.register(VanishService.class, service, plugin, ServicePriority.Normal);
        }
        if (modules.enabled(CoreModules.STAFF_MODE)) {
            StaffModeService service = staffMode.get();
            StaffModeApi.register(service);
            services.register(StaffModeService.class, service, plugin, ServicePriority.Normal);
        }
        if (modules.enabled(CoreModules.SIDEBAR)) {
            services.register(SidebarService.class, sidebar.get(), plugin, ServicePriority.Normal);
        }
        if (modules.enabled(CoreModules.TABLIST)) {
            services.register(TablistService.class, tablist.get(), plugin, ServicePriority.Normal);
        }
        if (modules.enabled(CoreModules.CHAT)) {
            services.register(ChatService.class, chat.get(), plugin, ServicePriority.Normal);
        }
        if (modules.enabled(CoreModules.CHAT_FILTER)) {
            ChatFilterService service = chatFilter.get();
            ModerationApi.registerChatFilter(service);
            services.register(ChatFilterService.class, service, plugin, ServicePriority.Normal);
        }
        if (modules.enabled(CoreModules.MENTIONS)) {
            MentionService service = mentions.get();
            MentionApi.register(service);
            services.register(MentionService.class, service, plugin, ServicePriority.Normal);
        }
        if (modules.enabled(CoreModules.STATS)) {
            stats.get().service().ifPresent(service -> {
                StatsApi.register(service);
                services.register(StatsService.class, service, plugin, ServicePriority.Normal);
            });
        }
        if (modules.enabled(CoreModules.DAILY_REWARDS)) {
            DailyRewardService service = daily.get();
            RewardApi.registerDaily(service);
            services.register(DailyRewardService.class, service, plugin, ServicePriority.Normal);
        }
        if (modules.enabled(CoreModules.PLAYTIME)) {
            PlaytimeService service = playtime.get();
            PlaytimeApi.register(service);
            services.register(PlaytimeService.class, service, plugin, ServicePriority.Normal);
        }
        if (modules.enabled(CoreModules.HOMES)) {
            HomeService service = homes.get();
            HomeApi.register(service);
            services.register(HomeService.class, service, plugin, ServicePriority.Normal);
        }
        if (modules.enabled(CoreModules.WARPS)) {
            WarpService service = warps.get();
            WarpApi.register(service);
            services.register(WarpService.class, service, plugin, ServicePriority.Normal);
        }
        if (modules.enabled(CoreModules.SPAWN)) {
            SpawnService service = spawns.get();
            SpawnApi.register(service);
            services.register(SpawnService.class, service, plugin, ServicePriority.Normal);
        }
        services.register(LobbySpawnService.class, lobbySpawns, plugin, ServicePriority.Normal);
        services.register(PlayerSettingsService.class, settings, plugin, ServicePriority.Normal);
        services.register(MenuService.class, menus, plugin, ServicePriority.Normal);
        services.register(MenuStyle.class, menuStyle, plugin, ServicePriority.Normal);
    }

    public static void unregister() {
        LevelApi.unregister();
        VanishApi.unregister();
        StaffModeApi.unregister();
        ModerationApi.registerChatFilter(null);
        MentionApi.unregister();
        StatsApi.unregister();
        RewardApi.registerDaily(null);
        PlaytimeApi.unregister();
        HomeApi.unregister();
        WarpApi.unregister();
        SpawnApi.unregister();
    }
}

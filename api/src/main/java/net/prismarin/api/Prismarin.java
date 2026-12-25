// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api;

import java.util.Optional;
import java.util.Set;
import net.prismarin.api.admin.AdminApi;
import net.prismarin.api.admin.AuditService;
import net.prismarin.api.admin.MaintenanceService;
import net.prismarin.api.admin.NotificationService;
import net.prismarin.api.admin.PlatformApi;
import net.prismarin.api.admin.ReloadService;
import net.prismarin.api.admin.UpdateService;
import net.prismarin.api.announcement.AnnouncementApi;
import net.prismarin.api.announcement.AnnouncementService;
import net.prismarin.api.brand.Branding;
import net.prismarin.api.cosmetics.CosmeticApi;
import net.prismarin.api.cosmetics.CosmeticService;
import net.prismarin.api.economy.EconomyService;
import net.prismarin.api.event.EventBus;
import net.prismarin.api.home.HomeApi;
import net.prismarin.api.home.HomeService;
import net.prismarin.api.joinme.JoinMeApi;
import net.prismarin.api.joinme.JoinMeService;
import net.prismarin.api.level.LevelApi;
import net.prismarin.api.level.LevelService;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.mention.MentionApi;
import net.prismarin.api.mention.MentionService;
import net.prismarin.api.messaging.MessageBus;
import net.prismarin.api.moderation.AltService;
import net.prismarin.api.moderation.ChatFilterService;
import net.prismarin.api.moderation.ModerationApi;
import net.prismarin.api.moderation.PunishmentService;
import net.prismarin.api.moderation.PunishmentTemplates;
import net.prismarin.api.moderation.ReportService;
import net.prismarin.api.nick.NickApi;
import net.prismarin.api.nick.NickService;
import net.prismarin.api.player.PlayerApi;
import net.prismarin.api.player.PlayerService;
import net.prismarin.api.playtime.PlaytimeApi;
import net.prismarin.api.playtime.PlaytimeService;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.api.reward.DailyRewardService;
import net.prismarin.api.reward.RewardApi;
import net.prismarin.api.reward.VoteService;
import net.prismarin.api.queue.QueueApi;
import net.prismarin.api.queue.QueueService;
import net.prismarin.api.server.GameStateService;
import net.prismarin.api.server.NetworkConnector;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.api.server.ServerStatusService;
import net.prismarin.api.skin.SkinFaceApi;
import net.prismarin.api.skin.SkinFaces;
import net.prismarin.api.spawn.SpawnApi;
import net.prismarin.api.spawn.SpawnService;
import net.prismarin.api.social.ClanService;
import net.prismarin.api.social.FriendService;
import net.prismarin.api.social.PartyService;
import net.prismarin.api.social.SocialApi;
import net.prismarin.api.staff.StaffModeApi;
import net.prismarin.api.staff.StaffModeService;
import net.prismarin.api.stats.StatsApi;
import net.prismarin.api.stats.StatsService;
import net.prismarin.api.storage.DataStorage;
import net.prismarin.api.storage.StorageApi;
import net.prismarin.api.vanish.VanishApi;
import net.prismarin.api.vanish.VanishService;
import net.prismarin.api.warp.WarpApi;
import net.prismarin.api.warp.WarpService;

public interface Prismarin {

    String serverId();

    Branding branding();

    ProfileService profiles();

    EconomyService economy();

    LocaleService locale();

    MessageBus messageBus();

    ServerDirectory servers();

    ServerStatusService serverStatus();

    GameStateService gameState();

    NetworkConnector connector();

    PunishmentService punishments();

    EventBus events();

    Set<String> enabledSystems();

    default boolean systemEnabled(String system) {
        return enabledSystems().contains(system);
    }

    default PlayerService players() {
        return PlayerApi.get();
    }

    default Optional<FriendService> friends() {
        return SocialApi.friends();
    }

    default Optional<PartyService> parties() {
        return SocialApi.parties();
    }

    default Optional<ClanService> clans() {
        return SocialApi.clans();
    }

    default Optional<ReportService> reports() {
        return ModerationApi.reports();
    }

    default Optional<PunishmentTemplates> punishmentTemplates() {
        return ModerationApi.templates();
    }

    default Optional<ChatFilterService> chatFilter() {
        return ModerationApi.chatFilter();
    }

    default Optional<AltService> alts() {
        return ModerationApi.alts();
    }

    default Optional<LevelService> levels() {
        return LevelApi.service();
    }

    default Optional<VanishService> vanish() {
        return VanishApi.service();
    }

    default Optional<StaffModeService> staffMode() {
        return StaffModeApi.staffMode();
    }

    default Optional<NickService> nicks() {
        return NickApi.service();
    }

    default Optional<MentionService> mentions() {
        return MentionApi.service();
    }

    default Optional<StatsService> stats() {
        return StatsApi.service();
    }

    default Optional<DailyRewardService> dailyRewards() {
        return RewardApi.daily();
    }

    default Optional<PlaytimeService> playtime() {
        return PlaytimeApi.service();
    }

    default Optional<VoteService> votes() {
        return RewardApi.votes();
    }

    default Optional<QueueService> queue() {
        return QueueApi.service();
    }

    default Optional<AnnouncementService> announcements() {
        return AnnouncementApi.service();
    }

    default Optional<JoinMeService> joinMe() {
        return JoinMeApi.service();
    }

    default Optional<CosmeticService> cosmetics() {
        return CosmeticApi.service();
    }

    default Optional<SkinFaces> skinFaces() {
        return SkinFaceApi.service();
    }

    default Optional<HomeService> homes() {
        return HomeApi.service();
    }

    default Optional<WarpService> warps() {
        return WarpApi.service();
    }

    default Optional<SpawnService> spawn() {
        return SpawnApi.service();
    }

    default DataStorage storage() {
        return StorageApi.get();
    }

    default AuditService audit() {
        return AdminApi.audit().orElseThrow(AdminApi::missing);
    }

    default Optional<MaintenanceService> maintenance() {
        return AdminApi.maintenance();
    }

    default ReloadService reloads() {
        return PlatformApi.reloads().orElseThrow(PlatformApi::missing);
    }

    default Optional<UpdateService> updates() {
        return PlatformApi.updates();
    }

    default NotificationService notifications() {
        return AdminApi.notifications().orElseThrow(AdminApi::missing);
    }
}

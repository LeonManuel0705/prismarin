// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.bridge;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.prismarin.api.Prismarin;
import net.prismarin.api.admin.NoticeText;
import net.prismarin.api.cosmetics.CosmeticService;
import net.prismarin.api.economy.Currency;
import net.prismarin.api.economy.EconomyService;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.nick.NickService;
import net.prismarin.api.player.NetworkPlayer;
import net.prismarin.api.player.PlayerService;
import net.prismarin.api.player.RankDisplay;
import net.prismarin.api.profile.PlayerProfile;
import net.prismarin.api.reward.DailyStatus;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerStatus;
import net.prismarin.api.social.Clan;
import net.prismarin.api.social.ClanMember;
import net.prismarin.api.social.ClanRole;
import net.prismarin.core.cosmetics.CosmeticPlaceholders;
import net.prismarin.core.maintenance.MaintenanceLabels;
import net.prismarin.core.playtime.PlaytimeDuration;
import net.prismarin.core.playtime.PlaytimePlaceholders;
import net.prismarin.core.stats.StatPlaceholder;
import net.prismarin.core.stats.StatPlaceholders;
import net.prismarin.shared.text.Numbers;

public final class PrismarinPlaceholders {

    private static final String DATA_PREFIX = "data_";
    private static final String FORMATTED_SUFFIX = "_formatted";
    private static final String RANK_PREFIX = "rank_";
    private static final String REAL_RANK_PREFIX = "realrank_";
    private static final String CLAN_DATA_PREFIX = "clan_data_";
    private static final String DAILY_PREFIX = "daily_";
    private static final String MAINTENANCE_PREFIX = "maintenance_";

    private final Prismarin prismarin;
    private final NickService nicks;
    private final PlayerService players;
    private final Function<Component, String> text;
    private final MaintenanceLabels maintenance;

    public PrismarinPlaceholders(Prismarin prismarin) {
        this(prismarin, null);
    }

    public PrismarinPlaceholders(Prismarin prismarin, NickService nicks) {
        this(prismarin, nicks, null, PlainTextComponentSerializer.plainText()::serialize, null);
    }

    public PrismarinPlaceholders(Prismarin prismarin, NickService nicks, PlayerService players,
                                 Function<Component, String> text, MaintenanceLabels maintenance) {
        this.prismarin = prismarin;
        this.nicks = nicks;
        this.players = players;
        this.text = text;
        this.maintenance = maintenance;
    }

    public String resolveRelational(UUID viewer, boolean viewerSeesRealNames, UUID target, String params) {
        if (target == null) {
            return null;
        }
        String key = params.toLowerCase(Locale.ROOT);
        if (CosmeticPlaceholders.relational(key)) {
            return prismarin.cosmetics().map(service -> cosmetics(service).resolveRelational(viewer, target, key))
                    .orElseGet(() -> CosmeticPlaceholders.unavailable(key));
        }
        switch (key) {
            case "nick" -> {
                return nickName(target);
            }
            case "realname" -> {
                return viewerSeesRealNames || target.equals(viewer) ? realName(target) : nickName(target);
            }
            default -> {
            }
        }
        if (players == null) {
            return null;
        }
        Optional<NetworkPlayer> snapshot = players.online(target);
        if (key.startsWith(RANK_PREFIX)) {
            boolean revealed = viewerSeesRealNames || target.equals(viewer);
            return rankPart(key.substring(RANK_PREFIX.length()),
                    snapshot.map(found -> revealed ? found.realRank() : found.rank()).orElse(RankDisplay.NONE));
        }
        if (key.startsWith(DATA_PREFIX)) {
            return data(key.substring(DATA_PREFIX.length()), viewer, snapshot);
        }
        return switch (key) {
            case "visible" -> String.valueOf(snapshot.map(found -> players.canSee(viewer, found)).orElse(false));
            case "world" -> snapshot.filter(found -> players.canSee(viewer, found)).map(NetworkPlayer::world)
                    .orElse("");
            default -> null;
        };
    }

    public String resolve(UUID player, String params) {
        String key = params.toLowerCase(Locale.ROOT);
        if (key.endsWith(FORMATTED_SUFFIX) && key.length() > FORMATTED_SUFFIX.length()) {
            return formatted(player, resolve(player, key.substring(0, key.length() - FORMATTED_SUFFIX.length())));
        }
        return switch (key) {
            case "brand" -> prismarin.branding().name();
            case "server" -> prismarin.serverId();
            case "server_name" -> prismarin.servers().byName(prismarin.serverId()).map(NetworkServer::displayName)
                    .orElse(prismarin.serverId());
            case "balance" -> balance(player, primary().orElse(null));
            case "level" -> profile(player).map(profile -> String.valueOf(profile.getLevel())).orElse("0");
            case "xp" -> profile(player).map(profile -> String.valueOf(profile.getXp())).orElse("0");
            case "xp_required" -> profile(player).map(profile -> String.valueOf(profile.xpForNextLevel())).orElse("0");
            case "locale" -> locale(player).map(Locale::toLanguageTag).orElse("");
            case "language" -> locale(player).map(PrismarinPlaceholders::languageName).orElse("");
            case "nick" -> nickName(player);
            case "realname" -> realName(player);
            case "nicked" -> String.valueOf(player != null && nicks != null && nicks.isNicked(player));
            case "world" -> snapshot(player).map(NetworkPlayer::world).orElse("");
            case "vanished" -> String.valueOf(snapshot(player).map(NetworkPlayer::vanished).orElse(false));
            case "network_online" -> String.valueOf(prismarin.serverStatus().statuses().stream()
                    .filter(ServerStatus::online).mapToInt(ServerStatus::players).sum());
            case "network_servers_online" -> String.valueOf(prismarin.serverStatus().statuses().stream()
                    .filter(ServerStatus::online).count());
            case "maintenance" -> maintenance(player, "");
            case "has_clan" -> String.valueOf(clan(player).isPresent());
            case "clan_tag" -> clan(player).flatMap(clan -> prismarin.clans().map(clans -> clans.formatTag(clan)))
                    .map(text).orElse("");
            case "clan_tag_raw" -> clan(player).map(Clan::tag).orElse("");
            case "clan_name" -> clan(player).map(Clan::name).orElse("");
            case "clan_color" -> clan(player).map(Clan::color).orElse("");
            case "clan_members" -> clan(player).map(clan -> String.valueOf(clan.size())).orElse("0");
            case "clan_leader" -> clan(player).flatMap(clan -> clan.member(clan.leader())).map(ClanMember::name)
                    .orElse("");
            case "clan_role_id" -> clanRole(player).map(ClanRole::id).orElse("");
            case "clan_role" -> clanRole(player).map(role -> text.apply(prismarin.locale().render(
                    "clan.role." + role.id(), locale(player).orElse(Locale.ENGLISH)))).orElse("");
            default -> resolvePrefixed(player, key);
        };
    }

    private Optional<Clan> clan(UUID player) {
        if (player == null || nicks != null && nicks.isNicked(player)) {
            return Optional.empty();
        }
        return prismarin.clans().flatMap(clans -> clans.clanOf(player));
    }

    private Optional<ClanRole> clanRole(UUID player) {
        return clan(player).flatMap(clan -> clan.role(player));
    }

    private String resolvePrefixed(UUID player, String key) {
        if (key.startsWith(CLAN_DATA_PREFIX)) {
            String dataKey = key.substring(CLAN_DATA_PREFIX.length());
            return clan(player).flatMap(clan -> clan.data(dataKey)).orElse("");
        }
        if (CosmeticPlaceholders.candidate(key)) {
            return prismarin.cosmetics().map(service -> cosmetics(service).resolve(player, key))
                    .orElseGet(() -> CosmeticPlaceholders.unavailable(key));
        }
        if (StatPlaceholder.candidate(key)) {
            return prismarin.stats()
                    .map(service -> new StatPlaceholders(service, this::numberLocale).resolve(player, key))
                    .orElse(null);
        }
        if (PlaytimePlaceholders.candidate(key)) {
            return prismarin.playtime()
                    .map(service -> new PlaytimePlaceholders(service, this::duration).resolve(player, key))
                    .orElse(null);
        }
        if (key.startsWith(DAILY_PREFIX)) {
            return daily(player, key.substring(DAILY_PREFIX.length()));
        }
        if (key.startsWith(RANK_PREFIX) && players != null) {
            return rankPart(key.substring(RANK_PREFIX.length()),
                    snapshot(player).map(NetworkPlayer::rank).orElse(RankDisplay.NONE));
        }
        if (key.startsWith(REAL_RANK_PREFIX) && players != null) {
            return rankPart(key.substring(REAL_RANK_PREFIX.length()),
                    snapshot(player).map(NetworkPlayer::realRank).orElse(RankDisplay.NONE));
        }
        if (key.startsWith(DATA_PREFIX) && players != null) {
            return data(key.substring(DATA_PREFIX.length()), null, snapshot(player));
        }
        if (key.startsWith("balance_")) {
            return economy().currency(key.substring("balance_".length()))
                    .map(currency -> balance(player, currency))
                    .orElse(null);
        }
        if (key.startsWith(MAINTENANCE_PREFIX)) {
            return maintenance(player, key.substring(MAINTENANCE_PREFIX.length()));
        }
        if (key.startsWith("server_online_")) {
            return status(key.substring("server_online_".length()))
                    .map(status -> String.valueOf(status.players())).orElse(null);
        }
        if (key.startsWith("server_max_")) {
            return status(key.substring("server_max_".length()))
                    .map(status -> String.valueOf(status.maxPlayers())).orElse(null);
        }
        if (key.startsWith("server_status_")) {
            return status(key.substring("server_status_".length()))
                    .map(status -> status.online() ? "online" : "offline").orElse(null);
        }
        if (key.startsWith("server_state_")) {
            return status(key.substring("server_state_".length()))
                    .map(status -> !status.online() ? "offline"
                            : status.full() && status.state().joinable() ? "full"
                            : status.state().name().toLowerCase(Locale.ROOT))
                    .orElse(null);
        }
        if (key.startsWith("group_joinable_")) {
            String group = key.substring("group_joinable_".length());
            return String.valueOf(prismarin.servers().byGroup(group).stream()
                    .map(NetworkServer::name)
                    .map(this::status)
                    .flatMap(Optional::stream)
                    .filter(ServerStatus::joinable)
                    .count());
        }
        if (key.startsWith("server_ping_")) {
            return status(key.substring("server_ping_".length()))
                    .map(status -> String.valueOf(Math.max(0L, status.latencyMillis()))).orElse(null);
        }
        if (key.startsWith("group_online_")) {
            String group = key.substring("group_online_".length());
            return String.valueOf(prismarin.servers().byGroup(group).stream()
                    .map(NetworkServer::name)
                    .map(this::status)
                    .flatMap(Optional::stream)
                    .filter(ServerStatus::online)
                    .mapToInt(ServerStatus::players)
                    .sum());
        }
        return null;
    }

    private String daily(UUID player, String part) {
        if (prismarin.dailyRewards().isEmpty()) {
            return null;
        }
        Optional<DailyStatus> status = player == null ? Optional.empty()
                : prismarin.dailyRewards().flatMap(service -> service.cached(player));
        return switch (part) {
            case "streak" -> String.valueOf(status.map(DailyStatus::streak).orElse(0));
            case "best" -> String.valueOf(status.map(DailyStatus::bestStreak).orElse(0));
            case "claims" -> String.valueOf(status.map(DailyStatus::claims).orElse(0L));
            case "next" -> String.valueOf(status.map(DailyStatus::nextStreak).orElse(1));
            case "available" -> String.valueOf(status.map(DailyStatus::claimable).orElse(false));
            default -> null;
        };
    }

    private String maintenance(UUID player, String name) {
        return maintenance == null ? null : maintenance.placeholder(locale(player).orElse(Locale.ENGLISH), name)
                .map(text).orElse(null);
    }

    private CosmeticPlaceholders cosmetics(CosmeticService service) {
        return new CosmeticPlaceholders(service, this::notice, text);
    }

    private String notice(UUID player, NoticeText notice) {
        Locale target = locale(player).orElse(Locale.ENGLISH);
        String template = notice.template(target);
        LocaleService locale = prismarin.locale();
        Component shown = locale.raw(template, target).equals(template) ? locale.format(template)
                : locale.render(template, target);
        return text.apply(shown);
    }

    private Locale numberLocale(UUID player) {
        return locale(player).orElse(Locale.ROOT);
    }

    private String duration(UUID player, long seconds) {
        return text.apply(PlaytimeDuration.render(prismarin.locale(), seconds, numberLocale(player)));
    }

    private String formatted(UUID player, String raw) {
        if (raw == null) {
            return null;
        }
        try {
            return Numbers.format(Long.parseLong(raw), numberLocale(player));
        } catch (NumberFormatException e) {
            return raw;
        }
    }

    private String rankPart(String part, RankDisplay rank) {
        return switch (part) {
            case "label" -> rank.label();
            case "prefix" -> text.apply(rank.prefix());
            case "suffix" -> text.apply(rank.suffix());
            case "color" -> rank.known() ? LegacyCodes.color(rank.nameColor()) : "";
            case "weight" -> String.valueOf(rank.weight());
            default -> null;
        };
    }

    private String data(String attribute, UUID viewer, Optional<NetworkPlayer> target) {
        if (players.attributes().get(attribute).isEmpty()) {
            return null;
        }
        return target.flatMap(found -> players.attributes().value(attribute, viewer, found)).orElse("");
    }

    private Optional<NetworkPlayer> snapshot(UUID player) {
        return player == null || players == null ? Optional.empty() : players.online(player);
    }

    private Optional<Locale> locale(UUID player) {
        if (player == null) {
            return Optional.empty();
        }
        if (players != null) {
            return Optional.of(players.locale(player));
        }
        return profile(player).map(PlayerProfile::getLocale).map(Locale::forLanguageTag);
    }

    static String languageName(Locale locale) {
        String name = locale.getDisplayLanguage(locale);
        if (name.isEmpty()) {
            return locale.toLanguageTag();
        }
        return name.substring(0, 1).toUpperCase(locale) + name.substring(1);
    }

    private String nickName(UUID player) {
        if (player == null) {
            return "";
        }
        Optional<NetworkPlayer> here = snapshot(player);
        if (here.isPresent()) {
            return here.get().shownName();
        }
        Optional<String> nick = nicks == null ? Optional.empty() : nicks.shownNick(player);
        return nick.orElseGet(() -> realName(player));
    }

    private String realName(UUID player) {
        if (player == null) {
            return "";
        }
        Optional<NetworkPlayer> here = snapshot(player);
        if (here.isPresent()) {
            return here.get().realName();
        }
        Optional<String> real = nicks == null ? Optional.empty() : nicks.realName(player);
        return real.or(() -> profile(player).map(PlayerProfile::getName)).orElse("");
    }

    private EconomyService economy() {
        return prismarin.economy();
    }

    private Optional<Currency> primary() {
        return economy().enabled() ? Optional.of(economy().primaryCurrency()) : Optional.empty();
    }

    private String balance(UUID player, Currency currency) {
        if (currency == null || !economy().enabled()) {
            return "0";
        }
        return profile(player).map(profile -> String.valueOf(profile.balance(currency))).orElse("0");
    }

    private Optional<PlayerProfile> profile(UUID player) {
        return player == null ? Optional.empty() : prismarin.profiles().getCached(player);
    }

    private Optional<ServerStatus> status(String name) {
        return prismarin.serverStatus().status(name);
    }
}

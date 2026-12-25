// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.playtime;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.player.NetworkPlayer;
import net.prismarin.api.player.PlayerService;
import net.prismarin.api.playtime.Playtime;
import net.prismarin.api.playtime.PlaytimeSession;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.api.stats.StatPeriod;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.locale.PlayerLocales;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.text.Numbers;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

@Singleton
public final class PlaytimeCommand implements TabExecutor {

    public static final String PERMISSION = "prismarin.command.playtime";
    public static final String OTHERS_PERMISSION = "prismarin.command.playtime.others";

    private record Target(UUID uuid, String shown, boolean showSession) {
    }

    private record Sheet(Playtime playtime, OptionalInt rank) {
    }

    private final PrismarinCorePlugin plugin;
    private final PaperPlaytime playtime;
    private final PlayerService players;
    private final ProfileService profiles;
    private final LocaleService locale;
    private final CoreConfig config;

    @Inject
    public PlaytimeCommand(PrismarinCorePlugin plugin, PaperPlaytime playtime, PlayerService players,
                           ProfileService profiles, LocaleService locale, CoreConfig config) {
        this.plugin = plugin;
        this.playtime = playtime;
        this.players = players;
        this.profiles = profiles;
        this.locale = locale;
        this.config = config;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        Locale language = language(sender);
        if (!sender.hasPermission(PERMISSION) || !playtime.running()) {
            send(sender, language, "general.no-permission");
            return true;
        }
        if (args.length > 1) {
            send(sender, language, "playtime.usage");
            return true;
        }
        UUID viewer = sender instanceof Player player ? player.getUniqueId() : null;
        if (args.length == 0 || sender instanceof Player own && args[0].equalsIgnoreCase(own.getName())) {
            if (!(sender instanceof Player self)) {
                send(sender, language, "playtime.usage");
                return true;
            }
            show(sender, new Target(self.getUniqueId(), players.displayName(viewer, self.getUniqueId()), true),
                    language);
            return true;
        }
        if (!sender.hasPermission(OTHERS_PERMISSION)) {
            send(sender, language, "general.no-permission");
            return true;
        }
        String typed = args[0];
        players.resolve(viewer, typed).whenComplete((found, error) -> sync(() -> {
            if (error != null || found == null || found.isEmpty()) {
                send(sender, language, "general.player-not-found", Placeholder.unparsed("player", typed));
                return;
            }
            NetworkPlayer target = found.get();
            String shown = players.displayName(viewer, target);
            if (target.nicked() && !players.revealsRealName(viewer, target.uuid())) {
                send(sender, language, "playtime.none", Placeholder.unparsed("player", shown));
                return;
            }
            show(sender, new Target(target.uuid(), shown, target.online() && players.canSee(viewer, target)),
                    language);
        }));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1 || !sender.hasPermission(PERMISSION) || !playtime.running()) {
            return List.of();
        }
        UUID viewer = sender instanceof Player player ? player.getUniqueId() : null;
        if (sender.hasPermission(OTHERS_PERMISSION)) {
            return players.suggestions(viewer, args[0]);
        }
        if (sender instanceof Player player && player.getName().toLowerCase(Locale.ROOT)
                .startsWith(args[0].toLowerCase(Locale.ROOT))) {
            return List.of(player.getName());
        }
        return List.of();
    }

    private void show(CommandSender sender, Target target, Locale language) {
        Optional<PlaytimeSession> session = target.showSession() ? playtime.session(target.uuid()) : Optional.empty();
        CompletableFuture<OptionalInt> rank = playtime.rank(target.uuid())
                .exceptionally(error -> OptionalInt.empty());
        playtime.playtime(target.uuid())
                .thenCombine(rank, Sheet::new)
                .whenComplete((sheet, error) -> {
                    if (error != null) {
                        plugin.getLogger().log(Level.WARNING, "Could not show the playtime of " + target.uuid(), error);
                        send(sender, language, "playtime.failed");
                        return;
                    }
                    if (sheet.playtime().isEmpty() && session.isEmpty()) {
                        send(sender, language, "playtime.none", Placeholder.unparsed("player", target.shown()));
                        return;
                    }
                    deliver(sender, lines(target, sheet, session, language));
                });
    }

    private Component lines(Target target, Sheet sheet, Optional<PlaytimeSession> session, Locale language) {
        Playtime values = sheet.playtime();
        List<Component> lines = new ArrayList<>();
        lines.add(locale.render("playtime.header", language, Placeholder.unparsed("player", target.shown())));
        Component rank = sheet.rank().isPresent()
                ? locale.render("playtime.rank", language,
                Placeholder.unparsed("rank", Numbers.format(sheet.rank().getAsInt(), language)))
                : Component.empty();
        lines.add(locale.render("playtime.total", language, time(values.total(), language),
                Placeholder.component("rank", rank)));
        Component todayAfk = values.todayAfk() > 0L
                ? locale.render("playtime.today-afk", language, time(values.todayAfk(), language))
                : Component.empty();
        lines.add(locale.render("playtime.today", language, time(values.today(), language),
                Placeholder.component("afk", todayAfk)));
        if (playtime.periods().contains(StatPeriod.WEEKLY)) {
            lines.add(locale.render("playtime.weekly", language, time(values.weekly(), language)));
        }
        if (playtime.periods().contains(StatPeriod.MONTHLY)) {
            lines.add(locale.render("playtime.monthly", language, time(values.monthly(), language)));
        }
        if (values.afk() > 0L) {
            lines.add(locale.render("playtime.afk", language, time(values.afk(), language)));
        }
        long now = System.currentTimeMillis();
        session.ifPresent(found -> lines.add(locale.render(found.afk() ? "playtime.streak-afk" : "playtime.streak",
                language, time(found.streakSeconds(now), language),
                Placeholder.unparsed("server", playtime.serverName()))));
        PlaytimeMilestones.next(playtime.milestones(), values.total()).ifPresent(next ->
                lines.add(locale.render("playtime.next", language,
                        Placeholder.unparsed("hours", Numbers.format(next.hours(), language)),
                        time(next.seconds() - values.total(), language))));
        Map<String, Long> groups = values.topGroups(playtime.settings().topGroups());
        if (!groups.isEmpty()) {
            lines.add(locale.render("playtime.groups", language));
            groups.forEach((group, seconds) -> lines.add(locale.render("playtime.group", language,
                    Placeholder.component("group", playtime.groupLabel(group)), time(seconds, language))));
        }
        return Component.join(JoinConfiguration.newlines(), lines);
    }

    private TagResolver time(long seconds, Locale language) {
        return Placeholder.component("time", PlaytimeDuration.render(locale, seconds, language));
    }

    private Locale language(CommandSender sender) {
        return sender instanceof Player player ? PlayerLocales.of(player, profiles)
                : Locale.forLanguageTag(config.defaultLocale());
    }

    private void send(CommandSender sender, Locale language, String key, TagResolver... resolvers) {
        deliver(sender, locale.render(key, language, resolvers));
    }

    private void deliver(CommandSender sender, Component message) {
        sync(() -> sender.sendMessage(message));
    }

    private void sync(Runnable task) {
        if (Bukkit.isPrimaryThread()) {
            task.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, task);
        }
    }
}

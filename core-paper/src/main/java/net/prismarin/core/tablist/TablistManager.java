// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.tablist;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.brand.Branding;
import net.prismarin.api.event.EventBus;
import net.prismarin.api.event.Subscription;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.api.vanish.VanishChangedEvent;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.api.TablistContributor;
import net.prismarin.core.api.TablistService;
import net.prismarin.core.display.DisplayParts;
import net.prismarin.core.display.PriorityRegistry;
import net.prismarin.core.locale.PlayerLocales;
import net.prismarin.core.permission.PermissionSnapshots;
import net.prismarin.core.rank.RankFormatProvider;
import net.prismarin.core.scoreboard.AnimatedTitle;
import net.prismarin.core.scoreboard.PlayerBoards;
import net.prismarin.core.vanish.VanishService;
import net.prismarin.shared.text.Numbers;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

@Singleton
public final class TablistManager implements TablistService {

    private static final long REFRESH_INTERVAL_TICKS = 100L;

    private final PrismarinCorePlugin plugin;
    private final PlayerBoards boards;
    private final RankFormatProvider ranks;
    private final LocaleService locale;
    private final PermissionSnapshots snapshots;
    private final ProfileService profiles;
    private final VanishService vanish;
    private final EventBus events;
    private final AnimatedTitle title;
    private final PriorityRegistry<TablistContributor> contributors = new PriorityRegistry<>("tab list contributor");
    private BukkitTask task;
    private Subscription vanishChanges;

    @Inject
    public TablistManager(PrismarinCorePlugin plugin, PlayerBoards boards, RankFormatProvider ranks,
                          LocaleService locale, PermissionSnapshots snapshots, MiniMessage miniMessage,
                          Branding branding, ProfileService profiles, VanishService vanish, EventBus events) {
        this.plugin = plugin;
        this.boards = boards;
        this.ranks = ranks;
        this.locale = locale;
        this.snapshots = snapshots;
        this.profiles = profiles;
        this.vanish = vanish;
        this.events = events;
        this.title = AnimatedTitle.brand(miniMessage, branding);
    }

    public void start() {
        task = plugin.getServer().getScheduler()
                .runTaskTimer(plugin, this::refreshAll, REFRESH_INTERVAL_TICKS, REFRESH_INTERVAL_TICKS);
        vanishChanges = events.subscribe(VanishChangedEvent.class, event -> {
            if (event.cause() != VanishChangedEvent.Cause.JOIN) {
                syncSoon(event.player());
            }
        });
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        if (vanishChanges != null) {
            vanishChanges.unsubscribe();
            vanishChanges = null;
        }
    }

    @Override
    public Subscription register(TablistContributor contributor, int priority) {
        return contributors.register(contributor, priority);
    }

    @Override
    public void refresh() {
        if (task != null) {
            refreshAll();
        }
    }

    public void handleJoin() {
        refreshAll();
    }

    public void handleQuit(Player player) {
        for (Player viewer : plugin.getServer().getOnlinePlayers()) {
            if (viewer.getUniqueId().equals(player.getUniqueId())) {
                continue;
            }
            removeEntry(boards.board(viewer), player.getName());
        }
    }

    public void handleRename(Player player, String previousName) {
        for (Player viewer : plugin.getServer().getOnlinePlayers()) {
            Scoreboard board = boards.board(viewer);
            if (!previousName.equals(player.getName())) {
                removeEntry(board, previousName);
            }
            syncTeams(viewer, board);
        }
    }

    public void refreshAll() {
        Component frame = title.next();
        int online = vanish.visibleCount(null);
        for (Player viewer : plugin.getServer().getOnlinePlayers()) {
            snapshots.refresh(viewer);
            Locale language = PlayerLocales.of(viewer, profiles);
            TagResolver numbers = TagResolver.resolver(
                    Placeholder.unparsed("online", Numbers.format(online, language)),
                    Placeholder.unparsed("ping", String.valueOf(viewer.getPing())));
            Component header = locale.render("tablist.header", language, viewer.getUniqueId(),
                    Placeholder.component("title", frame), numbers);
            Component footer = locale.render("tablist.footer", language, viewer.getUniqueId(), numbers);
            viewer.sendPlayerListHeaderAndFooter(
                    DisplayParts.lines(header, contributors.collectAll(contributor -> contributor.header(viewer))),
                    DisplayParts.lines(footer, contributors.collectAll(contributor -> contributor.footer(viewer))));
            syncTeams(viewer, boards.board(viewer));
        }
    }

    private void syncSoon(UUID uuid) {
        if (plugin.getServer().isPrimaryThread()) {
            syncTarget(uuid);
        } else if (plugin.isEnabled()) {
            plugin.getServer().getScheduler().runTask(plugin, () -> syncTarget(uuid));
        }
    }

    private void syncTarget(UUID uuid) {
        Player target = plugin.getServer().getPlayer(uuid);
        if (target == null) {
            return;
        }
        for (Player viewer : plugin.getServer().getOnlinePlayers()) {
            syncTeam(viewer, boards.board(viewer), target);
        }
    }

    private void syncTeams(Player viewer, Scoreboard board) {
        for (Player target : plugin.getServer().getOnlinePlayers()) {
            syncTeam(viewer, board, target);
        }
    }

    private void syncTeam(Player viewer, Scoreboard board, Player target) {
        if (!vanish.canSee(viewer, target)) {
            removeEntry(board, target.getName());
            return;
        }
        String key = TeamSortKeys.sortKey(ranks.weight(target), target.getName());
        Team current = board.getEntryTeam(target.getName());
        if (current != null && !current.getName().equals(key) && TeamSortKeys.isManaged(current.getName())) {
            current.removeEntry(target.getName());
            if (current.getEntries().isEmpty()) {
                current.unregister();
            }
        }
        Team team = board.getTeam(key);
        if (team == null) {
            team = board.registerNewTeam(key);
        }
        List<Component> suffixes = new ArrayList<>();
        suffixes.add(ranks.suffix(target));
        suffixes.addAll(contributors.collect(contributor -> contributor.suffix(viewer, target)));
        team.prefix(DisplayParts.prefix(contributors.collect(contributor -> contributor.prefix(viewer, target)),
                ranks.prefix(target), contributors.collect(contributor -> contributor.afterRank(viewer, target))));
        team.suffix(DisplayParts.suffix(suffixes));
        team.color(ranks.nameColor(target));
        if (!team.hasEntry(target.getName())) {
            team.addEntry(target.getName());
        }
    }

    private static void removeEntry(Scoreboard board, String entry) {
        Team team = board.getEntryTeam(entry);
        if (team == null || !TeamSortKeys.isManaged(team.getName())) {
            return;
        }
        team.removeEntry(entry);
        if (team.getEntries().isEmpty()) {
            team.unregister();
        }
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.tablist;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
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
import net.prismarin.core.display.Turns;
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

@Singleton
public final class TablistManager implements TablistService {

    private static final int REFRESH_TURNS = 10;
    private static final long TURN_INTERVAL_TICKS = 10L;
    private static final long REFRESH_DELAY_TICKS = 10L;
    private static final long HEADER_DELAY_TICKS = 20L;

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
    private final AtomicBoolean refreshing = new AtomicBoolean();
    private volatile BukkitTask task;
    private Subscription vanishChanges;
    private final Turns turns = new Turns(REFRESH_TURNS);
    private int turn;
    private boolean headersPending;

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
                .runTaskTimer(plugin, this::refreshNext, TURN_INTERVAL_TICKS, TURN_INTERVAL_TICKS);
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

    void leave() {
        stop();
        Collection<? extends Player> online = plugin.getServer().getOnlinePlayers();
        for (Player viewer : online) {
            Scoreboard board = boards.board(viewer);
            online.forEach(target -> NameTeams.remove(board, target.getName()));
        }
    }

    @Override
    public Subscription register(TablistContributor contributor, int priority) {
        return contributors.register(contributor, priority);
    }

    @Override
    public void refresh() {
        if (task == null || !plugin.isEnabled() || !refreshing.compareAndSet(false, true)) {
            return;
        }
        try {
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                refreshing.set(false);
                if (task != null) {
                    refreshAll();
                }
            }, REFRESH_DELAY_TICKS);
        } catch (RuntimeException e) {
            refreshing.set(false);
            plugin.getLogger().log(Level.FINE, "Skipped a tab list refresh while the plugin is stopping", e);
        }
    }

    public void handleJoin(Player player) {
        if (task == null) {
            return;
        }
        showHeaders(List.of(player));
        syncAround(player, looks());
        if (!headersPending && !vanish.hidden(player)) {
            headersPending = true;
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                if (task != null && headersPending) {
                    showEveryHeader();
                }
            }, HEADER_DELAY_TICKS);
        }
    }

    public void handleQuit(Player player) {
        if (task == null) {
            return;
        }
        for (Player viewer : plugin.getServer().getOnlinePlayers()) {
            if (viewer.getUniqueId().equals(player.getUniqueId())) {
                continue;
            }
            NameTeams.remove(boards.board(viewer), player.getName());
        }
    }

    public void handleRename(Player player, String previousName) {
        if (task == null) {
            return;
        }
        TeamLooks looks = looks();
        if (!previousName.equals(player.getName())) {
            for (Player viewer : plugin.getServer().getOnlinePlayers()) {
                NameTeams.remove(boards.board(viewer), previousName);
            }
            for (Player other : plugin.getServer().getOnlinePlayers()) {
                if (other.getName().equals(previousName)) {
                    syncTarget(other, looks);
                }
            }
        }
        syncAround(player, looks);
    }

    private void refreshAll() {
        showEveryHeader();
        TeamLooks looks = looks();
        for (Player viewer : plugin.getServer().getOnlinePlayers()) {
            syncTeams(viewer, looks);
        }
    }

    private void refreshNext() {
        List<? extends Player> viewers = turns.next(plugin.getServer().getOnlinePlayers());
        showHeaders(viewers);
        TeamLooks looks = looks();
        viewers.forEach(viewer -> syncTeams(viewer, looks));
        turn++;
    }

    private void showEveryHeader() {
        headersPending = false;
        showHeaders(plugin.getServer().getOnlinePlayers());
    }

    private void showHeaders(Collection<? extends Player> viewers) {
        Component frame = title.frame(turn / REFRESH_TURNS);
        int online = vanish.visibleCount(null);
        viewers.forEach(viewer -> showHeader(viewer, frame, online));
    }

    private void showHeader(Player viewer, Component frame, int online) {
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
        if (target != null) {
            syncTarget(target, looks());
        }
    }

    private void syncTarget(Player target, TeamLooks looks) {
        for (Player viewer : plugin.getServer().getOnlinePlayers()) {
            syncTeam(viewer, boards.board(viewer), target, looks);
        }
    }

    private void syncAround(Player player, TeamLooks looks) {
        syncTeams(player, looks);
        syncTarget(player, looks);
    }

    private void syncTeams(Player viewer, TeamLooks looks) {
        Scoreboard board = boards.board(viewer);
        for (Player target : plugin.getServer().getOnlinePlayers()) {
            syncTeam(viewer, board, target, looks);
        }
    }

    private void syncTeam(Player viewer, Scoreboard board, Player target, TeamLooks looks) {
        if (vanish.canSee(viewer, target)) {
            NameTeams.show(board, target.getName(), looks.of(viewer, target));
        } else {
            NameTeams.remove(board, target.getName());
        }
    }

    private TeamLooks looks() {
        return new TeamLooks(ranks, contributors);
    }
}

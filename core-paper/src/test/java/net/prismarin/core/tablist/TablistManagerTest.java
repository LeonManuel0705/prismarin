// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.tablist;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.brand.Branding;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.api.vanish.VanishChangedEvent;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.permission.PermissionSnapshots;
import net.prismarin.core.rank.RankFormatProvider;
import net.prismarin.core.scoreboard.PlayerBoards;
import net.prismarin.core.vanish.VanishService;
import net.prismarin.shared.event.SimpleEventBus;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TablistManagerTest {

    private final Map<Player, FakeBoard> views = new LinkedHashMap<>();
    private final Map<Player, String> names = new LinkedHashMap<>();
    private final Set<Player> vanished = new HashSet<>();
    private final List<Runnable> later = new ArrayList<>();
    private final RankFormatProvider ranks = mock(RankFormatProvider.class);
    private final PlayerBoards boards = mock(PlayerBoards.class);
    private final VanishService vanish = mock(VanishService.class);
    private final SimpleEventBus events = new SimpleEventBus();
    private Runnable timer;
    private long joined;
    private TablistManager tablist;

    @BeforeEach
    void setUp() {
        PrismarinCorePlugin plugin = mock(PrismarinCorePlugin.class);
        Server server = mock(Server.class);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        LocaleService locale = mock(LocaleService.class);
        when(plugin.isEnabled()).thenReturn(true);
        when(plugin.getServer()).thenReturn(server);
        when(server.isPrimaryThread()).thenReturn(true);
        when(server.getScheduler()).thenReturn(scheduler);
        when(server.getOnlinePlayers()).thenAnswer(call -> List.copyOf(names.keySet()));
        when(server.getPlayer(any(UUID.class))).thenAnswer(call -> names.keySet().stream()
                .filter(player -> player.getUniqueId().equals(call.getArgument(0))).findFirst().orElse(null));
        when(scheduler.runTaskTimer(any(), any(Runnable.class), anyLong(), anyLong())).thenAnswer(call -> {
            timer = call.getArgument(1);
            return mock(BukkitTask.class);
        });
        when(scheduler.runTaskLater(any(), any(Runnable.class), anyLong())).thenAnswer(call -> {
            later.add(call.getArgument(1));
            return mock(BukkitTask.class);
        });
        when(locale.render(anyString(), any(), any(UUID.class), any(TagResolver[].class)))
                .thenReturn(Component.text("text"));
        when(ranks.prefix(any())).thenReturn(Component.text("Player"));
        when(ranks.suffix(any())).thenReturn(Component.empty());
        when(ranks.nameColor(any())).thenReturn(NamedTextColor.GRAY);
        when(boards.board(any())).thenAnswer(call -> views.computeIfAbsent(call.getArgument(0),
                player -> new FakeBoard()).board);
        when(vanish.canSee(any(), any())).thenAnswer(call -> call.getArgument(0) == call.getArgument(1)
                || !vanished.contains(call.<Player>getArgument(1)));
        when(vanish.hidden(any())).thenAnswer(call -> vanished.contains(call.<Player>getArgument(0)));
        when(vanish.visibleCount(null)).thenAnswer(call -> names.size() - vanished.size());
        tablist = new TablistManager(plugin, boards, ranks, locale, mock(PermissionSnapshots.class),
                MiniMessage.miniMessage(), Branding.DEFAULT, mock(ProfileService.class), vanish, events);
        tablist.start();
    }

    private Player join(String name) {
        return join(name, false);
    }

    private Player join(String name, boolean hidden) {
        Player player = mock(Player.class);
        UUID uuid = new UUID(0L, joined++);
        when(player.getUniqueId()).thenReturn(uuid);
        when(player.getName()).thenAnswer(call -> names.get(player));
        when(player.locale()).thenReturn(Locale.ENGLISH);
        names.put(player, name);
        if (hidden) {
            vanished.add(player);
        }
        tablist.handleJoin(player);
        return player;
    }

    private void quit(Player player) {
        tablist.handleQuit(player);
        names.remove(player);
        views.remove(player);
    }

    private void runLater() {
        List<Runnable> due = List.copyOf(later);
        later.clear();
        due.forEach(Runnable::run);
    }

    private void wholeRun() {
        for (int turn = 0; turn < 10; turn++) {
            timer.run();
        }
    }

    private int sent() {
        return views.values().stream().mapToInt(FakeBoard::sent).sum();
    }

    private void everyoneSees(String... teams) {
        views.forEach((viewer, view) -> assertEquals(List.of(teams), view.shown(), names.get(viewer)));
        assertEquals(0, views.values().stream().mapToInt(view -> view.waypoints).sum());
    }

    private static void headers(Player player, int times) {
        verify(player, times(times)).sendPlayerListHeaderAndFooter(any(Component.class), any(Component.class));
    }

    @Test
    void aRunWithoutAChangeSendsNoTeams() {
        join("Alex");
        join("Mia");
        join("Sam");
        everyoneSees("psm1000Alex: Player Alex", "psm1000Mia: Player Mia", "psm1000Sam: Player Sam");
        sent();

        wholeRun();
        tablist.refresh();
        runLater();

        assertEquals(0, sent());
    }

    @Test
    void aRunIsSpreadOverItsTurnsAndNoticesANewRank() {
        for (int i = 10; i < 35; i++) {
            join("Player" + i);
        }
        runLater();
        clearInvocations(names.keySet().toArray());
        when(ranks.prefix(any())).thenReturn(Component.text("Member"));
        sent();

        for (int turn = 0; turn < 10; turn++) {
            timer.run();
            long dressed = views.values().stream().filter(view -> view.sent() > 0).count();
            assertTrue(dressed <= 3, dressed + " viewers in one turn");
        }

        names.keySet().forEach(player -> headers(player, 1));
        views.values().forEach(view -> assertEquals(25,
                view.shown().stream().filter(team -> team.contains("Member")).count()));
    }

    @Test
    void aJoinSendsOnlyWhatTheNewPlayerChanges() {
        Player alex = join("Alex");
        Player mia = join("Mia");
        runLater();
        sent();
        clearInvocations(alex, mia);

        Player sam = join("Sam");

        assertEquals(4, views.get(alex).packets.size());
        assertEquals(4, views.get(mia).packets.size());
        assertEquals(12, views.get(sam).packets.size());
        headers(sam, 1);
        headers(alex, 0);
        everyoneSees("psm1000Alex: Player Alex", "psm1000Mia: Player Mia", "psm1000Sam: Player Sam");
    }

    @Test
    void manyJoinsShowTheNewCountOnce() {
        Player alex = join("Alex");
        runLater();
        clearInvocations(alex);

        join("Mia");
        join("Sam");
        assertEquals(1, later.size());
        runLater();

        headers(alex, 1);
    }

    @Test
    void aVanishedJoinChangesNoCount() {
        Player alex = join("Alex");
        runLater();
        clearInvocations(alex);

        join("Sam", true);
        runLater();

        headers(alex, 0);
        assertEquals(List.of("psm1000Alex: Player Alex"), views.get(alex).shown());
    }

    @Test
    void severalRefreshesEndInOneRun() {
        Player alex = join("Alex");
        runLater();
        clearInvocations(alex);

        tablist.refresh();
        tablist.refresh();
        tablist.refresh();
        assertEquals(1, later.size());
        headers(alex, 0);
        runLater();
        headers(alex, 1);

        tablist.refresh();
        runLater();
        headers(alex, 2);
    }

    @Test
    void aRefreshStillWaitingWhenTheModuleStopsDoesNothing() {
        Player alex = join("Alex");
        runLater();
        clearInvocations(alex);

        tablist.refresh();
        tablist.stop();
        runLater();

        verify(alex, never()).sendPlayerListHeaderAndFooter(any(Component.class), any(Component.class));
    }

    @Test
    void aTabListThatStepsBackTakesItsTeamsAlongAndComesBackWhole() {
        Player alex = join("Alex");
        join("Mia");
        runLater();

        tablist.leave();
        everyoneSees();
        clearInvocations(alex);
        join("Zoe");
        tablist.handleRename(alex, "Alex");
        quit(alex);
        runLater();
        everyoneSees();
        verify(alex, never()).sendPlayerListHeaderAndFooter(any(Component.class), any(Component.class));

        tablist.start();
        tablist.refresh();
        runLater();
        everyoneSees("psm1000Mia: Player Mia", "psm1000Zoe: Player Zoe");
    }

    @Test
    void whoLeavesAndComesBackHasOneTeamWithHisNewRank() {
        join("Alex");
        quit(join("Mia"));
        everyoneSees("psm1000Alex: Player Alex");

        when(ranks.weight(any())).thenAnswer(call -> "Mia".equals(names.get(call.<Player>getArgument(0))) ? 100 : 0);
        join("Mia");

        everyoneSees("psm0900Mia: Player Mia", "psm1000Alex: Player Alex");
    }

    @Test
    void aRenamedPlayerKeepsNoOldTeam() {
        Player alex = join("Alex");
        join("Mia");

        names.put(alex, "Zed");
        tablist.handleRename(alex, "Alex");

        everyoneSees("psm1000Mia: Player Mia", "psm1000Zed: Player Zed");
    }

    @Test
    void aPlayerWhoOwnsTheNameOfAFormerNickKeepsHisTeam() {
        Player alex = join("Alex");
        join("Mia");
        names.put(alex, "Mia");
        tablist.handleRename(alex, "Alex");

        names.put(alex, "Alex");
        tablist.handleRename(alex, "Mia");

        everyoneSees("psm1000Alex: Player Alex", "psm1000Mia: Player Mia");
    }

    @Test
    void whoVanishesLosesHisTeamUntilHeReappears() {
        Player alex = join("Alex");
        Player mia = join("Mia");

        vanished.add(mia);
        events.publish(new VanishChangedEvent(mia.getUniqueId(), true, 1, VanishChangedEvent.Cause.COMMAND));
        assertEquals(List.of("psm1000Alex: Player Alex"), views.get(alex).shown());
        assertEquals(List.of("psm1000Alex: Player Alex", "psm1000Mia: Player Mia"), views.get(mia).shown());

        vanished.remove(mia);
        events.publish(new VanishChangedEvent(mia.getUniqueId(), false, 0, VanishChangedEvent.Cause.COMMAND));
        everyoneSees("psm1000Alex: Player Alex", "psm1000Mia: Player Mia");
    }
}

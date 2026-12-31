// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.scoreboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.api.SidebarProvider;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

class SidebarManagerTest {

    private final List<Player> online = new ArrayList<>();
    private final List<Runnable> next = new ArrayList<>();
    private final Map<Player, View> views = new HashMap<>();
    private final List<Player> asked = new ArrayList<>();
    private final PlayerBoards boards = mock(PlayerBoards.class);
    private List<Component> lines = List.of(Component.text("Rank"), Component.text("Admin"));
    private Component title = Component.text("PRISMARIN");
    private Runnable timer;
    private SidebarManager sidebar;

    @BeforeAll
    static void criteriaNeedAServer() throws ClassNotFoundException {
        try (MockedStatic<Bukkit> server = mockStatic(Bukkit.class)) {
            Class.forName(Criteria.class.getName());
        }
    }

    @BeforeEach
    void setUp() {
        PrismarinCorePlugin plugin = mock(PrismarinCorePlugin.class);
        Server server = mock(Server.class);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.getScheduler()).thenReturn(scheduler);
        when(server.getOnlinePlayers()).thenAnswer(call -> List.copyOf(online));
        when(scheduler.runTaskTimer(any(), any(Runnable.class), anyLong(), anyLong())).thenAnswer(call -> {
            timer = call.getArgument(1);
            return mock(BukkitTask.class);
        });
        when(scheduler.runTask(any(), any(Runnable.class))).thenAnswer(call -> {
            next.add(call.getArgument(1));
            return mock(BukkitTask.class);
        });
        when(boards.board(any())).thenAnswer(call -> views.computeIfAbsent(call.getArgument(0),
                player -> new View()).board);
        sidebar = new SidebarManager(plugin, boards, mock(LocaleService.class), mock(ProfileService.class));
        sidebar.register(new SidebarProvider() {
            @Override
            public Component title(Player player) {
                return title;
            }

            @Override
            public List<Component> lines(Player player) {
                asked.add(player);
                return lines;
            }
        });
        sidebar.start();
    }

    private Player join() {
        Player player = mock(Player.class);
        UUID uuid = new UUID(0L, online.size());
        when(player.getUniqueId()).thenReturn(uuid);
        when(player.isOnline()).thenAnswer(call -> online.contains(player));
        online.add(player);
        sidebar.handleJoin(player);
        return player;
    }

    private void tick() {
        List<Runnable> due = List.copyOf(next);
        next.clear();
        due.forEach(Runnable::run);
        timer.run();
    }

    private void ticks(int count) {
        for (int tick = 0; tick < count; tick++) {
            tick();
        }
    }

    @Test
    void aPlayerSeesHisSidebarOneTickAfterHeJoined() {
        Player player = join();

        tick();

        assertEquals(List.of("title PRISMARIN", "line-0=2", "line-0 Rank", "line-1=1", "line-1 Admin"),
                views.get(player).packets);
    }

    @Test
    void unchangedLinesAreNotSentAgain() {
        Player player = join();
        tick();
        views.get(player).packets.clear();

        ticks(20);
        assertEquals(List.of(), views.get(player).packets);

        lines = List.of(Component.text("Rank"), Component.text("Player"));
        ticks(10);
        assertEquals(List.of("line-1 Player"), views.get(player).packets);
    }

    @Test
    void aMovingTitleSendsNothingButTheTitle() {
        Player player = join();
        tick();
        views.get(player).packets.clear();

        title = Component.text("PRISMARIN!");
        ticks(10);

        assertEquals(List.of("title PRISMARIN!"), views.get(player).packets);
    }

    @Test
    void anAddedLineAndARemovedLineReachThePlayer() {
        Player player = join();
        tick();
        views.get(player).packets.clear();

        lines = List.of(Component.text("Rank"), Component.text("Admin"), Component.text("Coins"));
        sidebar.refresh(player);
        assertEquals(List.of("line-0=3", "line-1=2", "line-2=1", "line-2 Coins"), views.get(player).packets);
        views.get(player).packets.clear();

        lines = List.of(Component.text("Rank"), Component.text("Admin"));
        sidebar.refresh(player);
        assertEquals(List.of("line-0=2", "line-1=1", "reset line-2"), views.get(player).packets);
    }

    @Test
    void thePlayersAreSpreadOverTheTicks() {
        for (int i = 0; i < 25; i++) {
            join();
        }
        ticks(10);

        for (int round = 0; round < 3; round++) {
            List<Player> seen = new ArrayList<>();
            for (int tick = 0; tick < 10; tick++) {
                asked.clear();
                tick();
                assertTrue(asked.size() <= 3, asked.size() + " in one tick");
                seen.addAll(asked);
            }
            assertEquals(online.size(), seen.size());
            assertEquals(new HashSet<>(online), new HashSet<>(seen));
        }
    }

    private static final class View {

        private final Scoreboard board = mock(Scoreboard.class);
        private final List<String> packets = new ArrayList<>();
        private final Map<String, Integer> scores = new HashMap<>();
        private final Map<String, Component> texts = new HashMap<>();
        private Objective objective;
        private Component title;

        private View() {
            when(board.getObjective(anyString())).thenAnswer(call -> objective);
            when(board.registerNewObjective(anyString(), (Criteria) any(), any(Component.class)))
                    .thenAnswer(call -> {
                        packets.add("title " + plain(title = call.getArgument(2)));
                        return objective = objective();
                    });
            doAnswer(call -> {
                String entry = call.getArgument(0);
                scores.remove(entry);
                texts.remove(entry);
                packets.add("reset " + entry);
                return null;
            }).when(board).resetScores(anyString());
        }

        private Objective objective() {
            Objective created = mock(Objective.class);
            when(created.displayName()).thenAnswer(call -> title);
            doAnswer(call -> {
                packets.add("title " + plain(title = call.getArgument(0)));
                return null;
            }).when(created).displayName(any());
            when(created.getScore(anyString())).thenAnswer(call -> score(call.getArgument(0)));
            return created;
        }

        private Score score(String entry) {
            Score score = mock(Score.class);
            when(score.getScore()).thenAnswer(call -> scores.getOrDefault(entry, 0));
            when(score.customName()).thenAnswer(call -> texts.get(entry));
            doAnswer(call -> {
                scores.put(entry, call.getArgument(0));
                packets.add(entry + "=" + call.getArgument(0));
                return null;
            }).when(score).setScore(anyInt());
            doAnswer(call -> {
                texts.put(entry, call.getArgument(0));
                packets.add(entry + " " + plain(call.getArgument(0)));
                return null;
            }).when(score).customName(any());
            return score;
        }

        private static String plain(Component text) {
            return PlainTextComponentSerializer.plainText().serialize(text);
        }
    }
}

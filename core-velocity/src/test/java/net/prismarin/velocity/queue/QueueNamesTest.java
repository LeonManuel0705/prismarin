// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.queue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import net.prismarin.api.player.NetworkPlayer;
import net.prismarin.api.player.PlayerApi;
import net.prismarin.api.player.PlayerService;
import net.prismarin.api.player.RankDisplay;
import net.prismarin.shared.event.SimpleEventBus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.helpers.NOPLogger;

class QueueNamesTest {

    private static final UUID LEADER = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID MEMBER = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final UUID STAFF = UUID.fromString("00000000-0000-0000-0000-00000000000c");

    private final ProxyServer proxy = mock(ProxyServer.class);
    private final PlayerService players = mock(PlayerService.class);
    private QueueManager queue;

    @BeforeEach
    void setUp() {
        Player leader = mock(Player.class);
        when(leader.getUniqueId()).thenReturn(LEADER);
        when(leader.getUsername()).thenReturn("RealLeader");
        when(proxy.getPlayer(LEADER)).thenReturn(Optional.of(leader));
        when(players.online(LEADER)).thenReturn(Optional.of(new NetworkPlayer(LEADER, "RealLeader", "Ghost",
                Locale.ENGLISH, "lobby", "", true, false, RankDisplay.NONE, RankDisplay.NONE, 0, 0L,
                NetworkPlayer.Source.LOCAL)));
        when(players.revealsRealName(MEMBER, LEADER)).thenReturn(false);
        when(players.revealsRealName(STAFF, LEADER)).thenReturn(true);
        PlayerApi.register(players);
        queue = new QueueManager(new Object(), proxy, NOPLogger.NOP_LOGGER, null, null, null, new SimpleEventBus(),
                QueueSettings.standard(), Path.of(QueueSettings.FILE_NAME), Clock.systemUTC());
    }

    @AfterEach
    void tearDown() {
        PlayerApi.unregister();
    }

    @Test
    void partyMembersSeeTheNickOfTheirLeader() {
        assertEquals("Ghost", queue.shownTo(MEMBER, LEADER));
    }

    @Test
    void staffWhoMaySeeRealNamesSeeTheRealName() {
        assertEquals("RealLeader", queue.shownTo(STAFF, LEADER));
        assertEquals("RealLeader", queue.nameOf(LEADER));
    }
}

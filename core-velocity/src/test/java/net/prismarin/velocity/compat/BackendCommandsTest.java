// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.gson.JsonObject;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.proxy.server.ServerInfo;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import net.prismarin.shared.network.CommandReports;
import net.prismarin.velocity.admin.ModerationChannel;
import net.prismarin.velocity.admin.VanishRegistry;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BackendCommandsTest {

    private static final UUID CARRIER = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final UUID THIRD = UUID.fromString("00000000-0000-0000-0000-00000000000c");

    private final AtomicLong now = new AtomicLong(1_000_000L);
    private ModerationChannel channel;
    private BackendCommands backends;

    @BeforeEach
    void setUp() {
        channel = new ModerationChannel(new VanishRegistry(), new PlayerLocaleRegistry());
        backends = new BackendCommands(channel, now::get);
        backends.watch(List.of("msg", "tell", "f", "party"));
    }

    @Test
    void aReportOnlyKeepsTheCommandsPrismarinWatches() {
        backends.report("survival", CommandReports.report(CARRIER, List.of("msg", "warp", "f")));

        assertTrue(backends.owned("survival", "msg"));
        assertTrue(backends.owned("survival", "f"));
        assertFalse(backends.owned("survival", "warp"));
        assertFalse(backends.owned("lobby", "msg"));
        assertEquals(Map.of("survival", Set.of("f", "msg")), backends.reports());
    }

    @Test
    void aNewReportReplacesTheOldOneAndGarbageCountsAsNothing() {
        backends.report("survival", CommandReports.report(CARRIER, List.of("msg")));
        JsonObject garbage = new JsonObject();
        garbage.addProperty("labels", "msg");

        backends.report("survival", garbage);

        assertFalse(backends.owned("survival", "msg"));
        assertEquals(Map.of(), backends.reports());
    }

    @Test
    void nothingIsAskedWhileNoCommandWantsToStepBack() {
        BackendCommands idle = new BackendCommands(new ModerationChannel(new VanishRegistry(),
                new PlayerLocaleRegistry()), now::get);

        assertTrue(idle.query(CARRIER, "survival", true).isEmpty());
    }

    @Test
    void theChannelOnlyAcceptsAReportCarriedByThePlayerItNames() {
        receive("survival", CARRIER, CommandReports.report(OTHER, List.of("msg")));
        assertFalse(backends.owned("survival", "msg"));

        receive("survival", CARRIER, CommandReports.report(CARRIER, List.of("msg")));
        assertTrue(backends.owned("survival", "msg"));
    }

    @Test
    void aServerIsAskedOnceUntilItAnswersOrFiveSecondsPass() {
        assertTrue(backends.query(CARRIER, "survival", true).isPresent());
        assertTrue(backends.query(OTHER, "survival", true).isEmpty());
        assertTrue(backends.query(OTHER, "lobby", false).isPresent());

        now.addAndGet(BackendCommands.ANSWER_MILLIS - 1);
        assertTrue(backends.query(OTHER, "survival", false).isEmpty());
        now.addAndGet(1L);

        JsonObject query = backends.query(OTHER, "survival", false).orElseThrow();
        assertEquals(CommandReports.QUERY, query.get("type").getAsString());
        assertEquals(OTHER.toString(), query.get("uuid").getAsString());
        assertEquals(Set.of("msg", "tell", "f", "party"), CommandReports.labels(query.get("labels")));
    }

    @Test
    void theMinuteCountsFromTheLastAnswer() {
        assertTrue(backends.query(CARRIER, "survival", true).isPresent());
        now.addAndGet(30_000L);
        backends.report("survival", CommandReports.report(CARRIER, List.of("msg")));

        now.addAndGet(BackendCommands.ASK_AGAIN_MILLIS - 1);
        assertTrue(backends.query(OTHER, "survival", false).isEmpty());
        now.addAndGet(1L);
        assertTrue(backends.query(OTHER, "survival", false).isPresent());
    }

    @Test
    void aQuestionLeftUnansweredVoidsTheOldAnswer() {
        backends.report("survival", CommandReports.report(CARRIER, List.of("msg")));
        now.addAndGet(BackendCommands.ASK_AGAIN_MILLIS);
        assertTrue(backends.query(OTHER, "survival", false).isPresent());

        now.addAndGet(BackendCommands.ANSWER_MILLIS - 1);
        assertTrue(backends.owned("survival", "msg"));
        now.addAndGet(1L);
        assertFalse(backends.owned("survival", "msg"));
        assertEquals(Map.of(), backends.reports());

        assertTrue(backends.query(THIRD, "survival", false).isPresent());
        assertFalse(backends.owned("survival", "msg"));
        backends.report("survival", CommandReports.report(THIRD, List.of("msg")));
        assertTrue(backends.owned("survival", "msg"));
    }

    @Test
    void aCarrierThatLeavesBeforeAnsweringHandsTheQuestionToTheNextPlayer() {
        ServerConnection first = connect(CARRIER, "survival", THIRD);
        verify(first).sendPluginMessage(eq(ModerationChannel.ID), any(byte[].class));
        connect(CARRIER, "lobby");
        ServerConnection second = connect(OTHER, "survival", THIRD);
        verify(second).sendPluginMessage(eq(ModerationChannel.ID), any(byte[].class));

        ServerConnection third = connect(CARRIER, "factions", THIRD);
        verify(third).sendPluginMessage(eq(ModerationChannel.ID), any(byte[].class));
        backends.onDisconnect(new DisconnectEvent(third.getPlayer(), DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN));
        ServerConnection fourth = connect(OTHER, "factions", THIRD);
        verify(fourth).sendPluginMessage(eq(ModerationChannel.ID), any(byte[].class));
        ServerConnection fifth = connect(CARRIER, "factions", OTHER);
        verify(fifth, never()).sendPluginMessage(eq(ModerationChannel.ID), any(byte[].class));
    }

    @Test
    void anAnswerVoidedByAnUnansweredQuestionStaysVoidWhenItsCarrierLeaves() {
        backends.report("survival", CommandReports.report(CARRIER, List.of("msg")));
        backends.report("factions", CommandReports.report(CARRIER, List.of("f")));
        backends.report("plots", CommandReports.report(CARRIER, List.of("msg")));
        now.addAndGet(BackendCommands.ASK_AGAIN_MILLIS);
        connect(OTHER, "survival", THIRD);
        ServerConnection factions = connect(CARRIER, "factions", THIRD);
        now.addAndGet(BackendCommands.ANSWER_MILLIS);
        assertFalse(backends.owned("survival", "msg"));
        assertFalse(backends.owned("factions", "f"));

        connect(OTHER, "lobby", THIRD);
        backends.onDisconnect(new DisconnectEvent(factions.getPlayer(), DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN));

        assertFalse(backends.owned("survival", "msg"));
        assertFalse(backends.owned("factions", "f"));
        assertEquals(Map.of("plots", Set.of("msg")), backends.reports());

        connect(THIRD, "plots", OTHER);
        now.addAndGet(1L);
        connect(THIRD, "lobby", OTHER);
        assertTrue(backends.owned("plots", "msg"));
    }

    @Test
    void aServerThatNeverAnswersIsAskedOnceAMinuteButAgainAfterARestart() {
        for (int question = 0; question < BackendCommands.SILENT_QUESTIONS; question++) {
            assertTrue(backends.query(CARRIER, "minigames", false).isPresent(), "question " + question);
            now.addAndGet(BackendCommands.ANSWER_MILLIS);
        }
        assertTrue(backends.query(OTHER, "minigames", false).isEmpty());
        now.addAndGet(BackendCommands.SILENT_ASK_MILLIS - BackendCommands.ANSWER_MILLIS - 1);
        assertTrue(backends.query(OTHER, "minigames", false).isEmpty());
        now.addAndGet(1L);
        assertTrue(backends.query(OTHER, "minigames", false).isPresent());
        now.addAndGet(BackendCommands.ANSWER_MILLIS);
        assertTrue(backends.query(THIRD, "minigames", false).isEmpty());

        ServerConnection restarted = connect(THIRD, "minigames");
        verify(restarted).sendPluginMessage(eq(ModerationChannel.ID), any(byte[].class));
        backends.report("minigames", CommandReports.report(THIRD, List.of("party")));
        assertTrue(backends.owned("minigames", "party"));

        now.addAndGet(BackendCommands.ASK_AGAIN_MILLIS);
        assertTrue(backends.query(OTHER, "minigames", false).isPresent());
        now.addAndGet(BackendCommands.ANSWER_MILLIS);
        assertFalse(backends.owned("minigames", "party"));
        assertTrue(backends.query(CARRIER, "minigames", false).isPresent());
    }

    @Test
    void theFirstPlayerOnAnEmptyServerAsksAgainWhileTheOldAnswerHolds() {
        backends.report("survival", CommandReports.report(CARRIER, List.of("msg")));
        now.addAndGet(10_000L);

        ServerConnection crowded = connect(OTHER, "survival", THIRD);
        verify(crowded, never()).sendPluginMessage(eq(ModerationChannel.ID), any(byte[].class));
        ServerConnection empty = connect(OTHER, "survival");
        verify(empty).sendPluginMessage(eq(ModerationChannel.ID), any(byte[].class));
        assertTrue(backends.owned("survival", "msg"));
    }

    private ServerConnection connect(UUID id, String server, UUID... others) {
        Player player = player(id);
        ServerConnection connection = mock(ServerConnection.class);
        when(connection.getPlayer()).thenReturn(player);
        when(connection.getServerInfo()).thenReturn(new ServerInfo(server,
                InetSocketAddress.createUnresolved("localhost", 25566)));
        List<Player> players = new ArrayList<>(List.of(player));
        for (UUID other : others) {
            players.add(player(other));
        }
        RegisteredServer registered = mock(RegisteredServer.class);
        when(registered.getPlayersConnected()).thenReturn(players);
        when(connection.getServer()).thenReturn(registered);
        when(player.getCurrentServer()).thenReturn(Optional.of(connection));
        backends.onServerPostConnect(new ServerPostConnectEvent(player, null));
        return connection;
    }

    private static Player player(UUID id) {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(id);
        return player;
    }

    private void receive(String server, UUID carrierId, JsonObject message) {
        Player carrier = mock(Player.class);
        when(carrier.getUniqueId()).thenReturn(carrierId);
        ServerConnection connection = mock(ServerConnection.class);
        when(connection.getPlayer()).thenReturn(carrier);
        when(connection.getServerInfo()).thenReturn(new ServerInfo(server,
                InetSocketAddress.createUnresolved("localhost", 25566)));
        channel.onPluginMessage(new PluginMessageEvent(connection, carrier, ModerationChannel.ID,
                message.toString().getBytes(StandardCharsets.UTF_8)));
    }
}

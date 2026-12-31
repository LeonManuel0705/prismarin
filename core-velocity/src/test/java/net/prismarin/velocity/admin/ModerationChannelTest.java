// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ServerConnection;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.prismarin.shared.player.PlayerWire;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ModerationChannelTest {

    private static final UUID CARRIER = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-00000000000b");

    private final VanishRegistry vanish = new VanishRegistry();
    private final OperatorRegistry operators = new OperatorRegistry();
    private final ServerConnection connection = mock(ServerConnection.class);
    private final Player carrier = mock(Player.class);
    private ModerationChannel channel;

    @BeforeEach
    void setUp() {
        when(carrier.getUniqueId()).thenReturn(CARRIER);
        when(connection.getPlayer()).thenReturn(carrier);
        channel = new ModerationChannel(vanish, new PlayerLocaleRegistry());
        channel.trustOperators(operators);
    }

    private void receive(String type, UUID subject, String field) {
        JsonObject message = new JsonObject();
        message.addProperty("type", type);
        message.addProperty("uuid", subject.toString());
        message.addProperty(field, true);
        channel.onPluginMessage(new PluginMessageEvent(connection, mock(Player.class), ModerationChannel.ID,
                message.toString().getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void aServerOnlyReportsOperatorAndVanishForThePlayerWhoCarriesTheMessage() {
        receive("operator", OTHER, "op");
        receive("vanish", OTHER, "vanished");

        assertFalse(operators.operator(OTHER));
        assertFalse(vanish.vanished(OTHER));
    }

    @Test
    void theCarrierReportsHisOwnState() {
        receive("operator", CARRIER, "op");
        receive("vanish", CARRIER, "vanished");

        assertTrue(operators.operator(CARRIER));
        assertTrue(vanish.vanished(CARRIER));
    }

    private void kick(UUID subject, String reason) {
        JsonObject message = new JsonObject();
        message.addProperty("type", ModerationChannel.PLAYTIME_KICK);
        message.addProperty("uuid", subject.toString());
        if (reason != null) {
            message.addProperty("reason", reason);
        }
        channel.onPluginMessage(new PluginMessageEvent(connection, mock(Player.class), ModerationChannel.ID,
                message.toString().getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void aPlaytimeKickTakesTheCarrierOffTheNetworkWithTheServersText() {
        Component reason = Component.text("Take a break");

        kick(CARRIER, GsonComponentSerializer.gson().serialize(reason));

        verify(carrier).disconnect(reason);
    }

    @Test
    void aPlaytimeKickForSomeoneElseIsIgnored() {
        kick(OTHER, GsonComponentSerializer.gson().serialize(Component.text("x")));

        verify(carrier, never()).disconnect(any());
    }

    @Test
    void aMissingOrHugeReasonDisconnectsWithoutText() {
        kick(CARRIER, null);
        kick(CARRIER, "x".repeat(40_000));

        verify(carrier, times(2)).disconnect(Component.empty());
    }

    private void state(UUID subject, String nick) {
        JsonObject message = new PlayerWire.State("world", nick).toJson();
        message.addProperty("type", PlayerWire.STATE);
        message.addProperty("uuid", subject.toString());
        channel.onPluginMessage(new PluginMessageEvent(connection, mock(Player.class), ModerationChannel.ID,
                message.toString().getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void anArrivalNamesTheTabListPluginOfTheProxy() {
        List<String> told = new ArrayList<>();
        when(carrier.getCurrentServer()).thenReturn(Optional.of(connection));
        when(connection.sendPluginMessage(any(), any(byte[].class))).thenAnswer(call -> told.add(JsonParser
                .parseString(new String(call.<byte[]>getArgument(1), StandardCharsets.UTF_8)).getAsJsonObject()
                .get("tablist-rival").getAsString()));

        channel.onServerPostConnect(new ServerPostConnectEvent(carrier, null));
        channel.tablistRival("TAB");
        channel.onServerPostConnect(new ServerPostConnectEvent(carrier, null));

        assertEquals(List.of("", "TAB"), told);
    }

    @Test
    void aServerThatWasReloadedHearsWhatItKnewAboutThePlayersOnIt() {
        List<JsonObject> told = new ArrayList<>();
        List<Player> reloads = new ArrayList<>();
        when(carrier.getCurrentServer()).thenReturn(Optional.of(connection));
        when(connection.sendPluginMessage(any(), any(byte[].class))).thenAnswer(call -> told.add(JsonParser
                .parseString(new String(call.<byte[]>getArgument(1), StandardCharsets.UTF_8)).getAsJsonObject()));
        channel.tablistRival("TAB");

        receive("reloaded", CARRIER, "x");
        channel.handleReloads(reloads::add);
        receive("reloaded", OTHER, "x");
        receive("reloaded", CARRIER, "x");
        when(carrier.getCurrentServer()).thenReturn(Optional.of(mock(ServerConnection.class)));
        receive("reloaded", CARRIER, "x");

        assertEquals(List.of(carrier), reloads);
        assertEquals(2, told.size());
        assertEquals("arrival", told.getLast().get("type").getAsString());
        assertEquals(CARRIER.toString(), told.getLast().get("uuid").getAsString());
        assertEquals("TAB", told.getLast().get("tablist-rival").getAsString());
    }

    @Test
    void theNickOfAPlayerIsKnownUntilTheyLeave() {
        state(CARRIER, "Fox");
        state(OTHER, "Wolf");
        assertEquals(Optional.of(CARRIER), channel.nicks().ownerOf("fox"));
        assertEquals(Optional.empty(), channel.nicks().ownerOf("wolf"));

        channel.onDisconnect(new DisconnectEvent(carrier, DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN));

        assertEquals(Optional.empty(), channel.nicks().nickOf(CARRIER));
        assertFalse(channel.nicks().withoutNick(CARRIER));
    }
}

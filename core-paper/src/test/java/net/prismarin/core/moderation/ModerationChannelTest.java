// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.moderation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.papermc.paper.configuration.ServerConfiguration;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.prismarin.core.PrismarinCorePlugin;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ModerationChannelTest {

    @ParameterizedTest
    @CsvSource({"false, true, true", "true, true, true", "false, false, true", "true, false, false"})
    void onlyAServerThatPlayersJoinDirectlyHearsTheirClients(boolean onlineMode, boolean proxy, boolean expected) {
        Server server = mock(Server.class);
        ServerConfiguration configuration = mock(ServerConfiguration.class);
        when(server.getOnlineMode()).thenReturn(onlineMode);
        when(server.getServerConfig()).thenReturn(configuration);
        when(configuration.isProxyEnabled()).thenReturn(proxy);

        assertEquals(expected, ModerationChannel.comesFromProxy(server));
    }

    @Test
    void anArrivalNamesTheTabListPluginAndAnOlderProxyNamesNone() {
        assertNull(ModerationChannel.tablistRival(arrival("{}")));
        assertEquals("", ModerationChannel.tablistRival(arrival("{\"tablist-rival\":\"\"}")));
        assertEquals("TAB", ModerationChannel.tablistRival(arrival("{\"tablist-rival\":\"TAB\"}")));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void afterAReloadTheServerAsksTheProxyAboutEveryPlayer(boolean behindAProxy) {
        PrismarinCorePlugin plugin = mock(PrismarinCorePlugin.class);
        Server server = mock(Server.class);
        ServerConfiguration configuration = mock(ServerConfiguration.class);
        Player steve = mock(Player.class);
        Player alex = mock(Player.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.getOnlineMode()).thenReturn(true);
        when(server.getServerConfig()).thenReturn(configuration);
        when(configuration.isProxyEnabled()).thenReturn(behindAProxy);
        doReturn(List.of(steve, alex)).when(server).getOnlinePlayers();
        List<String> sent = new ArrayList<>();
        for (Player player : List.of(steve, alex)) {
            when(player.getUniqueId()).thenReturn(UUID.randomUUID());
            doAnswer(call -> sent.add(new String(call.<byte[]>getArgument(2), StandardCharsets.UTF_8)))
                    .when(player).sendPluginMessage(eq(plugin), eq(ModerationChannel.ID), any(byte[].class));
        }

        new ModerationChannel(plugin, null, null, null, null, null).askAgain();

        List<String> expected = new ArrayList<>();
        for (Player player : behindAProxy ? List.of(steve, alex) : List.<Player>of()) {
            expected.add("{\"type\":\"reloaded\",\"uuid\":\"" + player.getUniqueId() + "\"}");
        }
        assertEquals(expected, sent);
    }

    private static JsonObject arrival(String json) {
        return JsonParser.parseString(json).getAsJsonObject();
    }
}

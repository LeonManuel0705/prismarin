// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.moderation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.papermc.paper.configuration.ServerConfiguration;
import org.bukkit.Server;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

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

    private static JsonObject arrival(String json) {
        return JsonParser.parseString(json).getAsJsonObject();
    }
}

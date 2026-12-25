// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import com.destroystokyo.paper.profile.PlayerProfile;
import io.papermc.paper.event.player.PlayerServerFullCheckEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.prismarin.api.brand.Branding;
import net.prismarin.api.economy.Currency;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.core.permission.LoginPermissions;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.config.SqlSettings;
import org.bukkit.Server;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;

class QueueBypassListenerTest {

    private final UUID player = UUID.randomUUID();
    private final Set<String> granted = new HashSet<>();
    private final List<String> asked = new ArrayList<>();
    private final Server server = mock(Server.class);
    private final List<NetworkServer> servers = new ArrayList<>();
    private QueueBypassListener listener;

    @BeforeEach
    void setUp() {
        when(server.getPluginManager()).thenReturn(mock(PluginManager.class));
        when(server.getOperators()).thenReturn(Set.of());
        servers.add(new NetworkServer("BW-1", "BW-1", "127.0.0.1", 25570, "bedwars", Map.of()));
        CoreConfig config = new CoreConfig("BW-1", CoreConfig.StorageMode.LOCAL, "", "", false, "", 0, "", "de",
                Branding.DEFAULT, List.of(Currency.COINS), Currency.COINS, Map.of(), Map.of(), true,
                SqlSettings.DEFAULT);
        ServerDirectory directory = new ServerDirectory() {
            @Override
            public List<NetworkServer> servers() {
                return servers;
            }

            @Override
            public Optional<NetworkServer> byName(String name) {
                return servers.stream().filter(found -> found.name().equals(name)).findFirst();
            }
        };
        LoginPermissions permissions = new LoginPermissions(server, (uuid, node) -> {
            asked.add(node);
            return uuid.equals(player) && granted.contains(node) ? Optional.of(true) : Optional.empty();
        });
        listener = new QueueBypassListener(config, directory, permissions);
    }

    private PlayerServerFullCheckEvent fullCheck(boolean full) {
        PlayerProfile profile = mock(PlayerProfile.class, withSettings().mockMaker(MockMakers.PROXY));
        when(profile.getId()).thenReturn(player);
        return new PlayerServerFullCheckEvent(profile, Component.text("full"), full);
    }

    @Test
    void nodesCoverEverythingServerAndGroup() {
        assertEquals(List.of("prismarin.queue.bypass", "prismarin.queue.bypass.bw-1",
                "prismarin.queue.bypass.bedwars"), listener.bypassPermissions());
    }

    @Test
    void nodesSkipMissingGroup() {
        servers.clear();
        assertEquals(List.of("prismarin.queue.bypass", "prismarin.queue.bypass.bw-1"), listener.bypassPermissions());
    }

    @Test
    void groupBypassLetsPlayerIntoFullServer() {
        granted.add("prismarin.queue.bypass.bedwars");
        PlayerServerFullCheckEvent event = fullCheck(true);
        listener.onFullCheck(event);
        assertTrue(event.isAllowed());
    }

    @Test
    void withoutBypassServerStaysFull() {
        PlayerServerFullCheckEvent event = fullCheck(true);
        listener.onFullCheck(event);
        assertFalse(event.isAllowed());
    }

    @Test
    void roomLeftAsksNothing() {
        PlayerServerFullCheckEvent event = fullCheck(false);
        listener.onFullCheck(event);
        assertTrue(event.isAllowed());
        assertTrue(asked.isEmpty());
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.spawn;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.logging.Logger;
import net.prismarin.api.brand.Branding;
import net.prismarin.api.economy.Currency;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.api.LobbySpawnProvider;
import net.prismarin.core.travel.TravelArrivals;
import net.prismarin.core.travel.TravelService;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.config.SqlSettings;
import net.prismarin.shared.event.SimpleEventBus;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PaperSpawnsTest {

    @TempDir
    Path directory;

    private final World lobby = mock(World.class);
    private final Location lobbySpawn = new Location(lobby, 0.5, 80, 0.5);
    private final Player player = mock(Player.class);
    private final LobbySpawnRegistry lobbies = new LobbySpawnRegistry();
    private PaperSpawns spawns;

    @BeforeEach
    void setUp() {
        PrismarinCorePlugin plugin = mock(PrismarinCorePlugin.class);
        Server server = mock(Server.class);
        when(plugin.getDataFolder()).thenReturn(directory.toFile());
        when(plugin.getServer()).thenReturn(server);
        when(plugin.getLogger()).thenReturn(Logger.getLogger(PaperSpawnsTest.class.getName()));
        when(server.getWorld("lobby")).thenReturn(lobby);
        when(server.getWorlds()).thenReturn(List.of(lobby));
        when(lobby.getName()).thenReturn("lobby");
        when(player.getWorld()).thenReturn(lobby);
        ServerDirectory servers = new ServerDirectory() {
            @Override
            public List<NetworkServer> servers() {
                return List.of();
            }

            @Override
            public Optional<NetworkServer> byName(String name) {
                return Optional.empty();
            }
        };
        CoreConfig config = new CoreConfig("lobby-1", CoreConfig.StorageMode.LOCAL, "", "", false, "", 0, "", "en",
                Branding.DEFAULT, List.of(Currency.COINS), Currency.COINS, Map.of(), Map.of(), true,
                SqlSettings.DEFAULT);
        spawns = new PaperSpawns(plugin, new SpawnStore(new JsonFileDocumentStore(directory)),
                mock(TravelService.class), mock(TravelArrivals.class), lobbies, servers, new SimpleEventBus(),
                mock(ExecutorService.class), config);
    }

    @Test
    void aLobbyThatDoesNotSetTheRespawnLeavesItToTheSpawnModule() {
        lobbies.register(lobby(false));
        PlayerRespawnEvent event = respawn();

        spawns.onRespawn(event);

        verify(event).setRespawnLocation(lobbySpawn);
    }

    @Test
    void aLobbyThatSetsTheRespawnKeepsIt() {
        lobbies.register(lobby(true));
        PlayerRespawnEvent event = respawn();

        spawns.onRespawn(event);

        verify(event, never()).setRespawnLocation(any());
    }

    private PlayerRespawnEvent respawn() {
        PlayerRespawnEvent event = mock(PlayerRespawnEvent.class);
        when(event.getPlayer()).thenReturn(player);
        when(event.getRespawnReason()).thenReturn(PlayerRespawnEvent.RespawnReason.DEATH);
        return event;
    }

    private LobbySpawnProvider lobby(boolean respawns) {
        return new LobbySpawnProvider() {
            @Override
            public boolean handles(World world) {
                return world == lobby;
            }

            @Override
            public boolean handlesRespawn(World world) {
                return respawns && handles(world);
            }

            @Override
            public Optional<Location> spawn(Player player, World world) {
                return Optional.of(lobbySpawn);
            }

            @Override
            public void setSpawn(Player player, String[] args) {
            }
        };
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.importer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.api.LobbySpawnProvider;
import net.prismarin.core.spawn.LobbySpawnRegistry;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PaperImportHostTest {

    @TempDir
    Path directory;

    private final World world = world("world", EssentialsFolder.WORLD);
    private final World hub = world("hub", EssentialsFolder.HUB);
    private final LobbySpawnRegistry lobbies = new LobbySpawnRegistry();
    private PaperImportHost host;

    @BeforeEach
    void setUp() {
        PrismarinCorePlugin plugin = mock(PrismarinCorePlugin.class);
        Server server = mock(Server.class);
        when(plugin.getServer()).thenReturn(server);
        when(plugin.getDataFolder()).thenReturn(directory.resolve("plugins/PrismarinCore").toFile());
        when(server.getWorlds()).thenReturn(List.of(world, hub));
        host = new PaperImportHost(plugin, lobbies);
    }

    @Test
    void theEssentialsFolderIsLookedUpBesideTheOwnFolder() {
        assertEquals(directory.resolve("plugins").toAbsolutePath(), host.pluginsFolder());
    }

    @Test
    void theLoadedWorldsKeepTheirOrder() {
        ImportWorlds worlds = host.worlds();

        assertEquals(List.of(new ImportWorlds.Loaded(EssentialsFolder.WORLD, "world"),
                new ImportWorlds.Loaded(EssentialsFolder.HUB, "hub")), worlds.loaded());
        assertTrue(worlds.main("world"));
        assertFalse(worlds.lobbyServer());
        assertFalse(worlds.lobby("hub"));
    }

    @Test
    void theLobbyPluginNamesItsWorlds() {
        lobbies.register(new LobbySpawnProvider() {
            @Override
            public boolean handles(World asked) {
                return asked == hub;
            }

            @Override
            public boolean handlesRespawn(World asked) {
                return handles(asked);
            }

            @Override
            public Optional<Location> spawn(Player player, World asked) {
                return Optional.empty();
            }

            @Override
            public void setSpawn(Player player, String[] args) {
            }
        });

        ImportWorlds worlds = host.worlds();

        assertTrue(worlds.lobbyServer());
        assertTrue(worlds.lobby("hub"));
        assertFalse(worlds.lobby("world"));
    }

    private static World world(String name, UUID id) {
        World world = mock(World.class);
        when(world.getName()).thenReturn(name);
        when(world.getUID()).thenReturn(id);
        return world;
    }
}

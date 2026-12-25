// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.spawn;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.logging.Logger;
import net.prismarin.api.brand.Branding;
import net.prismarin.api.economy.Currency;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.travel.TravelArrivals;
import net.prismarin.core.travel.TravelRequest;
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
import org.bukkit.event.player.PlayerTeleportEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

class PaperSpawnsDefaultWorldTest {

    private static final NetworkLocation HUB_SPAWN = new NetworkLocation("survival-1", "hub", 5.5, 90, 5.5, 180f, 0f);

    @TempDir
    Path directory;

    private final Server server = mock(Server.class);
    private final World world = world("world");
    private final World nether = world("world_nether");
    private final World hub = world("hub");
    private final Player player = mock(Player.class);
    private final TravelService travel = mock(TravelService.class);
    private final TravelArrivals arrivals = mock(TravelArrivals.class);
    private SpawnStore store;

    @BeforeEach
    void setUp() {
        when(server.getWorlds()).thenReturn(List.of(world, nether, hub));
        when(player.getWorld()).thenReturn(world);
        when(travel.serverId()).thenReturn("survival-1");
        when(travel.group()).thenReturn("survival");
        store = new SpawnStore(new JsonFileDocumentStore(directory));
        store.set(HUB_SPAWN);
    }

    @Test
    void itsSpawnCountsInWorldsWithoutTheirOwn() throws IOException {
        PaperSpawns spawns = spawns("default-world: hub\n");

        assertEquals(HUB_SPAWN, spawnCommand(spawns));
        assertEquals(at(hub, HUB_SPAWN), arrival());
        assertEquals(at(hub, HUB_SPAWN), respawn(spawns, PlayerRespawnEvent.RespawnReason.DEATH));
        assertEquals(at(hub, HUB_SPAWN), respawn(spawns, PlayerRespawnEvent.RespawnReason.END_PORTAL));

        joins(true);

        verify(player).teleportAsync(at(hub, HUB_SPAWN), PlayerTeleportEvent.TeleportCause.PLUGIN);
    }

    @Test
    void theSpawnOfTheOwnWorldStillComesFirst() throws IOException {
        NetworkLocation own = new NetworkLocation("survival-1", "world_nether", 1.5, 70, 1.5, 0f, 0f);
        store.set(own);
        when(player.getWorld()).thenReturn(nether);
        PaperSpawns spawns = spawns("default-world: hub\n");

        assertEquals(own, spawnCommand(spawns));
        assertEquals(at(nether, own), respawn(spawns, PlayerRespawnEvent.RespawnReason.DEATH));
        assertEquals(at(hub, HUB_SPAWN), arrival());
    }

    @Test
    void withoutOneTheMainWorldCounts() throws IOException {
        PaperSpawns spawns = spawns("default-world: ''\n");

        assertEquals(new NetworkLocation("survival-1", "world", 0.5, 64, 0.5, 0f, 0f), spawnCommand(spawns));
        joins(true);
        PlayerRespawnEvent event = respawnEvent(PlayerRespawnEvent.RespawnReason.DEATH);
        spawns.onRespawn(event);

        verify(player, never()).teleportAsync(any(), any(PlayerTeleportEvent.TeleportCause.class));
        verify(event, never()).setRespawnLocation(any());
    }

    @Test
    void whileItIsNotLoadedTheMainWorldCounts() throws IOException {
        when(server.getWorld("hub")).thenReturn(null);
        PaperSpawns spawns = spawns("default-world: hub\n");
        spawns.reload();

        assertEquals("world", spawnCommand(spawns).world());

        when(server.getWorld("hub")).thenReturn(hub);
        assertEquals("hub", spawnCommand(spawns).world());
    }

    private PaperSpawns spawns(String settings) throws IOException {
        Files.writeString(directory.resolve("spawn.yml"), settings);
        PrismarinCorePlugin plugin = mock(PrismarinCorePlugin.class);
        when(plugin.getDataFolder()).thenReturn(directory.toFile());
        when(plugin.getServer()).thenReturn(server);
        when(plugin.getLogger()).thenReturn(Logger.getLogger(PaperSpawnsDefaultWorldTest.class.getName()));
        ExecutorService executor = mock(ExecutorService.class);
        doAnswer(invocation -> {
            invocation.<Runnable>getArgument(0).run();
            return null;
        }).when(executor).execute(any());
        CoreConfig config = new CoreConfig("survival-1", CoreConfig.StorageMode.LOCAL, "", "", false, "", 0, "", "en",
                Branding.DEFAULT, List.of(Currency.COINS), Currency.COINS, Map.of(), Map.of(), true,
                SqlSettings.DEFAULT);
        PaperSpawns spawns = new PaperSpawns(plugin, store, travel, arrivals, new LobbySpawnRegistry(),
                mock(ServerDirectory.class), new SimpleEventBus(), executor, config);
        spawns.start();
        return spawns;
    }

    private NetworkLocation spawnCommand(PaperSpawns spawns) {
        spawns.teleport(player, false, null);
        ArgumentCaptor<TravelRequest> request = ArgumentCaptor.forClass(TravelRequest.class);
        verify(travel, atLeastOnce()).request(eq(player), request.capture());
        return request.getValue().location().orElseThrow();
    }

    @SuppressWarnings("unchecked")
    private Location arrival() {
        ArgumentCaptor<Function<Player, Location>> spawn = ArgumentCaptor.forClass(Function.class);
        verify(travel).spawns(spawn.capture());
        return spawn.getValue().apply(player);
    }

    @SuppressWarnings("unchecked")
    private void joins(boolean first) {
        ArgumentCaptor<BiConsumer<Player, Boolean>> joined = ArgumentCaptor.forClass(BiConsumer.class);
        verify(arrivals).joinsWithoutArrival(joined.capture());
        joined.getValue().accept(player, first);
    }

    private Location respawn(PaperSpawns spawns, PlayerRespawnEvent.RespawnReason reason) {
        PlayerRespawnEvent event = respawnEvent(reason);
        spawns.onRespawn(event);
        ArgumentCaptor<Location> location = ArgumentCaptor.forClass(Location.class);
        verify(event).setRespawnLocation(location.capture());
        return location.getValue();
    }

    private PlayerRespawnEvent respawnEvent(PlayerRespawnEvent.RespawnReason reason) {
        PlayerRespawnEvent event = mock(PlayerRespawnEvent.class);
        when(event.getPlayer()).thenReturn(player);
        when(event.getRespawnReason()).thenReturn(reason);
        return event;
    }

    private World world(String name) {
        World world = mock(World.class);
        when(world.getName()).thenReturn(name);
        when(world.getSpawnLocation()).thenReturn(new Location(world, 0, 64, 0));
        when(server.getWorld(name)).thenReturn(world);
        return world;
    }

    private static Location at(World world, NetworkLocation place) {
        return new Location(world, place.x(), place.y(), place.z(), place.yaw(), place.pitch());
    }
}

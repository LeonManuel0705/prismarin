// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.travel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.prismarin.api.brand.Branding;
import net.prismarin.api.economy.Currency;
import net.prismarin.api.economy.EconomyResult;
import net.prismarin.api.economy.EconomyService;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.api.queue.QueueLeftEvent;
import net.prismarin.api.queue.QueueResult;
import net.prismarin.api.queue.QueueService;
import net.prismarin.api.queue.QueueStatus;
import net.prismarin.api.queue.QueueTarget;
import net.prismarin.api.server.NetworkConnector;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.api.teleport.TeleportKind;
import net.prismarin.api.teleport.TeleportedEvent;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.config.SqlSettings;
import net.prismarin.shared.event.SimpleEventBus;
import net.prismarin.shared.status.QueueingConnector;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TravelServiceTest {

    private static final NetworkLocation BASE = new NetworkLocation("survival-1", "world", 10.5, 64, 10.5, 0f, 0f);
    private static final NetworkLocation FARM = new NetworkLocation("survival-1", "world", 90.5, 64, 90.5, 0f, 0f);
    private static final NetworkLocation FAR = new NetworkLocation("far", "world", 1.5, 70, 1.5, 0f, 0f);
    private static final NetworkLocation FARTHER = new NetworkLocation("far", "world", 2.5, 70, 2.5, 0f, 0f);
    private static final QueueTarget FAR_QUEUE = QueueTarget.server("far");
    private static final TravelSettings INSTANT = new TravelSettings(0, 0, true, true, 0L, "coins");
    private static final TravelSettings PAID = new TravelSettings(0, 0, true, true, 50L, "coins");
    private static final TravelSettings STILL = new TravelSettings(3, 0, false, true, 0L, "coins");

    @TempDir
    Path directory;

    private final UUID uuid = UUID.randomUUID();
    private final Set<String> granted = new HashSet<>();
    private final List<String> said = new ArrayList<>();
    private final List<CompletableFuture<Boolean>> teleports = new ArrayList<>();
    private final List<Runnable> warmingUp = new ArrayList<>();
    private final List<TeleportedEvent> landed = new ArrayList<>();
    private final Background background = new Background();
    private final World world = world("world");
    private final World nether = world("world_nether");
    private final Player player = mock(Player.class);
    private final EconomyService economy = mock(EconomyService.class);
    private final QueueService queue = mock(QueueService.class);
    private final NetworkConnector direct = mock(NetworkConnector.class);
    private final Server server = mock(Server.class);
    private final SimpleEventBus events = new SimpleEventBus();
    private World standingIn = world;
    private boolean online = true;
    private JsonFileDocumentStore documents;
    private PendingTeleports pendings;
    private TravelService travel;

    @BeforeEach
    void setUp() {
        PrismarinCorePlugin plugin = mock(PrismarinCorePlugin.class);
        when(plugin.isEnabled()).thenReturn(true);
        when(plugin.getServer()).thenReturn(server);
        when(plugin.getLogger()).thenReturn(Logger.getLogger(TravelServiceTest.class.getName()));
        when(server.isPrimaryThread()).thenReturn(true);
        when(server.getWorld("world")).thenReturn(world);
        when(server.getWorld("world_nether")).thenReturn(nether);

        when(player.getUniqueId()).thenReturn(uuid);
        when(player.getName()).thenReturn("Alex");
        when(player.isOnline()).thenAnswer(invocation -> online);
        when(player.getWorld()).thenAnswer(invocation -> standingIn);
        when(player.locale()).thenReturn(Locale.ENGLISH);
        when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);
        when(player.hasPermission(anyString())).thenAnswer(invocation -> granted.contains(invocation.getArgument(0)));
        doAnswer(invocation -> said.add(PlainTextComponentSerializer.plainText()
                .serialize(invocation.getArgument(0)))).when(player).sendMessage(any(Component.class));
        when(player.teleportAsync(any(Location.class), any(PlayerTeleportEvent.TeleportCause.class)))
                .thenAnswer(invocation -> {
                    CompletableFuture<Boolean> teleport = new CompletableFuture<>();
                    teleports.add(teleport);
                    return teleport;
                });

        when(economy.enabled()).thenReturn(true);
        when(economy.currency("coins")).thenReturn(Optional.of(Currency.COINS));
        when(economy.balance(uuid, Currency.COINS)).thenReturn(CompletableFuture.completedFuture(1_000L));
        when(economy.withdraw(any(), any(), anyLong()))
                .thenReturn(CompletableFuture.completedFuture(EconomyResult.success(950L)));
        when(queue.leave(any(), any())).thenReturn(CompletableFuture.completedFuture(true));

        Warmups warmups = mock(Warmups.class);
        doAnswer(invocation -> {
            int seconds = invocation.getArgument(1);
            Runnable done = invocation.getArgument(4);
            if (seconds <= 0) {
                done.run();
            } else {
                warmingUp.add(done);
            }
            return null;
        }).when(warmups).start(any(), anyInt(), anyBoolean(), anyBoolean(), any());

        List<NetworkServer> servers = List.of(
                new NetworkServer("survival-1", "Survival 1", "127.0.0.1", 25566, "survival", Map.of()),
                new NetworkServer("far", "Far", "127.0.0.1", 25567, "far", Map.of()));
        ServerDirectory directory = new ServerDirectory() {
            @Override
            public List<NetworkServer> servers() {
                return servers;
            }

            @Override
            public Optional<NetworkServer> byName(String name) {
                return servers.stream().filter(found -> found.name().equalsIgnoreCase(name)).findFirst();
            }
        };
        CoreConfig config = new CoreConfig("survival-1", CoreConfig.StorageMode.LOCAL, "", "", false, "", 0, "", "en",
                Branding.DEFAULT, List.of(Currency.COINS), Currency.COINS, Map.of(), Map.of(), true,
                SqlSettings.DEFAULT);
        events.subscribe(TeleportedEvent.class, landed::add);
        documents = new JsonFileDocumentStore(this.directory);
        pendings = new PendingTeleports(documents);
        travel = new TravelService(plugin, config, directory,
                new QueueingConnector(direct, directory, () -> Optional.of(queue)), economy, events, new Keys(),
                mock(ProfileService.class), background, pendings, warmups);
    }

    @Test
    void twoClicksInOneTickTeleportAndChargeOnce() {
        granted.add(TravelService.PERMISSION_INSTANT);

        travel.request(player, home("base", BASE, PAID));
        travel.request(player, home("base", BASE, PAID));

        assertEquals(1, teleports.size());
        teleports.getFirst().complete(true);
        verify(economy, times(1)).withdraw(uuid, Currency.COINS, 50L);
        assertEquals(1, landed.size());

        travel.request(player, home("base", BASE, PAID));
        assertEquals(2, teleports.size());
    }

    @Test
    void everyEndOfATeleportLetsTheNextOneStart() {
        granted.add(TravelService.PERMISSION_INSTANT);

        travel.request(player, home("base", BASE, INSTANT));
        teleports.getFirst().completeExceptionally(new IllegalStateException("test"));
        assertTrue(said.contains("teleport.failed"));

        travel.request(player, home("base", BASE, INSTANT));
        assertEquals(2, teleports.size());
        travel.left(uuid);
        travel.request(player, home("farm", FARM, INSTANT));
        assertEquals(3, teleports.size());

        teleports.get(1).complete(true);
        travel.request(player, home("base", BASE, INSTANT));
        assertEquals(3, teleports.size());

        when(queue.join(uuid, FAR_QUEUE)).thenReturn(CompletableFuture.completedFuture(
                QueueResult.of(QueueStatus.NO_SERVER)));
        teleports.get(2).complete(true);
        travel.request(player, home("far", FAR, INSTANT));
        background.runAll();
        assertTrue(said.contains("teleport.server-unavailable"));
        travel.request(player, home("base", BASE, INSTANT));
        assertEquals(4, teleports.size());
    }

    @Test
    void aTeleportAnotherPluginRefusedSaysSoAndCostsNothing() {
        granted.add(TravelService.PERMISSION_INSTANT);

        travel.request(player, home("base", BASE, PAID));
        teleports.getFirst().complete(false);

        assertEquals(List.of("teleport.refused"), said);
        verify(economy, never()).withdraw(any(), any(), anyLong());
        travel.request(player, home("base", BASE, PAID));
        assertEquals(2, teleports.size());
    }

    @Test
    void aNewTeleportTakesThePlayerOutOfTheQueueOfTheOldOne() {
        granted.add(TravelService.PERMISSION_INSTANT);
        when(queue.join(uuid, FAR_QUEUE)).thenReturn(CompletableFuture.completedFuture(
                QueueResult.of(QueueStatus.QUEUED)));

        travel.request(player, home("far", FAR, INSTANT));
        background.runAll();
        assertEquals(Optional.of(FAR_QUEUE), pendings.find(uuid).map(PendingTeleport::target));

        travel.request(player, home("base", BASE, INSTANT));
        background.runAll();

        verify(queue, times(1)).leave(uuid, FAR_QUEUE);
        assertEquals(Optional.empty(), pendings.find(uuid));
        assertEquals(1, teleports.size());
    }

    @Test
    void aNewTeleportThroughTheSameQueueKeepsThePlaceAndThePending() {
        granted.add(TravelService.PERMISSION_INSTANT);
        when(queue.join(uuid, FAR_QUEUE)).thenReturn(CompletableFuture.completedFuture(
                QueueResult.of(QueueStatus.QUEUED)));
        travel.request(player, home("far", FAR, INSTANT));
        background.runAll();
        granted.clear();

        travel.request(player, home("farther", FARTHER, STILL));
        background.runAll();

        verify(queue, never()).leave(any(), any());
        assertEquals(Optional.of(FAR), pendings.find(uuid).flatMap(PendingTeleport::location));

        when(queue.join(uuid, FAR_QUEUE)).thenReturn(CompletableFuture.completedFuture(
                QueueResult.of(QueueStatus.ALREADY_QUEUED)));
        runWarmups();
        background.runAll();

        verify(queue, never()).leave(any(), any());
        assertEquals(Optional.of(FARTHER), pendings.find(uuid).flatMap(PendingTeleport::location));
    }

    @Test
    void aPlayerWhoLeftBeforeTheSendIsNotSentFromElsewhere() {
        granted.add(TravelService.PERMISSION_INSTANT);

        travel.request(player, home("far", FAR, INSTANT));
        online = false;
        background.runAll();

        verify(queue, never()).join(any(), any());
        verify(direct, never()).connect(any(), anyString());
        assertEquals(Optional.empty(), pendings.find(uuid));
    }

    @Test
    void aWarmupEndingInABlockedWorldDoesNotTeleport() {
        PlaceRules notInTheNether = PlaceRules.of(PlaceRules.Mode.BLACKLIST, List.of("*/world_nether"), "rules.use",
                new ArrayList<>());

        travel.request(player, home("base", BASE, STILL, notInTheNether));
        standingIn = nether;
        runWarmups();

        assertTrue(said.contains("teleport.blocked-here"));
        assertEquals(0, teleports.size());

        standingIn = world;
        travel.request(player, home("base", BASE, STILL, notInTheNether));
        runWarmups();
        assertEquals(1, teleports.size());
    }

    @Test
    void aPlaceThatRanOutOnAProxyHeLeftKeepsTheTeleportAnotherServerWroteSince() {
        queuedFar();
        travel.left(uuid);
        online = false;
        PendingTeleport newer = PendingTeleport.to(TeleportKind.HOME, "farther", ArrivalText.PLAIN, FARTHER, INSTANT,
                System.currentTimeMillis() + PendingTeleports.QUEUED_MILLIS);
        documents.save(PendingTeleports.COLLECTION, uuid.toString(),
                PendingTeleports.encode(newer, System.currentTimeMillis() + 5_000L));

        events.publish(new QueueLeftEvent(FAR_QUEUE, uuid, List.of(), QueueLeftEvent.Reason.DISCONNECTED, 0));
        background.runAll();

        assertEquals(Optional.of(FARTHER), pendings.find(uuid).flatMap(PendingTeleport::location));
    }

    @Test
    void aPlaceThatRanOutOnAProxyHeLeftRemovesTheTeleportThisServerWrote() {
        queuedFar();
        travel.left(uuid);
        online = false;

        events.publish(new QueueLeftEvent(FAR_QUEUE, uuid, List.of(), QueueLeftEvent.Reason.DISCONNECTED, 0));
        background.runAll();

        assertEquals(Optional.empty(), pendings.find(uuid));
    }

    @Test
    void theMembersOfALeaderWhosePlaceRanOutLoseTheirTeleportHere() {
        travel.start();
        UUID member = UUID.randomUUID();
        when(server.getPlayer(member)).thenReturn(mock(Player.class));
        documents.save(PendingTeleports.COLLECTION, member.toString(), PendingTeleports.encode(PendingTeleport.to(
                TeleportKind.WARP, "arena", ArrivalText.PLAIN, FAR, INSTANT,
                System.currentTimeMillis() + PendingTeleports.QUEUED_MILLIS), System.currentTimeMillis()));

        events.publish(new QueueLeftEvent(FAR_QUEUE, member, List.of(), QueueLeftEvent.Reason.DISCONNECTED, 0));
        background.runAll();
        assertTrue(pendings.find(member).isPresent());

        events.publish(new QueueLeftEvent(FAR_QUEUE, uuid, List.of(member), QueueLeftEvent.Reason.DISCONNECTED, 0));
        background.runAll();
        assertEquals(Optional.empty(), pendings.find(member));
    }

    @Test
    void aSpawnProviderThatThrowsLetsTheNextTeleportStart() {
        granted.add(TravelService.PERMISSION_INSTANT);
        travel.spawns(who -> {
            throw new IllegalStateException("the provider broke");
        });

        travel.request(player, spawn());

        assertTrue(said.contains("teleport.failed"));
        travel.spawns(who -> new Location(world, 0.5, 64, 0.5));
        travel.request(player, spawn());
        assertEquals(1, teleports.size());
    }

    @Test
    void aTeleportThatThrowsLetsTheNextOneStart() {
        granted.add(TravelService.PERMISSION_INSTANT);
        doThrow(new IllegalArgumentException("the world is unloaded")).doAnswer(invocation -> {
            CompletableFuture<Boolean> teleport = new CompletableFuture<>();
            teleports.add(teleport);
            return teleport;
        }).when(player).teleportAsync(any(Location.class), any(PlayerTeleportEvent.TeleportCause.class));

        travel.request(player, home("base", BASE, INSTANT));

        assertTrue(said.contains("teleport.failed"));
        travel.request(player, home("base", BASE, INSTANT));
        assertEquals(1, teleports.size());
    }

    @Test
    void aWarmupThatDoesNotEndKeepsThePlaceInTheOldQueue() {
        queuedFar();
        granted.clear();

        travel.request(player, home("base", BASE, STILL));
        background.runAll();

        verify(queue, never()).leave(any(), any());
        assertEquals(Optional.empty(), pendings.find(uuid));

        runWarmups();
        background.runAll();
        verify(queue, times(1)).leave(uuid, FAR_QUEUE);
        assertEquals(1, teleports.size());
    }

    @Test
    void aWarmupEndingInABlockedWorldKeepsThePlaceInTheOldQueue() {
        queuedFar();
        granted.clear();
        PlaceRules notInTheNether = PlaceRules.of(PlaceRules.Mode.BLACKLIST, List.of("*/world_nether"), "rules.use",
                new ArrayList<>());

        travel.request(player, home("base", BASE, STILL, notInTheNether));
        standingIn = nether;
        runWarmups();
        background.runAll();

        assertTrue(said.contains("teleport.blocked-here"));
        verify(queue, never()).leave(any(), any());
    }

    @Test
    void aWarmupThatReplacesAnotherStillLeavesTheOldQueue() {
        queuedFar();
        granted.clear();

        travel.request(player, home("base", BASE, STILL));
        travel.request(player, home("farm", FARM, STILL));
        warmingUp.getLast().run();
        background.runAll();

        verify(queue, times(1)).leave(uuid, FAR_QUEUE);
        assertEquals(1, teleports.size());
    }

    private void queuedFar() {
        travel.start();
        granted.add(TravelService.PERMISSION_INSTANT);
        when(queue.join(uuid, FAR_QUEUE)).thenReturn(CompletableFuture.completedFuture(
                QueueResult.of(QueueStatus.QUEUED)));
        travel.request(player, home("far", FAR, INSTANT));
        background.runAll();
        assertEquals(Optional.of(FAR_QUEUE), pendings.find(uuid).map(PendingTeleport::target));
    }

    private static TravelRequest spawn() {
        return new TravelRequest(TeleportKind.SPAWN, "spawn",
                new TravelRequest.ServerSpawn(QueueTarget.server("survival-1")), INSTANT, PlaceRules.EVERYWHERE, "",
                true, null, ArrivalText.PLAIN);
    }

    private void runWarmups() {
        List<Runnable> done = List.copyOf(warmingUp);
        warmingUp.clear();
        done.forEach(Runnable::run);
    }

    private static TravelRequest home(String name, NetworkLocation location, TravelSettings settings) {
        return home(name, location, settings, PlaceRules.EVERYWHERE);
    }

    private static TravelRequest home(String name, NetworkLocation location, TravelSettings settings,
                                      PlaceRules rules) {
        return new TravelRequest(TeleportKind.HOME, name, new TravelRequest.Exact(location), settings, rules, "",
                true, null, ArrivalText.PLAIN);
    }

    private static World world(String name) {
        World world = mock(World.class);
        when(world.getName()).thenReturn(name);
        when(world.getChunkAtAsync(anyInt(), anyInt())).thenReturn(CompletableFuture.completedFuture(null));
        return world;
    }

    private static final class Keys implements LocaleService {

        @Override
        public Component render(String key, Locale locale, TagResolver... resolvers) {
            return Component.text(key);
        }

        @Override
        public String raw(String key, Locale locale) {
            return key;
        }

        @Override
        public Component format(String text, TagResolver... resolvers) {
            return Component.text(text);
        }
    }

    private static final class Background extends AbstractExecutorService {

        private final Deque<Runnable> tasks = new ArrayDeque<>();

        void runAll() {
            while (!tasks.isEmpty()) {
                tasks.poll().run();
            }
        }

        @Override
        public void execute(Runnable task) {
            tasks.add(task);
        }

        @Override
        public void shutdown() {
        }

        @Override
        public List<Runnable> shutdownNow() {
            return List.of();
        }

        @Override
        public boolean isShutdown() {
            return false;
        }

        @Override
        public boolean isTerminated() {
            return false;
        }

        @Override
        public boolean awaitTermination(long timeout, TimeUnit unit) {
            return true;
        }
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Answers.RETURNS_DEEP_STUBS;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.event.EventManager;
import com.velocitypowered.api.event.connection.LoginEvent;
import com.velocitypowered.api.event.player.ServerPreConnectEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.proxy.server.ServerInfo;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import net.prismarin.velocity.PrismarinVelocityPlugin;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import net.prismarin.velocity.maintenance.MaintenanceCodec.Document;
import net.prismarin.velocity.listener.LobbyRedirectListener;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.Logger;

class MaintenanceStartTest {

    private static final String NO_DATABASE =
            "storage:\n  mode: MYSQL\n  mysql:\n    host: 127.0.0.1\n    port: 1\n";
    private static final String BROKEN = "broken: [";
    private static final MaintenanceTarget SERVER = MaintenanceTarget.server("bw-1");

    @TempDir
    Path folder;

    private final ProxyServer proxy = mock(ProxyServer.class, RETURNS_DEEP_STUBS);
    private final RegisteredServer game = mock(RegisteredServer.class);
    private Logger logger;
    private EventManager listeners;
    private PrismarinVelocityPlugin plugin;
    private Class<?> faultAt;

    @BeforeEach
    void setUp() throws IOException {
        write("config.yml", "update-check:\n  enabled: false\n");
        when(game.getServerInfo()).thenReturn(new ServerInfo("bw-1", InetSocketAddress.createUnresolved("x", 1)));
        when(proxy.getAllServers()).thenReturn(List.of());
        when(proxy.getAllPlayers()).thenReturn(List.of());
        when(proxy.getServer(anyString())).thenReturn(Optional.empty());
    }

    @AfterEach
    void tearDown() {
        if (plugin != null) {
            plugin.onProxyShutdown(new ProxyShutdownEvent());
        }
    }

    private void write(String file, String text) throws IOException {
        Files.writeString(folder.resolve(file), text);
    }

    private void known(MaintenanceBook book) throws IOException {
        write(MaintenanceBackup.FILE_NAME, MaintenanceCodec.encode(book, Document.NONE));
    }

    private static MaintenanceBook open(MaintenanceBook book, MaintenanceTarget target, String kind, long start,
                                        long end) {
        return MaintenancePlan.open(book, new MaintenanceOrder(target, kind, "New map", start, end), "Leon",
                System.currentTimeMillis() - 60_000L).book();
    }

    private static MaintenanceBook closed(MaintenanceTarget target) {
        return open(MaintenanceBook.EMPTY, target, "build", 0L, 0L);
    }

    private void start() {
        listeners = mock(EventManager.class);
        if (faultAt != null) {
            doThrow(new IllegalStateException("fault")).when(listeners).register(any(), any(faultAt));
        }
        logger = mock(Logger.class);
        when(proxy.getEventManager()).thenReturn(listeners);
        plugin = new PrismarinVelocityPlugin(proxy, logger, folder, null);
        plugin.onProxyInitialize(new ProxyInitializeEvent());
    }

    private String startFails() {
        try {
            start();
        } catch (RuntimeException e) {
            return e.toString();
        }
        assertTrue(logged("PRISMARIN stays off until this is corrected and the proxy restarts."));
        return "";
    }

    private List<MaintenanceGuard> guards() {
        return mockingDetails(listeners).getInvocations().stream()
                .flatMap(call -> Stream.of(call.getArguments())).filter(MaintenanceGuard.class::isInstance)
                .map(MaintenanceGuard.class::cast).toList();
    }

    private Optional<String> login(TestPlayer player) {
        LoginEvent event = new LoginEvent(player.player);
        assertEquals(1, guards().size());
        guards().getFirst().onLogin(event);
        return event.getResult().getReasonComponent().map(TestPlayer::plain);
    }

    private boolean connects(TestPlayer player) {
        ServerPreConnectEvent event = new ServerPreConnectEvent(player.player, game, null);
        guards().getFirst().onPreConnect(event);
        return event.getResult().isAllowed();
    }

    private boolean logged(String text) {
        return TestProxy.logged(logger, "error", text);
    }

    @Test
    void aClosedNetworkStaysClosedWithoutTheDatabase() throws IOException {
        TestPlayer listed = new TestPlayer("Bob");
        MaintenanceBook book = MaintenancePlan.grant(open(closed(MaintenanceTarget.NETWORK), SERVER, "", 0L, 0L),
                new MaintenanceGrant("Bob", Optional.of(listed.id), Optional.empty())).book();
        known(book);
        write("config.yml", NO_DATABASE);

        startFails();

        String text = login(new TestPlayer("Steve")).orElseThrow();
        assertTrue(text.contains("We are working on the network right now."), text);
        assertTrue(text.contains("Reason: New map"), text);
        TestPlayer staff = new TestPlayer("Alex", "prismarin.maintenance.bypass");
        TestPlayer builder = new TestPlayer("Eve", "prismarin.maintenance.join.build");
        for (TestPlayer player : List.of(staff, builder, listed)) {
            assertEquals(Optional.empty(), login(player));
        }
        assertTrue(connects(staff));
        assertTrue(connects(listed));
        assertFalse(connects(builder));
        assertTrue(builder.disconnected.contains("bw-1 is under maintenance"), builder.disconnected);
        assertTrue(logged("PRISMARIN did not start. The last known maintenance is still enforced and keeps closed:"
                + " network, server:bw-1. To open it anyway, delete maintenance-state.json and restart the proxy."
                + " The cause is the error below"));
    }

    @Test
    void theSwitchOf11CountsWhenTheFirstStartFails() throws IOException {
        write("proxy.yml", "maintenance:\n  enabled: true\n");
        write("config.yml", NO_DATABASE);

        startFails();

        assertTrue(login(new TestPlayer("Steve")).isPresent());
        assertTrue(logged("network. To open it anyway, set maintenance.enabled to false in proxy.yml, delete"));
        assertTrue(Files.readString(folder.resolve("proxy.yml")).contains("enabled: true"));
    }

    @Test
    void aReadableStorageCountsMoreThanTheLocalFile() throws IOException {
        faultAt = PlayerLocaleRegistry.class;
        JsonFileDocumentStore documents = new JsonFileDocumentStore(folder);
        documents.save("maintenance", "state", MaintenanceCodec.encode(closed(MaintenanceTarget.NETWORK),
                Document.NONE));
        known(MaintenanceBook.EMPTY);

        startFails();

        assertTrue(login(new TestPlayer("Steve")).isPresent());
        assertTrue(logged("Fix the error and restart the proxy, then /maintenance off ends it"));

        documents.save("maintenance", "state", MaintenanceCodec.encode(MaintenanceBook.EMPTY, Document.NONE));
        known(closed(MaintenanceTarget.NETWORK));
        startFails();
        assertEquals(List.of(), guards());

        documents.save("maintenance", "state", "damaged");
        startFails();
        assertTrue(login(new TestPlayer("Steve")).isPresent());
    }

    @Test
    void aStateThatAPowerCutBrokeNeverOpensTheNetwork() throws IOException {
        faultAt = PlayerLocaleRegistry.class;
        Path state = folder.resolve("documents").resolve("maintenance").resolve("7374617465.json");
        Files.createDirectories(state.getParent());
        Files.write(state, new byte[200]);
        known(closed(MaintenanceTarget.NETWORK));

        startFails();
        assertTrue(login(new TestPlayer("Steve")).isPresent());

        Files.delete(state);
        JsonFileDocumentStore documents = new JsonFileDocumentStore(folder);
        documents.save("maintenance", "state", MaintenanceCodec.encode(closed(MaintenanceTarget.NETWORK),
                Document.NONE));
        documents.close();
        Files.write(state, new byte[0]);
        known(MaintenanceBook.EMPTY);

        startFails();
        assertTrue(login(new TestPlayer("Steve")).isPresent());
    }

    @Test
    void closedGroupsAreNamedAsOpenWithoutTheServerList() throws IOException {
        MaintenanceTarget group = MaintenanceTarget.group("bedwars");
        write("config.yml", NO_DATABASE);
        write("servers.yml", BROKEN);
        known(open(closed(SERVER), group, "", 0L, 0L));

        startFails();

        assertFalse(connects(new TestPlayer("Steve")));
        assertTrue(logged("keeps closed: server:bw-1. Open, because servers.yml cannot be read: group:bedwars."));

        known(closed(group));
        startFails();
        assertEquals(List.of(), guards());
        assertTrue(logged("keeps closed: nothing. Open, because servers.yml cannot be read: group:bedwars."));
    }

    @Test
    void theModulesInTheFileCountWhenTheConfigCannotBeRead() throws IOException {
        MaintenanceBook both = open(closed(SERVER), MaintenanceTarget.NETWORK, "", 0L, 0L);
        new MaintenanceBackup(folder, mock(Logger.class)).write(MaintenanceCodec.encode(both, Document.NONE),
                new MaintenanceScope(false, true));
        write("config.yml", BROKEN);

        startFails();

        assertEquals(Optional.empty(), login(new TestPlayer("Steve")));
        assertFalse(connects(new TestPlayer("Steve")));
    }

    @Test
    void theTimeZoneOfTheSettingsIsUsed() throws IOException {
        TestClock clock = new TestClock();
        write(MaintenanceSettings.FILE_NAME, "timezone: Asia/Tokyo\n");
        known(open(MaintenanceBook.EMPTY, MaintenanceTarget.NETWORK, "", 0L,
                clock.millis() + Duration.ofHours(2).toMillis()));

        standIn(clock);

        String text = login(new TestPlayer("Steve")).orElseThrow();
        assertTrue(text.contains("Until: 23:00 (2 h left)"), text);
    }

    private void standIn(TestClock clock) {
        listeners = mock(EventManager.class);
        when(proxy.getEventManager()).thenReturn(listeners);
        MaintenanceStandIn.guard(this, proxy, null, null, folder, clock, mock(Logger.class));
    }

    @Test
    void anOpenAnExpiredAndAMissingStateChangeNothing() throws IOException {
        long now = System.currentTimeMillis();
        MaintenanceBook planned = open(MaintenanceBook.EMPTY, MaintenanceTarget.NETWORK, "", now + 600_000L, 0L);
        MaintenanceBook expired = open(MaintenanceBook.EMPTY, MaintenanceTarget.NETWORK, "", 0L, now - 1_000L);
        assertFalse(expired.closing().isEmpty());
        write("config.yml", NO_DATABASE);
        for (MaintenanceBook book : new MaintenanceBook[]{null, MaintenanceBook.EMPTY, planned, expired}) {
            if (book != null) {
                known(book);
            }

            startFails();

            assertEquals(List.of(), guards());
            assertFalse(logged("PRISMARIN did not start"));
        }
    }

    @Test
    void anEndThatPassesWhilePrismarinIsOffOpensTheNetwork() throws IOException {
        TestClock clock = new TestClock();
        known(open(closed(SERVER), MaintenanceTarget.NETWORK, "", 0L, clock.millis() + 5_000L));
        standIn(clock);
        assertTrue(login(new TestPlayer("Steve")).isPresent());

        clock.advance(Duration.ofSeconds(5));

        assertEquals(Optional.empty(), login(new TestPlayer("Steve")));
        assertFalse(connects(new TestPlayer("Steve")));
    }

    @Test
    void brokenFilesDoNotOpenAClosedNetworkAndTheTextStays() throws IOException {
        write("config.yml", NO_DATABASE);
        for (String file : List.of("servers.yml", "proxy.yml", "messages_en.yml", "config.yml")) {
            known(closed(MaintenanceTarget.NETWORK));
            write(file, BROKEN);

            String failure = startFails();

            assertTrue(login(new TestPlayer("Steve")).isPresent(), file);
            assertEquals(Optional.empty(), login(new TestPlayer("Alex", "prismarin.maintenance.bypass")), file);
            assertTrue(logged("PRISMARIN did not start."), file);
            assertFalse(failure.contains("Mockito"), failure);
            assertEquals(BROKEN, Files.readString(folder.resolve(file)));
        }
        String text = login(new TestPlayer("Steve")).orElseThrow();
        assertTrue(text.contains("We are working on the network right now."), text);
    }

    @Test
    void anErrorInAnotherModuleLeavesTheRunningMaintenance() throws IOException {
        write("proxy.yml", "maintenance:\n  enabled: true\n");
        faultAt = LobbyRedirectListener.class;

        startFails();

        assertTrue(login(new TestPlayer("Steve")).isPresent());
        assertTrue(logged("PRISMARIN did not start completely. The maintenance is still enforced: network."));
    }

    @Test
    void theStateOfARunningProxyIsKeptForAStartWithoutTheDatabase() throws IOException {
        write("proxy.yml", "maintenance:\n  enabled: true\n");
        start();
        assertTrue(login(new TestPlayer("Steve")).isPresent());
        plugin.onProxyShutdown(new ProxyShutdownEvent());
        assertFalse(Files.readString(folder.resolve("proxy.yml")).contains("enabled: true"));
        write("config.yml", NO_DATABASE);

        startFails();

        assertTrue(login(new TestPlayer("Steve")).isPresent());
    }

    @Test
    void brokenSettingsFilesDoNotStopTheProxy() throws IOException {
        write("proxy.yml", "maintenance:\n  enabled: true\n");
        start();
        plugin.onProxyShutdown(new ProxyShutdownEvent());
        List<String> files = List.of("config.yml", "servers.yml", "proxy.yml", "messages_en.yml", "messages_de.yml",
                "admin.yml", "punishments.yml", "alts.yml", "queue.yml", "social.yml", "votes.yml", "joinme.yml",
                "chat-filter.yml", "announcements.yml", "maintenance.yml", "discord.yml");
        String config = Files.readString(folder.resolve("config.yml"));
        for (String file : files) {
            write(file, file.equals("config.yml") ? config + BROKEN : BROKEN);
        }

        start();

        assertFalse(logged("PRISMARIN did not start"));
        assertFalse(logged("PRISMARIN stays off"));
        for (String file : files) {
            assertTrue(Files.readString(folder.resolve(file)).endsWith(BROKEN), file);
        }
    }

    @Test
    void withoutThePartForTheStorageItStaysOffInsteadOfOpeningAnotherOne() throws IOException {
        start();
        plugin.onProxyShutdown(new ProxyShutdownEvent());
        write("config.yml", BROKEN);

        start();

        assertTrue(logged("PRISMARIN stays off"));
    }
}

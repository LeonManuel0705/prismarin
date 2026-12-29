// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.event.ResultedEvent;
import com.velocitypowered.api.event.connection.LoginEvent;
import com.velocitypowered.api.event.connection.PostLoginEvent;
import com.velocitypowered.api.event.player.PlayerChooseInitialServerEvent;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.event.player.ServerPreConnectEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MaintenanceGuardTest {

    private static final MaintenanceTarget SERVER = MaintenanceTarget.server("bw-1");
    private static final MaintenanceTarget LOBBIES = MaintenanceTarget.group("lobby");

    @TempDir
    Path folder;

    private final TestClock clock = new TestClock();
    private TestProxy proxy;

    @BeforeEach
    void setUp() {
        proxy = new TestProxy(folder.resolve("a"), new TestDocuments(new JsonFileDocumentStore(
                folder.resolve("data"))), null, clock).start();
    }

    private void close(MaintenanceTarget target, String kind) {
        proxy.module.service().open(new MaintenanceOrder(target, kind, "New map", clock.millis(),
                clock.millis() + Duration.ofHours(2).toMillis()), MaintenanceActor.named("Leon")).join();
    }

    private Optional<String> login(TestPlayer player) {
        LoginEvent event = new LoginEvent(player.player);
        proxy.module.guard().onLogin(event);
        if (event.getResult().isAllowed()) {
            proxy.module.guard().onPostLogin(new PostLoginEvent(player.player));
            return Optional.empty();
        }
        return event.getResult().getReasonComponent().map(TestPlayer::plain);
    }

    private String choose(TestPlayer player, String initial) {
        PlayerChooseInitialServerEvent event = new PlayerChooseInitialServerEvent(player.player,
                proxy.servers.get(initial));
        proxy.module.guard().onChooseInitialServer(event);
        return event.getInitialServer().map(server -> server.getServerInfo().getName()).orElse("none");
    }

    private String connect(TestPlayer player, String target, String previous) {
        ServerPreConnectEvent event = new ServerPreConnectEvent(player.player, proxy.servers.get(target),
                proxy.servers.get(previous));
        proxy.module.guard().onPreConnect(event);
        return event.getResult().getServer().map(server -> server.getServerInfo().getName()).orElse("denied");
    }

    private void arrive(TestPlayer player, String server) {
        player.server = proxy.servers.get(server);
        proxy.module.guard().onPostConnect(new ServerPostConnectEvent(player.player, null));
    }

    @Test
    void theClosedNetworkTurnsPlayersAwayWithReasonAndEnd() {
        assertEquals(Optional.empty(), login(new TestPlayer("Steve")));
        close(MaintenanceTarget.NETWORK, "");

        String text = login(new TestPlayer("Steve")).orElseThrow();

        assertTrue(text.contains("We are working on the network right now."), text);
        assertTrue(text.contains("Reason: New map"), text);
        assertTrue(text.contains("Until: 14:00 (2 h left)"), text);
        assertEquals(Optional.empty(), login(new TestPlayer("Alex", "prismarin.maintenance.bypass")));
        assertTrue(login(new TestPlayer("Alex", "prismarin.maintenance.join.build")).isPresent());
    }

    @Test
    void aLoginSomebodyElseRefusedKeepsItsText() {
        close(MaintenanceTarget.NETWORK, "");
        LoginEvent event = new LoginEvent(new TestPlayer("Steve").player);
        event.setResult(ResultedEvent.ComponentResult.denied(Component.text("banned")));

        proxy.module.guard().onLogin(event);

        assertEquals(Component.text("banned"), event.getResult().getReasonComponent().orElseThrow());
    }

    @Test
    void theKindOpensTheMaintenanceItWasStartedWith() {
        close(MaintenanceTarget.NETWORK, "build");
        close(SERVER, "build");
        close(MaintenanceTarget.server("bw-2"), "event");
        MaintenanceAccess access = proxy.module.access();
        TestPlayer everywhere = new TestPlayer("A", "prismarin.maintenance.join.build");
        TestPlayer server = new TestPlayer("B", "prismarin.maintenance.join.build.server.bw-1");
        TestPlayer group = new TestPlayer("C", "prismarin.maintenance.join.build.group.bedwars");
        TestPlayer other = new TestPlayer("D", "prismarin.maintenance.join.build.server.survival");

        assertEquals(Optional.empty(), login(everywhere));
        assertTrue(login(server).isPresent());
        assertTrue(login(group).isPresent());
        assertTrue(access.mayJoin(everywhere.player, "bw-1"));
        assertTrue(access.mayJoin(server.player, "BW-1"));
        assertTrue(access.mayJoin(group.player, "bw-1"));
        assertFalse(access.mayJoin(other.player, "bw-1"));
        assertFalse(access.mayJoin(everywhere.player, "bw-2"));
    }

    @Test
    void everyMaintenanceOfAServerMustBeOpenForThePlayer() {
        close(SERVER, "build");
        proxy.module.service().setGroup("bedwars", true, "BedwarsReset").join();
        TestPlayer builder = new TestPlayer("A", "prismarin.maintenance.join.build");

        assertFalse(proxy.module.access().mayJoin(builder.player, "bw-1"));
        proxy.module.service().setGroup("bedwars", false, "BedwarsReset").join();

        assertTrue(proxy.module.access().mayJoin(builder.player, "bw-1"));
    }

    @Test
    void theListOpensOneTargetOrEverythingAndIsBoundOnTheFirstJoin() {
        TestPlayer steve = new TestPlayer("Steve");
        TestPlayer alex = new TestPlayer("Alex");
        proxy.run(null, "add steve");
        proxy.run(null, "add Alex server bw-1");
        close(MaintenanceTarget.NETWORK, "");
        close(SERVER, "");

        assertEquals(Optional.empty(), login(steve));
        assertTrue(login(alex).isPresent());
        assertTrue(proxy.module.access().mayJoin(steve.player, "bw-1"));
        assertTrue(proxy.module.access().mayJoin(alex.player, "bw-1"));

        MaintenanceGrant bound = proxy.module.service().book().access().getFirst();
        assertEquals(Optional.of(steve.id), bound.player());
        TestPlayer thief = new TestPlayer("Thief");
        when(thief.player.getUsername()).thenReturn("Steve");
        assertTrue(login(thief).isPresent());
        when(steve.player.getUsername()).thenReturn("Steve2");
        assertEquals(Optional.empty(), login(steve));
        assertEquals("Steve2", proxy.module.service().book().access().getFirst().name());
    }

    @Test
    void aClosedForcedHostEndsInALobbyWithANotice() {
        close(SERVER, "");
        TestPlayer player = new TestPlayer("Steve");

        assertEquals("lobby", choose(player, "bw-1"));
        assertEquals(List.of(), player.heard());
        arrive(player, "lobby");

        String notice = player.heard().getFirst();
        assertTrue(notice.contains("bw-1 is under maintenance."), notice);
        assertTrue(notice.contains("Reason: New map"), notice);
        assertEquals("survival", choose(player, "survival"));
    }

    @Test
    void aClosedLobbyIsReplacedWithoutBalancingAndTheLastOneTurnsAway() {
        close(MaintenanceTarget.server("lobby"), "");
        TestPlayer player = new TestPlayer("Steve");

        assertEquals("lobby-2", choose(player, "lobby"));
        arrive(player, "lobby-2");
        assertEquals(List.of(), player.heard());

        close(LOBBIES, "");

        assertEquals("none", choose(player, "lobby"));
        assertTrue(player.disconnected.contains("no other lobby is free"), player.disconnected);
        TestPlayer staff = new TestPlayer("Alex", "prismarin.maintenance.bypass");
        assertEquals("lobby", choose(staff, "lobby"));
    }

    private void plan(MaintenanceTarget target, int minutes) {
        assertTrue(proxy.on(target, Duration.ofMinutes(minutes), Duration.ofHours(1)).changed());
    }

    @Test
    void nobodyWithoutAccessJoinsAServerThatIsAboutToClose() {
        plan(SERVER, 11);
        TestPlayer player = proxy.join("Steve", "lobby");
        assertEquals("bw-1", connect(player, "bw-1", "lobby"));
        assertFalse(proxy.module.gate().maintained("bw-1"));

        TestProxy.seconds(clock, 60, proxy);

        assertEquals("denied", connect(player, "bw-1", "lobby"));
        String text = String.join("\n", player.heard());
        assertTrue(text.contains("bw-1 closes for maintenance in 10 min, so you can no longer join."), text);
        assertTrue(text.contains("Until: "), text);
        assertEquals("bw-2", connect(player, "bw-2", "lobby"));
        assertEquals("bw-1", connect(proxy.join("Alex", "lobby", "prismarin.maintenance.bypass"), "bw-1", "lobby"));
        assertTrue(proxy.module.gate().maintained("bw-1"));
        assertFalse(proxy.networkClosed());
    }

    @Test
    void whoeverIsAlreadyThereStaysUntilTheStart() {
        TestPlayer inside = proxy.join("Steve", "bw-1");
        plan(SERVER, 10);

        TestProxy.seconds(clock, 599, proxy);

        assertEquals("bw-1", inside.on());
        assertNull(inside.disconnected);
    }

    @Test
    void lobbiesAndTheLoginStayOpenUntilTheStart() {
        plan(LOBBIES, 5);
        plan(MaintenanceTarget.NETWORK, 5);
        TestPlayer player = new TestPlayer("Steve");

        assertEquals(Optional.empty(), login(player));
        assertEquals("lobby", choose(player, "lobby"));
        assertEquals("lobby-2", connect(proxy.join("Alex", "bw-1"), "lobby-2", "bw-1"));
    }

    @Test
    void aForcedHostThatIsAboutToCloseEndsInTheLobbyOrWithoutOneOnTheServer() {
        plan(SERVER, 5);
        TestPlayer player = new TestPlayer("Steve");

        assertEquals("lobby", choose(player, "bw-1"));
        arrive(player, "lobby");
        assertTrue(player.heard().getFirst().contains("bw-1 closes for maintenance in 5 min"));

        close(LOBBIES, "");
        TestPlayer late = new TestPlayer("Alex");
        assertEquals("bw-1", choose(late, "bw-1"));
        assertEquals("bw-1", connect(late, "bw-1", "bw-1"));
        assertNull(late.disconnected);
    }

    @Test
    void theLockCanBeSwitchedOff() {
        proxy.yaml = "timezone: UTC\njoin-lock: 0\n";
        proxy.start();
        plan(SERVER, 1);

        assertEquals("bw-1", connect(proxy.join("Steve", "lobby"), "bw-1", "lobby"));
    }

    @Test
    void aSwitchToAClosedServerIsRefusedWithTheReason() {
        close(SERVER, "");
        TestPlayer player = proxy.join("Steve", "lobby");

        assertEquals("denied", connect(player, "bw-1", "lobby"));

        String text = player.heard().getFirst();
        assertTrue(text.contains("bw-1 is under maintenance."), text);
        assertTrue(text.contains("Until: 14:00"), text);
        assertNull(player.disconnected);
        assertEquals("bw-2", connect(player, "bw-2", "lobby"));
        assertEquals("bw-1", connect(proxy.join("Alex", "lobby", "prismarin.maintenance.bypass"), "bw-1", "lobby"));
    }

    @Test
    void aPlayerWithoutAServerIsNeverLeftHanging() {
        close(SERVER, "");
        TestPlayer player = new TestPlayer("Steve");

        assertEquals("lobby", connect(player, "bw-1", "none"));
        assertEquals("lobby-2", connect(player, "bw-1", "lobby"));
        assertNull(player.disconnected);
        assertEquals(List.of(), player.heard());

        close(MaintenanceTarget.server("lobby-2"), "");
        assertEquals("denied", connect(player, "bw-1", "lobby"));
        assertTrue(player.disconnected.contains("bw-1 is under maintenance"), player.disconnected);

        close(LOBBIES, "");
        TestPlayer other = new TestPlayer("Alex");
        assertEquals("denied", connect(other, "lobby", "none"));
        assertTrue(other.disconnected.contains("Group lobby is under maintenance"), other.disconnected);
    }

    @Test
    void theTextsForAMissingLobbyNameTheMaintenance() {
        TestPlayer player = new TestPlayer("Steve");
        assertEquals(Optional.empty(), proxy.module.noLobby(player.player));
        assertEquals(Optional.empty(), proxy.module.noHub(player.player));
        close(LOBBIES, "");

        String kick = TestPlayer.plain(proxy.module.noLobby(player.player).orElseThrow());
        String chat = TestPlayer.plain(proxy.module.noHub(player.player).orElseThrow());

        assertTrue(kick.contains("Group lobby is under maintenance"), kick);
        assertFalse(kick.contains("Server message"), kick);
        String reason = TestPlayer.plain(proxy.module.noLobby(player.player, Component.text("restarting"))
                .orElseThrow());
        assertEquals(kick + "\n\nServer message: restarting", reason);
        assertTrue(chat.contains("lobby is under maintenance."), chat);
    }

    @Test
    void aKickTextOfAnOlderMessagesFileGetsTheDetailsAsWell() throws IOException {
        Files.writeString(proxy.folder.resolve("messages_en.yml"), "maintenance:\n  kick: \"<red>Closed</red>\"\n");
        TestProxy custom = new TestProxy(proxy.folder, proxy.documents, null, clock).start();
        custom.on(MaintenanceTarget.NETWORK, Duration.ZERO, Duration.ofHours(2));
        LoginEvent event = new LoginEvent(new TestPlayer("Steve").player);

        custom.module.guard().onLogin(event);

        assertEquals("Closed\n\nUntil: 14:00 (2 h left)",
                TestPlayer.plain(event.getResult().getReasonComponent().orElseThrow()));
    }
}

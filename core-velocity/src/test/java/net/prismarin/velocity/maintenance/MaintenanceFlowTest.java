// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.bossbar.BossBar;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.shared.messaging.LocalMessageBus;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import net.prismarin.velocity.maintenance.MaintenanceTransition.Type;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MaintenanceFlowTest {

    private static final MaintenanceTarget NETWORK = MaintenanceTarget.NETWORK;
    private static final MaintenanceTarget SERVER = MaintenanceTarget.server("bw-1");
    private static final MaintenanceTarget GROUP = MaintenanceTarget.group("bedwars");
    private static final MaintenanceTarget LOBBIES = MaintenanceTarget.group("lobby");

    @TempDir
    Path folder;

    private final TestClock clock = new TestClock();
    private final LocalMessageBus bus = new LocalMessageBus("test");
    private JsonFileDocumentStore shared;
    private TestProxy proxy;

    @BeforeEach
    void setUp() {
        shared = new JsonFileDocumentStore(folder.resolve("data"));
        proxy = another("a", bus, clock);
    }

    private TestProxy another(String name, LocalMessageBus on, Clock time) {
        return new TestProxy(folder.resolve(name), new TestDocuments(shared), on, time).start();
    }

    private void seconds(int seconds) {
        TestProxy.seconds(clock, seconds, proxy);
    }

    private static boolean says(List<String> messages, String text) {
        return messages.stream().anyMatch(message -> message.contains(text));
    }

    @Test
    void theWholeRunOfAPlannedServerMaintenance() {
        TestPlayer affected = proxy.join("Steve", "bw-1");
        TestPlayer elsewhere = proxy.join("Alex", "survival");
        TestPlayer builder = proxy.join("Bob", "bw-1", "prismarin.maintenance.bypass");
        proxy.on(SERVER, Duration.ofMinutes(10), Duration.ofHours(2));

        seconds(1);
        assertTrue(says(affected.heard(), "bw-1 goes under maintenance in 10 min."));
        assertTrue(says(builder.heard(), "in 10 min."));
        seconds(298);
        assertEquals(List.of(), affected.heard());
        seconds(1);
        assertTrue(says(affected.heard(), "in 5 min."));
        seconds(239);
        assertEquals(List.of(), affected.bars);
        seconds(1);
        assertTrue(says(affected.heard(), "in 1 min."));
        assertEquals("Maintenance in 1 min", TestPlayer.plain(affected.bars.getFirst().name()));
        assertEquals(BossBar.Color.YELLOW, affected.bars.getFirst().color());
        assertEquals(1, builder.bars.size());
        seconds(30);
        assertTrue(says(affected.heard(), "in 30 s."));
        assertEquals(0.5F, affected.bars.getFirst().progress(), 0.02F);
        seconds(20);
        assertTrue(says(affected.heard(), "in 10 s."));
        assertEquals("bw-1", affected.on());

        seconds(11);

        assertTrue(says(affected.heard(), "bw-1 is now under maintenance. You go to the lobby in 9 s."));
        assertEquals(BossBar.Color.RED, affected.bars.getFirst().color());
        assertTrue(says(builder.heard(), "You can stay."));
        assertEquals(List.of(), builder.bars);
        assertEquals("bw-1", affected.on());
        seconds(8);
        assertEquals("bw-1", affected.on());
        seconds(1);
        assertEquals("lobby", affected.on());
        assertEquals(List.of("lobby"), proxy.expected);
        assertTrue(says(affected.heard(), "You are now in the lobby."));
        assertEquals("bw-1", builder.on());
        seconds(60);
        assertEquals(List.of(), affected.bars);
        assertEquals(List.of(), affected.heard());
        assertEquals(List.of(), elsewhere.heard());
        assertEquals(List.of(), elsewhere.bars);

        seconds(7_200);

        assertFalse(proxy.module.access().closed("bw-1"));
        assertEquals(List.of("scheduled server:bw-1", "started server:bw-1", "ended server:bw-1"),
                proxy.transitionTypes());
        assertTrue(proxy.transitions.getLast().automatic());
    }

    @Test
    void theNetworkIsClearedAfterTheGrace() {
        TestPlayer guest = proxy.join("Steve", "survival");
        TestPlayer staff = proxy.join("Alex", "lobby", "prismarin.maintenance.bypass");
        proxy.on(NETWORK, Duration.ZERO, null);

        seconds(1);
        assertTrue(says(guest.heard(), "You will be disconnected in 9 s."));
        seconds(8);
        assertNull(guest.disconnected);
        seconds(1);

        assertTrue(guest.disconnected.contains("We are working on the network right now."), guest.disconnected);
        assertNull(staff.disconnected);
        assertEquals("lobby", staff.on());
    }

    @Test
    void whoeverJoinsDuringTheCountdownHearsItToo() {
        proxy.on(GROUP, Duration.ofMinutes(10), null);
        seconds(180);
        TestPlayer player = proxy.join("Steve", "lobby");
        seconds(1);
        assertEquals(List.of(), player.heard());

        player.server = proxy.servers.get("bw-2");
        seconds(1);

        assertTrue(says(player.heard(), "Group bedwars goes under maintenance in 6 min 58 s."));
        player.server = proxy.servers.get("lobby");
        seconds(1);
        player.server = proxy.servers.get("bw-1");
        seconds(1);
        assertEquals(List.of(), player.heard());
    }

    private void arrive(TestPlayer player, String from, String to) {
        player.server = proxy.servers.get(to);
        proxy.module.arrivals().onServerPostConnect(new ServerPostConnectEvent(player.player,
                from == null ? null : proxy.servers.get(from)));
    }

    @Test
    void whoeverArrivesIsToldOnceTheWorldIsThereAndEveryTimeAgain() {
        proxy.on(SERVER, Duration.ofMinutes(21), null);
        TestPlayer player = proxy.join("Steve", "lobby");
        arrive(player, "lobby", "bw-1");
        seconds(5);
        assertEquals(List.of(), player.heard());
        arrive(player, "bw-1", "lobby");
        seconds(115);
        assertEquals(List.of(), player.heard());

        arrive(player, "lobby", "bw-1");
        seconds(1);
        assertEquals(List.of(), player.heard());
        assertEquals(List.of(), player.titles);
        seconds(1);

        assertEquals(List.of("PRISMARIN | bw-1 goes under maintenance in 18 min 58 s."), player.heard());
        assertEquals(List.of("Maintenance soon | bw-1 closes in 18 min 58 s"), player.titles);
        seconds(60);
        assertEquals(List.of(), player.heard());
        arrive(player, "bw-1", "lobby");
        seconds(5);
        arrive(player, "lobby", "bw-1");
        seconds(2);
        assertTrue(says(player.heard(), "bw-1 goes under maintenance in 17 min 51 s."));
        assertEquals(2, player.titles.size());

        proxy.module.service().cancel(SERVER, "Leon").join();
        assertTrue(says(player.heard(), "the maintenance is called off"));
    }

    @Test
    void anArrivalWithinTheCountdownIsToldOnlyOnce() {
        proxy.on(SERVER, Duration.ofMinutes(10), null);
        TestPlayer player = proxy.join("Steve", "lobby");
        seconds(6);
        arrive(player, "lobby", "bw-1");

        seconds(10);

        assertEquals(List.of("PRISMARIN | bw-1 goes under maintenance in 9 min 52 s."), player.heard());
        assertEquals(1, player.titles.size());
    }

    @Test
    void theNetworkIsAnnouncedOnTheLoginAndNotOnEverySwitch() {
        proxy.on(NETWORK, Duration.ofMinutes(15), null);
        TestPlayer player = proxy.join("Steve", "lobby");
        arrive(player, null, "lobby");
        seconds(2);
        assertEquals(List.of("Maintenance soon | The network closes in 14 min 58 s"), player.titles);
        player.heard();

        arrive(player, "lobby", "survival");
        seconds(5);

        assertEquals(List.of(), player.heard());
        assertEquals(1, player.titles.size());
    }

    @Test
    void theNoticeOnArrivalCanBeSwitchedOff() {
        proxy.yaml = "timezone: UTC\njoin-notice: 0\n";
        proxy.start();
        proxy.on(SERVER, Duration.ofMinutes(15), null);
        TestPlayer player = proxy.join("Steve", "lobby");
        arrive(player, "lobby", "bw-1");

        seconds(5);

        assertEquals(List.of(), player.heard());
        assertEquals(List.of(), player.titles);
    }

    @Test
    void aCancelledMaintenanceIsCalledOffForThoseWhoHeardOfIt() {
        TestPlayer told = proxy.join("Steve", "bw-1");
        TestPlayer untold = proxy.join("Alex", "lobby");
        proxy.on(SERVER, Duration.ofSeconds(50), null);
        seconds(1);
        assertEquals(1, told.bars.size());
        told.heard();

        proxy.module.service().cancel(SERVER, "Leon").join();
        seconds(1);

        assertTrue(says(told.heard(), "the maintenance is called off"));
        assertEquals(List.of(), untold.heard());
        assertEquals(List.of(), told.bars);
        seconds(120);
        assertEquals("bw-1", told.on());
    }

    @Test
    void bothProxiesStartItTogetherAndOnlyOneOfThemActs() {
        TestProxy other = another("b", bus, clock);
        TestPlayer here = proxy.join("Steve", "bw-1");
        TestPlayer there = other.join("Alex", "bw-1");
        proxy.on(SERVER, Duration.ofSeconds(20), Duration.ofSeconds(60));

        TestProxy.seconds(clock, 31, proxy, other);

        assertEquals("lobby", here.on());
        assertEquals("lobby", there.on());
        assertEquals(proxy.transitions, other.transitions);
        assertEquals(List.of("scheduled server:bw-1", "started server:bw-1"), proxy.transitionTypes());
        TestProxy.seconds(clock, 60, proxy, other);
        assertEquals(proxy.transitions, other.transitions);
        assertEquals(3, proxy.transitions.size());
        assertEquals(3, proxy.audit.latest("server:bw-1", 10).join().size());
    }

    @Test
    void anExtensionTheOtherProxyHasNotHeardOfStillCounts() {
        TestProxy other = another("b", null, clock);
        TestPlayer there = other.join("Alex", "lobby");
        proxy.on(SERVER, Duration.ZERO, Duration.ofSeconds(60));
        TestProxy.seconds(clock, 31, other);
        assertTrue(other.module.access().closed("bw-1"));
        TestProxy.seconds(clock, 27, proxy);

        proxy.module.service().extend(SERVER, Duration.ofMinutes(30), MaintenanceActor.named("Leon")).join();
        TestProxy.seconds(clock, 5, other);

        assertTrue(other.module.access().closed("bw-1"));
        assertTrue(proxy.module.access().closed("bw-1"));
        assertEquals(List.of("started server:bw-1", "extended server:bw-1"), other.transitionTypes());
        assertNull(there.disconnected);
    }

    @Test
    void aProxyThatMissedTheCancelRemovesNobody() {
        TestProxy other = another("b", null, clock);
        TestPlayer there = other.join("Alex", "bw-1");
        proxy.on(SERVER, Duration.ofSeconds(40), null);
        TestProxy.seconds(clock, 30, other);
        proxy.module.service().cancel(SERVER, "Leon").join();

        TestProxy.seconds(clock, 25, other);

        assertEquals("bw-1", there.on());
        assertFalse(other.module.access().closed("bw-1"));
        assertTrue(says(there.heard(), "called off"));
        assertEquals(List.of("scheduled server:bw-1", "cancelled server:bw-1"), other.transitionTypes());
        assertEquals(proxy.transitions, other.transitions);
    }

    @Test
    void aProxyThatMissedTheEndRemovesNobody() {
        TestProxy other = another("b", null, clock);
        proxy.on(SERVER, Duration.ZERO, null);
        TestProxy.seconds(clock, 30, other);
        TestPlayer there = other.join("Alex", "bw-1");
        proxy.module.service().off(SERVER, MaintenanceActor.named("Leon")).join();

        TestProxy.seconds(clock, 15, other);

        assertEquals("bw-1", there.on());
        assertFalse(other.module.access().closed("bw-1"));
    }

    @Test
    void nobodyIsRemovedWhileTheStorageCannotBeRead() {
        TestPlayer player = proxy.join("Steve", "bw-1");
        TestPlayer online = proxy.join("Alex", "survival");
        proxy.on(SERVER, Duration.ZERO, null);
        proxy.on(NETWORK, Duration.ZERO, null);
        proxy.documents.down = true;

        seconds(60);

        assertEquals("bw-1", player.on());
        assertNull(player.disconnected);
        assertNull(online.disconnected);

        proxy.documents.down = false;
        seconds(1);

        assertTrue(player.disconnected != null && online.disconnected != null);
    }

    @Test
    void theGraceBeginsWhenAProxyLearnsOfTheStart() {
        TestProxy other = another("b", null, clock);
        TestPlayer there = other.join("Alex", "bw-1");
        TestProxy.seconds(clock, 1, other);
        proxy.on(SERVER, Duration.ZERO, null);

        TestProxy.seconds(clock, 29, other);
        assertTrue(other.module.access().closed("bw-1"));
        TestProxy.seconds(clock, 1, other);
        assertTrue(says(there.heard(), "You go to the lobby in 9 s."));
        TestProxy.seconds(clock, 8, other);
        assertEquals("bw-1", there.on());
        TestProxy.seconds(clock, 1, other);

        assertEquals("lobby", there.on());
    }

    @Test
    void theFirstClockToReachTheStartDecidesForAll() {
        TestProxy ahead = another("b", bus, new TestClock(clock, Duration.ofSeconds(40)));
        TestProxy behind = another("c", bus, new TestClock(clock, Duration.ofSeconds(-40)));
        TestPlayer there = behind.join("Alex", "bw-1");
        proxy.on(SERVER, Duration.ofSeconds(60), Duration.ofHours(1));

        TestProxy.seconds(clock, 20, proxy, ahead, behind);

        assertTrue(behind.module.access().closed("bw-1"));
        assertEquals("bw-1", there.on());
        TestProxy.seconds(clock, 11, proxy, ahead, behind);
        assertEquals("lobby", there.on());
        TestProxy.seconds(clock, 60, proxy, ahead, behind);
        assertEquals(1, behind.transitions.stream().filter(change -> change.type() == Type.STARTED).count());
        assertEquals(proxy.transitions, behind.transitions);
        assertEquals(proxy.transitions, ahead.transitions);
    }

    @Test
    void aStartMissedWhileEveryProxyWasOffHappensOnTheNextStart() {
        proxy.on(SERVER, Duration.ofMinutes(5), Duration.ofHours(1));
        clock.advance(Duration.ofMinutes(20));

        TestProxy again = another("a", bus, clock);
        assertEquals(List.of(), again.transitions);
        TestProxy.seconds(clock, 1, again);

        assertEquals(List.of("started server:bw-1"), again.transitionTypes());
        MaintenanceTransition late = again.transitions.getFirst();
        assertEquals(clock.millis(), late.at());
        assertEquals(TestClock.START + 300_000L, late.start());
        assertTrue(late.automatic());
    }

    @Test
    void aMaintenanceMissedCompletelyOnlyEnds() {
        proxy.on(SERVER, Duration.ofMinutes(5), Duration.ofMinutes(5));
        clock.advance(Duration.ofHours(1));

        TestProxy again = another("a", bus, clock);
        TestProxy.seconds(clock, 1, again);

        assertEquals(List.of("ended server:bw-1"), again.transitionTypes());
        assertEquals(List.of(), again.changes);
        assertFalse(again.module.access().closed("bw-1"));
    }

    @Test
    void apiCallsRemoveNobody() {
        TestPlayer onServer = proxy.join("Steve", "bw-1");
        TestPlayer online = proxy.join("Alex", "survival");

        assertTrue(proxy.module.service().setServer("bw-1", true, "BedwarsReset").join());
        assertTrue(proxy.module.service().setNetwork(true, null).join());
        seconds(300);

        assertEquals("bw-1", onServer.on());
        assertNull(online.disconnected);
        assertEquals(List.of(), onServer.heard());
        assertEquals(List.of(), onServer.bars);
        assertTrue(proxy.transitions.stream().allMatch(MaintenanceTransition::blockOnly));
        assertEquals("API", proxy.transitions.getLast().actor());
    }

    @Test
    void aClosedLobbyLeadsToTheNextOneAndTheLastOneOut() {
        TestPlayer player = proxy.join("Steve", "lobby");
        proxy.on(MaintenanceTarget.server("lobby"), Duration.ZERO, null);
        seconds(10);
        assertEquals("lobby-2", player.on());
        assertNull(player.disconnected);

        proxy.on(LOBBIES, Duration.ZERO, null);
        seconds(10);

        assertTrue(player.disconnected.contains("Group lobby is under maintenance and no other lobby is free."),
                player.disconnected);
    }

    private TestProxy balancing() {
        TestProxy balancing = new TestProxy(folder.resolve("balancing"), new TestDocuments(shared), bus, clock);
        balancing.balancing = true;
        return balancing.start();
    }

    @Test
    void anotherLobbyTakesThePlayerWhenTheEmptierOneRefuses() {
        proxy = balancing();
        proxy.join("Alex", "lobby");
        TestPlayer player = proxy.join("Steve", "bw-1");
        proxy.refusing.add("lobby-2");
        proxy.on(SERVER, Duration.ZERO, null);

        seconds(10);
        assertEquals("bw-1", player.on());
        seconds(1);

        assertEquals("lobby", player.on());
        assertEquals(List.of("lobby-2", "lobby"), proxy.expected);
        assertNull(player.disconnected);
    }

    @Test
    void aPlayerWhoLosesHisServerToARefusingLobbyIsCaughtByTheOtherOne() {
        proxy = balancing();
        proxy.join("Alex", "lobby");
        TestPlayer player = proxy.join("Steve", "bw-1");
        proxy.stranding.add("lobby-2");
        proxy.on(SERVER, Duration.ZERO, null);

        seconds(10);

        assertEquals("lobby", player.on());
        assertNull(player.disconnected);
    }

    @Test
    void lobbiesThatRestartAreTriedAgainWithPauses() {
        TestPlayer player = proxy.join("Steve", "bw-1");
        proxy.refusing.addAll(List.of("lobby", "lobby-2"));
        proxy.on(SERVER, Duration.ZERO, null);

        seconds(28);
        assertEquals(List.of("lobby", "lobby-2", "lobby", "lobby-2"), proxy.expected);
        assertNull(player.disconnected);
        proxy.refusing.clear();
        seconds(1);

        assertEquals("lobby", player.on());
    }

    @Test
    void lobbiesThatRefuseForAMinuteDoNotKeepThePlayerOnTheClosedServer() {
        TestPlayer player = proxy.join("Steve", "bw-1");
        proxy.refusing.addAll(List.of("lobby", "lobby-2"));
        proxy.on(SERVER, Duration.ZERO, null);

        seconds(69);
        assertNull(player.disconnected);
        assertEquals(8, proxy.expected.size());
        seconds(1);

        assertTrue(player.disconnected.contains("bw-1 is under maintenance"), player.disconnected);
        assertEquals(8, proxy.expected.size());
    }

    private TestPlayer lastLobbyRestarts() {
        proxy = balancing();
        proxy.on(MaintenanceTarget.server("lobby"), Duration.ZERO, null);
        TestPlayer player = proxy.join("Steve", "bw-1");
        proxy.refusing.add("lobby-2");
        proxy.on(SERVER, Duration.ZERO, null);
        seconds(11);
        proxy.offline.add("lobby-2");
        seconds(20);
        assertNull(player.disconnected);
        assertEquals(List.of("lobby-2"), proxy.expected);
        return player;
    }

    @Test
    void aLobbyThatGoesOfflineWhileItRestartsIsWaitedFor() {
        TestPlayer player = lastLobbyRestarts();
        proxy.refusing.clear();
        proxy.offline.clear();

        seconds(15);

        assertEquals("lobby-2", player.on());
        assertNull(player.disconnected);
    }

    @Test
    void aLobbyThatStaysOfflineIsWaitedForAMinuteAtMost() {
        TestPlayer player = lastLobbyRestarts();

        seconds(38);
        assertNull(player.disconnected);
        seconds(1);

        assertTrue(player.disconnected.contains("bw-1 is under maintenance"), player.disconnected);
    }

    @Test
    void aRestartingLobbyThatIsClosedMeanwhileIsNotWaitedFor() {
        TestPlayer player = lastLobbyRestarts();
        proxy.on(MaintenanceTarget.server("lobby-2"), Duration.ZERO, null);

        seconds(15);

        assertTrue(player.disconnected.contains("bw-1 is under maintenance"), player.disconnected);
    }

    @Test
    void whoeverComesBackLaterGetsANewMinute() {
        TestPlayer player = proxy.join("Steve", "bw-1");
        proxy.refusing.addAll(List.of("lobby", "lobby-2"));
        proxy.on(SERVER, Duration.ZERO, null);
        seconds(11);
        player.server = proxy.servers.get("survival");
        seconds(120);

        player.server = proxy.servers.get("bw-1");
        seconds(10);
        assertNull(player.disconnected);
        proxy.refusing.clear();
        seconds(10);

        assertEquals("lobby", player.on());
    }

    @Test
    void aConnectionThatIsAlreadyRunningIsNoRefusal() {
        TestPlayer player = proxy.join("Steve", "bw-1");
        TestPlayer stuck = proxy.join("Alex", "bw-1");
        proxy.busy.add("lobby");
        proxy.on(SERVER, Duration.ZERO, null);

        seconds(20);
        assertEquals("bw-1", player.on());
        assertNull(player.disconnected);
        proxy.busy.clear();
        stuck.server = proxy.servers.get("survival");
        seconds(1);
        assertEquals("lobby", player.on());

        proxy.busy.add("lobby");
        stuck.server = proxy.servers.get("bw-1");
        seconds(60);
        assertNull(stuck.disconnected);
        seconds(1);

        assertTrue(stuck.disconnected.contains("bw-1 is under maintenance"), stuck.disconnected);
        assertFalse(proxy.expected.contains("lobby-2"));
    }

    @Test
    void anEndDuringTheGraceCallsTheRemovalOff() {
        for (Duration length : new Duration[]{null, Duration.ofSeconds(5)}) {
            TestPlayer player = proxy.join("Steve", "bw-1");
            proxy.on(SERVER, Duration.ZERO, length);
            seconds(4);
            assertTrue(says(player.heard(), "You go to the lobby in"));
            assertEquals(1, player.bars.size());

            if (length == null) {
                proxy.module.service().off(SERVER, MaintenanceActor.named("Leon")).join();
            }
            seconds(20);

            assertTrue(says(player.heard(), "the maintenance is called off"));
            assertEquals(List.of(), player.bars);
            assertEquals("bw-1", player.on());
        }
    }

    @Test
    void anEndAfterTheGraceIsNotCalledOff() {
        TestPlayer builder = proxy.join("Steve", "bw-1", "prismarin.maintenance.bypass");
        proxy.on(SERVER, Duration.ZERO, null);
        seconds(15);
        builder.heard();

        proxy.module.service().off(SERVER, MaintenanceActor.named("Leon")).join();
        seconds(5);

        assertEquals(List.of(), builder.heard());
    }

    @Test
    void whoeverGetsAccessDuringTheGraceStays() {
        TestPlayer player = proxy.join("Steve", "bw-1");
        proxy.on(SERVER, Duration.ZERO, null);
        seconds(5);
        assertEquals(1, player.bars.size());

        proxy.run(null, "add Steve server bw-1");
        seconds(30);

        assertEquals("bw-1", player.on());
        assertNull(player.disconnected);
        assertEquals(List.of(), player.bars);
    }

    @Test
    void aPlayerWithoutAServerAtTheDeadlineOnlyLeavesAClosedNetwork() {
        TestPlayer player = proxy.join("Steve", "none");
        proxy.on(SERVER, Duration.ZERO, null);
        seconds(20);
        assertNull(player.disconnected);

        proxy.on(NETWORK, Duration.ZERO, null);
        seconds(10);

        assertTrue(player.disconnected.contains("We are working on the network right now."), player.disconnected);
    }

    @Test
    void theLastOpenLobbySaysThatPlayersAreDisconnected() {
        TestPlayer player = proxy.join("Steve", "lobby");
        TestPlayer staff = proxy.join("Alex", "lobby", "prismarin.maintenance.bypass");
        proxy.on(LOBBIES, Duration.ZERO, null);

        seconds(1);

        assertTrue(says(player.heard(), "Group lobby is now under maintenance. You will be disconnected in 9 s."));
        assertTrue(says(staff.heard(), "You can stay."));
    }

    @Test
    void timesThatCountDownAreRoundedUp() {
        TestPlayer player = proxy.join("Steve", "bw-1");
        proxy.on(SERVER, Duration.ofSeconds(20), null);
        clock.advance(Duration.ofMillis(400));
        proxy.runner.tick();
        assertTrue(says(player.heard(), "in 20 s."));

        clock.advance(Duration.ofMillis(19_600));
        proxy.runner.tick();
        clock.advance(Duration.ofMillis(300));
        proxy.runner.tick();

        assertTrue(says(player.heard(), "You go to the lobby in 10 s."));
        assertEquals("Maintenance has started · 10 s", TestPlayer.plain(player.bars.getFirst().name()));
    }

    @Test
    void everyTimeAfterTheWordInUsesItsOwnUnits() throws IOException {
        Files.createDirectories(folder.resolve("units"));
        Files.writeString(folder.resolve("units").resolve("messages_en.yml"), """
                maintenance:
                  time:
                    in:
                      minutes: "%count% IN-MIN"
                      seconds: "%count% IN-S"
                """);
        proxy = another("units", bus, clock);
        TestPlayer staff = proxy.join("Leon", "survival", "prismarin.admin.maintenance");
        TestPlayer player = proxy.join("Steve", "bw-1");
        proxy.run(staff, "server bw-1 on in 10m for 30m");
        assertTrue(says(staff.heard(), "goes under maintenance in 10 IN-MIN"));
        proxy.run(staff, "status");
        List<String> status = staff.heard();
        assertTrue(says(status, "in 10 IN-MIN"), status.toString());
        assertTrue(says(status, ", 40 min left"), status.toString());

        seconds(1);
        List<String> countdown = player.heard();
        assertTrue(says(countdown, "in 10 IN-MIN."), countdown.toString());
        assertTrue(says(countdown, "(39 min 59 s left)"), countdown.toString());
        seconds(599 - 30);
        assertEquals("Maintenance in 30 IN-S", TestPlayer.plain(player.bars.getFirst().name()));
        seconds(31);
        assertTrue(says(player.heard(), "You go to the lobby in 9 IN-S."));
        assertEquals("Maintenance has started · 9 s", TestPlayer.plain(player.bars.getFirst().name()));

        proxy.on(NETWORK, Duration.ZERO, Duration.ofMinutes(5));
        seconds(1);
        assertTrue(says(staff.heard(), "You will be disconnected in 9 IN-S."));
        assertEquals("5 IN-MIN", proxy.module.motd().orElseThrow().left());
    }

    @Test
    void germanDaysAfterInAreDative() {
        TestPlayer staff = proxy.join("Leon", "survival", "prismarin.admin.maintenance");
        when(staff.player.getEffectiveLocale()).thenReturn(Locale.GERMAN);
        proxy.run(staff, "server bw-1 on in 51h for 48h");
        assertTrue(says(staff.heard(), "bw-1 geht in 2 Tagen 3 h in Wartung"));
        proxy.run(staff, "status");
        List<String> status = staff.heard();
        assertTrue(says(status, "in 2 Tagen 3 h"), status.toString());
        assertTrue(says(status, "noch 4 Tage 3 h"), status.toString());
    }

    @Test
    void aReasonOfColourCodesAndSpacesIsNoReason() {
        TestPlayer player = proxy.join("Steve", "bw-1");
        proxy.module.service().open(new MaintenanceOrder(SERVER, "", " §c ", clock.millis() + 600_000L, 0L),
                MaintenanceActor.named("Leon")).join();
        seconds(1);
        List<String> heard = player.heard();
        assertTrue(says(heard, "in 10 min."), heard.toString());
        assertFalse(says(heard, "Reason"), heard.toString());
        proxy.run(null, "status");
        assertFalse(proxy.console.getLast().contains("Reason") || proxy.console.getLast().contains("\u00a7"),
                proxy.console.getLast());
    }

    @Test
    void whoeverPlansItIsNotToldTwice() {
        TestPlayer actor = proxy.join("Leon", "bw-1", "prismarin.admin.maintenance");
        TestPlayer other = proxy.join("Steve", "bw-1");
        proxy.run(actor, "server bw-1 on in 20s");
        actor.heard();

        seconds(1);
        assertEquals(List.of(), actor.heard());
        assertTrue(says(other.heard(), "in 19 s."));
        seconds(9);

        assertTrue(says(actor.heard(), "bw-1 goes under maintenance in 10 s."));
        assertTrue(says(other.heard(), "in 10 s."));
    }

    @Test
    void aMoveWithoutAnAnswerIsNotRepeatedAtOnceButNotForgotten() {
        TestPlayer player = proxy.join("Steve", "bw-1");
        proxy.holdConnections = true;
        proxy.on(SERVER, Duration.ZERO, null);

        seconds(24);
        assertEquals(1, proxy.expected.size());
        seconds(1);
        assertEquals(2, proxy.expected.size());
        proxy.holdConnections = false;
        seconds(15);

        assertEquals("lobby", player.on());
    }

    @Test
    void manyPlayersLeaveInBatches() {
        for (int index = 0; index < 50; index++) {
            proxy.join("Player" + index, "bw-1");
        }
        proxy.on(SERVER, Duration.ZERO, null);

        seconds(10);
        assertEquals(20, proxy.expected.size());
        seconds(1);
        assertEquals(40, proxy.expected.size());
        seconds(1);

        assertTrue(proxy.players.values().stream().allMatch(player -> player.on().equals("lobby")));
    }

    @Test
    void whoeverSlipsInLaterIsTakenOffAsWell() {
        proxy.on(SERVER, Duration.ZERO, null);
        seconds(30);
        TestPlayer late = proxy.join("Steve", "bw-1");

        seconds(1);

        assertEquals("lobby", late.on());
    }

    @Test
    void staffHearsStartAndEndExceptTheOneWhoTypedIt() {
        TestPlayer staff = proxy.join("Alex", "survival", "prismarin.admin.maintenance");
        TestPlayer actor = proxy.join("Leon", "survival", "prismarin.admin.maintenance");
        TestPlayer guest = proxy.join("Steve", "survival");

        proxy.run(actor, "server bw-1 on for 30s confirm");
        assertTrue(says(staff.heard(), "[Staff] bw-1 is now under maintenance (Leon)"));
        assertFalse(says(actor.heard(), "[Staff]"));
        seconds(31);

        assertTrue(says(staff.heard(), "[Staff] bw-1 is no longer under maintenance (Leon)"));
        assertTrue(says(actor.heard(), "[Staff] bw-1 is no longer under maintenance (Leon)"));
        assertEquals(List.of(), guest.heard());
        assertEquals(2, proxy.console.size());
    }

    @Test
    void whoeverEndsItDuringTheGraceOnlyReadsTheAnswer() {
        TestProxy second = another("b", bus, clock);
        TestPlayer actor = proxy.join("Leon", "bw-1", "prismarin.admin.maintenance");
        TestPlayer affected = proxy.join("Steve", "bw-1");
        TestPlayer staff = proxy.join("Alex", "bw-1", "prismarin.admin.maintenance");
        TestPlayer away = second.join("Bob", "bw-1");
        proxy.run(actor, "server bw-1 on confirm");
        TestProxy.seconds(clock, 3, proxy, second);
        List.of(actor, affected, staff, away).forEach(TestPlayer::heard);

        proxy.run(actor, "server bw-1 off");
        TestProxy.seconds(clock, 3, proxy, second);

        List<String> answer = actor.heard();
        assertEquals(1, answer.size(), answer.toString());
        assertTrue(says(answer, "bw-1 is open again."), answer.toString());
        assertTrue(says(affected.heard(), "bw-1: the maintenance is called off."));
        assertTrue(says(staff.heard(), "bw-1: the maintenance is called off."));
        assertTrue(says(away.heard(), "bw-1: the maintenance is called off."));
        assertEquals(List.of(), actor.bars);
    }

    @Test
    void whoeverCancelsAPlannedOneOnlyReadsTheAnswer() {
        TestPlayer actor = proxy.join("Leon", "bw-1", "prismarin.admin.maintenance");
        TestPlayer affected = proxy.join("Steve", "bw-1");
        for (String line : List.of("server bw-1 cancel", "server bw-1 off")) {
            proxy.run(actor, "server bw-1 on in 1m");
            seconds(20);
            assertTrue(says(actor.heard(), "in 50 s.") || actor.bars.size() == 1);
            affected.heard();
            actor.heard();

            proxy.run(actor, line);
            seconds(2);

            List<String> answer = actor.heard();
            assertEquals(1, answer.size(), answer.toString());
            assertTrue(says(answer, "bw-1: the planned maintenance is cancelled."), answer.toString());
            assertTrue(says(affected.heard(), "bw-1: the maintenance is called off."));
        }
    }

    @Test
    void aPlayerWhoSharesTheNameOfAPluginStillHearsIt() {
        TestPlayer namesake = proxy.join("Leon", "bw-1", "prismarin.admin.maintenance");
        proxy.on(SERVER, Duration.ZERO, null);
        seconds(2);
        namesake.heard();

        proxy.module.service().end(SERVER, "Leon").join();

        List<String> heard = namesake.heard();
        assertTrue(says(heard, "[Staff] bw-1 is no longer under maintenance (Leon)"), heard.toString());
        assertTrue(says(heard, "bw-1: the maintenance is called off."), heard.toString());
    }

    @Test
    void theConsoleDoesNotHearWhatItTypedItself() {
        TestPlayer staff = proxy.join("Alex", "survival", "prismarin.admin.maintenance");

        proxy.run(null, "server bw-1 on");

        assertEquals(1, proxy.console.size());
        assertTrue(proxy.console.getFirst().contains("bw-1 is now under maintenance."));
        assertFalse(proxy.console.getFirst().contains("[Staff]"));
        assertTrue(says(staff.heard(), "[Staff] bw-1 is now under maintenance"));
    }

    @Test
    void aSlowStorageDoesNotStopTheCountdownOrPileUpWork() {
        TestPlayer player = proxy.join("Steve", "bw-1");
        proxy.on(SERVER, Duration.ofSeconds(40), null);
        proxy.holdWork = true;

        seconds(39);

        assertEquals(1, proxy.waiting.size());
        assertTrue(says(player.heard(), "in 10 s."));
        proxy.work();
        seconds(12);
        assertEquals("lobby", player.on());
    }

    @Test
    void aFailedStartIsTriedAgainEveryFiveSeconds() {
        proxy.on(SERVER, Duration.ofSeconds(5), null);
        proxy.documents.failWrites = true;
        seconds(8);
        assertEquals(List.of(), proxy.module.service().book().closing());
        assertTrue(proxy.module.access().closed("bw-1"));

        proxy.documents.failWrites = false;
        seconds(1);
        assertEquals(List.of(), proxy.module.service().book().closing());
        seconds(1);

        assertEquals(1, proxy.module.service().book().closing().size());
        assertEquals(1, proxy.transitions.stream().filter(change -> change.type() == Type.STARTED).count());
    }

    @Test
    void theReasonIsPlainText() {
        TestPlayer player = proxy.join("Steve", "bw-1");
        proxy.module.service().open(new MaintenanceOrder(SERVER, "", "<red>New</red> %left% &a map",
                clock.millis() + 60_000L, clock.millis() + 3_660_000L),
                MaintenanceActor.named("Leon")).join();

        seconds(1);

        String message = player.heard().getFirst();
        assertTrue(message.contains("Reason: <red>New</red> %left% &a map"), message);
        assertTrue(message.contains("Until: 13:01 (1 h 1 min left)"), message);
    }
}

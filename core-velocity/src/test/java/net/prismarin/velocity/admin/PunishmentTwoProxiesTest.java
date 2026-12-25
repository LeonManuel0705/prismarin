// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.prismarin.api.event.EventBus;
import net.prismarin.api.moderation.Punishment;
import net.prismarin.api.moderation.PunishmentRequest;
import net.prismarin.api.moderation.PunishmentService;
import net.prismarin.api.moderation.PunishmentType;
import net.prismarin.shared.admin.AuditLog;
import net.prismarin.shared.event.SimpleEventBus;
import net.prismarin.shared.moderation.DocumentPunishmentService;
import net.prismarin.shared.moderation.PunishmentBus;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import net.prismarin.velocity.admin.ProxyNode.Guest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PunishmentTwoProxiesTest {

    private static final UUID STEVE = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID MOD = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final String HOME = "203.0.113.7";
    private static final String ELSEWHERE = "198.51.100.4";
    private static final String ISSUED = "punishment.staff.issued";
    private static final String OFFLINE = "punishment.kick-offline";
    private static final String NOT_ONLINE = "staff.not-online";

    private final SharedBus redis = new SharedBus();
    private final Map<String, UUID> known = new HashMap<>(Map.of("Steve", STEVE));
    private JsonFileDocumentStore store;
    private ProxyNode here;
    private ProxyNode there;
    private Guest mod;

    @TempDir
    Path folder;

    @BeforeEach
    void setUp() {
        store = new JsonFileDocumentStore(folder.resolve("shared"));
        start(true);
    }

    private void start(boolean withRedis) {
        here = new ProxyNode(folder.resolve("a"), store, withRedis ? redis.connect("proxy") : null, known);
        there = new ProxyNode(folder.resolve("b"), store, withRedis ? redis.connect("proxy") : null, known);
        mod = here.join(MOD, "Mod", ELSEWHERE, StaffCommands.STAFF, PunishmentFlow.PUNISH, "prismarin.staff.ban",
                "prismarin.staff.ipban", "prismarin.staff.mute", "prismarin.staff.kick", "prismarin.staff.warn");
    }

    private PunishmentService gameServer() {
        EventBus events = new SimpleEventBus();
        new PunishmentBus(redis.connect("bw-1")).relay(events);
        return new DocumentPunishmentService(store, Runnable::run, events, Clock.systemUTC());
    }

    private Guest steve(String... permissions) {
        return there.join(STEVE, "Steve", HOME, permissions);
    }

    private void staff(String line) {
        here.run(mod.player, line);
    }

    private List<Punishment> record() {
        return here.punishments.history(STEVE).join();
    }

    private List<String> audit() {
        return here.audit.latest(null, 100).join().stream().map(AuditLog.Entry::action).sorted().toList();
    }

    private static void awaitLine(List<String> lines, String expected) {
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            while (!lines.contains(expected)) {
                Thread.sleep(10L);
            }
        }, () -> "never heard " + expected + ", only " + lines);
    }

    @Test
    void aBanDisconnectsThePlayerOnTheOtherProxyOnce() {
        Guest steve = steve();

        staff("ban Steve griefing");

        assertEquals(List.of("punishment.screen.ban"), steve.screens);
        assertEquals(1, record().size());
        assertEquals(List.of(ISSUED), mod.heard);
        assertEquals(List.of(ISSUED), here.console);
        assertEquals(List.of(), there.console);
        assertEquals(List.of("ban"), audit());
    }

    @Test
    void everyMessageTwiceStillEnforcesOnce() {
        redis.deliverEachMessage(2);
        Guest steve = steve();

        staff("warn Steve language");
        staff("mute Steve insults");
        staff("unmute Steve");
        staff("kick Steve");

        assertEquals(List.of("punishment.notice.warn", "punishment.notice.mute", "punishment.notice.unmuted"),
                steve.heard);
        assertEquals(List.of("mute", "unmute"), steve.backend);
        assertEquals(List.of("punishment.screen.kick"), steve.screens);
        assertEquals(List.of(ISSUED, ISSUED, "punishment.staff.revoked", ISSUED), mod.heard);
        assertEquals(List.of("kick", "mute", "unmute", "warn"), audit());
    }

    @Test
    void aPunishmentOnTheOwnProxyIsNotEnforcedAgainThere() {
        Guest steve = here.join(STEVE, "Steve", HOME);

        staff("warn Steve language");
        staff("mute Steve insults");
        staff("unmute Steve");
        staff("ban Steve griefing");

        assertEquals(List.of("punishment.notice.warn", "punishment.notice.mute", "punishment.notice.unmuted"),
                steve.heard);
        assertEquals(List.of("mute", "unmute"), steve.backend);
        assertEquals(List.of("punishment.screen.ban"), steve.screens);
        assertEquals(List.of("ban", "mute", "unmute", "warn"), audit());
    }

    @Test
    void anIpBanEmptiesTheAddressOnEveryProxyAndNeverSendsIt() {
        Guest steve = steve();
        Guest sibling = there.join(UUID.randomUUID(), "Alex", HOME);
        Guest siblingHere = here.join(UUID.randomUUID(), "Efe", HOME);
        Guest trusted = there.join(UUID.randomUUID(), "Kai", HOME, PunishmentFlow.IP_BYPASS);
        Guest stranger = there.join(UUID.randomUUID(), "Noor", ELSEWHERE);

        staff("ipban Steve botting");

        for (Guest banned : List.of(steve, sibling, siblingHere)) {
            assertEquals(List.of("punishment.screen.ipban"), banned.screens);
        }
        assertEquals(List.of(), trusted.screens);
        assertEquals(List.of(), stranger.screens);
        assertTrue(redis.sent().stream().noneMatch(message -> message.contains(HOME)), redis.sent()::toString);
    }

    @Test
    void aGameServerThatPunishesAndLiftsThroughTheApiReachesTheProxyOfThePlayer() {
        Guest steve = steve();
        PunishmentService server = gameServer();

        server.punish(STEVE, "Steve", PunishmentType.MUTE, "spam", "AntiSpam", null).join();
        server.revoke(STEVE, PunishmentType.MUTE, "AntiSpam").join();
        server.punish(STEVE, "Steve", PunishmentType.BAN, "fly", "AntiCheat", Duration.ofDays(1)).join();

        assertEquals(List.of("mute", "unmute"), steve.backend);
        assertEquals(List.of("punishment.notice.mute", "punishment.notice.unmuted"), steve.heard);
        assertEquals(List.of("punishment.screen.tempban"), steve.screens);
        assertEquals(List.of(), mod.heard);
        assertEquals(List.of(), audit());
    }

    @Test
    void aKickNeedsAPlayerOnSomeProxy() {
        Guest steve = steve();

        staff("kick Steve");
        assertEquals(List.of("punishment.screen.kick"), steve.screens);
        assertEquals(List.of(ISSUED), mod.heard);

        staff("kick Steve");
        awaitLine(mod.heard, NOT_ONLINE);
        assertEquals(List.of(ISSUED, NOT_ONLINE), mod.heard);
        assertEquals(1, record().size());
        assertEquals(List.of("kick"), audit());
    }

    @Test
    void aKickNobodyConfirmsIsNoSuccessAndNeverHappensLater() {
        Guest steve = steve();
        redis.hold(PunishmentBus.ISSUED, "kick");

        staff("kick Steve");
        awaitLine(mod.heard, OFFLINE);
        redis.release();

        assertEquals(List.of(OFFLINE), mod.heard);
        assertEquals(List.of(), here.console);
        assertEquals(List.of(), steve.screens);
        assertEquals(List.of("kick"), audit());
    }

    @Test
    void aLateMessageDoesNotKickOrWarnAgainOnTheProxyThePlayerCameBackTo() {
        here.join(STEVE, "Steve", HOME);
        redis.hold(PunishmentBus.ISSUED);
        staff("warn Steve language");
        staff("kick Steve");
        Guest back = steve();

        redis.release();

        assertEquals(List.of(), back.screens);
        assertEquals(List.of(), back.heard);
    }

    @Test
    void anOldKickIsNotCarriedOutAnymore() {
        Guest steve = steve();
        long issued = System.currentTimeMillis() - PunishmentEnforcer.LATE.toMillis() - 1_000L;
        PunishmentService server = new DocumentPunishmentService(store, Runnable::run, new SimpleEventBus(),
                Clock.fixed(Instant.ofEpochMilli(issued), ZoneOffset.UTC));
        Punishment kick = server.punish(STEVE, "Steve", PunishmentType.KICK, "", "AntiCheat", null).join();

        assertFalse(there.flow.enforcer().enforceStored(kick.id(), STEVE).join());
        assertEquals(List.of(), steve.screens);
    }

    @Test
    void templatesKickFromTheMenuAndTheApiToo() {
        Guest steve = steve();
        here.answersMenus(mod);
        staff("punish Steve");
        here.flow.chosen(mod.player, STEVE, "name");
        assertEquals(List.of(ISSUED), mod.heard);
        assertEquals(List.of("punish-menu"), mod.backend);
        assertEquals(List.of("punishment.screen.kick"), steve.screens);
        assertEquals(List.of(ISSUED), mod.heard);

        here.flow.register(new PunishmentTemplate("afk", Map.of("en", "Afk"), "BOOK", "",
                List.of(new PunishmentTemplate.Step(PunishmentType.KICK, null)), null, Map.of()));
        Guest back = steve();
        here.flow.punish(STEVE, "afk", "AntiAfk", "").join();
        assertEquals(List.of("punishment.screen.kick"), back.screens);
        assertEquals(List.of(ISSUED, ISSUED), here.console);
    }

    @Test
    void aTemplateKickForAnOfflinePlayerOnlyGoesIntoTheRecord() {
        staff("punish Steve name");
        awaitLine(mod.heard, ISSUED);

        assertEquals(List.of(OFFLINE, ISSUED), mod.heard);
        assertEquals(PunishmentType.KICK, record().getFirst().type());
    }

    @Test
    void anExemptPlayerOnTheOtherProxyStaysExemptForStaffButNotForTheConsole() {
        Guest steve = steve(PunishmentFlow.EXEMPT);
        here.answersMenus(mod);

        staff("ban Steve griefing");
        staff("punish Steve");

        assertEquals(List.of("punishment.exempt", "punishment.exempt"), mod.heard);
        assertEquals(List.of(), record());

        here.console("ban Steve griefing");
        assertEquals(List.of("punishment.screen.ban"), steve.screens);
    }

    @Test
    void aVanishedPlayerOnTheOtherProxyIsNotOnlineForStaffWhoCannotSeeHim() {
        Guest steve = steve();
        there.vanish.update(STEVE, true, 1);

        staff("kick Steve");
        staff("ipban Steve botting");
        assertEquals(List.of(NOT_ONLINE, NOT_ONLINE), mod.heard);
        assertEquals(List.of(), record());

        here.console("kick Steve");
        assertEquals(List.of("punishment.screen.kick"), steve.screens);
    }

    @Test
    void aLateBanOrMuteThatWasLiftedMeanwhileDoesNothing() {
        Guest steve = steve();
        redis.hold(PunishmentBus.ISSUED);
        staff("ban Steve griefing");
        staff("mute Steve insults");
        staff("unban Steve");
        staff("unmute Steve");

        redis.release();

        assertEquals(List.of(), steve.screens);
        assertFalse(steve.backend.contains("mute"));
    }

    @Test
    void aMuteAndItsEndArriveInTheWrongOrderAndThePlayerCanWrite() {
        Guest steve = steve();
        redis.hold(PunishmentBus.ISSUED, PunishmentBus.LIFTED);
        staff("mute Steve insults");
        staff("unmute Steve");

        redis.releaseReversed();

        assertEquals(List.of("unmute"), steve.backend);
    }

    @Test
    void anOldEndOfAMuteDoesNotLiftTheNewOne() {
        Guest steve = steve();
        staff("mute Steve insults");
        redis.hold(PunishmentBus.LIFTED);
        staff("unmute Steve");
        staff("mute Steve again");

        redis.release();

        assertEquals(List.of("mute", "mute"), steve.backend);
        assertFalse(steve.heard.contains("punishment.notice.unmuted"));
    }

    @Test
    void aLostMessageIsMadeUpForOnTheNextServerSwitch() {
        Guest steve = steve();
        redis.hold(PunishmentBus.ISSUED);
        staff("ban Steve griefing");
        assertEquals(List.of(), steve.screens);

        there.switches(steve);

        assertEquals(List.of("punishment.screen.ban"), steve.screens);
    }

    @Test
    void withoutRedisTheNextServerSwitchFindsBansMutesAndIpBans() {
        start(false);
        Guest steve = steve();
        Guest sibling = there.join(UUID.randomUUID(), "Alex", HOME);
        Guest trusted = there.join(UUID.randomUUID(), "Kai", HOME, PunishmentFlow.IP_BYPASS);

        staff("mute Steve insults");
        there.switches(steve);
        assertEquals(List.of("mute"), steve.backend);
        staff("unmute Steve");
        there.switches(steve);
        assertEquals(List.of("mute"), steve.backend);

        String hash = new AddressKeys(store).of(sibling.player.getRemoteAddress()).orElseThrow();
        here.punishments.punish(PunishmentRequest.of(STEVE, "Steve", PunishmentType.BAN, "bot", "Mod", null)
                .withAddress(hash)).join();
        for (Guest guest : List.of(steve, sibling, trusted)) {
            assertEquals(List.of(), guest.screens);
            there.switches(guest);
        }
        assertEquals(List.of("punishment.screen.ipban"), steve.screens);
        assertEquals(List.of("punishment.screen.ipban"), sibling.screens);
        assertEquals(List.of(), trusted.screens);
    }

    @Test
    void aPunishmentIssuedDuringTheLoginTakesEffectOnTheFirstServer() {
        start(false);
        Guest steve = steve();
        assertEquals(Optional.empty(), there.login(steve));
        staff("mute Steve insults");
        there.arrives(steve);
        assertEquals(List.of("mute"), steve.backend);

        staff("ban Steve griefing");
        there.arrives(steve);

        assertEquals(List.of("punishment.screen.ban"), steve.screens);
    }

    @Test
    void theFirstServerDoesNotAskForTheAddressAgain() {
        start(false);
        Guest sibling = there.join(UUID.randomUUID(), "Alex", HOME);
        String hash = new AddressKeys(store).of(sibling.player.getRemoteAddress()).orElseThrow();
        here.punishments.punish(PunishmentRequest.of(STEVE, "Steve", PunishmentType.BAN, "bot", "Mod", null)
                .withAddress(hash)).join();

        there.arrives(sibling);
        assertEquals(List.of(), sibling.screens);
        there.switches(sibling);

        assertEquals(List.of("punishment.screen.ipban"), sibling.screens);
    }

    @Test
    void anArrivalAfterALobbyRescueAsksForTheAddressToo() {
        start(false);
        Guest sibling = there.join(UUID.randomUUID(), "Alex", HOME);
        there.arrives(sibling);
        String hash = new AddressKeys(store).of(sibling.player.getRemoteAddress()).orElseThrow();
        here.punishments.punish(PunishmentRequest.of(STEVE, "Steve", PunishmentType.BAN, "bot", "Mod", null)
                .withAddress(hash)).join();

        there.arrives(sibling);

        assertEquals(List.of("punishment.screen.ipban"), sibling.screens);
    }

    @Test
    void withoutRedisALiftedBanLetsThePlayerSwitchAndAKickSaysNotOnline() {
        start(false);
        Guest steve = steve();
        staff("ban Steve griefing");
        staff("unban Steve");
        there.switches(steve);
        staff("kick Steve");

        assertEquals(List.of(), steve.screens);
        assertEquals(NOT_ONLINE, mod.heard.getLast());
    }

    @Test
    void staffHearOfAPunishmentOnceOnTheProxyThatIssuedIt() {
        Guest other = there.join(UUID.randomUUID(), "Admin", ELSEWHERE, StaffCommands.STAFF);
        steve();
        redis.deliverEachMessage(3);

        staff("tempban Steve 1d griefing");

        assertEquals(List.of(ISSUED), mod.heard);
        assertEquals(List.of(), other.heard);
        assertEquals(1, record().size());
    }
}

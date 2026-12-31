// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.UnaryOperator;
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

class PunishmentLaneTest {

    private static final UUID STEVE = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final String HOME = "203.0.113.7";
    private static final String BANNED = "punishment.screen.ban";
    private static final PunishmentLimits SHORT = new PunishmentLimits(Duration.ofMillis(10), Duration.ofSeconds(5),
            Duration.ofSeconds(1), Duration.ofMillis(300), Duration.ofMillis(100), Duration.ofMillis(100),
            Duration.ofMillis(100));

    private static final class LateAnswer extends CompletableFuture<List<Punishment>> {

        private final CompletableFuture<Void> limitPassed = new CompletableFuture<>();

        @Override
        public CompletableFuture<List<Punishment>> whenComplete(
                BiConsumer<? super List<Punishment>, ? super Throwable> action) {
            CompletableFuture<List<Punishment>> result = super.whenComplete(action);
            limitPassed.complete(null);
            return result;
        }

        private void arrivesAfterTheLimit() {
            limitPassed.orTimeout(10, TimeUnit.SECONDS).join();
            complete(List.of());
        }
    }

    private SharedBus redis;
    private JsonFileDocumentStore store;
    private ProxyNode proxy;
    private Guest steve;

    @TempDir
    Path folder;

    @BeforeEach
    void setUp() {
        store = new JsonFileDocumentStore(folder.resolve("shared"));
        start(SHORT);
    }

    private void start(PunishmentLimits limits) {
        redis = new SharedBus();
        proxy = new ProxyNode(folder.resolve("a"), store, redis.connect("proxy"), Map.of("Steve", STEVE), limits);
        steve = proxy.join(STEVE, "Steve", HOME);
    }

    private PunishmentService gameServer() {
        EventBus events = new SimpleEventBus();
        new PunishmentBus(redis.connect("bw-1")).relay(events);
        return new DocumentPunishmentService(store, Runnable::run, events, Clock.systemUTC());
    }

    private static PunishmentRequest about(PunishmentType type) {
        return PunishmentRequest.of(STEVE, "Steve", type, "bot", "Mod", null);
    }

    private void firstReadNeverAnswers() {
        AtomicInteger reads = new AtomicInteger();
        proxy.reads = answer -> reads.getAndIncrement() == 0 ? new CompletableFuture<>() : answer;
    }

    private LateAnswer firstReadIsLate() {
        LateAnswer late = new LateAnswer();
        AtomicInteger reads = new AtomicInteger();
        proxy.reads = answer -> reads.getAndIncrement() == 0 ? late : answer;
        return late;
    }

    private static void await(List<String> lines, String expected) {
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            while (!lines.contains(expected)) {
                Thread.sleep(10L);
            }
        }, () -> "never saw " + expected + ", only " + lines);
    }

    private boolean enforced(Punishment punishment) {
        return assertTimeoutPreemptively(Duration.ofSeconds(10), () ->
                proxy.flow.enforcer().handled(punishment.id()).orElseThrow().join());
    }

    @Test
    void aReadThatNeverAnswersHoldsALaterBanOnlyUntilTheLimit() {
        firstReadNeverAnswers();
        proxy.switches(steve);

        proxy.console("ban Steve griefing");

        await(proxy.console, "punishment.staff.issued");
        assertEquals(List.of(BANNED), steve.screens);
        assertEquals(List.of("ban"), proxy.audit.latest(null, 10).join().stream().map(AuditLog.Entry::action)
                .toList());
    }

    @Test
    void aBanThatWaitedIsEnforcedEvenWhenTheStorageNeverAnswersAgain() {
        proxy.reads = answer -> new CompletableFuture<>();
        proxy.switches(steve);

        proxy.punishments.punish(about(PunishmentType.BAN)).join();

        await(steve.screens, BANNED);
    }

    @Test
    void aBanLiftedWhileItWaitedIsNotEnforced() {
        firstReadNeverAnswers();
        proxy.switches(steve);
        Punishment ban = proxy.punishments.punish(about(PunishmentType.BAN)).join();

        gameServer().revoke(STEVE, PunishmentType.BAN, "Mod").join();

        assertFalse(enforced(ban));
        assertEquals(List.of(), steve.screens);
    }

    @Test
    void aBanLiftedWhileItWaitedIsNotEnforcedWithoutTheStorageEither() {
        proxy.reads = answer -> new CompletableFuture<>();
        proxy.switches(steve);
        Punishment ban = proxy.punishments.punish(about(PunishmentType.BAN)).join();

        gameServer().revoke(STEVE, PunishmentType.BAN, "Mod").join();

        assertFalse(enforced(ban));
        assertEquals(List.of(), steve.screens);
    }

    @Test
    void aMutedPlayerWhoRejoinsBehindAHangingReadIsMutedAgain() {
        proxy.punishments.punish(about(PunishmentType.MUTE)).join();
        firstReadNeverAnswers();
        proxy.arrives(steve);
        Guest back = proxy.join(STEVE, "Steve", HOME);

        proxy.arrives(back);

        await(back.backend, "mute");
        assertEquals(List.of("mute"), back.backend);
    }

    @Test
    void aBanFoundAfterTheLimitStillDisconnectsThePlayer() {
        new DocumentPunishmentService(store, Runnable::run, new SimpleEventBus(), Clock.systemUTC())
                .punish(about(PunishmentType.BAN)).join();
        LateAnswer late = firstReadIsLate();
        proxy.arrives(steve);
        assertEquals(List.of(), steve.screens);

        late.arrivesAfterTheLimit();

        assertEquals(List.of(BANNED), steve.screens);
    }

    @Test
    void aMuteFoundAfterTheLimitStillReachesTheServer() {
        proxy.punishments.punish(about(PunishmentType.MUTE)).join();
        steve.backend.clear();
        LateAnswer late = firstReadIsLate();
        proxy.switches(steve);

        late.arrivesAfterTheLimit();

        assertEquals(List.of("mute"), steve.backend);
    }

    @Test
    void aBanFromAnotherProxyIsEnforcedAfterALateRead() {
        LateAnswer late = firstReadIsLate();
        Punishment ban = gameServer().punish(about(PunishmentType.BAN)).join();
        assertFalse(enforced(ban));
        assertEquals(List.of(), steve.screens);

        late.arrivesAfterTheLimit();

        assertEquals(List.of(BANNED), steve.screens);
    }

    @Test
    void aBanFromAnotherProxyThatWasLiftedBeforeTheLateReadIsNotEnforced() {
        LateAnswer late = firstReadIsLate();
        PunishmentService gameServer = gameServer();
        gameServer.punish(about(PunishmentType.BAN)).join();
        gameServer.revoke(STEVE, PunishmentType.BAN, "Mod").join();

        late.arrivesAfterTheLimit();

        assertEquals(List.of(), steve.screens);
    }

    @Test
    void aStorageThatIsAlwaysTooSlowIsAskedTwiceAndNoMore() {
        List<LateAnswer> answers = new ArrayList<>();
        proxy.reads = answer -> {
            answers.add(new LateAnswer());
            return answers.getLast();
        };
        proxy.switches(steve);
        answers.getFirst().arrivesAfterTheLimit();
        assertEquals(2, answers.size());
        answers.getLast().arrivesAfterTheLimit();
        assertEquals(2, answers.size());

        gameServer().punish(about(PunishmentType.BAN)).join();
        answers.getLast().arrivesAfterTheLimit();
        assertEquals(4, answers.size());
        answers.getLast().arrivesAfterTheLimit();
        assertEquals(4, answers.size());
    }

    @Test
    void onlyAStorageFailureCountsAsAMissedCheck() {
        CheckFailures failures = mock(CheckFailures.class);
        PunishmentEnforcer enforcer = new PunishmentEnforcer(proxy.context, proxy.flow, new AddressKeys(store), null,
                proxy.direct, mock(LoginCheck.class), failures, SHORT);
        proxy.reads = answer -> CompletableFuture.failedFuture(new IllegalStateException("down"));
        enforcer.arrived(steve.player, true);
        verify(failures).serverSwitch(eq("Steve"), any());

        proxy.reads = UnaryOperator.identity();
        doThrow(new IllegalStateException("a bug")).when(steve.player).disconnect(any());
        gameServer().punish(about(PunishmentType.BAN)).join();
        enforcer.arrived(steve.player, true);

        verifyNoMoreInteractions(failures);
    }

    @Test
    void twoStepsForOnePlayerNeverOverlap() {
        start(PunishmentLimits.DEFAULT);
        Deque<Runnable> reads = new ArrayDeque<>();
        proxy.reads = answer -> {
            CompletableFuture<List<Punishment>> slow = new CompletableFuture<>();
            List<Punishment> asOfNow = answer.join();
            reads.add(() -> slow.complete(asOfNow));
            return slow;
        };
        PunishmentService gameServer = gameServer();
        gameServer.punish(about(PunishmentType.MUTE)).join();
        gameServer.revoke(STEVE, PunishmentType.MUTE, "Mod").join();
        assertEquals(1, reads.size());

        while (!reads.isEmpty()) {
            reads.removeLast().run();
        }

        assertEquals(List.of("mute", "unmute"), steve.backend);
    }

    @Test
    void anUnmuteReachesTheServerEvenWhenTheStorageCannotBeRead() {
        proxy.console("mute Steve insults");
        proxy.reads = answer -> CompletableFuture.failedFuture(new IllegalStateException("down"));

        proxy.console("unmute Steve");

        assertEquals(List.of("mute", "unmute"), steve.backend);
        assertEquals(List.of("punishment.notice.mute", "punishment.notice.unmuted"), steve.heard);
    }

    @Test
    void aServerThatWasReloadedHearsOfAMuteAgainWithoutTheStorage() {
        proxy.reloads(steve);
        proxy.console("mute Steve insults");
        proxy.reads = answer -> CompletableFuture.failedFuture(new IllegalStateException("down"));

        proxy.reloads(steve);
        proxy.console("unmute Steve");
        proxy.reloads(steve);

        assertEquals(List.of("arrival", "mute", "arrival", "mute", "unmute", "arrival"), steve.backend);
        assertEquals(List.of("punishment.notice.mute", "punishment.notice.unmuted"), steve.heard);
    }

    @Test
    void aClaimThatFailsStillKicksThePlayer() {
        redis.answerClaims(won -> CompletableFuture.failedFuture(new IllegalStateException("Redis is gone")));

        gameServer().punish(about(PunishmentType.KICK)).join();

        assertEquals(List.of("punishment.screen.kick"), steve.screens);
    }

    @Test
    void aClaimWithoutAnAnswerKicksNobodyAndFreesTheLane() {
        redis.answerClaims(won -> new CompletableFuture<>());
        PunishmentService gameServer = gameServer();

        Punishment kick = gameServer.punish(about(PunishmentType.KICK)).join();

        assertFalse(enforced(kick));
        assertEquals(List.of(), steve.screens);
        gameServer.punish(about(PunishmentType.BAN)).join();
        await(steve.screens, BANNED);
    }

    @Test
    void messagesWithoutAPlayerOrAnIdAreIgnored() {
        for (String op : List.of("issued", "lifted", "look", "kick", "seen", "kicked")) {
            for (String rest : List.of("", ",\"player\":\"" + STEVE + "\"",
                    ",\"player\":\"Steve\",\"punishment\":\"x\"",
                    ",\"punishment\":\"x\",\"type\":\"BAN\"", ",\"player\":\"" + STEVE + "\",\"type\":\"MUTE\"",
                    ",\"player\":\"" + STEVE + "\",\"punishment\":\"x\",\"type\":\"JAIL\"")) {
                redis.connect("bw-1").publish(PunishmentBus.CHANNEL, "{\"op\":\"" + op + "\"" + rest + "}");
            }
        }
        assertEquals(List.of(), proxy.crashed);
        assertEquals(List.of(), steve.screens);

        gameServer().punish(about(PunishmentType.BAN)).join();

        assertEquals(List.of(BANNED), steve.screens);
    }
}

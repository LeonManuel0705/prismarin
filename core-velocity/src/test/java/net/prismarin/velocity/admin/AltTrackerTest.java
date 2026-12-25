// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.mock;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.UnaryOperator;
import net.prismarin.api.moderation.Punishment;
import net.prismarin.api.moderation.PunishmentRequest;
import net.prismarin.api.moderation.PunishmentType;
import net.prismarin.shared.admin.AuditLog;
import net.prismarin.shared.moderation.AltStore;
import net.prismarin.shared.moderation.DocumentAltService;
import net.prismarin.shared.storage.DocumentStore;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import net.prismarin.velocity.admin.ProxyNode.Guest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.stubbing.Answer;

class AltTrackerTest {

    private static final UUID STEVE = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID ALEX = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final UUID KAI = UUID.fromString("00000000-0000-0000-0000-00000000000c");
    private static final String HOME = "203.0.113.7";
    private static final String BANNED = "punishment.screen.ban";

    private final Deque<Runnable> stalled = new ArrayDeque<>();
    private final SharedBus redis = new SharedBus();
    private JsonFileDocumentStore store;
    private boolean slow;
    private boolean down;

    @TempDir
    Path folder;

    @BeforeEach
    void setUp() {
        store = new JsonFileDocumentStore(folder.resolve("shared"));
    }

    private ProxyNode node(String name, DocumentStore documents, Duration login) {
        return new ProxyNode(folder.resolve(name), documents, redis.connect("proxy"),
                Map.of("Steve", STEVE, "Alex", ALEX, "Kai", KAI), new PunishmentLimits(Duration.ofMillis(10), login,
                Duration.ofSeconds(1), Duration.ofSeconds(5), Duration.ofSeconds(1), Duration.ofSeconds(2),
                Duration.ofSeconds(1)));
    }

    private AltTracker tracker(ProxyNode node, Executor storage) {
        DocumentAltService alts = new DocumentAltService(new AltStore(store, Clock.systemUTC(), 10, 10,
                Duration.ofDays(90).toMillis()), node.punishments, storage);
        return new AltTracker(node.context, new AltSettings(10, 10, Duration.ofDays(90).toMillis(), true, true,
                List.of()), alts, new AddressKeys(store), node.flow, node.direct);
    }

    private static Guest joined(ProxyNode node, AltTracker tracker, UUID uuid, String name, String... permissions) {
        Guest guest = node.join(uuid, name, HOME, permissions);
        assertEquals(Optional.empty(), node.login(guest, tracker::onLogin));
        return guest;
    }

    private DocumentStore flaky() {
        Answer<Object> stored = delegatesTo(store);
        return mock(DocumentStore.class, call -> {
            if (down) {
                throw new IllegalStateException("The storage is down");
            }
            return stored.answer(call);
        });
    }

    private void storage(Runnable task) {
        if (slow) {
            stalled.add(task);
        } else {
            task.run();
        }
    }

    private void storageAnswers() {
        while (!stalled.isEmpty()) {
            stalled.remove().run();
        }
    }

    private static List<String> audit(ProxyNode node) {
        return node.audit.latest(null, 100).join().stream().map(AuditLog.Entry::action).toList();
    }

    @Test
    void aBanOnOneProxyRemovesTheAltsOnEveryProxyOnce() {
        ProxyNode here = node("a", store, Duration.ofSeconds(5));
        ProxyNode there = node("b", store, Duration.ofSeconds(5));
        AltTracker hereTracker = tracker(here, Runnable::run);
        AltTracker thereTracker = tracker(there, Runnable::run);
        redis.deliverEachMessage(2);
        joined(here, hereTracker, STEVE, "Steve");
        Guest alex = joined(there, thereTracker, ALEX, "Alex");
        Guest kai = joined(there, thereTracker, KAI, "Kai", AltTracker.BYPASS);

        here.console("ban Steve griefing");

        assertEquals(List.of(BANNED), alex.screens);
        assertEquals(List.of(), kai.screens);
        assertEquals(List.of("alts.removed"), there.console);
        assertEquals(List.of("punishment.staff.issued"), here.console);
        assertEquals(List.of("ban"), audit(here));
        assertEquals(1, here.punishments.history(STEVE).join().size());
        assertEquals(List.of(), here.punishments.history(ALEX).join());
    }

    @Test
    void aBanLiftedDuringTheLookupLeavesTheAltsAlone() {
        ProxyNode node = node("a", store, Duration.ofSeconds(5));
        AltTracker tracker = tracker(node, this::storage);
        joined(node, tracker, STEVE, "Steve");
        Guest alex = joined(node, tracker, ALEX, "Alex");
        slow = true;
        node.console("ban Steve griefing");
        node.console("unban Steve");
        assertEquals(1, stalled.size());

        storageAnswers();

        assertEquals(List.of(), alex.screens);
    }

    @Test
    void onlyTheBanInForceRemovesTheAlts() {
        ProxyNode node = node("a", store, Duration.ofSeconds(5));
        AltTracker tracker = tracker(node, this::storage);
        joined(node, tracker, STEVE, "Steve");
        Guest alex = joined(node, tracker, ALEX, "Alex");
        slow = true;
        node.console("ban Steve griefing");
        node.console("unban Steve");
        node.punishments.punish(PunishmentRequest.of(STEVE, "Steve", PunishmentType.BAN, "again", "Mod", null)).join();
        assertEquals(2, stalled.size());

        stalled.remove().run();
        assertEquals(List.of(), alex.screens);
        storageAnswers();

        assertEquals(List.of(BANNED), alex.screens);
    }

    @Test
    void aKickOnOneProxyLeavesTheAltsAlone() {
        ProxyNode here = node("a", store, Duration.ofSeconds(5));
        ProxyNode there = node("b", store, Duration.ofSeconds(5));
        Guest steve = joined(here, tracker(here, Runnable::run), STEVE, "Steve");
        Guest alex = joined(there, tracker(there, Runnable::run), ALEX, "Alex");

        there.console("kick Steve");

        assertEquals(List.of("punishment.screen.kick"), steve.screens);
        assertEquals(List.of(), alex.screens);
    }

    @Test
    void anAltOfABannedAccountIsTurnedAwayAtLogin() {
        ProxyNode node = node("a", store, Duration.ofSeconds(5));
        AltTracker tracker = tracker(node, Runnable::run);
        joined(node, tracker, STEVE, "Steve");
        node.console("ban Steve griefing");

        assertEquals(Optional.of(BANNED), node.login(node.join(ALEX, "Alex", HOME), tracker::onLogin));
        assertEquals(List.of("alts.denied", "ban"), audit(node).stream().sorted().toList());
    }

    @Test
    void anAnswerAfterTheLimitTurnsTheAltAwayLater() {
        ProxyNode node = node("a", store, Duration.ofMillis(200));
        joined(node, tracker(node, Runnable::run), STEVE, "Steve");
        node.console("ban Steve griefing");
        node.console.clear();
        Guest alex = joined(node, tracker(node, stalled::add), ALEX, "Alex");
        assertEquals(List.of(), alex.screens);
        assertEquals(List.of(), node.console);

        storageAnswers();

        assertEquals(List.of(BANNED), alex.screens);
        assertEquals(List.of("alts.join-denied"), node.console);
        assertEquals(List.of("alts.denied", "ban"), audit(node).stream().sorted().toList());
    }

    @Test
    void anOutdatedLateAnswerDoesNotDisconnectAfterTheBanWasLifted() {
        ProxyNode node = node("a", store, Duration.ofMillis(200));
        AltTracker tracker = tracker(node, Runnable::run);
        joined(node, tracker, STEVE, "Steve");
        node.console("ban Steve griefing");
        node.activeReads = answer -> {
            node.activeReads = UnaryOperator.identity();
            Optional<Punishment> asOfNow = answer.join();
            CompletableFuture<Optional<Punishment>> late = new CompletableFuture<>();
            stalled.add(() -> late.complete(asOfNow));
            return late;
        };
        Guest alex = joined(node, tracker, ALEX, "Alex");
        node.console("unban Steve");

        storageAnswers();

        assertEquals(List.of(), alex.screens);
    }

    @Test
    void anAltWhoLeftBeforeTheAnswerIsOnlyReported() {
        ProxyNode node = node("a", store, Duration.ofMillis(200));
        joined(node, tracker(node, Runnable::run), STEVE, "Steve");
        node.console("ban Steve griefing");
        node.console.clear();
        Guest alex = joined(node, tracker(node, stalled::add), ALEX, "Alex");
        node.join(ALEX, "Alex", HOME);

        storageAnswers();

        assertEquals(List.of(), alex.screens);
        assertEquals(List.of("alts.join-alert"), node.console);
    }

    @Test
    void afterAFailedBanCheckTheLoginDoesNotWaitForTheAltsButTheBanStillCounts() {
        ProxyNode node = node("a", flaky(), Duration.ofHours(1));
        AltTracker tracker = tracker(node, this::storage);
        joined(node, tracker, STEVE, "Steve");
        joined(node, tracker, ALEX, "Alex");
        node.console("ban Steve griefing");
        Guest alex = node.join(ALEX, "Alex", HOME);
        down = true;
        assertEquals(Optional.empty(), node.login(alex));
        slow = true;

        assertEquals(Optional.empty(), node.login(alex, tracker::onLogin));
        assertEquals(List.of(), alex.screens);
        down = false;
        storageAnswers();

        assertEquals(List.of(BANNED), alex.screens);
    }

    @Test
    void afterAFailedBanCheckTheLoginStoresNoAddress() {
        ProxyNode node = node("a", flaky(), Duration.ofSeconds(5));
        AltTracker tracker = tracker(node, Runnable::run);
        Guest alex = node.join(ALEX, "Alex", HOME);
        down = true;
        assertEquals(Optional.empty(), node.login(alex));
        down = false;

        assertEquals(Optional.empty(), node.login(alex, tracker::onLogin));
        assertEquals(List.of(), store.findAll("alt-accounts"));

        assertEquals(Optional.empty(), node.login(node.join(ALEX, "Alex", HOME)));
        joined(node, tracker, ALEX, "Alex");
        assertEquals(1, store.findAll("alt-accounts").size());
    }
}

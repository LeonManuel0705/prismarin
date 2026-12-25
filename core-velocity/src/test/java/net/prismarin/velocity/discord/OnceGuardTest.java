// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.prismarin.api.messaging.MessageBus;
import net.prismarin.shared.storage.DocumentStore;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OnceGuardTest {

    private static final Duration WINDOW = Duration.ofMillis(22_500);
    private static final OnceGuard.Timeouts PATIENT = new OnceGuard.Timeouts(Duration.ofSeconds(10),
            Duration.ofSeconds(10));
    private static final OnceGuard.Timeouts IMPATIENT = new OnceGuard.Timeouts(Duration.ofMillis(100),
            Duration.ofMillis(100));

    private final ManualClock clock = new ManualClock();
    private final Logs logs = new Logs();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private DocumentStore store;

    @TempDir
    Path folder;

    @BeforeEach
    void setUp() {
        store = new JsonFileDocumentStore(folder);
    }

    @AfterEach
    void tearDown() {
        executor.shutdownNow();
    }

    private OnceGuard shared() {
        return guard(OnceGuard.Mode.SHARED, store, mock(MessageBus.class), PATIENT);
    }

    private OnceGuard guard(OnceGuard.Mode mode, DocumentStore documents, MessageBus bus, OnceGuard.Timeouts timeouts) {
        return new OnceGuard(mode, documents, bus, executor, clock, timeouts, logs.logger());
    }

    private static boolean won(CompletableFuture<Boolean> answer) {
        return answer.orTimeout(10, TimeUnit.SECONDS).join();
    }

    private boolean changed(OnceGuard guard, String state) {
        return won(guard.change("online:bw-1:alerts:hash", state, clock.instant(),
                clock.instant().minusSeconds(15), WINDOW));
    }

    private void baseline(OnceGuard guard, String state) {
        guard.baseline("online:bw-1:alerts:hash", state, clock.instant());
        FakeDiscord.await(() -> store.find(OnceGuard.STATES, "online:bw-1:alerts:hash")
                .filter(body -> body.contains("\"" + state + "\"")).isPresent());
    }

    @Test
    void oneOfManyProxiesWinsWithSharedStorageAndRedisIsNeverAsked() {
        MessageBus bus = mock(MessageBus.class);
        List<OnceGuard> proxies = IntStream.range(0, 8).mapToObj(number -> guard(OnceGuard.Mode.SHARED, store, bus,
                PATIENT)).toList();

        for (String key : List.of("maintenance:1:maintenance.started:a:hash", "maintenance:1:maintenance.ended:a:hash",
                "umlaut \u00FC " + "x".repeat(200))) {
            List<CompletableFuture<Boolean>> answers = proxies.stream().map(proxy -> proxy.once(key)).toList();
            assertEquals(1, answers.stream().filter(OnceGuardTest::won).count());
        }
        assertFalse(won(proxies.getFirst().once("maintenance:1:maintenance.started:a:hash")));
        verify(bus, never()).claim(anyString(), any());
    }

    @Test
    void anOutageIsAnnouncedOnceAndTheNextOneAgain() {
        OnceGuard first = shared();
        OnceGuard second = shared();
        baseline(first, "up");

        for (int outage = 0; outage < 3; outage++) {
            clock.advance(Duration.ofSeconds(15));
            assertTrue(changed(first, "down"));
            clock.advance(Duration.ofSeconds(9));
            assertFalse(changed(second, "down"));
            clock.advance(Duration.ofSeconds(1));
            assertTrue(changed(second, "up"));
            clock.advance(Duration.ofSeconds(5));
            assertFalse(changed(first, "up"));
        }
    }

    @Test
    void manyProxiesSeeingTheSameChangeAtOnceAnnounceItOnce() {
        List<OnceGuard> proxies = Stream.generate(this::shared).limit(8).toList();
        for (String state : List.of("down", "up", "down")) {
            clock.advance(Duration.ofMinutes(1));
            List<CompletableFuture<Boolean>> answers = proxies.stream().map(proxy -> proxy.change("online:a", state,
                    clock.instant(), clock.instant().minusSeconds(15), WINDOW)).toList();
            assertEquals(1, answers.stream().filter(OnceGuardTest::won).count(), state);
        }
    }

    @Test
    void aStaleStateFromBeforeTheRestartHidesNoOutage() {
        assertTrue(changed(shared(), "down"));
        clock.advance(Duration.ofDays(1));

        OnceGuard restarted = shared();
        baseline(restarted, "up");
        clock.advance(Duration.ofMinutes(1));

        assertTrue(changed(restarted, "down"));
    }

    @Test
    void aRestartedProxyDoesNotSwallowWhatTheOthersStillHaveToAnnounce() {
        OnceGuard running = shared();
        assertTrue(changed(running, "down"));
        clock.advance(Duration.ofMinutes(5));

        baseline(shared(), "up");
        clock.advance(Duration.ofSeconds(8));

        assertTrue(changed(running, "up"));
        assertFalse(changed(shared(), "up"));
    }

    @Test
    void aLookFromBeforeTheLastChangeIsIgnored() {
        assertTrue(changed(shared(), "down"));
        clock.advance(Duration.ofMinutes(1));
        Instant seen = clock.instant();
        clock.advance(Duration.ofSeconds(2));
        assertTrue(changed(shared(), "up"));

        assertFalse(won(shared().change("online:bw-1:alerts:hash", "down", seen, seen.minusSeconds(15), WINDOW)));
        shared().baseline("online:bw-1:alerts:hash", "down", seen);
        clock.advance(Duration.ofMinutes(1));
        assertTrue(changed(shared(), "down"));
    }

    @Test
    void lagFromBeforeALongBreakIsAnnouncedAgainOnTheFirstLook() {
        assertTrue(won(shared().change("lag:a", "lag", clock.instant(), null, WINDOW)));
        clock.advance(Duration.ofMinutes(1));
        assertFalse(won(shared().change("lag:a", "lag", clock.instant(), null, WINDOW)));
        clock.advance(Duration.ofHours(1));
        assertTrue(won(shared().change("lag:a", "lag", clock.instant(), null, WINDOW)));
        assertFalse(won(shared().change("lag:a", "lag", clock.instant(), null, WINDOW)));
    }

    @Test
    void aProxyThatSawTheOppositeInBetweenIsNotHeldUpByAnOldMessage() {
        assertTrue(changed(shared(), "down"));
        Instant announced = clock.instant();
        clock.advance(Duration.ofMinutes(5));

        assertFalse(won(shared().change("online:bw-1:alerts:hash", "down", clock.instant(),
                announced.plus(OnceGuard.OVERTAKEN), WINDOW)), "clocks may differ a little");
        assertTrue(won(shared().change("online:bw-1:alerts:hash", "down", clock.instant(),
                announced.plus(OnceGuard.OVERTAKEN).plusMillis(1), WINDOW)));
        assertFalse(changed(shared(), "down"));
    }

    @Test
    void redisDecidesWhenEveryProxyHasItsOwnStorage() {
        FakeRedis redis = new FakeRedis(clock);
        OnceGuard first = guard(OnceGuard.Mode.REDIS, store, redis.bus(), PATIENT);
        OnceGuard second = guard(OnceGuard.Mode.REDIS, new JsonFileDocumentStore(folder.resolve("b")), redis.bus(),
                PATIENT);

        assertTrue(won(first.once("maintenance:1")));
        assertFalse(won(second.once("maintenance:1")));
        for (String state : List.of("down", "up", "down", "up")) {
            assertTrue(changed(first, state));
            clock.advance(Duration.ofSeconds(14));
            assertFalse(changed(second, state));
            clock.advance(Duration.ofSeconds(1));
        }
        assertTrue(redis.keys().stream().allMatch(key -> key.startsWith("prismarin:discord:")));
        assertEquals(List.of(), store.collections());
    }

    @Test
    void redisHoldsAClaimFromTheLookOnAndNotFromTheAnswerOfASlowPing() {
        FakeRedis redis = new FakeRedis(clock);
        OnceGuard first = guard(OnceGuard.Mode.REDIS, store, redis.bus(), PATIENT);
        OnceGuard second = guard(OnceGuard.Mode.REDIS, store, redis.bus(), PATIENT);
        Duration window = Duration.ofSeconds(8);
        Instant seen = clock.instant();
        clock.advance(Duration.ofSeconds(3));
        assertTrue(won(first.change("online:a", "down", seen, seen.minusSeconds(5), window)));

        clock.advance(Duration.ofMillis(4_900));
        assertFalse(won(second.change("online:a", "down", clock.instant(), seen, window)));
        clock.advance(Duration.ofMillis(100));
        assertTrue(won(first.change("online:a", "down", clock.instant(), seen.plusSeconds(5), window)));
    }

    @Test
    void aClaimThatRedisCarriesOutAfterAnOutageHidesNoLaterOne() {
        FakeRedis redis = new FakeRedis(clock);
        OnceGuard first = guard(OnceGuard.Mode.REDIS, store, redis.bus(), IMPATIENT);
        OnceGuard second = guard(OnceGuard.Mode.REDIS, store, redis.bus(), PATIENT);
        redis.disconnect();
        assertTrue(changed(first, "down"));
        clock.advance(Duration.ofMinutes(5));
        redis.reconnect();
        clock.advance(Duration.ofSeconds(10));

        assertFalse(changed(second, "down"));
        assertTrue(changed(first, "down"));
        assertFalse(changed(first, "down"));
        clock.advance(WINDOW);
        assertTrue(changed(second, "down"));
    }

    @Test
    void aSilentRedisDelaysTheMessageOnlyShortlyAndIsReportedOnce() {
        MessageBus bus = mock(MessageBus.class);
        when(bus.claim(anyString(), any())).thenReturn(new CompletableFuture<>());
        OnceGuard guard = guard(OnceGuard.Mode.REDIS, store, bus, IMPATIENT);

        assertTrue(won(guard.once("a")));
        assertTrue(changed(guard, "down"));
        assertEquals(1, logs.warnings().size());
        assertTrue(logs.warnings().getFirst().startsWith("Redis did not answer (TimeoutException)"),
                logs.warnings().getFirst());
    }

    @Test
    void aRedisThatBlocksOrFailsNeverHoldsUpTheCaller() {
        CountDownLatch never = new CountDownLatch(1);
        MessageBus blocking = mock(MessageBus.class);
        when(blocking.claim(anyString(), any())).thenAnswer(call -> {
            never.await();
            return null;
        });
        CompletableFuture<Boolean> answer = guard(OnceGuard.Mode.REDIS, store, blocking, PATIENT).once("a");
        assertFalse(answer.isDone());
        never.countDown();

        MessageBus failing = mock(MessageBus.class);
        when(failing.claim(anyString(), any())).thenThrow(new IllegalStateException("closed"));
        assertTrue(won(guard(OnceGuard.Mode.REDIS, store, failing, PATIENT).once("a")));
    }

    @Test
    void aBrokenOrSlowStorageSendsAnyway() {
        DocumentStore broken = mock(DocumentStore.class);
        when(broken.update(anyString(), anyString(), any())).thenThrow(new IllegalStateException("down"));
        OnceGuard guard = guard(OnceGuard.Mode.SHARED, broken, mock(MessageBus.class), PATIENT);
        assertTrue(won(guard.once("a")));
        assertTrue(changed(guard, "down"));

        CountDownLatch never = new CountDownLatch(1);
        DocumentStore slow = mock(DocumentStore.class);
        when(slow.update(anyString(), anyString(), any())).thenAnswer(call -> {
            never.await();
            return Optional.empty();
        });
        assertTrue(won(guard(OnceGuard.Mode.SHARED, slow, mock(MessageBus.class), IMPATIENT).once("a")));
        never.countDown();
        assertEquals(2, logs.warnings().size());
        assertTrue(logs.warnings().getFirst().startsWith("The shared storage did not answer (IllegalStateException)"),
                logs.warnings().getFirst());
    }

    @Test
    void withoutRedisAndSharedStorageEveryProxySendsButNoEventTwice() {
        MessageBus bus = mock(MessageBus.class);
        OnceGuard first = guard(OnceGuard.Mode.LOCAL, store, bus, PATIENT);
        OnceGuard second = guard(OnceGuard.Mode.LOCAL, store, bus, PATIENT);

        assertTrue(won(first.once("a")));
        assertFalse(won(first.once("a")));
        assertTrue(won(second.once("a")));
        assertTrue(changed(first, "down"));
        assertTrue(changed(first, "up"));
        first.baseline("a", "up", clock.instant());
        first.prune();
        verify(bus, never()).claim(anyString(), any());
        assertEquals(List.of(), store.collections());
    }

    @Test
    void oldClaimsAreRemovedAfterSevenDays() {
        OnceGuard guard = shared();
        assertTrue(won(guard.once("old")));
        assertTrue(changed(guard, "down"));
        clock.advance(Duration.ofDays(6));
        assertTrue(won(guard.once("new")));
        clock.advance(Duration.ofDays(1).plusSeconds(1));

        guard.prune();

        FakeDiscord.await(() -> store.entries(OnceGuard.STATES).isEmpty());
        assertEquals(Set.of("new"), store.entries(OnceGuard.CLAIMS).keySet());
        assertTrue(changed(guard, "up"));
    }
}

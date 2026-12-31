// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.messaging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.Gson;
import java.io.IOException;
import java.net.Socket;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;
import net.prismarin.api.messaging.NetworkMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RedisMessageBusTest {

    private FakeRedisServer redis;
    private RedisMessageBus bus;

    @BeforeEach
    void setUp() {
        redis = new FakeRedisServer();
        bus = new RedisMessageBus("proxy", FakeRedisServer.HOST, redis.port(), "");
    }

    @AfterEach
    void tearDown() {
        bus.close();
        redis.close();
    }

    @Test
    void aBusKnowsWhetherItIsConnected() {
        assertTrue(bus.connected());
        redis.stop();
        await(() -> !bus.connected());
        redis.start();
        await(bus::connected);
        bus.close();
        assertFalse(bus.connected());
    }

    @Test
    void sendingEndsOnceRedisHasTheMessage() {
        assertEquals(1L, bus.send("netexec", "hi").orTimeout(10, TimeUnit.SECONDS).join());
        assertTrue(redis.published.getFirst().contains("hi"));

        redis.silent = true;
        assertFalse(bus.send("netexec", "hi").isDone());
    }

    @Test
    void aMessageTheCallerGaveUpIsNotSentAfterTheReconnect() {
        redis.silent = true;
        CompletableFuture<Long> unanswered = bus.send("netexec", "unanswered").orTimeout(100, TimeUnit.MILLISECONDS);
        assertThrows(CompletionException.class, unanswered::join);
        redis.stop();
        await(() -> !bus.connected());
        CompletableFuture<Long> queued = bus.send("netexec", "queued").orTimeout(100, TimeUnit.MILLISECONDS);
        assertThrows(CompletionException.class, queued::join);
        bus.publish("heartbeat", "waiting");

        redis.silent = false;
        redis.start();
        await(() -> !redis.published.isEmpty());
        assertEquals(1L, bus.send("netexec", "new").orTimeout(10, TimeUnit.SECONDS).join());

        assertEquals(2, redis.published.size());
        assertTrue(redis.published.getFirst().contains("waiting"));
        assertTrue(redis.published.getLast().contains("new"));
    }

    @Test
    void aHostThatVanishedWithoutAWordIsNoticed() throws IOException {
        List<String> received = new CopyOnWriteArrayList<>();
        watchClosely();
        bus.subscribe("parties", message -> received.add(message.payloadJson()));
        redis.push("parties", message("before"));
        await(() -> received.contains("before"));
        Set<Socket> lost = Set.copyOf(redis.subscribed);

        redis.forgetConnections();
        await(() -> redis.subscribed.stream().anyMatch(client -> !lost.contains(client)));
        redis.push("parties", message("after"));
        await(() -> received.contains("after"));
        assertEquals(1L, bus.send("parties", "own").orTimeout(10, TimeUnit.SECONDS).join());
    }

    @Test
    void aSubscriptionThatIsBackAfterAGapSaysSo() {
        AtomicInteger gaps = new AtomicInteger();
        bus.onResubscribe("clans", gaps::incrementAndGet);
        bus.subscribe("clans", message -> { });
        await(() -> !redis.subscribed.isEmpty());
        assertEquals(0, gaps.get());

        redis.stop();
        await(() -> !bus.connected());
        redis.start();

        await(() -> gaps.get() == 1);
    }

    @Test
    void aQuietNetworkKeepsItsConnections() throws InterruptedException {
        watchClosely();
        bus.subscribe("parties", message -> { });
        Set<Socket> before = Set.copyOf(redis.subscribed);
        Thread.sleep(2500L);
        assertEquals(before, Set.copyOf(redis.subscribed));
    }

    private void watchClosely() {
        bus.close();
        bus = new RedisMessageBus("lobby", FakeRedisServer.HOST, redis.port(), "", Duration.ofMillis(100),
                Duration.ofSeconds(1));
    }

    @Test
    void messagesOfOtherProgramsAreIgnored() throws IOException {
        List<String> received = new CopyOnWriteArrayList<>();
        bus.subscribe("parties", message -> received.add(message.payloadJson()));
        redis.push("parties", "not json");
        redis.push("parties", "null");
        redis.push("parties", message("hi"));
        await(() -> !received.isEmpty());
        assertEquals(List.of("hi"), received);
    }

    private static String message(String payload) {
        return new Gson().toJson(new NetworkMessage("1", "parties", "game", 1L, payload));
    }

    @Test
    void anOutageIsLoggedOnce() {
        List<String> warnings = new CopyOnWriteArrayList<>();
        Handler recorder = new Handler() {
            @Override
            public void publish(LogRecord line) {
                warnings.add(new SimpleFormatter().formatMessage(line));
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        Logger logger = Logger.getLogger(RedisMessageBus.class.getName());
        logger.addHandler(recorder);
        try {
            for (int outage = 1; outage <= 2; outage++) {
                redis.refusing = true;
                bus.publish("heartbeat", "a");
                bus.publish("heartbeat", "b");
                assertThrows(CompletionException.class, bus.send("heartbeat", "c")::join);
                assertEquals(outage, warnings.size());
                redis.refusing = false;
                bus.publish("heartbeat", "d");
                bus.send("heartbeat", "e").orTimeout(10, TimeUnit.SECONDS).join();
            }
        } finally {
            logger.removeHandler(recorder);
        }
        assertEquals("Could not publish a message on channel heartbeat (ERR refused), more failures are not logged "
                + "until Redis takes messages again", warnings.getFirst());
    }

    private static void await(BooleanSupplier condition) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (!condition.getAsBoolean()) {
            assertTrue(System.nanoTime() < deadline, "nothing happened within 20 seconds");
            try {
                Thread.sleep(10L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.KeyManager;
import javax.net.ssl.SSLContext;
import net.prismarin.velocity.discord.DiscordSender.Outcome;
import net.prismarin.velocity.discord.FakeDiscord.Reply;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DiscordSenderTest {

    private static final CompletableFuture<Boolean> YES = CompletableFuture.completedFuture(true);
    private static final DiscordSender.Timeouts TIMEOUTS = new DiscordSender.Timeouts(Duration.ofSeconds(5),
            Duration.ofSeconds(5), Duration.ofSeconds(5));

    private final ManualClock clock = new ManualClock();
    private final Logs logs = new Logs();
    private FakeDiscord discord;
    private DiscordSender sender;

    @BeforeEach
    void setUp() throws IOException {
        discord = new FakeDiscord();
        sender = new DiscordSender(clock, clock::pause, TIMEOUTS, logs.logger());
    }

    @AfterEach
    void tearDown() {
        sender.close();
        discord.close();
    }

    private static JsonObject body(String text) {
        JsonObject body = new JsonObject();
        body.addProperty("content", text);
        return body;
    }

    private CompletableFuture<DiscordSender.Result> send(String text) {
        return sender.send(discord.webhook("main"), "entry", body(text), YES);
    }

    private static Outcome outcome(CompletableFuture<DiscordSender.Result> result) {
        return result.orTimeout(10, TimeUnit.SECONDS).join().outcome();
    }

    @Test
    void messagesArriveInTheOrderTheyWereSentEvenWhenALaterClaimIsAnsweredFirst() {
        CompletableFuture<Boolean> slow = new CompletableFuture<>();
        CompletableFuture<DiscordSender.Result> first = sender.send(discord.webhook("main"), "entry", body("started"),
                slow);
        CompletableFuture<DiscordSender.Result> second = send("ended");
        slow.complete(true);

        assertEquals(Outcome.SENT, outcome(first));
        assertEquals(Outcome.SENT, outcome(second));
        assertEquals(List.of("started", "ended"), discord.contents());
        assertEquals("wait=true", discord.requests().getFirst().query());
    }

    @Test
    void aLostClaimSendsNothingAndABrokenClaimSendsAnyway() {
        CompletableFuture<DiscordSender.Result> lost = sender.send(discord.webhook("main"), "entry", body("lost"),
                CompletableFuture.completedFuture(false));
        CompletableFuture<DiscordSender.Result> broken = sender.send(discord.webhook("main"), "entry", body("broken"),
                CompletableFuture.failedFuture(new IllegalStateException()));

        assertEquals(Outcome.SKIPPED, outcome(lost));
        assertEquals(Outcome.SENT, outcome(broken));
        assertEquals(List.of("broken"), discord.contents());
    }

    @Test
    void aRateLimitWaitsAsLongAsDiscordSaysAndLosesNothing() {
        discord.next(new Reply(429, "{\"message\": \"limited\", \"retry_after\": 2.5}", Map.of("Retry-After", "3")),
                new Reply(429, "", Map.of("Retry-After", "7")));
        List<CompletableFuture<DiscordSender.Result>> results = new ArrayList<>();
        for (int number = 1; number <= 30; number++) {
            results.add(send("server " + number));
        }

        results.forEach(result -> assertEquals(Outcome.SENT, outcome(result)));
        assertEquals(List.of(Duration.ofMillis(2_500), Duration.ofSeconds(7)), clock.pauses());
        List<String> contents = discord.contents();
        assertEquals(32, contents.size());
        assertEquals(3, Collections.frequency(contents, "server 1"));
        assertEquals("server 30", contents.getLast());
        assertEquals(List.of(), logs.warnings());
    }

    @Test
    void afterThreeRateLimitsTheMessageIsGivenUpAndTheNextOneStillWaits() {
        Reply limited = Reply.of(429, "{\"retry_after\": 1}");
        discord.next(limited, limited, limited);

        assertEquals(Outcome.FAILED, outcome(send("first")));
        assertEquals(Outcome.SENT, outcome(send("second")));
        assertEquals(List.of("first", "first", "first", "second"), discord.contents());
        assertEquals(Collections.nCopies(3, Duration.ofSeconds(1)), clock.pauses());
        assertEquals(List.of("Discord did not confirm the message entry for the webhook main (HTTP 429)"),
                logs.warnings());
    }

    @Test
    void anEmptyBucketIsRespectedBeforeDiscordRefuses() {
        discord.next(new Reply(200, "{}", Map.of("X-RateLimit-Remaining", "0", "X-RateLimit-Reset-After", "1.25")));

        outcome(send("first"));
        outcome(send("second"));

        assertEquals(List.of(Duration.ofMillis(1_250)), clock.pauses());
    }

    @ParameterizedTest
    @ValueSource(ints = {401, 404})
    void aDeletedWebhookGetsNothingMoreUntilTheNextReload(int status) {
        discord.always(Reply.of(status, "{\"message\": \"Unknown Webhook\", \"code\": 10015}"));

        assertEquals(Outcome.GONE, outcome(send("first")));
        assertFalse(sender.accepts(discord.webhook("main")));
        assertTrue(sender.accepts(discord.webhook("other")));
        assertEquals(Outcome.GONE, outcome(send("second")));
        assertEquals(1, discord.requests().size());
        assertEquals(1, logs.warnings().size());
        assertTrue(logs.warnings().getFirst().contains("webhook main"), logs.warnings().getFirst());

        discord.always(Reply.of(204));
        sender.reset();

        assertTrue(sender.accepts(discord.webhook("main")));
        assertEquals(Outcome.SENT, outcome(send("third")));
        assertEquals(List.of("first", "third"), discord.contents());
        assertFalse(logs.leaked());
    }

    @Test
    void aRefusedMessageIsLoggedOnceWithDiscordsWordsAndWithoutTheAddress() {
        discord.always(Reply.of(400, "{\"message\": \"Invalid Form Body\", \"code\": 50035, \"errors\": {\"embeds\":"
                + " {\"0\": {\"title\": {\"_errors\": [{\"code\": \"X\", \"message\": \"Too long for "
                + discord.url("main") + "\"}]}}}}}"));

        DiscordSender.Result result = send("first").orTimeout(10, TimeUnit.SECONDS).join();
        outcome(send("second"));

        assertEquals(new DiscordSender.Result(Outcome.REFUSED, "HTTP 400, Invalid Form Body, embeds.0.title: Too long"
                + " for [webhook]"), result);
        assertEquals(List.of("first", "second"), discord.contents());
        assertEquals(1, logs.warnings().size());
        assertTrue(logs.warnings().getFirst().contains("embeds.0.title: Too long"), logs.warnings().getFirst());
        assertFalse(logs.leaked());
    }

    @Test
    void aServerErrorIsTriedAgainAfterFiveSeconds() {
        discord.next(Reply.of(503), Reply.of(500));

        assertEquals(Outcome.SENT, outcome(send("first")));
        assertEquals(List.of("first", "first", "first"), discord.contents());
        assertEquals(List.of(DiscordSender.RETRY, DiscordSender.RETRY), clock.pauses());
    }

    @Test
    void aRefusedConnectionIsTriedThreeTimes() {
        DiscordWebhook webhook = discord.webhook("main");
        discord.close();

        assertEquals(Outcome.FAILED, outcome(sender.send(webhook, "entry", body("first"), YES)));
        assertEquals(List.of(DiscordSender.RETRY, DiscordSender.RETRY), clock.pauses());
        assertEquals(1, logs.warnings().size());
        assertFalse(logs.leaked());
    }

    @Test
    void aFailedHandshakeIsTriedAgainBecauseNothingWasSent() throws Exception {
        HttpsServer server = HttpsServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        SSLContext withoutCertificate = SSLContext.getInstance("TLS");
        withoutCertificate.init(new KeyManager[0], null, null);
        server.setHttpsConfigurator(new HttpsConfigurator(withoutCertificate));
        server.start();
        try {
            DiscordWebhook webhook = DiscordWebhook.parse("main", "https://127.0.0.1:" + server.getAddress().getPort()
                    + "/api/webhooks/1/" + FakeDiscord.TOKEN, DiscordWebhook::secure).orElseThrow();

            assertEquals(Outcome.FAILED, outcome(sender.send(webhook, "entry", body("first"), YES)));
        } finally {
            server.stop(0);
        }
        assertEquals(List.of(DiscordSender.RETRY, DiscordSender.RETRY), clock.pauses());
        assertEquals(List.of("Discord did not confirm the message entry for the webhook main (SSLHandshakeException)"),
                logs.warnings());
    }

    @Test
    void aMissingAnswerIsNotRepeatedBecauseTheMessageMayHaveArrived() {
        discord.hang();
        try (DiscordSender impatient = new DiscordSender(clock, clock::pause, new DiscordSender.Timeouts(
                Duration.ofSeconds(5), Duration.ofMillis(200), Duration.ofSeconds(5)), logs.logger())) {
            assertEquals(Outcome.FAILED, outcome(impatient.send(discord.webhook("main"), "entry", body("first"),
                    YES)));
        }
        assertEquals(1, discord.requests().size());
        assertEquals(List.of(), clock.pauses());
        assertFalse(logs.leaked());
    }

    @Test
    void aWaitingWebhookHoldsUpNoOther() {
        CompletableFuture<Boolean> open = new CompletableFuture<>();
        sender.send(discord.webhook("main"), "entry", body("waits"), open);

        assertEquals(Outcome.SENT, outcome(sender.send(discord.webhook("other"), "entry", body("goes"), YES)));
        assertEquals(List.of("goes"), discord.contents());
        open.complete(false);
    }

    @Test
    void theQueueIsBoundedAndSaysSoOnce() {
        CompletableFuture<Boolean> open = new CompletableFuture<>();
        List<CompletableFuture<DiscordSender.Result>> results = new ArrayList<>();
        for (int number = 0; number < DiscordSender.MAX_WAITING + 10; number++) {
            results.add(sender.send(discord.webhook("main"), "entry", body("x"), open));
        }

        assertEquals(Outcome.FAILED, outcome(results.getLast()));
        assertEquals(1, logs.warnings().size());
        open.complete(false);
        assertEquals(Outcome.SKIPPED, outcome(results.getFirst()));
    }

    @Test
    void closingStillSendsWhatWaits() {
        CompletableFuture<Boolean> open = new CompletableFuture<>();
        CompletableFuture<DiscordSender.Result> first = sender.send(discord.webhook("main"), "entry", body("first"),
                open);
        CompletableFuture<DiscordSender.Result> second = send("second");
        CompletableFuture.delayedExecutor(50, TimeUnit.MILLISECONDS).execute(() -> open.complete(true));

        sender.close();

        assertEquals(Outcome.SENT, outcome(first));
        assertEquals(Outcome.SENT, outcome(second));
        assertEquals(Outcome.FAILED, outcome(send("too late")));
        assertEquals(List.of("first", "second"), discord.contents());
        assertEquals(List.of(), logs.warnings());
    }

    @Test
    void closingGivesUpAfterTheLimitAndNamesTheNumber() throws InterruptedException {
        CountDownLatch waiting = new CountDownLatch(1);
        discord.next(Reply.of(429, "{\"retry_after\": 3600}"));
        DiscordSender busy = new DiscordSender(clock, duration -> {
            waiting.countDown();
            Thread.sleep(duration);
        }, new DiscordSender.Timeouts(Duration.ofSeconds(5), Duration.ofSeconds(5), Duration.ofMillis(100)),
                logs.logger());
        CompletableFuture<DiscordSender.Result> first = busy.send(discord.webhook("main"), "entry", body("a"), YES);
        CompletableFuture<DiscordSender.Result> second = busy.send(discord.webhook("main"), "entry", body("b"), YES);
        assertTrue(waiting.await(10, TimeUnit.SECONDS));

        busy.close();

        assertEquals(Outcome.FAILED, outcome(first));
        assertEquals(Outcome.FAILED, outcome(second));
        assertEquals(List.of("2 Discord messages were not sent before the shutdown"), logs.warnings());
    }
}

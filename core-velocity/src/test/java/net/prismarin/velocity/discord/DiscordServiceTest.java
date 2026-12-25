// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import net.prismarin.api.admin.ReloadResult;
import net.prismarin.api.messaging.MessageBus;
import net.prismarin.shared.admin.ReloadRegistry;
import net.prismarin.shared.admin.Report;
import net.prismarin.shared.storage.DocumentStore;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import net.prismarin.velocity.discord.DiscordService.TestOutcome;
import net.prismarin.velocity.discord.DiscordService.TestResult;
import net.prismarin.velocity.discord.FakeDiscord.Reply;
import net.prismarin.velocity.discord.MaintenanceNotice.Phase;
import net.prismarin.velocity.discord.MaintenanceNotice.Scope;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DiscordServiceTest {

    private static final Duration WINDOW = Duration.ofMillis(22_500);
    private static final String MAINTENANCE = "maintenance.scheduled, maintenance.started, maintenance.extended,"
            + " maintenance.ended, maintenance.cancelled";

    private final ManualClock clock = new ManualClock();
    private final Logs logs = new Logs();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final List<DiscordService> services = new ArrayList<>();
    private FakeDiscord discord;
    private DocumentStore store;

    @TempDir
    Path folder;

    @BeforeEach
    void setUp() throws IOException {
        discord = new FakeDiscord();
        store = new JsonFileDocumentStore(folder.resolve("shared"));
    }

    @AfterEach
    void tearDown() {
        services.forEach(DiscordService::close);
        discord.close();
        executor.shutdownNow();
    }

    private Path file(String proxy) {
        return folder.resolve(proxy).resolve(DiscordSettings.FILE_NAME);
    }

    private void write(String proxy, String... lines) throws IOException {
        Files.createDirectories(file(proxy).getParent());
        Files.writeString(file(proxy), String.join("\n", lines) + "\n");
    }

    private DiscordService proxy(String name, String... lines) throws IOException {
        return proxy(name, OnceGuard.Mode.SHARED, mock(MessageBus.class), lines);
    }

    private DiscordService proxy(String name, OnceGuard.Mode mode, MessageBus bus, String... lines)
            throws IOException {
        write(name, lines);
        DiscordSender sender = new DiscordSender(clock, clock::pause, new DiscordSender.Timeouts(
                Duration.ofSeconds(5), Duration.ofSeconds(5), Duration.ofSeconds(5)), logs.logger());
        OnceGuard guard = new OnceGuard(mode, store, bus, executor, clock, new OnceGuard.Timeouts(
                Duration.ofSeconds(10), Duration.ofMillis(100)), logs.logger());
        DiscordService service = new DiscordService(file(name), FakeDiscord::accepts, sender, guard,
                server -> Optional.of(server.startsWith("bw-") ? "bedwars" : "lobby"), () -> "PRISMARIN", clock,
                logs.logger());
        service.start();
        services.add(service);
        return service;
    }

    private String[] entry(String events, String text) {
        return new String[] {"webhooks:", "  main: " + discord.url("main"), "messages:", "  entry:",
                "    webhook: main", "    events: [" + events + "]", "    text: '" + text + "'"};
    }

    private MaintenanceNotice notice(Phase phase, Instant end) {
        return new MaintenanceNotice("m-1", phase, Scope.SERVER, "bw-1", "build", "Update", clock.instant(), end,
                clock.instant(), "Leon");
    }

    private void observe(DiscordService proxy, boolean online, Boolean before) {
        proxy.observe(new ServerObservation("bw-1", online, before != null && before != online, false, false, 20D,
                clock.instant(), before == null ? null : clock.instant().minusSeconds(15), WINDOW));
    }

    private void settle() {
        services.forEach(DiscordService::close);
    }

    @Test
    void everyMaintenanceStepArrivesOnceAndInOrderFromTwoProxies() throws IOException {
        String[] file = entry(MAINTENANCE, "%target% %reason% %staff% %kind% %end_relative%");
        List<DiscordService> proxies = List.of(proxy("a", file), proxy("b", file));
        Instant end = clock.instant().plusSeconds(600);
        List<MaintenanceNotice> steps = List.of(notice(Phase.SCHEDULED, end), notice(Phase.STARTED, end),
                notice(Phase.EXTENDED, end.plusSeconds(60)), notice(Phase.EXTENDED, end.plusSeconds(120)),
                notice(Phase.ENDED, end.plusSeconds(120)));

        int arrived = 0;
        for (MaintenanceNotice step : steps) {
            proxies.forEach(proxy -> proxy.maintenance(step));
            proxies.forEach(proxy -> proxy.maintenance(step));
            discord.awaitRequests(++arrived);
        }
        settle();

        long base = end.getEpochSecond();
        String start = "bw-1 Update Leon build <t:";
        assertEquals(List.of(start + base + ":R>", start + base + ":R>", start + (base + 60) + ":R>",
                start + (base + 120) + ":R>", start + clock.instant().getEpochSecond() + ":R>"), discord.contents());
        assertEquals(List.of(), logs.warnings());
    }

    @Test
    void aProxyThatCannotSendNeverTakesTheMessageFromTheOneThatCan() throws IOException {
        List<DiscordService> silent = List.of(
                proxy("no-webhook", "webhooks: {main: ''}", "messages:", "  entry:", "    webhook: main",
                        "    events: [" + MAINTENANCE + ", server.down, server.up]", "    text: x"),
                proxy("disabled", "webhooks: {main: '" + discord.url("main") + "'}", "messages:", "  entry:",
                        "    enabled: false", "    webhook: main", "    events: [" + MAINTENANCE + ", server.down,"
                                + " server.up]", "    text: x"),
                proxy("other-events", entry("server.lag", "x")),
                proxy("only-up", entry("server.up", "x")),
                proxy("no-text", entry(MAINTENANCE + ", server.down, server.up", "%reason%")),
                proxy("other-targets", "webhooks: {main: '" + discord.url("main") + "'}", "messages:", "  entry:",
                        "    webhook: main", "    events: [" + MAINTENANCE + ", server.down, server.up]",
                        "    targets: {mode: blacklist, list: ['group:bedwars']}", "    text: x"));
        DiscordService sending = proxy("sending", entry(MAINTENANCE + ", server.down", "%target%"));
        MaintenanceNotice notice = new MaintenanceNotice("m", Phase.STARTED, Scope.SERVER, "bw-1", "", "", null, null,
                clock.instant(), "");

        silent.forEach(proxy -> proxy.maintenance(notice));
        silent.forEach(proxy -> observe(proxy, true, null));
        observe(sending, true, null);
        clock.advance(Duration.ofSeconds(15));
        silent.forEach(proxy -> observe(proxy, false, true));
        FakeDiscord.await(() -> store.entries(OnceGuard.STATES).values().stream()
                .anyMatch(body -> body.contains("\"down\"")));
        sending.maintenance(notice);
        observe(sending, false, true);
        discord.awaitRequests(2);
        settle();

        assertEquals(List.of("bw-1", "bw-1"), discord.contents());
    }

    @Test
    void anOutageSeenByTwoProxiesIsOneMessageEachTime() throws IOException {
        String[] file = entry("server.down, server.up", "%server%");
        DiscordService first = proxy("a", file);
        DiscordService second = proxy("b", file);
        observe(first, true, null);
        observe(second, true, null);

        boolean online = true;
        for (int change = 1; change <= 6; change++) {
            clock.advance(Duration.ofSeconds(7));
            observe(change % 2 == 0 ? first : second, !online, online);
            discord.awaitRequests(change);
            clock.advance(Duration.ofSeconds(8));
            observe(change % 2 == 0 ? second : first, !online, online);
            online = !online;
        }
        settle();

        assertEquals(6, discord.requests().size());
    }

    @Test
    void anEntryForOutagesOnlyStillNoticesTheRecovery() throws IOException {
        DiscordService proxy = proxy("a", entry("server.down", "Offline: %server%"));
        observe(proxy, true, null);
        for (int outage = 1; outage <= 2; outage++) {
            clock.advance(Duration.ofSeconds(15));
            observe(proxy, false, true);
            discord.awaitRequests(outage);
            clock.advance(Duration.ofSeconds(15));
            observe(proxy, true, false);
            FakeDiscord.await(() -> store.entries(OnceGuard.STATES).values().stream()
                    .anyMatch(body -> body.contains("\"up\"")));
        }

        assertEquals(List.of("Offline: bw-1", "Offline: bw-1"), discord.contents());
    }

    @Test
    void theAddressIsNowhereInTheStorageNorInTheLog() throws IOException {
        DiscordService proxy = proxy("a", entry(MAINTENANCE + ", server.down", "x"));
        proxy.maintenance(notice(Phase.STARTED, null));
        observe(proxy, true, null);
        clock.advance(Duration.ofSeconds(15));
        observe(proxy, false, true);
        discord.awaitRequests(2);
        settle();

        for (String collection : List.of(OnceGuard.CLAIMS, OnceGuard.STATES)) {
            Map<String, String> entries = store.entries(collection);
            assertFalse(entries.isEmpty());
            assertFalse(entries.toString().contains(FakeDiscord.TOKEN), entries.toString());
            assertFalse(entries.toString().contains("://"), entries.toString());
        }
        assertFalse(logs.leaked(), logs.lines().toString());
        assertEquals(List.of("info Discord messages on: entry"), logs.lines());
    }

    @Test
    void aSilentRedisHoldsUpNeitherTheCallerNorTheMessage() throws IOException {
        MessageBus bus = mock(MessageBus.class);
        when(bus.claim(anyString(), any())).thenReturn(new CompletableFuture<>());
        DiscordService proxy = proxy("a", OnceGuard.Mode.REDIS, bus, entry("server.down", "%server%"));
        discord.hang();

        long before = System.nanoTime();
        for (int number = 0; number < 50; number++) {
            observe(proxy, false, true);
        }
        long millis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - before);

        assertTrue(millis < 2_000L, "took " + millis + " ms");
        discord.awaitRequests(1);
    }

    @Test
    void reportsNeedNoClaimAndLookLikeVersion11() throws IOException {
        DiscordService proxy = proxy("a", entry("report.created", DiscordDefaults.LEGACY.get("reports").text()));
        Report report = new Report("a1b2", new UUID(0, 1), "Steve", new UUID(0, 2), "Alex", "Spam", "bw-1", 0L, true,
                "", 0L, List.of("> [12:00] Alex: buy"), List.of(), "", "1.21.11", "", "Alex", 0L);

        proxy.report(report, "Steve", "Spam", false);
        proxy.report(report, "Bob", "Spam", true);
        discord.awaitRequests(2);

        String rest = " -> Alex (bw-1): Spam | 1.21.11\n```\n> [12:00] Alex: buy\n```";
        assertEquals(List.of("Report a1b2 (1x): Steve" + rest, "URGENT Report a1b2 (1x): Bob" + rest),
                discord.contents());
        assertEquals(List.of(), store.collections());
    }

    @Test
    void aBrokenFileKeepsTheRunningSettingsAndTheReloadSaysWhereItIsBroken() throws IOException {
        DiscordService proxy = proxy("a", entry(MAINTENANCE, "old"));
        ReloadRegistry reloads = new ReloadRegistry();
        reloads.register("discord", proxy::reload);
        write("a", "webhooks:", "  main: \"" + discord.url("main"), "messages: {}");
        String broken = Files.readString(file("a"));

        ReloadResult failed = reloads.reloadAll();

        assertEquals(List.of(), failed.reloaded());
        String reason = failed.failed().get("discord");
        assertTrue(reason.matches("discord\\.yml could not be read, see line \\d+, the old settings stay in use"),
                reason);
        assertEquals(broken, Files.readString(file("a")));
        proxy.maintenance(notice(Phase.STARTED, null));
        discord.awaitRequests(1);

        write("a", entry(MAINTENANCE, "new"));
        assertEquals(List.of("discord"), reloads.reloadAll().reloaded());
        proxy.maintenance(notice(Phase.ENDED, null));
        discord.awaitRequests(2);
        assertEquals(List.of("old", "new"), discord.contents());
        assertFalse(logs.leaked());
    }

    @Test
    void aFileThatIsBrokenAtTheStartOnlySwitchesDiscordOff() throws IOException {
        DiscordService proxy = proxy("a", "webhooks:", "  main: \"" + discord.url("main"));

        proxy.maintenance(notice(Phase.STARTED, null));
        assertEquals(List.of(), proxy.entries());
        assertEquals(1, logs.warnings().size());
        assertFalse(logs.leaked());
        write("a", entry(MAINTENANCE, "fixed"));
        proxy.reload();
        proxy.maintenance(notice(Phase.STARTED, null));
        discord.awaitRequests(1);
        assertEquals(List.of("fixed"), discord.contents());
    }

    @Test
    void aReloadBringsADeletedWebhookBackAndForgetsNoState() throws IOException {
        DiscordService proxy = proxy("a", entry("server.down, server.up", "%server%"));
        observe(proxy, true, null);
        discord.next(Reply.of(404));
        clock.advance(Duration.ofSeconds(15));
        observe(proxy, false, true);
        discord.awaitRequests(1);
        FakeDiscord.await(() -> !logs.warnings().isEmpty());
        clock.advance(Duration.ofSeconds(15));
        observe(proxy, true, false);

        proxy.reload();
        clock.advance(Duration.ofSeconds(15));
        observe(proxy, false, true);
        discord.awaitRequests(2);

        assertEquals(1, logs.warnings().size());
        assertEquals(2, discord.requests().size());
    }

    @Test
    void aTestSendsOneMessagePerActiveEntryOrAllOfOneAndNotifiesNobody() throws IOException {
        DiscordService proxy = proxy("a", "webhooks:", "  main: " + discord.url("main"), "  empty: ''", "messages:",
                "  first:", "    webhook: main", "    events: [" + MAINTENANCE + "]", "    text: '%target% %staff%'",
                "    ping: {roles: [123456789012345678]}", "    ping-everyone: true",
                "  silent:", "    enabled: false", "    webhook: main", "    events: [server.down]", "    text: Off",
                "  unset:", "    webhook: empty", "    events: [server.down]", "    text: Unset");

        assertEquals(List.of(new TestResult("first", TestOutcome.SENT, "")), results(proxy.test(null, "Leon")));
        assertEquals(1, discord.requests().size());
        assertEquals("[Test] @everyone <@&123456789012345678> PRISMARIN Leon", discord.contents().getFirst());
        assertEquals(List.of(new TestResult("first", TestOutcome.SENT, "")), results(proxy.test("FIRST", "Leon")));
        assertEquals(6, discord.requests().size());
        assertEquals(List.of(new TestResult("silent", TestOutcome.SENT, "")), results(proxy.test("silent", "Leon")));
        assertEquals(List.of(new TestResult("unset", TestOutcome.UNSET, "")), results(proxy.test("unset", "Leon")));
        assertEquals(List.of(), results(proxy.test("nothing", "Leon")));
        discord.requests().forEach(request -> {
            assertEquals("{\"parse\":[]}", request.body().get("allowed_mentions").toString());
            assertEquals(4_096, request.body().get("flags").getAsInt());
        });

        discord.next(Reply.of(400, "{\"message\": \"Nope\"}"), Reply.of(404));
        assertEquals(List.of(new TestResult("silent", TestOutcome.REFUSED, "HTTP 400, Nope")),
                results(proxy.test("silent", "Leon")));
        assertEquals(List.of(new TestResult("silent", TestOutcome.GONE, "")), results(proxy.test("silent", "Leon")));
        assertEquals(List.of(), store.collections());
    }

    @Test
    void aTestSkipsEventsThatHaveNothingToSay() throws IOException {
        DiscordService proxy = proxy("a", "webhooks:", "  main: " + discord.url("main"), "messages:", "  entry:",
                "    webhook: main", "    events: [" + MAINTENANCE + "]", "    text:",
                "      maintenance.ended: Over", "      maintenance.cancelled: Cancelled");

        assertEquals(List.of(new TestResult("entry", TestOutcome.SENT, "")), results(proxy.test(null, "Leon")));
        assertEquals(List.of("[Test] Over"), discord.contents());
        assertEquals(List.of(new TestResult("entry", TestOutcome.SENT, "")), results(proxy.test("entry", "Leon")));
        assertEquals(List.of("[Test] Over", "[Test] Over", "[Test] Cancelled"), discord.contents());
    }

    private static List<TestResult> results(Map<String, CompletableFuture<TestResult>> results) {
        return results.values().stream().map(result -> result.orTimeout(10, TimeUnit.SECONDS).join()).toList();
    }

    @Test
    void theWholeNetworkIsNamedLikeTheBrandAndCanBeLeftOut() throws IOException {
        DiscordService proxy = proxy("a", "webhooks:", "  main: " + discord.url("main"), "messages:", "  all:",
                "    webhook: main", "    events: [maintenance.started]", "    text: '%target%'", "  servers:",
                "    webhook: main", "    events: [maintenance.started]", "    targets: {list: [network]}",
                "    text: 'only %target%'");

        proxy.maintenance(new MaintenanceNotice("n", Phase.STARTED, Scope.NETWORK, null, null, null, null, null,
                clock.instant(), null));
        proxy.maintenance(new MaintenanceNotice("g", Phase.STARTED, Scope.GROUP, "bedwars", null, null, null, null,
                clock.instant(), null));
        discord.awaitRequests(3);

        assertEquals(List.of("PRISMARIN", "bedwars", "only bedwars"), discord.contents());
        assertEquals(0, Collections.frequency(discord.contents(), "only PRISMARIN"));
    }
}

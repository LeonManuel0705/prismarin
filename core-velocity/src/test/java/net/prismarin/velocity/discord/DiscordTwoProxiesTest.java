// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.proxy.ConsoleCommandSource;
import com.velocitypowered.api.proxy.ProxyServer;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.prismarin.api.messaging.MessageBus;
import net.prismarin.shared.status.MinecraftPinger;
import net.prismarin.shared.status.NetworkStatusService;
import net.prismarin.shared.storage.DocumentStore;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import net.prismarin.velocity.admin.AdminContext;
import net.prismarin.velocity.admin.AdminSettings;
import net.prismarin.velocity.admin.AlertMonitor;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import net.prismarin.velocity.locale.ProxyMessages;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class DiscordTwoProxiesTest {

    private static final String BOTH = "server.down, server.up";
    private static final String DOWN = "Offline: bw-1";
    private static final String UP = "Online: bw-1";

    private final ManualClock clock = new ManualClock();
    private final FakeRedis redis = new FakeRedis(clock);
    private final Logs logs = new Logs();
    private final List<Proxy> proxies = new ArrayList<>();
    private final List<String> expected = new ArrayList<>();
    private FakeDiscord discord;
    private DocumentStore store;
    private boolean storageFails;

    @TempDir
    Path folder;

    private final class Proxy {

        private final DiscordService messages;
        private final AlertMonitor monitor;
        private boolean online = true;
        private Duration delay = Duration.ZERO;

        private Proxy(String name, OnceGuard.Mode mode, String events) throws IOException {
            this(name, mode, events, 15);
        }

        private Proxy(String name, OnceGuard.Mode mode, String events, int interval) throws IOException {
            Path file = folder.resolve(name).resolve(DiscordSettings.FILE_NAME);
            Files.createDirectories(file.getParent());
            Files.writeString(file, String.join("\n", "webhooks:", "  main: " + discord.url("main"), "messages:",
                    "  servers:", "    webhook: main", "    events: [" + events + "]", "    text:",
                    "      server.down: 'Offline: %server%'", "      server.up: 'Online: %server%'", ""));
            messages = new DiscordService(file, FakeDiscord::accepts, new DiscordSender(clock, clock::pause,
                    DiscordSender.Timeouts.DEFAULT, logs.logger()), new OnceGuard(mode, store, redis.bus(),
                    Runnable::run, clock, OnceGuard.Timeouts.DEFAULT, logs.logger()), server -> Optional.empty(),
                    () -> "PRISMARIN", clock, logs.logger());
            messages.start();
            ProxyServer server = mock(ProxyServer.class);
            when(server.getConsoleCommandSource()).thenReturn(mock(ConsoleCommandSource.class));
            when(server.getAllPlayers()).thenReturn(List.of());
            NetworkStatusService status = new NetworkStatusService(new DiscordSourcesTest.Servers(),
                    mock(MessageBus.class), Runnable::run, new LookClock(), (host, port, timeout) -> {
                        if (!online) {
                            throw new IOException("unreachable");
                        }
                        return new MinecraftPinger.Result(0, 50, "Paper 26.4.1", 1L);
                    });
            Path admin = folder.resolve(name).resolve("admin.yml");
            Files.writeString(admin, "alerts:\n  interval-seconds: " + interval + "\n");
            monitor = new AlertMonitor(new AdminContext(server, null, new ProxyMessages(new DiscordSourcesTest.Keys(),
                    Locale.ENGLISH, new PlayerLocaleRegistry()), null, null, null, null, status,
                    AdminSettings.load(admin)), messages);
            proxies.add(this);
        }

        private Proxy sees(boolean reachable) {
            online = reachable;
            return this;
        }

        private final class LookClock extends Clock {

            @Override
            public Instant instant() {
                return online ? clock.instant() : clock.instant().minus(delay);
            }

            @Override
            public ZoneId getZone() {
                return clock.getZone();
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }
        }
    }

    @BeforeEach
    void setUp() throws IOException {
        discord = new FakeDiscord();
        DocumentStore files = new JsonFileDocumentStore(folder.resolve("shared"));
        store = (DocumentStore) java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {DocumentStore.class}, (proxy, method, arguments) -> {
                    if (storageFails) {
                        throw new IllegalStateException("unreachable");
                    }
                    try {
                        return method.invoke(files, arguments);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
    }

    @AfterEach
    void tearDown() {
        proxies.forEach(proxy -> proxy.messages.close());
        discord.close();
    }

    private void look(Proxy proxy, String... messages) {
        proxy.monitor.run();
        expected.addAll(List.of(messages));
        discord.awaitRequests(expected.size());
        assertEquals(expected, discord.contents());
    }

    private void at(double seconds) {
        clock.advance(Duration.between(clock.instant(), ManualClock.START.plusMillis(Math.round(seconds * 1_000D))));
    }

    private void after(double seconds) {
        clock.advance(Duration.ofMillis(Math.round(seconds * 1_000D)));
    }

    private void nothingElseArrived() {
        proxies.forEach(proxy -> proxy.messages.close());
        assertEquals(expected, discord.contents());
    }

    @ParameterizedTest
    @EnumSource(value = OnceGuard.Mode.class, names = {"SHARED", "REDIS"})
    void everyOutageIsOneMessageEvenWhenItLastsForOneLookOnly(OnceGuard.Mode mode) throws IOException {
        Proxy first = new Proxy("a", mode, BOTH);
        Proxy second = new Proxy("b", mode, BOTH);
        look(first);
        after(7D);
        look(second);
        after(8D);

        for (int outage = 0; outage < 3; outage++) {
            look(first.sees(false), DOWN);
            after(7D);
            look(second.sees(false));
            after(8D);
            look(first.sees(true), UP);
            after(7D);
            look(second.sees(true));
            after(8D);
        }
        nothingElseArrived();
    }

    @ParameterizedTest
    @EnumSource(value = OnceGuard.Mode.class, names = {"SHARED", "REDIS"})
    void looksThatComeEarlyOrLateChangeNothing(OnceGuard.Mode mode) throws IOException {
        Proxy first = new Proxy("a", mode, BOTH);
        Proxy second = new Proxy("b", mode, BOTH);
        look(second);
        after(0.1D);
        look(first);

        after(14.9D);
        look(first.sees(false), DOWN);
        after(17D);
        look(second.sees(false));
        look(first.sees(true), UP);
        after(12.9D);
        look(first.sees(false), DOWN);
        after(2D);
        look(second);
        after(13D);
        look(first.sees(true), UP);
        after(2D);
        look(second.sees(true));
        nothingElseArrived();
    }

    @ParameterizedTest
    @CsvSource({"SHARED, 5", "SHARED, 15", "SHARED, 60", "REDIS, 5", "REDIS, 15", "REDIS, 60"})
    void slowPingsAndLateLooksChangeNothingAtAnyInterval(OnceGuard.Mode mode, int interval) throws IOException {
        Proxy first = new Proxy("a", mode, BOTH, interval);
        Proxy second = new Proxy("b", mode, BOTH, interval);
        first.delay = Duration.ofSeconds(2);
        second.delay = Duration.ofSeconds(2);
        double late = interval - 0.1D;
        look(first);
        at(late);
        look(second);

        for (int round = 1; round <= 7; round += 2) {
            at(round * interval + 2D);
            look(first.sees(false), DOWN);
            at((round + 1D) * interval);
            look(first.sees(true), UP);
            at(round * interval + late + 2D);
            look(second.sees(false));
            at((round + 1D) * interval + late);
            look(second.sees(true));
        }
        nothingElseArrived();
    }

    @Test
    void aFailedWriteHidesNoOutageAtAShortInterval() throws IOException {
        Proxy first = new Proxy("a", OnceGuard.Mode.SHARED, BOTH, 5);
        Proxy second = new Proxy("b", OnceGuard.Mode.SHARED, BOTH, 5);
        look(first);
        after(2D);
        look(second);
        after(3D);
        look(first.sees(false), DOWN);
        after(2D);
        look(second.sees(false));
        after(3D);
        storageFails = true;
        look(first.sees(true), UP);
        after(2D);
        look(second.sees(true), UP);
        after(3D);
        storageFails = false;

        look(first.sees(false), DOWN);
        after(2D);
        look(second.sees(false));
        after(3D);
        look(first.sees(true), UP);
        after(2D);
        look(second.sees(true));
        nothingElseArrived();
    }

    @Test
    void anOutageOfStorageAndServerTogetherDoesNotHideTheRecovery() throws IOException {
        Proxy first = new Proxy("a", OnceGuard.Mode.SHARED, BOTH);
        Proxy second = new Proxy("b", OnceGuard.Mode.SHARED, BOTH);
        look(first.sees(false));
        look(second.sees(false));
        after(15D);
        look(first.sees(true), UP);
        look(second.sees(true));
        after(600D);

        storageFails = true;
        look(first.sees(false), DOWN);
        after(7D);
        look(second.sees(false), DOWN);
        after(8D);
        storageFails = false;
        look(first.sees(true), UP);
        after(7D);
        look(second.sees(true));
        after(8D);
        look(first.sees(false), DOWN);
        after(7D);
        look(second.sees(false));
        nothingElseArrived();
    }

    @Test
    void aRecoveryTheStorageMissedDoesNotHideTheNextOutage() throws IOException {
        Proxy first = new Proxy("a", OnceGuard.Mode.SHARED, "server.down");
        Proxy second = new Proxy("b", OnceGuard.Mode.SHARED, "server.down");
        look(first);
        look(second);
        after(15D);
        look(first.sees(false), DOWN);
        after(1D);
        look(second.sees(false));

        after(14D);
        storageFails = true;
        look(first.sees(true));
        look(second.sees(true));
        storageFails = false;
        after(15D);
        look(first.sees(false), DOWN);
        after(1D);
        look(second.sees(false));
        nothingElseArrived();
    }

    @Test
    void aProxyThatLostItsOwnWayToAServerHidesNoRealOutage() throws IOException {
        Proxy first = new Proxy("a", OnceGuard.Mode.SHARED, BOTH);
        Proxy second = new Proxy("b", OnceGuard.Mode.SHARED, BOTH);
        look(first);
        look(second);
        after(15D);
        look(second.sees(false), DOWN);
        for (int day = 0; day < 3; day++) {
            after(86_400D);
            look(first);
            look(second);
        }

        after(15D);
        look(first.sees(false), DOWN);
        look(second);
        after(15D);
        look(first.sees(true), UP);
        look(second);
        after(600D);
        look(first);
        look(second);
        after(15D);
        look(second.sees(true), UP);
        look(first);
        nothingElseArrived();
    }
}

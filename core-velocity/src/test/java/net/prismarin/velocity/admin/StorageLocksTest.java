// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import java.lang.management.ManagementFactory;
import java.lang.management.MonitorInfo;
import java.lang.management.ThreadMXBean;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.prismarin.api.social.Clan;
import net.prismarin.api.social.ClanAccess;
import net.prismarin.api.social.ClanMember;
import net.prismarin.api.social.ClanRole;
import net.prismarin.api.social.SocialResult;
import net.prismarin.shared.admin.Report;
import net.prismarin.shared.admin.ReportService;
import net.prismarin.shared.moderation.AltStore;
import net.prismarin.shared.storage.DocumentStore;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import net.prismarin.velocity.social.ClanStore;
import net.prismarin.velocity.social.FriendService;
import net.prismarin.velocity.social.SocialContext;
import net.prismarin.velocity.social.SocialSetting;
import net.prismarin.velocity.social.SocialSettings;
import net.prismarin.velocity.social.SocialStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StorageLocksTest {

    private static final UUID STEVE = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID ALEX = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final long YEAR = TimeUnit.DAYS.toMillis(365);

    private final ThreadMXBean threads = ManagementFactory.getThreadMXBean();
    private final List<String> monitors = new ArrayList<>();
    private int calls;
    private DocumentStore watched;

    @TempDir
    Path folder;

    @BeforeEach
    void setUp() {
        JsonFileDocumentStore store = new JsonFileDocumentStore(folder);
        watched = storage((proxy, method, arguments) -> {
            calls++;
            for (MonitorInfo monitor : threads.getThreadInfo(new long[]{Thread.currentThread().threadId()}, true,
                    false)[0].getLockedMonitors()) {
                if (monitor.getLockedStackFrame().getClassName().startsWith("net.prismarin.")) {
                    monitors.add(method.getName() + " in " + monitor.getLockedStackFrame());
                }
            }
            return method.invoke(store, arguments);
        });
    }

    private static DocumentStore storage(InvocationHandler calls) {
        return (DocumentStore) Proxy.newProxyInstance(DocumentStore.class.getClassLoader(),
                new Class<?>[]{DocumentStore.class}, calls);
    }

    private void assertNoMonitorHeld() {
        assertTrue(calls > 0);
        assertEquals(List.of(), monitors);
    }

    @Test
    void altsAndTheSaltOfTheAddresses() {
        AltStore alts = new AltStore(watched, Clock.systemUTC(), 5, 10, YEAR);
        alts.record(STEVE, "Steve", "hash");
        Clock later = Clock.offset(Clock.systemUTC(), Duration.ofDays(400));
        assertEquals(2, new AltStore(watched, later, 5, 10, YEAR).prune());
        assertTrue(new AddressKeys(watched).of(new InetSocketAddress("203.0.113.7", 1)).isPresent());
        assertNoMonitorHeld();
    }

    @Test
    void reports() {
        ReportService reports = new ReportService(watched, Runnable::run, Clock.systemUTC());
        String id = reports.file(ALEX, "Alex", STEVE, "Steve", "fly", "bw-1").join().id();
        assertTrue(reports.claim(id, "Mod").join().isPresent());
        assertTrue(reports.release(id).join().isPresent());
        reports.releaseIdle(0L).join();
        assertTrue(reports.close(id, "Mod").join().isPresent());
        reports.file(ALEX, "Alex", STEVE, "Steve", "fly", "bw-1").join();
        assertEquals(1, reports.closeAllAgainst(STEVE, "Mod", Report.PUNISHED).join().size());
        assertNoMonitorHeld();
    }

    @Test
    void friends() {
        SocialContext context = context(new SocialStore(watched));
        Player steve = player(STEVE, "Steve");
        Player alex = player(ALEX, "Alex");
        List<Function<FriendService, CompletableFuture<SocialResult>>> steps = List.of(
                friends -> friends.addAnywhere(steve, ALEX), friends -> friends.cancel(steve, ALEX),
                friends -> friends.addAnywhere(alex, STEVE), friends -> friends.deny(steve, ALEX),
                friends -> friends.addAnywhere(steve, ALEX), friends -> friends.accept(alex, STEVE),
                friends -> friends.remove(steve, ALEX),
                friends -> friends.addAnywhere(steve, ALEX), friends -> friends.accept(alex, STEVE),
                friends -> friends.unfriend(STEVE, ALEX));
        for (Function<FriendService, CompletableFuture<SocialResult>> step : steps) {
            assertEquals(SocialResult.SUCCESS, step.apply(new FriendService(context)).join());
        }
        new FriendService(context).change(steve, SocialSetting.REQUESTS, SocialSetting.NOBODY).join();
        assertNoMonitorHeld();
    }

    @Test
    void clans() {
        ClanStore clans = new ClanStore(watched, null);
        Clan clan = new Clan(UUID.randomUUID(), "Nightowls", "OWL", "gold", ClanAccess.OPEN, STEVE,
                List.of(new ClanMember(STEVE, "Steve", ClanRole.LEADER, 1L)), Set.of(), Map.of(), 1L);
        clans.persist(clan.id(), () -> Optional.of(clan));
        clans.persist(clan.id(), Optional::empty);
        assertNoMonitorHeld();
    }

    // From Java 24 on a monitor no longer holds the carrier thread, there only the tests above prove the rule.
    @Test
    void loginsThatWaitForTheStorageLeaveTheExecutorFree() throws Exception {
        int carriers = Runtime.getRuntime().availableProcessors();
        CountDownLatch waiting = new CountDownLatch(carriers);
        CountDownLatch outage = new CountDownLatch(1);
        DocumentStore down = storage((proxy, method, arguments) -> {
            waiting.countDown();
            outage.await();
            throw new IllegalStateException("The storage is down");
        });
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            try {
                for (int login = 0; login < carriers; login++) {
                    executor.submit(() -> new AltStore(down, Clock.systemUTC(), 5, 10, YEAR).record(STEVE, "Steve",
                            "hash"));
                    executor.submit(() -> new AddressKeys(down).of(new InetSocketAddress("203.0.113.7", 1)));
                }
                assertTrue(waiting.await(10, TimeUnit.SECONDS));

                assertEquals("started", executor.submit(() -> "started").get(5, TimeUnit.SECONDS));
            } finally {
                outage.countDown();
            }
        }
    }

    private static Player player(UUID uuid, String name) {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(uuid);
        when(player.getUsername()).thenReturn(name);
        return player;
    }

    private static SocialContext context(SocialStore store) {
        SocialSettings settings = SocialSettings.standard();
        return mock(SocialContext.class, call -> switch (call.getMethod().getName()) {
            case "store" -> store;
            case "settings" -> settings;
            case "friendLimit" -> 10;
            case "nameOf" -> "Somebody";
            case "proxy" -> mock(ProxyServer.class);
            case "result" -> CompletableFuture.completedFuture(call.<Supplier<?>>getArgument(0).get());
            case "async" -> {
                call.<Runnable>getArgument(0).run();
                yield CompletableFuture.completedFuture(null);
            }
            default -> call.getMethod().getReturnType() == Component.class ? Component.empty() : null;
        });
    }
}

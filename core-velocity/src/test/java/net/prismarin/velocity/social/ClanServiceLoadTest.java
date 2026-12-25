// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.social;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.social.Clan;
import net.prismarin.api.social.ClanAccess;
import net.prismarin.api.social.ClanMember;
import net.prismarin.api.social.ClanRights;
import net.prismarin.api.social.ClanRole;
import net.prismarin.api.social.SocialResult;
import net.prismarin.shared.social.ClanCodec;
import net.prismarin.shared.storage.DocumentStore;
import net.prismarin.velocity.admin.ModerationChannel;
import net.prismarin.velocity.admin.NickDirectory;
import net.prismarin.velocity.admin.VanishRegistry;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import net.prismarin.velocity.locale.ProxyMessages;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.helpers.NOPLogger;

class ClanServiceLoadTest {

    private final UUID leader = UUID.randomUUID();
    private final Clan stored = new Clan(UUID.randomUUID(), "Nightowls", "OWL", "gold", ClanAccess.OPEN, leader,
            List.of(new ClanMember(leader, "Leon", ClanRole.LEADER, 1L)), Set.of(), Map.of(), 1L);
    private final AtomicLong nanos = new AtomicLong(Long.MAX_VALUE - TimeUnit.SECONDS.toNanos(7));
    private final AtomicInteger loads = new AtomicInteger();
    private final ClanManager clans = new ClanManager(ClanRights.DEFAULT);
    private final DocumentStore documents = mock(DocumentStore.class);
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private volatile boolean down = true;

    @AfterEach
    void tearDown() {
        executor.shutdownNow();
    }

    private ClanService service() {
        when(documents.findAll(anyString())).thenAnswer(call -> {
            loads.incrementAndGet();
            if (down) {
                throw new IllegalStateException("storage is down");
            }
            return List.of(ClanCodec.encode(stored, false).toString());
        });
        VanishRegistry vanish = new VanishRegistry();
        PlayerLocaleRegistry locales = new PlayerLocaleRegistry();
        LocaleService texts = mock(LocaleService.class);
        SocialContext context = new SocialContext(new Object(), mock(ProxyServer.class), NOPLogger.NOP_LOGGER, null,
                new ProxyMessages(texts, Locale.ENGLISH, locales), SocialSettings.standard(), new SocialStore(null),
                vanish, new NickDirectory(null), new ModerationChannel(vanish, locales), executor, false, false, false,
                true);
        return new ClanService(context, clans, new ClanStore(documents, null), nanos::get);
    }

    @Test
    void aFailedLoadIsTriedAgainAfterFiveSeconds() {
        ClanService service = service();
        assertThrows(CompletionException.class, service::ready);

        down = false;
        nanos.addAndGet(TimeUnit.MILLISECONDS.toNanos(4_999L));
        assertThrows(CompletionException.class, service::ready);
        assertEquals(1, loads.get());
        assertEquals(0, clans.count());

        nanos.addAndGet(TimeUnit.MILLISECONDS.toNanos(1L));
        service.ready();
        assertEquals(Optional.of(stored.id()), clans.clanOf(leader).map(Clan::id));

        nanos.addAndGet(TimeUnit.MINUTES.toNanos(1L));
        service.ready();
        assertEquals(2, loads.get());
    }

    @Test
    void anotherFailureWaitsFiveSecondsAgain() {
        ClanService service = service();
        assertThrows(CompletionException.class, service::ready);
        nanos.addAndGet(TimeUnit.SECONDS.toNanos(5L));
        assertThrows(CompletionException.class, service::ready);
        assertThrows(CompletionException.class, service::ready);
        assertEquals(2, loads.get());

        down = false;
        nanos.addAndGet(TimeUnit.SECONDS.toNanos(5L));
        service.ready();
        assertEquals(1, clans.count());
    }

    @Test
    void callsAtTheSameTimeShareOneLoad() throws InterruptedException {
        ClanService service = service();
        assertThrows(CompletionException.class, service::ready);
        CountDownLatch open = new CountDownLatch(1);
        doAnswer(call -> {
            loads.incrementAndGet();
            open.await();
            return List.of(ClanCodec.encode(stored, false).toString());
        }).when(documents).findAll(anyString());
        loads.set(0);
        nanos.addAndGet(TimeUnit.SECONDS.toNanos(5L));

        List<CompletableFuture<Void>> calls = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            calls.add(CompletableFuture.runAsync(service::ready, executor));
        }
        Thread.sleep(100L);
        assertTrue(calls.stream().noneMatch(CompletableFuture::isDone));
        nanos.addAndGet(TimeUnit.MINUTES.toNanos(1L));
        calls.add(CompletableFuture.runAsync(service::ready, executor));
        open.countDown();
        CompletableFuture.allOf(calls.toArray(CompletableFuture[]::new)).orTimeout(10, TimeUnit.SECONDS).join();

        assertEquals(1, loads.get());
        assertEquals(1, clans.count());
    }

    @Test
    void aLateLoadKeepsAClanThatChangedInMemory() {
        ClanService service = service();
        assertThrows(CompletionException.class, service::ready);
        Clan changed = new Clan(stored.id(), "Larks", "LRK", "gold", ClanAccess.OPEN, leader, stored.members(),
                Set.of(), Map.of(), 1L);
        clans.load(changed);
        down = false;
        nanos.addAndGet(TimeUnit.SECONDS.toNanos(5L));

        service.ready();

        assertEquals("Larks", clans.clan(stored.id()).orElseThrow().name());
    }

    @Test
    void withoutTheClansNobodyFoundsASecondOne() {
        ClanService service = service();
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(leader);
        when(player.hasPermission(any(String.class))).thenReturn(true);

        assertEquals(SocialResult.FAILED, service.create(player, "Larks", "LRK").join());
        assertEquals(0, clans.count());
    }
}

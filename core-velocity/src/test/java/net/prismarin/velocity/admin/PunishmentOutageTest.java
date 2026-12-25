// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.mock;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.prismarin.api.moderation.PunishmentRequest;
import net.prismarin.api.moderation.PunishmentType;
import net.prismarin.shared.storage.DocumentStore;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import net.prismarin.velocity.admin.ProxyNode.Guest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.stubbing.Answer;

class PunishmentOutageTest {

    private static final UUID STEVE = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final String HOME = "203.0.113.7";

    private final SharedBus redis = new SharedBus();
    private JsonFileDocumentStore store;
    private ProxyNode proxy;
    private Guest steve;
    private volatile boolean down;

    @TempDir
    Path folder;

    @BeforeEach
    void setUp() {
        store = new JsonFileDocumentStore(folder.resolve("shared"));
        Answer<Object> stored = delegatesTo(store);
        DocumentStore flaky = mock(DocumentStore.class, call -> {
            if (down) {
                throw new IllegalStateException("The storage is down");
            }
            return stored.answer(call);
        });
        proxy = new ProxyNode(folder.resolve("a"), flaky, redis.connect("proxy"), Map.of("Steve", STEVE));
        steve = proxy.join(STEVE, "Steve", HOME);
    }

    private void punished(UUID target, PunishmentType type, String addressHash) {
        ProxyNode other = new ProxyNode(folder.resolve("b"), store, null, Map.of());
        other.punishments.punish(PunishmentRequest.of(target, "Someone", type, "griefing", "Mod", null)
                .withAddress(addressHash)).join();
    }

    private void loginWhileDown() {
        down = true;
        assertEquals(Optional.empty(), proxy.login(steve));
        proxy.switches(steve);
        assertEquals(List.of(), steve.screens);
        assertEquals(List.of(), steve.backend);
        down = false;
    }

    @Test
    void theLoginIsDeniedWhileTheStorageAnswers() {
        punished(STEVE, PunishmentType.BAN, "");

        assertEquals(Optional.of("punishment.screen.ban"), proxy.login(steve));
    }

    @Test
    void theBanScreenWinsOverTheTextOfAClosedNetwork() {
        assertEquals(Optional.of(ProxyNode.CLOSED), proxy.loginWhileClosed(steve));
        punished(STEVE, PunishmentType.BAN, "");

        assertEquals(Optional.of("punishment.screen.ban"), proxy.loginWhileClosed(steve));
    }

    @Test
    void aClosedNetworkDoesNotWaitLongForTheStorage() {
        proxy.activeReads = answer -> new CompletableFuture<>();
        long start = System.nanoTime();

        assertEquals(Optional.of(ProxyNode.CLOSED), proxy.loginWhileClosed(steve));

        assertTrue(System.nanoTime() - start < Duration.ofSeconds(4).toNanos());
        assertFalse(proxy.flow.missedAtLogin(steve.player));
    }

    @Test
    void aBannedPlayerWhoGotInIsCaughtAtTheNextSwitch() {
        punished(STEVE, PunishmentType.BAN, "");
        loginWhileDown();

        proxy.switches(steve);

        assertEquals(List.of("punishment.screen.ban"), steve.screens);
    }

    @Test
    void anIpBanOfAnotherAccountIsCaughtAtTheNextSwitchToo() {
        punished(UUID.randomUUID(), PunishmentType.BAN,
                new AddressKeys(store).of(steve.player.getRemoteAddress()).orElseThrow());
        loginWhileDown();

        proxy.switches(steve);

        assertEquals(List.of("punishment.screen.ipban"), steve.screens);
    }

    @Test
    void aMuteReachesTheServerWithTheNextSwitch() {
        punished(STEVE, PunishmentType.MUTE, "");
        loginWhileDown();

        proxy.switches(steve);

        assertEquals(List.of("mute"), steve.backend);
        assertEquals(List.of(), steve.screens);
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.home;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.api.teleport.TeleportKind;
import net.prismarin.api.teleport.TeleportStartEvent;
import net.prismarin.api.teleport.TeleportedEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class HomeModelTest {

    private static final NetworkLocation SPOT = new NetworkLocation("survival-1", "world", 10.5, 64, -3.5, 90f, 0f);

    @AfterEach
    void tearDown() {
        HomeApi.unregister();
    }

    @Test
    void namesAreLowerCaseAndLimited() {
        assertEquals(Optional.of("base"), Home.normalize(" Base "));
        assertEquals(Optional.of("farm_2-north"), Home.normalize("Farm_2-North"));
        assertTrue(Home.validName("a".repeat(24)));
        assertFalse(Home.validName("a".repeat(25)));
        assertFalse(Home.validName(""));
        assertFalse(Home.validName("my home"));
        assertFalse(Home.validName("leon:base"));
        assertFalse(Home.validName("häuschen"));
        assertFalse(Home.validName(null));
        assertFalse(Home.validName("--unsafe"));
        assertFalse(Home.validName("_base"));
        assertTrue(Home.validName("9-lives_"));
        assertEquals("base", new Home("BASE", SPOT, "red_bed").name());
        assertEquals("RED_BED", new Home("BASE", SPOT, "red_bed").icon());
        assertEquals("", new Home("base", SPOT, null).icon());
        assertTrue(new Home("base", SPOT, "").named("Base"));
        assertThrows(IllegalArgumentException.class, () -> new Home("no way", SPOT, ""));
        assertThrows(IllegalArgumentException.class, () -> new Home("base", SPOT, "red bed"));
        assertThrows(NullPointerException.class, () -> new Home("base", null, ""));
    }

    @Test
    void homesChangeOnePartAtATime() {
        Home home = new Home("base", SPOT, "CHEST");
        NetworkLocation other = new NetworkLocation("lobby", "world", 0, 70, 0, 0f, 0f);

        assertEquals(new Home("farm", SPOT, "CHEST"), home.withName("Farm"));
        assertEquals(new Home("base", other, "CHEST"), home.withLocation(other));
        assertEquals(new Home("base", SPOT, "ANVIL"), home.withIcon("anvil"));
    }

    @Test
    void locationsNeedAServerAWorldAndFiniteNumbers() {
        assertEquals("survival-1", new NetworkLocation(" survival-1 ", "world", 0, 0, 0, 0f, 0f).server());
        assertTrue(SPOT.onServer("Survival-1"));
        assertFalse(SPOT.onServer("lobby"));
        assertEquals(10, SPOT.blockX());
        assertEquals(-4, SPOT.blockZ());
        assertEquals(new NetworkLocation("survival-1", "world", 1, 2, 3, 90f, 0f), SPOT.withPosition(1, 2, 3));
        assertThrows(IllegalArgumentException.class, () -> new NetworkLocation("", "world", 0, 0, 0, 0f, 0f));
        assertThrows(IllegalArgumentException.class, () -> new NetworkLocation("a", " ", 0, 0, 0, 0f, 0f));
        assertThrows(IllegalArgumentException.class,
                () -> new NetworkLocation("a", "world", Double.NaN, 0, 0, 0f, 0f));
        assertThrows(IllegalArgumentException.class,
                () -> new NetworkLocation("a", "world", 0, 0, 0, Float.POSITIVE_INFINITY, 0f));
    }

    @Test
    void teleportEventsCarryTheirTarget() {
        UUID player = UUID.randomUUID();
        TeleportStartEvent start = new TeleportStartEvent(player, TeleportKind.HOME, "base", SPOT);
        assertEquals(Optional.of(SPOT), start.destination());
        assertFalse(start.isCancelled());
        start.setCancelled(true);
        assertTrue(start.isCancelled());
        assertEquals(Optional.empty(), new TeleportStartEvent(player, TeleportKind.SPAWN, "", null).destination());
        assertTrue(new TeleportedEvent(player, TeleportKind.HOME, "base", SPOT, true).switchedServer());
        assertEquals(Optional.of(TeleportKind.WARP), TeleportKind.byId(" Warp "));
        assertEquals(Optional.empty(), TeleportKind.byId("bed"));
        assertEquals("spawn", TeleportKind.SPAWN.id());
    }

    @Test
    void homeEventsCarryOldAndNew() {
        UUID player = UUID.randomUUID();
        Home home = new Home("base", SPOT, "");
        HomeSetEvent set = new HomeSetEvent(player, home, null);
        assertEquals(Optional.empty(), set.previous());
        set.setCancelled(true);
        assertTrue(set.isCancelled());
        assertEquals(Optional.of(home), new HomeSetEvent(player, home.withName("farm"), home).previous());
        assertEquals(home, new HomeDeletedEvent(player, home).home());
        assertTrue(HomeSetResult.CREATED.success());
        assertTrue(HomeSetResult.REPLACED.success());
        assertFalse(HomeSetResult.LIMIT_REACHED.success());
        assertFalse(HomeSetResult.CANCELLED.success());
    }

    @Test
    void theHolderKeepsTheService() {
        assertEquals(Optional.empty(), HomeApi.service());
        HomeService service = new HomeService() {
            @Override
            public CompletableFuture<List<Home>> homes(UUID player) {
                return CompletableFuture.completedFuture(List.of());
            }

            @Override
            public CompletableFuture<Optional<Home>> home(UUID player, String name) {
                return CompletableFuture.completedFuture(Optional.empty());
            }

            @Override
            public CompletableFuture<HomeSetResult> set(UUID player, Home home) {
                return CompletableFuture.completedFuture(HomeSetResult.CREATED);
            }

            @Override
            public CompletableFuture<Boolean> delete(UUID player, String name) {
                return CompletableFuture.completedFuture(false);
            }

            @Override
            public CompletableFuture<OptionalInt> limit(UUID player) {
                return CompletableFuture.completedFuture(OptionalInt.of(3));
            }

            @Override
            public CompletableFuture<Boolean> teleport(UUID player, String name) {
                return CompletableFuture.completedFuture(false);
            }
        };
        HomeApi.register(service);
        assertSame(service, HomeApi.service().orElseThrow());
        assertEquals("prismarin.homes.limit.unlimited", HomeService.PERMISSION_UNLIMITED);
        HomeApi.unregister();
        assertTrue(HomeApi.service().isEmpty());
    }
}

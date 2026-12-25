// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.warp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.prismarin.api.teleport.NetworkLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class WarpModelTest {

    private static final NetworkLocation SPOT = new NetworkLocation("survival-1", "world", 10.5, 64, -3.5, 90f, 0f);

    @AfterEach
    void tearDown() {
        WarpApi.unregister();
    }

    @Test
    void namesFollowTheHomeRules() {
        assertEquals(Optional.of("shop"), Warp.normalize(" Shop "));
        assertTrue(Warp.validName("farm_2-north"));
        assertTrue(Warp.validName("a".repeat(24)));
        assertFalse(Warp.validName("a".repeat(25)));
        assertFalse(Warp.validName("my shop"));
        assertFalse(Warp.validName("_shop"));
        assertFalse(Warp.validName("--unsafe"));
        assertFalse(Warp.validName(null));
        assertTrue(Warp.reserved("Edit"));
        assertFalse(Warp.reserved("shop"));
        assertThrows(IllegalArgumentException.class, () -> Warp.of("no way", SPOT, null));
    }

    @Test
    void aNewWarpHasOnlyANameAndAPlace() {
        UUID creator = UUID.randomUUID();
        Warp warp = Warp.of("Shop", SPOT, creator);

        assertEquals("shop", warp.name());
        assertEquals("shop", warp.shownName());
        assertEquals("", warp.displayName());
        assertEquals("", warp.icon());
        assertEquals("", warp.category());
        assertFalse(warp.restricted());
        assertEquals(Optional.empty(), warp.cost());
        assertEquals(Optional.empty(), warp.rules());
        assertEquals(Optional.of(creator), warp.createdBy());
        assertEquals(Optional.of(creator), warp.updatedBy());
        assertTrue(warp.named("SHOP"));
        assertEquals(Optional.empty(), Warp.of("shop", SPOT, null).createdBy());
    }

    @Test
    void everyPartChangesOnItsOwnAndIsNormalized() {
        Warp warp = Warp.of("shop", SPOT, null);
        NetworkLocation other = new NetworkLocation("lobby", "world", 0, 70, 0, 0f, 0f);
        UUID editor = UUID.randomUUID();

        assertEquals("<gold>Shop", warp.withDisplayName(" <gold>Shop ").displayName());
        assertEquals("<gold>Shop", warp.withDisplayName("<gold>Shop").shownName());
        assertEquals("Buy things", warp.withDescription("Buy things").description());
        assertEquals(other, warp.withLocation(other).location());
        assertEquals("EMERALD", warp.withIcon("emerald").icon());
        assertEquals("shops", warp.withCategory(" Shops ").category());
        assertEquals("server.vip", warp.withPermission("Server.VIP").permission());
        assertTrue(warp.withPermission("server.vip").restricted());
        assertEquals(Optional.of(new WarpCost(50, "gems")), warp.withCost(new WarpCost(50, "Gems")).cost());
        assertEquals(Optional.empty(), warp.withCost(new WarpCost(5, "coins")).withCost(null).cost());
        assertEquals(Optional.of(editor), warp.withUpdatedBy(editor).updatedBy());
        assertEquals(Optional.of(editor), warp.withCreatedBy(editor).createdBy());
        assertEquals("market", warp.withName(" Market ").name());
        assertEquals(warp.location(), warp.withName("market").location());
        assertThrows(IllegalArgumentException.class, () -> warp.withName("two words"));
        assertThrows(IllegalArgumentException.class, () -> warp.withIcon("red bed"));
        assertThrows(IllegalArgumentException.class, () -> warp.withCategory("my shops"));
        assertThrows(IllegalArgumentException.class, () -> warp.withPermission("a b"));
        assertThrows(IllegalArgumentException.class, () -> warp.withDisplayName("x".repeat(257)));
        assertThrows(NullPointerException.class, () -> warp.withLocation(null));
        assertTrue(Warp.validPermission("server.*"));
        assertFalse(Warp.validPermission(" "));
        assertTrue(Warp.validCategory("shops"));
        assertFalse(Warp.validCategory("my shops"));
    }

    @Test
    void costsAndRulesCheckTheirValues() {
        assertTrue(new WarpCost(0, "coins").free());
        assertThrows(IllegalArgumentException.class, () -> new WarpCost(-1, "coins"));
        assertThrows(IllegalArgumentException.class, () -> new WarpCost(WarpCost.MAX_AMOUNT + 1, "coins"));
        assertThrows(IllegalArgumentException.class, () -> new WarpCost(5, "gold coins"));

        WarpRules rules = new WarpRules(WarpRules.Mode.BLACKLIST, List.of("Group:Lobby", "group:lobby", "*/nether"));
        assertEquals(List.of("group:lobby", "*/nether"), rules.places());
        assertTrue(rules.contains("GROUP:LOBBY"));
        assertEquals(List.of("group:lobby", "*/nether", "lobby-1"), rules.with("lobby-1").places());
        assertEquals(List.of("*/nether"), rules.without("group:lobby").places());
        assertEquals(rules, rules.without("survival-1"));
        assertEquals(WarpRules.Mode.WHITELIST, rules.withMode(WarpRules.Mode.WHITELIST).mode());
        assertEquals(List.of(), rules.cleared().places());
        assertEquals(Optional.of(WarpRules.Mode.WHITELIST), WarpRules.Mode.byId(" Whitelist "));
        assertEquals(Optional.empty(), WarpRules.Mode.byId("greylist"));
        assertThrows(IllegalArgumentException.class, () -> rules.with("two words"));
    }

    @Test
    void warpEventsCarryOldNewAndWho() {
        Warp warp = Warp.of("shop", SPOT, null);
        UUID actor = UUID.randomUUID();
        WarpSetEvent created = new WarpSetEvent(warp, null, null);
        assertEquals(Optional.empty(), created.previous());
        assertEquals(Optional.empty(), created.actor());
        assertFalse(created.isCancelled());
        created.setCancelled(true);
        assertTrue(created.isCancelled());
        WarpSetEvent moved = new WarpSetEvent(warp.withIcon("chest"), warp, actor);
        assertEquals(Optional.of(warp), moved.previous());
        assertEquals(Optional.of(actor), moved.actor());
        assertEquals(Optional.empty(), new WarpDeletedEvent(warp, null).actor());
        assertEquals(warp, new WarpDeletedEvent(warp, Optional.of(actor)).warp());
        assertTrue(WarpSetResult.CREATED.success());
        assertTrue(WarpSetResult.REPLACED.success());
        assertFalse(WarpSetResult.CANCELLED.success());
    }

    @Test
    void theHolderKeepsTheService() {
        assertEquals(Optional.empty(), WarpApi.service());
        WarpService service = new WarpService() {
            @Override
            public CompletableFuture<List<Warp>> warps() {
                return CompletableFuture.completedFuture(List.of());
            }

            @Override
            public CompletableFuture<Optional<Warp>> warp(String name) {
                return CompletableFuture.completedFuture(Optional.empty());
            }

            @Override
            public CompletableFuture<WarpSetResult> set(Warp warp) {
                return CompletableFuture.completedFuture(WarpSetResult.CREATED);
            }

            @Override
            public CompletableFuture<Boolean> delete(String name) {
                return CompletableFuture.completedFuture(false);
            }

            @Override
            public CompletableFuture<Boolean> teleport(UUID player, String name) {
                return CompletableFuture.completedFuture(false);
            }
        };
        WarpApi.register(service);
        assertSame(service, WarpApi.service().orElseThrow());
        assertEquals("prismarin.warps.manage", WarpService.PERMISSION_MANAGE);
        WarpApi.unregister();
        assertTrue(WarpApi.service().isEmpty());
    }
}

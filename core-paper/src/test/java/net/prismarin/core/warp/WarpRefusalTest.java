// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.warp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.api.warp.Warp;
import net.prismarin.api.warp.WarpCost;
import net.prismarin.api.warp.WarpRules;
import org.junit.jupiter.api.Test;

class WarpRefusalTest {

    private static final NetworkLocation SPAWN = new NetworkLocation("lobby", "world", 0.5, 64, 0.5, 0f, 0f);
    private static final UUID ADMIN = UUID.randomUUID();

    @Test
    void theApiRefusesTheReservedNameAndBrokenPlaces() {
        Warp shop = Warp.of("shop", SPAWN, ADMIN);

        assertEquals(Optional.empty(), PaperWarps.refusal(shop));
        assertEquals(Optional.empty(), PaperWarps.refusal(shop.withRules(new WarpRules(WarpRules.Mode.WHITELIST,
                List.of("group:lobby", "survival-1/world_nether", "*/spawn")))));
        assertTrue(PaperWarps.refusal(Warp.of("edit", SPAWN, ADMIN)).orElseThrow().contains("reserved"));
        assertTrue(PaperWarps.refusal(shop.withRules(new WarpRules(WarpRules.Mode.BLACKLIST,
                List.of("group:lobby", "a/b/c")))).orElseThrow().startsWith("a/b/c"));
        assertTrue(PaperWarps.refusal(shop.withRules(new WarpRules(WarpRules.Mode.BLACKLIST,
                List.of("group:")))).isPresent());
    }

    @Test
    void warpsPricedInAnUnknownCurrencyAreNamed() {
        Set<String> known = Set.of("coins", "gems");
        List<Warp> warps = List.of(
                Warp.of("shop", SPAWN, ADMIN).withCost(new WarpCost(50, "gems")),
                Warp.of("farm", SPAWN, ADMIN).withCost(new WarpCost(20, "tokens")),
                Warp.of("free", SPAWN, ADMIN).withCost(new WarpCost(0, "tokens")),
                Warp.of("plain", SPAWN, ADMIN));

        List<String> lines = PaperWarps.unknownCurrencies(warps, known::contains);

        assertEquals(1, lines.size(), lines.toString());
        assertTrue(lines.getFirst().startsWith("warp farm costs 20 tokens"), lines.toString());
        assertEquals(List.of(), PaperWarps.unknownCurrencies(warps, currency -> true));
    }
}

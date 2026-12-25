// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.warp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.api.warp.Warp;
import net.prismarin.api.warp.WarpCost;
import net.prismarin.api.warp.WarpRules;
import net.prismarin.core.travel.PlaceRules;
import net.prismarin.core.travel.TravelSettings;
import net.prismarin.core.warp.WarpCommandParser.Change;
import org.junit.jupiter.api.Test;

class WarpRulesTest {

    private static final NetworkLocation SHOP = new NetworkLocation("lobby", "world", 0.5, 64, 0.5, 0f, 0f);
    private static final UUID ADMIN = UUID.randomUUID();
    private static final UUID EDITOR = UUID.randomUUID();

    private final WarpSettings settings = settings(PlaceRules.of(PlaceRules.Mode.BLACKLIST,
            List.of("group:pvp", "survival-1/world_nether"), "rules.use", new ArrayList<>()));
    private final WarpRules general = settings.generalRules();
    private final Warp warp = Warp.of("shop", SHOP, ADMIN);

    @Test
    void theGeneralRulesApplyWithoutOwnRules() {
        assertEquals(new WarpRules(WarpRules.Mode.BLACKLIST, List.of("group:pvp", "survival-1/world_nether")),
                general);
        assertEquals(settings.use(), settings.rules(warp));
        assertFalse(settings.rules(warp).allows("arena-1", "pvp", "world"));
        assertFalse(settings.rules(warp).allows("survival-1", "survival", "world_nether"));
        assertTrue(settings.rules(warp).allows("survival-1", "survival", "world"));
        assertEquals(general, settings.ownRules(warp));
    }

    @Test
    void ownRulesReplaceTheGeneralOnes() {
        Warp vip = warp.withRules(new WarpRules(WarpRules.Mode.WHITELIST, List.of("group:lobby", "*/spawn")));

        PlaceRules rules = settings.rules(vip);

        assertEquals(PlaceRules.Mode.WHITELIST, rules.mode());
        assertTrue(rules.allows("lobby-1", "lobby", "world"));
        assertTrue(rules.allows("arena-1", "pvp", "spawn"));
        assertFalse(rules.allows("survival-1", "survival", "world"));
        assertEquals(vip.rules().orElseThrow(), settings.ownRules(vip));
        assertFalse(settings.rules(warp.withRules(new WarpRules(WarpRules.Mode.WHITELIST, List.of())))
                .allows("lobby-1", "lobby", "world"));
        assertTrue(settings.rules(warp.withRules(new WarpRules(WarpRules.Mode.BLACKLIST, List.of())))
                .allows("arena-1", "pvp", "world"));
    }

    @Test
    void theGeneralRulesTurnIntoPlacesAndBack() {
        WarpSettings everywhere = settings(PlaceRules.EVERYWHERE);
        WarpSettings onlyLobby = settings(PlaceRules.of(PlaceRules.Mode.WHITELIST,
                List.of("lobby-1", "*", "group:lobby/world", "*/world_nether"), "rules.use", new ArrayList<>()));

        assertEquals(new WarpRules(WarpRules.Mode.BLACKLIST, List.of()), everywhere.generalRules());
        WarpRules places = onlyLobby.generalRules();
        assertEquals(new WarpRules(WarpRules.Mode.WHITELIST,
                List.of("lobby-1", "*", "group:lobby/world", "*/world_nether")), places);
        assertEquals(onlyLobby.use(), WarpSettings.placeRules(places));
    }

    @Test
    void aWarpPriceReplacesTheDefaultPrice() {
        assertEquals(settings.teleport(), settings.teleport(warp));

        TravelSettings paid = settings.teleport(warp.withCost(new WarpCost(40, "gems")));
        TravelSettings free = settings.teleport(warp.withCost(new WarpCost(0, "coins")));

        assertEquals(40L, paid.cost());
        assertEquals("gems", paid.currency());
        assertEquals(settings.teleport().warmupSeconds(), paid.warmupSeconds());
        assertFalse(free.paid());
    }

    @Test
    void ruleChangesStartFromACopyOfTheGeneralRules() {
        Warp added = apply(warp, new WarpCommandParser.RulesAdd("lobby"));
        assertEquals(new WarpRules(WarpRules.Mode.BLACKLIST, List.of("group:pvp", "survival-1/world_nether",
                "lobby")), added.rules().orElseThrow());
        assertEquals(Optional.of(EDITOR), added.updatedBy());
        assertEquals("warps.edit.rules-added", message(new WarpCommandParser.RulesAdd("lobby"), warp, added));

        Change copy = new WarpCommandParser.RulesAdd("group:pvp");
        Warp copied = apply(warp, copy);
        assertEquals(Optional.of(general), copied.rules());
        assertEquals("warps.edit.rules-added", message(copy, warp, copied));

        assertSame(copied, apply(copied, copy));
        assertEquals("warps.edit.rules-listed", message(copy, copied, copied));

        Change whitelist = new WarpCommandParser.RulesMode(WarpRules.Mode.WHITELIST);
        Warp listed = apply(warp, whitelist);
        assertEquals(new WarpRules(WarpRules.Mode.WHITELIST, general.places()), listed.rules().orElseThrow());
        assertEquals("warps.edit.rules-mode", message(whitelist, warp, listed));

        Change clear = new WarpCommandParser.RulesClear();
        Warp nowhere = apply(listed, clear);
        assertEquals(new WarpRules(WarpRules.Mode.WHITELIST, List.of()), nowhere.rules().orElseThrow());
        assertEquals("warps.edit.rules-nowhere", message(clear, listed, nowhere));
        Warp cleared = apply(copied, clear);
        assertEquals("warps.edit.rules-cleared", message(clear, copied, cleared));

        Change remove = new WarpCommandParser.RulesRemove("group:pvp");
        Warp removed = apply(copied, remove);
        assertEquals(List.of("survival-1/world_nether"), removed.rules().orElseThrow().places());
        assertEquals("warps.edit.rules-removed", message(remove, copied, removed));
        Change missing = new WarpCommandParser.RulesRemove("arena-1");
        assertEquals("warps.edit.rules-not-listed", message(missing, copied, apply(copied, missing)));

        Change reset = new WarpCommandParser.RulesDefault();
        Warp restored = apply(removed, reset);
        assertEquals(Optional.empty(), restored.rules());
        assertEquals("warps.edit.rules-default", message(reset, removed, restored));
    }

    @Test
    void removingAPlaceThatIsNotListedKeepsTheGeneralRules() {
        Change typo = new WarpCommandParser.RulesRemove("arna");

        Warp result = apply(warp, typo);

        assertSame(warp, result);
        assertEquals(Optional.empty(), result.rules());
        assertEquals(Optional.of(ADMIN), result.updatedBy());
        assertEquals("warps.edit.rules-not-listed", message(typo, warp, result));
        Warp removed = apply(warp, new WarpCommandParser.RulesRemove("group:pvp"));
        assertEquals(List.of("survival-1/world_nether"), removed.rules().orElseThrow().places());
    }

    @Test
    void otherChangesSetOneField() {
        Warp shop = apply(warp, new WarpCommandParser.Icon(Optional.of("EMERALD")));
        assertEquals("EMERALD", shop.icon());
        assertEquals("", apply(shop, new WarpCommandParser.Icon(Optional.empty())).icon());

        Change category = new WarpCommandParser.Category(Optional.of("shops"));
        assertEquals("shops", apply(warp, category).category());
        assertEquals("warps.edit.category", message(category, warp, apply(warp, category)));
        Change noCategory = new WarpCommandParser.Category(Optional.empty());
        assertEquals("warps.edit.category-none", message(noCategory, warp, apply(warp, noCategory)));

        Change permission = new WarpCommandParser.Permission(Optional.of("server.vip"));
        assertEquals("server.vip", apply(warp, permission).permission());
        assertTrue(apply(warp, permission).restricted());
        Change open = new WarpCommandParser.Permission(Optional.empty());
        assertEquals("warps.edit.permission-none", message(open, warp, apply(warp, open)));

        Change price = new WarpCommandParser.Cost(25, Optional.empty());
        assertEquals(Optional.of(new WarpCost(25, "coins")), apply(warp, price).cost());
        assertEquals("warps.edit.cost", message(price, warp, apply(warp, price)));
        Change gems = new WarpCommandParser.Cost(0, Optional.of("gems"));
        assertEquals(Optional.of(new WarpCost(0, "gems")), apply(warp, gems).cost());
        assertEquals("warps.edit.cost-free", message(gems, warp, apply(warp, gems)));
        Change back = new WarpCommandParser.CostDefault();
        assertEquals(Optional.empty(), apply(apply(warp, price), back).cost());
        assertEquals("warps.edit.cost-default", message(back, warp, warp));

        Change name = new WarpCommandParser.DisplayName("<gold>Shop");
        assertEquals("<gold>Shop", apply(warp, name).shownName());
        assertEquals("warps.edit.name", message(name, warp, apply(warp, name)));
        Change reset = new WarpCommandParser.DisplayName("");
        assertEquals("shop", apply(apply(warp, name), reset).shownName());
        assertEquals("warps.edit.name-reset", message(reset, warp, warp));

        Change description = new WarpCommandParser.Description("Buy and sell");
        assertEquals("Buy and sell", apply(warp, description).description());
        assertEquals("warps.edit.description-none",
                message(new WarpCommandParser.Description(""), warp, warp));
    }

    @Test
    void anUnchangedWarpKeepsItsEditor() {
        UnaryOperator<Warp> same = WarpChanges.operator(new WarpCommandParser.Icon(Optional.empty()), general,
                "coins", EDITOR);

        Warp result = same.apply(warp);

        assertSame(warp, result);
        assertEquals(Optional.of(ADMIN), result.updatedBy());
    }

    @Test
    void aFullListTakesNoSixtyFifthPlace() {
        List<String> places = new ArrayList<>();
        for (int i = 0; i < WarpRules.MAX_PLACES; i++) {
            places.add("server-" + i);
        }
        Warp full = warp.withRules(new WarpRules(WarpRules.Mode.WHITELIST, places));
        Change add = new WarpCommandParser.RulesAdd("lobby");
        Change again = new WarpCommandParser.RulesAdd("server-7");

        assertSame(full, apply(full, add));
        assertTrue(WarpChanges.full(add, full, general));
        assertFalse(WarpChanges.full(again, full, general));
        assertFalse(WarpChanges.fits(full.rules().orElseThrow(), "lobby"));
        assertTrue(WarpChanges.fits(full.rules().orElseThrow(), "SERVER-7"));
        assertFalse(WarpChanges.full(add, warp, general));
        assertFalse(WarpChanges.full(new WarpCommandParser.RulesRemove("server-1"), full, general));
        Warp smaller = full.withRules(full.rules().orElseThrow().without("server-0"));
        assertEquals(WarpRules.MAX_PLACES, apply(smaller, add).rules().orElseThrow().places().size());
    }

    @Test
    void aPriceNeedsAKnownCurrency() {
        Set<String> known = Set.of("coins", "gems");

        assertEquals(Optional.empty(), WarpChanges.unknownCurrency(
                new WarpCommandParser.Cost(50L, Optional.of("gems")), "coins", known::contains));
        assertEquals(Optional.of("tokens"), WarpChanges.unknownCurrency(
                new WarpCommandParser.Cost(50L, Optional.of("tokens")), "coins", known::contains));
        assertEquals(Optional.of("shells"), WarpChanges.unknownCurrency(
                new WarpCommandParser.Cost(50L, Optional.empty()), "shells", known::contains));
        assertEquals(Optional.empty(), WarpChanges.unknownCurrency(
                new WarpCommandParser.Cost(0L, Optional.empty()), "shells", known::contains));
        assertEquals(Optional.of("tokens"), WarpChanges.unknownCurrency(
                new WarpCommandParser.Cost(0L, Optional.of("tokens")), "coins", known::contains));
        assertEquals(Optional.empty(), WarpChanges.unknownCurrency(new WarpCommandParser.CostDefault(), "shells",
                known::contains));
        assertEquals(Optional.empty(), WarpChanges.unknownCurrency(new WarpCommandParser.RulesClear(), "shells",
                known::contains));
    }

    private Warp apply(Warp target, Change change) {
        return WarpChanges.operator(change, general, "coins", EDITOR).apply(target);
    }

    private String message(Change change, Warp before, Warp after) {
        return WarpChanges.message(change, before, after, general);
    }

    private static WarpSettings settings(PlaceRules use) {
        WarpSettings defaults = WarpSettings.defaults("coins");
        return new WarpSettings(defaults.teleport(), use, false, defaults.categories(), defaults.defaultIcon(),
                defaults.menu(), Set.of(), List.of());
    }
}

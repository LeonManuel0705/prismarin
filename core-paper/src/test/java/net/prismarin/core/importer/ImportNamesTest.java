// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.importer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import net.prismarin.api.home.Home;
import net.prismarin.api.warp.Warp;
import org.junit.jupiter.api.Test;

class ImportNamesTest {

    @Test
    void validNamesStayAsTheyAre() {
        for (String name : List.of("home", "base_2", "farm-3", "1", "a".repeat(24))) {
            assertEquals(name, ImportNames.home(name));
            assertFalse(ImportNames.adjusted(name, ImportNames.home(name)), name);
        }
        assertEquals("shop", ImportNames.warp("Shop"));
        assertFalse(ImportNames.adjusted("Shop", "shop"));
    }

    @Test
    void otherNamesAreAdjustedTheSameWayEveryTime() {
        assertEquals("x", ImportNames.home("_x"));
        assertEquals("home", ImportNames.home("___"));
        assertEquals("a".repeat(24), ImportNames.home("a".repeat(40)));
        assertEquals("pvp_arena", ImportNames.warp("PvP Arena"));
        assertEquals("cafe_strasse", ImportNames.warp("Caf\u00e9 Stra\u00dfe"));
        assertEquals("my_shop_1", ImportNames.warp("my.shop:1"));
        assertEquals("warp", ImportNames.warp("\u4e2d"));
        assertTrue(ImportNames.adjusted("_x", "x"));
    }

    @Test
    void everyAdjustedNameIsValid() {
        for (String name : List.of("_x", "-", "", " ", "\u4e2d\u6587", "A b", "edit", "Edit", "\u00df", "x".repeat(99),
                "--", "\u0130", "a\tb", "%player%", "<red>")) {
            assertTrue(Home.validName(ImportNames.home(name)), name);
            assertTrue(Warp.validName(ImportNames.warp(name)), name);
            assertFalse(Warp.reserved(ImportNames.warp(name)), name);
        }
    }

    @Test
    void theReservedWarpNameGetsAnEnding() {
        assertEquals("edit_warp", ImportNames.warp("edit"));
        assertEquals("edit_warp", ImportNames.warp("EDIT"));
        assertEquals("edit", ImportNames.home("edit"));
    }

    @Test
    void theFirstFreeNumberIsTaken() {
        assertEquals("home", ImportNames.free("home", Set.of("base")::contains));
        assertEquals("home-2", ImportNames.free("home", Set.of("home")::contains));
        assertEquals("home-4", ImportNames.free("home", Set.of("home", "home-2", "home-3")::contains));
        String longest = "a".repeat(24);
        assertEquals("a".repeat(22) + "-2", ImportNames.free(longest, Set.of(longest)::contains));
    }

    @Test
    void theNameFamilyIsTheNameAndItsNumbers() {
        assertTrue(ImportNames.related("home", "home"));
        assertTrue(ImportNames.related("home", "home-2"));
        assertTrue(ImportNames.related("home", "home-37"));
        assertTrue(ImportNames.related("a".repeat(24), "a".repeat(22) + "-2"));
        assertFalse(ImportNames.related("home", "home-1"));
        assertFalse(ImportNames.related("home", "home-02"));
        assertFalse(ImportNames.related("home", "homes"));
        assertFalse(ImportNames.related("home", "base-2"));
        assertFalse(ImportNames.related("home", "home-999999999999"));
    }

    @Test
    void theOldWarpNameStaysVisibleAsPlainText() {
        assertEquals("", ImportNames.displayName("shop", "shop"));
        assertEquals("Shop", ImportNames.displayName("Shop", "shop"));
        assertEquals("PvP Arena", ImportNames.displayName("PvP Arena", "pvp_arena"));
        assertEquals("\\<red>Shop", ImportNames.displayName("<red>Shop", "red_shop"));
        assertEquals("", ImportNames.displayName("%player_name%", "player_name_"));
        assertEquals("", ImportNames.displayName("a".repeat(300), "a".repeat(24)));
    }
}

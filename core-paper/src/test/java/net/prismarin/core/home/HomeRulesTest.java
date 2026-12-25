// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.home;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import net.prismarin.api.home.Home;
import net.prismarin.api.teleport.NetworkLocation;
import org.junit.jupiter.api.Test;

class HomeRulesTest {

    private static final Function<String, Optional<String>> GROUPS = server -> Optional.ofNullable(Map.of(
            "survival-1", "survival", "survival-2", "survival", "lobby", "lobby").get(server.toLowerCase()));

    @Test
    void theHighestLimitPermissionWins() {
        assertEquals(3, HomeLimits.limit(List.of("prismarin.homes.use"), 3));
        assertEquals(10, HomeLimits.limit(List.of("prismarin.homes.limit.5", "prismarin.homes.limit.10"), 3));
        assertEquals(1, HomeLimits.limit(List.of("prismarin.homes.limit.1"), 3));
        assertEquals(0, HomeLimits.limit(List.of("prismarin.homes.limit.0"), 3));
        assertEquals(HomeLimits.UNLIMITED, HomeLimits.limit(List.of("prismarin.homes.limit.5",
                "prismarin.homes.limit.unlimited"), 3));
        assertEquals(3, HomeLimits.limit(List.of("prismarin.homes.limit.lots", "prismarin.homes.limit.-2"), 3));
        assertEquals(0, HomeLimits.limit(List.of(), -1));
    }

    @Test
    void theLimitIsReachedAtTheLimit() {
        assertFalse(HomeLimits.reached(2, 3));
        assertTrue(HomeLimits.reached(3, 3));
        assertTrue(HomeLimits.reached(0, 0));
        assertFalse(HomeLimits.reached(1_000_000, HomeLimits.UNLIMITED));
    }

    @Test
    void theScopeDecidesWhichHomesCount() {
        Home here = home("survival-1");
        Home sameGroup = home("survival-2");
        Home lobby = home("lobby");
        Home gone = home("old-server");

        Predicate<Home> network = HomeScope.NETWORK.partition("survival-1", "survival", GROUPS);
        Predicate<Home> group = HomeScope.GROUP.partition("survival-1", "survival", GROUPS);
        Predicate<Home> server = HomeScope.SERVER.partition("survival-1", "survival", GROUPS);

        assertTrue(network.test(here) && network.test(sameGroup) && network.test(lobby) && network.test(gone));
        assertTrue(group.test(here) && group.test(sameGroup));
        assertFalse(group.test(lobby) || group.test(gone));
        assertTrue(server.test(here));
        assertFalse(server.test(sameGroup) || server.test(lobby));
        assertTrue(HomeScope.SERVER.includes("Survival-1", "survival-1", "survival", GROUPS));
    }

    @Test
    void scopesAreReadWithoutCase() {
        assertEquals(Optional.of(HomeScope.GROUP), HomeScope.byId(" Group "));
        assertEquals(Optional.empty(), HomeScope.byId("world"));
        assertEquals(Optional.empty(), HomeScope.byId(null));
        assertEquals("network", HomeScope.NETWORK.id());
    }

    @Test
    void theMenuShowsTwentyEightHomesPerPageByDefault() {
        List<Integer> slots = HomeLayout.slots();
        HomeMenuLayout.ListMenu list = HomeMenuLayout.DEFAULT.list();
        assertEquals(HomeLayout.PER_PAGE, slots.size());
        assertEquals(slots, list.homeSlots());
        assertEquals(28, list.perPage());
        assertEquals(10, slots.getFirst());
        assertEquals(43, slots.getLast());
        assertFalse(slots.contains(list.previous().slot()) || slots.contains(list.next().slot())
                || slots.contains(list.close().slot()));
        assertTrue(slots.contains(list.empty().slot()));
        assertEquals(1, HomeLayout.pages(0, 28));
        assertEquals(1, HomeLayout.pages(28, 28));
        assertEquals(2, HomeLayout.pages(29, 28));
        assertEquals(3, HomeLayout.pages(29, 14));
        assertEquals(1, HomeLayout.page(5, 29, 28));
        assertEquals(0, HomeLayout.page(-1, 29, 28));
        List<Integer> homes = IntStream.range(0, 30).boxed().toList();
        assertEquals(28, HomeLayout.onPage(homes, 0, 28).size());
        assertEquals(List.of(28, 29), HomeLayout.onPage(homes, 1, 28));
        assertEquals(List.of(28, 29), HomeLayout.onPage(homes, 9, 28));
        assertEquals(List.of(14, 15, 16), HomeLayout.onPage(homes.subList(0, 17), 1, 14));
        assertEquals(List.of(), HomeLayout.onPage(List.of(), 0, 28));
        assertEquals(3, HomeLayout.pickerRows(0));
        assertEquals(5, HomeLayout.pickerRows(21));
        assertEquals(6, HomeLayout.pickerRows(40));
    }

    @Test
    void theSethomeHintOnlyShowsWhereTheRulesAllowSettingAHome() {
        assertEquals("homes.none", HomeLayout.noneKey(true, true));
        assertEquals("homes.none-short", HomeLayout.noneKey(true, false));
        assertEquals("homes.none-short", HomeLayout.noneKey(false, true));
        assertEquals("homes.menu.empty.lore", HomeLayout.emptyLoreKey(true, true, true));
        assertEquals("homes.menu.empty.lore-short", HomeLayout.emptyLoreKey(true, true, false));
        assertEquals("homes.menu.empty.lore-short", HomeLayout.emptyLoreKey(true, false, true));
        assertEquals("homes.menu.empty.lore-other", HomeLayout.emptyLoreKey(false, true, true));
    }

    @Test
    void slotListsTakeSingleSlotsAndRanges() {
        List<String> problems = new ArrayList<>();

        assertEquals(List.of(0, 1, 2, 7, 9), HomeMenuLayout.parseSlots(List.of("0-2", " 7 ", "1", "9-9"), 2,
                "menu.list.home-slots", problems));
        assertEquals(List.of(), problems);
        assertEquals(List.of(4), HomeMenuLayout.parseSlots(List.of("4", "five", "3-1", "8-12", "-1"), 1,
                "menu.list.home-slots", problems));
        assertEquals(4, problems.size(), problems.toString());
    }

    private static Home home(String server) {
        return new Home("base", new NetworkLocation(server, "world", 0, 64, 0, 0f, 0f), "");
    }
}

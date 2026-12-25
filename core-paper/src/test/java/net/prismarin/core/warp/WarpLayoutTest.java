// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.warp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.api.warp.Warp;
import net.prismarin.core.travel.MenuYaml;
import org.junit.jupiter.api.Test;

class WarpLayoutTest {

    private static final NetworkLocation PLACE = new NetworkLocation("lobby", "world", 0, 64, 0, 0f, 0f);
    private static final List<String> CATEGORIES = List.of("general", "farms", "shops");

    private final Warp spawn = warp("spawn", "");
    private final Warp wheat = warp("wheat", "farms");
    private final Warp iron = warp("iron", "farms");
    private final Warp old = warp("old", "removed");
    private final List<Warp> warps = List.of(iron, old, spawn, wheat);

    @Test
    void theAdminListAsksForThePermissionEveryTimeAndFallsBackToThePlayerList() {
        int[] asked = {0};

        assertTrue(WarpLayout.adminList(true, () -> ++asked[0] > 0));
        assertFalse(WarpLayout.adminList(true, () -> ++asked[0] < 0));
        assertEquals(2, asked[0]);
        assertFalse(WarpLayout.adminList(false, () -> ++asked[0] > 0));
        assertEquals(2, asked[0]);
    }

    @Test
    void theMenuShowsTwentyEightWarpsPerPageByDefault() {
        List<Integer> slots = WarpLayout.slots();
        WarpMenuLayout.ListMenu list = WarpMenuLayout.DEFAULT.list();

        assertEquals(WarpLayout.PER_PAGE, slots.size());
        assertEquals(slots, list.warpSlots());
        assertEquals(10, slots.getFirst());
        assertEquals(43, slots.getLast());
        assertFalse(slots.contains(list.previous().slot()) || slots.contains(list.next().slot())
                || slots.contains(list.close().slot()));
        assertTrue(list.tabSlots().stream().noneMatch(slots::contains));
        assertTrue(list.tabSlots().stream().allMatch(slot -> slot < 9));
    }

    @Test
    void playersOnlySeeTabsOfCategoriesWithTheirWarps() {
        assertEquals(List.of(WarpLayout.ALL, "farms"), WarpLayout.tabs(CATEGORIES, warps, false, 7));
        assertEquals(List.of(), WarpLayout.tabs(CATEGORIES, List.of(spawn, old), false, 7));
        assertEquals(List.of(), WarpLayout.tabs(List.of(), warps, true, 7));
    }

    @Test
    void staffSeeEveryCategoryTab() {
        assertEquals(List.of(WarpLayout.ALL, "general", "farms", "shops"),
                WarpLayout.tabs(CATEGORIES, List.of(), true, 7));
        assertEquals(List.of(WarpLayout.ALL, "general", "farms"), WarpLayout.tabs(CATEGORIES, warps, true, 3));
        assertEquals(List.of(), WarpLayout.tabs(CATEGORIES, warps, true, 1));
        assertEquals(List.of(), WarpLayout.tabs(CATEGORIES, warps, true, 0));
    }

    @Test
    void aTabShowsItsWarpsAndAllShowsEveryWarp() {
        List<String> tabs = WarpLayout.tabs(CATEGORIES, warps, false, 7);

        assertEquals("farms", WarpLayout.tab("farms", tabs));
        assertEquals(WarpLayout.ALL, WarpLayout.tab("shops", tabs));
        assertEquals(WarpLayout.ALL, WarpLayout.tab("removed", tabs));
        assertEquals(List.of(iron, wheat), WarpLayout.inTab(warps, "farms"));
        assertEquals(warps, WarpLayout.inTab(warps, WarpLayout.ALL));
        assertEquals(warps, WarpLayout.inTab(warps, null));
        assertEquals(List.of(), WarpLayout.inTab(warps, "shops"));
    }

    @Test
    void pagesHoldTheWarpsInOrder() {
        List<Integer> numbers = IntStream.range(0, 30).boxed().toList();

        assertEquals(1, WarpLayout.pages(0, 28));
        assertEquals(1, WarpLayout.pages(28, 28));
        assertEquals(2, WarpLayout.pages(29, 28));
        assertEquals(3, WarpLayout.pages(30, 14));
        assertEquals(30, WarpLayout.pages(30, 0));
        assertEquals(0, WarpLayout.page(-1, 30, 28));
        assertEquals(1, WarpLayout.page(5, 30, 28));
        assertEquals(numbers.subList(0, 28), WarpLayout.onPage(numbers, 0, 28));
        assertEquals(List.of(28, 29), WarpLayout.onPage(numbers, 1, 28));
        assertEquals(List.of(28, 29), WarpLayout.onPage(numbers, 9, 28));
        assertEquals(List.of(), WarpLayout.onPage(List.of(), 0, 28));
    }

    @Test
    void theCategoryButtonCyclesBothWays() {
        List<String> options = List.of("", "general", "farms", "shops");

        assertEquals("general", WarpLayout.cycle(options, "", 1));
        assertEquals("", WarpLayout.cycle(options, "shops", 1));
        assertEquals("shops", WarpLayout.cycle(options, "", -1));
        assertEquals("", WarpLayout.cycle(options, "removed", 1));
        assertEquals("shops", WarpLayout.cycle(options, "removed", -1));
        assertEquals("removed", WarpLayout.cycle(List.of(), "removed", 1));
    }

    @Test
    void accessFollowsPermissionAndPlace() {
        assertEquals(WarpAccess.OPEN, WarpAccess.of(true, false, true));
        assertEquals(WarpAccess.BLOCKED, WarpAccess.of(true, false, false));
        assertEquals(WarpAccess.LOCKED, WarpAccess.of(false, true, true));
        assertEquals(WarpAccess.HIDDEN, WarpAccess.of(false, false, true));
        assertEquals(WarpAccess.HIDDEN, WarpAccess.of(false, false, false));
        assertTrue(WarpAccess.OPEN.usable() && WarpAccess.OPEN.listed());
        assertTrue(WarpAccess.BLOCKED.listed() && WarpAccess.LOCKED.listed());
        assertFalse(WarpAccess.BLOCKED.usable() || WarpAccess.LOCKED.usable() || WarpAccess.HIDDEN.usable());
        assertFalse(WarpAccess.HIDDEN.listed());
    }

    @Test
    void aDeleteQuestionHoldsForSixtySeconds() {
        MovingClock clock = new MovingClock();
        DeleteConfirmations confirmations = new DeleteConfirmations(clock);
        UUID admin = UUID.randomUUID();
        UUID other = UUID.randomUUID();

        assertFalse(confirmations.confirm(admin, "shop"));
        confirmations.ask(admin, "shop");
        assertFalse(confirmations.confirm(other, "shop"));
        assertFalse(confirmations.confirm(admin, "farm"));
        clock.move(Duration.ofSeconds(59));
        assertTrue(confirmations.confirm(admin, "shop"));
        assertFalse(confirmations.confirm(admin, "shop"));

        confirmations.ask(admin, "shop");
        clock.move(DeleteConfirmations.VALID.plusSeconds(1));
        assertFalse(confirmations.confirm(admin, "shop"));

        confirmations.ask(admin, "shop");
        confirmations.forget(admin);
        assertFalse(confirmations.confirm(admin, "shop"));
        confirmations.ask(other, "farm");
        confirmations.clear();
        assertFalse(confirmations.confirm(other, "farm"));
    }

    @Test
    void moveAndDeleteOnlyShowWhileTheirCommandsAreOn() {
        assertTrue(WarpLayout.shown("move", command -> true));
        assertTrue(WarpLayout.shown("delete", command -> true));
        assertFalse(WarpLayout.shown("move", command -> !command.equals("setwarp")));
        assertTrue(WarpLayout.shown("delete", command -> !command.equals("setwarp")));
        assertFalse(WarpLayout.shown("delete", command -> !command.equals("delwarp")));
        assertTrue(WarpLayout.shown("move", command -> !command.equals("delwarp")));
        assertTrue(WarpLayout.shown("rename", command -> false));
        assertTrue(WarpLayout.shown("cost", command -> false));
    }

    @Test
    void theEditMenuHasARenameButtonOfItsOwn() {
        WarpMenuLayout.EditMenu edit = WarpMenuLayout.DEFAULT.edit();

        assertEquals(new MenuYaml.Button(22, "ANVIL"), edit.rename());
        List<Integer> slots = List.of(edit.preview(), edit.icon().slot(), edit.category().slot(), edit.name().slot(),
                edit.description().slot(), edit.permission().slot(), edit.cost().slot(), edit.rules().slot(),
                edit.rename().slot(), edit.move().slot(), edit.delete().slot(), edit.back().slot(),
                edit.close().slot());
        assertEquals(slots.size(), Set.copyOf(slots).size(), slots.toString());
        assertTrue(slots.stream().allMatch(slot -> slot < edit.rows() * 9), slots.toString());
    }

    private static Warp warp(String name, String category) {
        return Warp.of(name, PLACE, null).withCategory(category);
    }

    private static final class MovingClock extends Clock {

        private Instant now = Instant.parse("2026-12-20T12:00:00Z");

        void move(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}

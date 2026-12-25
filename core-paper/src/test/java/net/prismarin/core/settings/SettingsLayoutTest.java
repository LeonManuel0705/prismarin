// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

class SettingsLayoutTest {

    private static SettingsLayout.GroupSize group(String key, int count) {
        return new SettingsLayout.GroupSize(key, count);
    }

    @Test
    void everyGroupStartsItsOwnRowWithAHeader() {
        List<SettingsLayout.Page> pages = SettingsLayout.pages(List.of(group("social", 6), group("chat", 2),
                group("game", 0), group("bedwars", 1)));

        assertEquals(1, pages.size());
        assertEquals(List.of(new SettingsLayout.Row("social", 0, 6, true), new SettingsLayout.Row("chat", 0, 2, true),
                new SettingsLayout.Row("bedwars", 0, 1, true)), pages.getFirst().rows());
        assertEquals(5, pages.getFirst().menuRows());
    }

    @Test
    void largeGroupsSpreadEvenlyOverSeveralRows() {
        assertEquals(List.of(7), SettingsLayout.rowSizes(7));
        assertEquals(List.of(4, 4), SettingsLayout.rowSizes(8));
        assertEquals(List.of(5, 5, 5), SettingsLayout.rowSizes(15));
        assertEquals(List.of(), SettingsLayout.rowSizes(0));
        List<SettingsLayout.Page> pages = SettingsLayout.pages(List.of(group("game", 9)));
        assertEquals(List.of(new SettingsLayout.Row("game", 0, 5, true), new SettingsLayout.Row("game", 5, 9, false)),
                pages.getFirst().rows());
    }

    @Test
    void aGroupThatDoesNotFitMovesToTheNextPage() {
        List<SettingsLayout.Page> pages = SettingsLayout.pages(List.of(group("social", 6), group("chat", 7),
                group("game", 7), group("bedwars", 14)));

        assertEquals(2, pages.size());
        assertEquals(List.of("social", "chat", "game"),
                pages.get(0).rows().stream().map(SettingsLayout.Row::group).toList());
        assertEquals(List.of(new SettingsLayout.Row("bedwars", 0, 7, true),
                new SettingsLayout.Row("bedwars", 7, 14, false)), pages.get(1).rows());
        assertEquals(5, pages.get(0).menuRows());
        assertEquals(4, pages.get(1).menuRows());
    }

    @Test
    void aGroupLongerThanAPageContinuesWithItsHeaderAgain() {
        List<SettingsLayout.Page> pages = SettingsLayout.pages(List.of(group("game", 35)));

        assertEquals(2, pages.size());
        assertEquals(4, pages.get(0).rows().size());
        assertEquals(6, pages.get(0).menuRows());
        assertEquals(List.of(new SettingsLayout.Row("game", 28, 35, true)), pages.get(1).rows());
    }

    @Test
    void anEmptyMenuStillHasOnePage() {
        List<SettingsLayout.Page> pages = SettingsLayout.pages(List.of(group("social", 0)));

        assertEquals(1, pages.size());
        assertEquals(List.of(), pages.getFirst().rows());
        assertEquals(3, pages.getFirst().menuRows());
    }

    @Test
    void entriesAreCenteredBetweenTheHeaderAndTheBorder() {
        assertEquals(List.of(13), SettingsLayout.slots(1, 1));
        assertEquals(List.of(21, 23), SettingsLayout.slots(2, 2));
        assertEquals(List.of(10, 12, 14, 16), SettingsLayout.slots(1, 4));
        assertEquals(List.of(11, 12, 13, 14, 15), SettingsLayout.slots(1, 5));
        assertEquals(List.of(10, 11, 12, 14, 15, 16), SettingsLayout.slots(1, 6));
        assertEquals(List.of(10, 11, 12, 13, 14, 15, 16), SettingsLayout.slots(1, 7));
        assertThrows(IllegalArgumentException.class, () -> SettingsLayout.slots(1, 8));
        assertEquals(9, SettingsLayout.headerSlot(1));
    }

    @Test
    void theButtonsSitInTheLastRow() {
        assertEquals(18, SettingsLayout.backSlot(3));
        assertEquals(26, SettingsLayout.closeSlot(3));
        assertEquals(48, SettingsLayout.previousSlot(6));
        assertEquals(50, SettingsLayout.nextSlot(6));
    }
}

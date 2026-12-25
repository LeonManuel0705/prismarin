// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

class MenuLayoutTest {

    @Test
    void centersSingleEntry() {
        assertEquals(List.of(13), MenuLayout.centeredRowSlots(1, 1));
    }

    @Test
    void spreadsSmallCountsWithGaps() {
        assertEquals(List.of(12, 14), MenuLayout.centeredRowSlots(1, 2));
        assertEquals(List.of(11, 13, 15), MenuLayout.centeredRowSlots(1, 3));
        assertEquals(List.of(10, 12, 14, 16), MenuLayout.centeredRowSlots(1, 4));
        assertEquals(List.of(9, 11, 13, 15, 17), MenuLayout.centeredRowSlots(1, 5));
    }

    @Test
    void packsLargeCountsSymmetrically() {
        assertEquals(List.of(10, 11, 12, 14, 15, 16), MenuLayout.centeredRowSlots(1, 6));
        assertEquals(List.of(10, 11, 12, 13, 14, 15, 16), MenuLayout.centeredRowSlots(1, 7));
        assertEquals(List.of(9, 10, 11, 12, 14, 15, 16, 17), MenuLayout.centeredRowSlots(1, 8));
        assertEquals(List.of(9, 10, 11, 12, 13, 14, 15, 16, 17), MenuLayout.centeredRowSlots(1, 9));
    }

    @Test
    void offsetsSlotsByRow() {
        assertEquals(List.of(2, 4, 6), MenuLayout.centeredRowSlots(0, 3));
        assertEquals(List.of(20, 22, 24), MenuLayout.centeredRowSlots(2, 3));
    }

    @Test
    void rejectsInvalidArguments() {
        assertThrows(IllegalArgumentException.class, () -> MenuLayout.centeredRowSlots(1, 0));
        assertThrows(IllegalArgumentException.class, () -> MenuLayout.centeredRowSlots(1, 10));
        assertThrows(IllegalArgumentException.class, () -> MenuLayout.centeredRowSlots(-1, 3));
        assertThrows(IllegalArgumentException.class, () -> MenuLayout.centeredRowSlots(6, 3));
    }

    @Test
    void spreadsManyEntriesOverBalancedRows() {
        assertEquals(List.of(13), MenuLayout.centeredSlots(1, 1, 5));
        assertEquals(List.of(11, 13, 15, 20, 22, 24), MenuLayout.centeredSlots(1, 6, 5));
        assertEquals(List.of(10, 12, 14, 16, 20, 22, 24), MenuLayout.centeredSlots(1, 7, 5));
        assertEquals(List.of(), MenuLayout.centeredSlots(1, 0, 5));
        assertEquals(2, MenuLayout.rowsFor(8, 7));
        assertEquals(1, MenuLayout.rowsFor(0, 7));
        assertThrows(IllegalArgumentException.class, () -> MenuLayout.centeredSlots(4, 12, 5));
    }
}

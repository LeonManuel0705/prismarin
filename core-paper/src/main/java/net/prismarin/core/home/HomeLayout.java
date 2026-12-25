// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.home;

import java.util.ArrayList;
import java.util.List;

public final class HomeLayout {

    public static final int PER_PAGE = 28;

    private static final int COLUMNS = 9;
    private static final int ITEM_COLUMNS = 7;

    private HomeLayout() {
        throw new AssertionError();
    }

    public static List<Integer> slots() {
        List<Integer> slots = new ArrayList<>();
        for (int row = 1; row <= PER_PAGE / ITEM_COLUMNS; row++) {
            for (int column = 1; column <= ITEM_COLUMNS; column++) {
                slots.add(row * COLUMNS + column);
            }
        }
        return List.copyOf(slots);
    }

    public static int pages(int homes, int perPage) {
        int size = Math.max(1, perPage);
        return homes <= 0 ? 1 : (homes + size - 1) / size;
    }

    public static int page(int requested, int homes, int perPage) {
        return Math.clamp(requested, 0, pages(homes, perPage) - 1);
    }

    public static <T> List<T> onPage(List<T> homes, int page, int perPage) {
        int size = Math.max(1, perPage);
        int start = page(page, homes.size(), size) * size;
        return homes.subList(Math.min(start, homes.size()), Math.min(start + size, homes.size()));
    }

    public static String noneKey(boolean sethomeOn, boolean maySetHere) {
        return sethomeOn && maySetHere ? "homes.none" : "homes.none-short";
    }

    public static String emptyLoreKey(boolean own, boolean sethomeOn, boolean maySetHere) {
        if (!own) {
            return "homes.menu.empty.lore-other";
        }
        return sethomeOn && maySetHere ? "homes.menu.empty.lore" : "homes.menu.empty.lore-short";
    }

    public static int pickerRows(int icons) {
        int itemRows = Math.clamp((icons + ITEM_COLUMNS - 1) / ITEM_COLUMNS, 1, PER_PAGE / ITEM_COLUMNS);
        return itemRows + 2;
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.warp;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import net.prismarin.api.warp.Warp;

public final class WarpLayout {

    public static final String ALL = "";
    public static final int PER_PAGE = 28;

    private static final int COLUMNS = 9;
    private static final int ITEM_COLUMNS = 7;

    private WarpLayout() {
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

    public static List<String> tabs(List<String> categories, List<Warp> listed, boolean everyCategory, int room) {
        List<String> tabs = new ArrayList<>();
        for (String category : categories) {
            if (everyCategory || listed.stream().anyMatch(warp -> warp.category().equals(category))) {
                tabs.add(category);
            }
        }
        if (tabs.isEmpty() || room < 2) {
            return List.of();
        }
        tabs.addFirst(ALL);
        return List.copyOf(tabs.subList(0, Math.min(tabs.size(), room)));
    }

    public static boolean adminList(boolean wanted, BooleanSupplier manages) {
        return wanted && manages.getAsBoolean();
    }

    public static String tab(String requested, List<String> tabs) {
        return tabs.contains(requested) ? requested : ALL;
    }

    public static List<Warp> inTab(List<Warp> warps, String tab) {
        if (tab == null || tab.equals(ALL)) {
            return warps;
        }
        return warps.stream().filter(warp -> warp.category().equals(tab)).toList();
    }

    public static int pages(int warps, int perPage) {
        int size = Math.max(1, perPage);
        return warps <= 0 ? 1 : (warps + size - 1) / size;
    }

    public static int page(int requested, int warps, int perPage) {
        return Math.clamp(requested, 0, pages(warps, perPage) - 1);
    }

    public static <T> List<T> onPage(List<T> warps, int page, int perPage) {
        int size = Math.max(1, perPage);
        int start = page(page, warps.size(), size) * size;
        return warps.subList(Math.min(start, warps.size()), Math.min(start + size, warps.size()));
    }

    public static boolean shown(String editButton, Predicate<String> command) {
        return switch (editButton) {
            case "move" -> command.test("setwarp");
            case "delete" -> command.test("delwarp");
            default -> true;
        };
    }

    public static <T> T cycle(List<T> values, T current, int step) {
        if (values.isEmpty()) {
            return current;
        }
        int index = values.indexOf(current);
        int next = index < 0 ? (step >= 0 ? 0 : values.size() - 1)
                : Math.floorMod(index + step, values.size());
        return values.get(next);
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.settings;

import java.util.ArrayList;
import java.util.List;

public final class SettingsLayout {

    public static final int COLUMNS = 9;
    public static final int PER_ROW = 7;
    public static final int MAX_ROWS = 4;
    public static final int MIN_MENU_ROWS = 3;

    public record GroupSize(String group, int count) {
    }

    public record Row(String group, int from, int to, boolean header) {

        public int count() {
            return to - from;
        }
    }

    public record Page(List<Row> rows) {

        public Page {
            rows = List.copyOf(rows);
        }

        public int menuRows() {
            return Math.max(MIN_MENU_ROWS, rows.size() + 2);
        }
    }

    private SettingsLayout() {
        throw new AssertionError();
    }

    public static List<Page> pages(List<GroupSize> groups) {
        List<Page> pages = new ArrayList<>();
        List<Row> current = new ArrayList<>();
        for (GroupSize group : groups) {
            if (group.count() <= 0) {
                continue;
            }
            List<Integer> sizes = rowSizes(group.count());
            if (!current.isEmpty() && current.size() + sizes.size() > MAX_ROWS && sizes.size() <= MAX_ROWS) {
                pages.add(new Page(current));
                current = new ArrayList<>();
            }
            int from = 0;
            for (int i = 0; i < sizes.size(); i++) {
                if (current.size() == MAX_ROWS) {
                    pages.add(new Page(current));
                    current = new ArrayList<>();
                }
                boolean header = i == 0 || current.isEmpty();
                current.add(new Row(group.group(), from, from + sizes.get(i), header));
                from += sizes.get(i);
            }
        }
        if (!current.isEmpty() || pages.isEmpty()) {
            pages.add(new Page(current));
        }
        return List.copyOf(pages);
    }

    public static List<Integer> rowSizes(int count) {
        if (count <= 0) {
            return List.of();
        }
        int rows = (count + PER_ROW - 1) / PER_ROW;
        int base = count / rows;
        int extra = count % rows;
        List<Integer> sizes = new ArrayList<>(rows);
        for (int row = 0; row < rows; row++) {
            sizes.add(base + (row < extra ? 1 : 0));
        }
        return List.copyOf(sizes);
    }

    public static List<Integer> slots(int menuRow, int count) {
        if (count < 1 || count > PER_ROW) {
            throw new IllegalArgumentException("count must be between 1 and " + PER_ROW);
        }
        int base = menuRow * COLUMNS;
        List<Integer> slots = new ArrayList<>(count);
        if (count * 2 - 1 <= PER_ROW) {
            int start = 4 - (count - 1);
            for (int i = 0; i < count; i++) {
                slots.add(base + start + i * 2);
            }
        } else if (count % 2 == 0) {
            int half = count / 2;
            for (int i = 0; i < half; i++) {
                slots.add(base + 4 - half + i);
            }
            for (int i = 0; i < half; i++) {
                slots.add(base + 5 + i);
            }
        } else {
            int start = 1 + (PER_ROW - count) / 2;
            for (int i = 0; i < count; i++) {
                slots.add(base + start + i);
            }
        }
        return List.copyOf(slots);
    }

    public static int headerSlot(int menuRow) {
        return menuRow * COLUMNS;
    }

    public static int infoSlot() {
        return 4;
    }

    public static int backSlot(int menuRows) {
        return (menuRows - 1) * COLUMNS;
    }

    public static int closeSlot(int menuRows) {
        return menuRows * COLUMNS - 1;
    }

    public static int previousSlot(int menuRows) {
        return (menuRows - 1) * COLUMNS + 3;
    }

    public static int nextSlot(int menuRows) {
        return (menuRows - 1) * COLUMNS + 5;
    }

    public static int emptySlot() {
        return 13;
    }
}

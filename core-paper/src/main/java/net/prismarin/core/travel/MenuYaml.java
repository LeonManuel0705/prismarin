// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.travel;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;

public final class MenuYaml {

    public static final String NO_FILLER = "none";
    public static final int MAX_ROWS = 6;
    public static final int COLUMNS = 9;

    private static final Pattern MATERIAL = Pattern.compile("[A-Z0-9_]{1,64}");
    private static final Pattern RANGE = Pattern.compile("\\s*(\\d{1,2})\\s*-\\s*(\\d{1,2})\\s*");

    public record Button(int slot, String material) {

        public Button {
            Objects.requireNonNull(material, "material");
        }

        public Button withMaterialOf(Button chosen) {
            return new Button(slot, chosen.material());
        }
    }

    private MenuYaml() {
        throw new AssertionError();
    }

    public static List<Integer> slots(List<String> entries, int rows, String path, List<String> problems) {
        Set<Integer> slots = new LinkedHashSet<>();
        int size = rows * COLUMNS;
        for (String entry : entries) {
            Matcher range = RANGE.matcher(entry);
            int from;
            int to;
            if (range.matches()) {
                from = Integer.parseInt(range.group(1));
                to = Integer.parseInt(range.group(2));
            } else {
                try {
                    from = Integer.parseInt(entry.strip());
                    to = from;
                } catch (NumberFormatException e) {
                    problems.add(path + " entry '" + entry + "' is no slot or range such as 10-16");
                    continue;
                }
            }
            if (from > to || from < 0 || to >= size) {
                problems.add(path + " entry '" + entry + "' is outside the " + rows + " rows (0 to " + (size - 1)
                        + ")");
                continue;
            }
            for (int slot = from; slot <= to; slot++) {
                slots.add(slot);
            }
        }
        return List.copyOf(slots);
    }

    public static int rows(ConfigurationNode node, String path, int fallback, List<String> wrong) {
        Object raw = node.raw();
        if (raw == null) {
            return fallback;
        }
        Integer rows = whole(raw);
        if (rows == null || rows < 1 || rows > MAX_ROWS) {
            wrong.add(path + ".rows '" + raw + "' is no number from 1 to " + MAX_ROWS);
            return fallback;
        }
        return rows;
    }

    public static int slot(ConfigurationNode node, String path, int fallback, int rows, List<String> wrong) {
        Object raw = node.raw();
        if (raw == null) {
            return fallback;
        }
        Integer slot = whole(raw);
        if (slot == null || slot < 0 || slot >= rows * COLUMNS) {
            wrong.add(path + " '" + raw + "' is no slot from 0 to " + (rows * COLUMNS - 1));
            return fallback;
        }
        return slot;
    }

    public static Button button(ConfigurationNode node, String path, Button fallback, int rows, List<String> wrong,
                                List<String> problems) {
        int slot = slot(node.node("slot"), path + ".slot", fallback.slot(), rows, wrong);
        String material = material(TravelYaml.text(node.node("material"), fallback.material()),
                path + ".material", fallback.material(), problems);
        return new Button(slot, material);
    }

    public static String filler(ConfigurationNode node, String path, String fallback, List<String> problems) {
        Object raw = node.raw();
        if (raw == null) {
            return fallback;
        }
        String text = raw.toString().strip();
        if (Boolean.FALSE.equals(raw) || text.isEmpty() || text.equalsIgnoreCase(NO_FILLER)
                || text.equalsIgnoreCase("false")) {
            return "";
        }
        return material(text, path, fallback, problems);
    }

    public static String material(String raw, String path, String fallback, List<String> problems) {
        String material = raw == null ? "" : raw.strip().toUpperCase(Locale.ROOT);
        if (material.startsWith("MINECRAFT:")) {
            material = material.substring("MINECRAFT:".length());
        }
        if (!MATERIAL.matcher(material).matches()) {
            problems.add(path + " '" + raw + "' is no material name, using " + fallback);
            return fallback;
        }
        return material;
    }

    public static void distinct(String path, List<Integer> slots, List<String> wrong) {
        Set<Integer> seen = new HashSet<>();
        for (int slot : slots) {
            if (!seen.add(slot)) {
                wrong.add(path + " uses slot " + slot + " twice");
            }
        }
    }

    public static boolean fail(String path, List<String> wrong, List<String> problems) {
        if (wrong.isEmpty()) {
            return false;
        }
        wrong.forEach(problem -> problems.add(problem + ", " + path + " uses its default layout"));
        return true;
    }

    public static boolean fillButton(ConfigurationNode node, Button button) throws SerializationException {
        boolean changed = TravelYaml.setIfAbsent(node.node("slot"), button.slot());
        changed |= TravelYaml.setIfAbsent(node.node("material"), button.material());
        return changed;
    }

    private static Integer whole(Object raw) {
        if (raw instanceof Number number) {
            double value = number.doubleValue();
            return value == Math.rint(value) && Math.abs(value) < 1000 ? (int) value : null;
        }
        try {
            return Integer.valueOf(raw.toString().strip());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}

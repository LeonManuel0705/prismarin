// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.home;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.prismarin.core.travel.TravelYaml;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;

public record HomeMenuLayout(String filler, ListMenu list, EditMenu edit, ConfirmMenu confirm) {

    public static final String NO_FILLER = "none";
    public static final int MAX_ROWS = 6;
    public static final int COLUMNS = 9;

    private static final Pattern MATERIAL = Pattern.compile("[A-Z0-9_]{1,64}");
    private static final Pattern RANGE = Pattern.compile("\\s*(\\d{1,2})\\s*-\\s*(\\d{1,2})\\s*");

    public record Button(int slot, String material) {

        public Button {
            Objects.requireNonNull(material, "material");
        }

        Button withMaterialOf(Button chosen) {
            return new Button(slot, chosen.material());
        }
    }

    public record ListMenu(int rows, List<Integer> homeSlots, Button empty, Button previous, Button next,
                           Button close) {

        public ListMenu {
            homeSlots = List.copyOf(homeSlots);
        }

        public int perPage() {
            return homeSlots.size();
        }
    }

    public record EditMenu(int rows, int preview, Button icon, Button rename, Button move, Button delete,
                           Button back, Button close) {
    }

    public record ConfirmMenu(int rows, int preview, Button confirm, Button cancel) {
    }

    public static final HomeMenuLayout DEFAULT = new HomeMenuLayout("BLACK_STAINED_GLASS_PANE",
            new ListMenu(6, HomeLayout.slots(), new Button(22, "LIGHT_GRAY_DYE"), new Button(45, "ARROW"),
                    new Button(53, "ARROW"), new Button(49, "BARRIER")),
            new EditMenu(3, 4, new Button(10, "PAINTING"), new Button(12, "NAME_TAG"), new Button(14, "ENDER_PEARL"),
                    new Button(16, "BARRIER"), new Button(18, "ARROW"), new Button(26, "BARRIER")),
            new ConfirmMenu(3, 13, new Button(11, "LIME_DYE"), new Button(15, "RED_DYE")));

    public HomeMenuLayout {
        Objects.requireNonNull(filler, "filler");
        Objects.requireNonNull(list, "list");
        Objects.requireNonNull(edit, "edit");
        Objects.requireNonNull(confirm, "confirm");
    }

    public boolean filled() {
        return !filler.isEmpty();
    }

    public List<String> materials() {
        List<String> names = new ArrayList<>();
        if (filled()) {
            names.add(filler);
        }
        Stream.of(list.empty(), list.previous(), list.next(), list.close(), edit.icon(), edit.rename(), edit.move(),
                edit.delete(), edit.back(), edit.close(), confirm.confirm(), confirm.cancel())
                .map(Button::material)
                .forEach(names::add);
        return names;
    }

    static HomeMenuLayout read(ConfigurationNode node, List<String> problems) {
        String filler = filler(node.node("filler"), problems);
        return new HomeMenuLayout(filler, list(node.node("list"), problems), edit(node.node("edit"), problems),
                confirm(node.node("confirm"), problems));
    }

    static boolean fillDefaults(ConfigurationNode node) throws SerializationException {
        HomeMenuLayout layout = DEFAULT;
        boolean changed = TravelYaml.setIfAbsent(node.node("filler"), layout.filler());
        ConfigurationNode list = node.node("list");
        changed |= TravelYaml.setIfAbsent(list.node("rows"), layout.list().rows());
        changed |= TravelYaml.setListIfAbsent(list.node("home-slots"), List.of("10-16", "19-25", "28-34", "37-43"));
        changed |= fillButton(list.node("empty"), layout.list().empty());
        changed |= fillButton(list.node("previous"), layout.list().previous());
        changed |= fillButton(list.node("next"), layout.list().next());
        changed |= fillButton(list.node("close"), layout.list().close());
        ConfigurationNode edit = node.node("edit");
        changed |= TravelYaml.setIfAbsent(edit.node("rows"), layout.edit().rows());
        changed |= TravelYaml.setIfAbsent(edit.node("preview"), layout.edit().preview());
        changed |= fillButton(edit.node("icon"), layout.edit().icon());
        changed |= fillButton(edit.node("rename"), layout.edit().rename());
        changed |= fillButton(edit.node("move"), layout.edit().move());
        changed |= fillButton(edit.node("delete"), layout.edit().delete());
        changed |= fillButton(edit.node("back"), layout.edit().back());
        changed |= fillButton(edit.node("close"), layout.edit().close());
        ConfigurationNode confirm = node.node("confirm");
        changed |= TravelYaml.setIfAbsent(confirm.node("rows"), layout.confirm().rows());
        changed |= TravelYaml.setIfAbsent(confirm.node("preview"), layout.confirm().preview());
        changed |= fillButton(confirm.node("confirm"), layout.confirm().confirm());
        changed |= fillButton(confirm.node("cancel"), layout.confirm().cancel());
        return changed;
    }

    static Map<String, List<String>> comments(String path) {
        Map<String, List<String>> comments = new LinkedHashMap<>();
        comments.put(path, List.of(
                "Layout of the homes menus. Slots count from 0 (top left) to rows * 9 - 1, a row has 9 slots.",
                "Materials are item names such as ARROW. A menu whose slots do not fit (outside the rows, two",
                "buttons on one slot) is logged and uses its default layout."));
        comments.put(path + ".filler", List.of("Item in the empty slots, none leaves them empty."));
        comments.put(path + ".list", List.of(
                "The list of /homes. home-slots takes single slots or ranges such as 10-16, one home per slot;",
                "with more homes than slots the arrows turn pages. empty shows when there is no home."));
        comments.put(path + ".edit", List.of(
                "The menu of a home after a right click. preview shows the home itself."));
        comments.put(path + ".confirm", List.of("The question before a home is deleted."));
        return comments;
    }

    static List<Integer> parseSlots(List<String> entries, int rows, String path, List<String> problems) {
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

    private static ListMenu list(ConfigurationNode node, List<String> problems) {
        String path = "menu.list";
        ListMenu fallback = DEFAULT.list();
        List<String> wrong = new ArrayList<>();
        int rows = rows(node.node("rows"), path, fallback.rows(), wrong);
        List<Integer> homeSlots = parseSlots(TravelYaml.list(node.node("home-slots"), path + ".home-slots",
                List.of("10-16", "19-25", "28-34", "37-43"), wrong), rows, path + ".home-slots", wrong);
        if (homeSlots.isEmpty()) {
            wrong.add(path + ".home-slots has no slot");
        }
        Button empty = button(node.node("empty"), path + ".empty", fallback.empty(), rows, wrong, problems);
        Button previous = button(node.node("previous"), path + ".previous", fallback.previous(), rows, wrong,
                problems);
        Button next = button(node.node("next"), path + ".next", fallback.next(), rows, wrong, problems);
        Button close = button(node.node("close"), path + ".close", fallback.close(), rows, wrong, problems);
        Set<Integer> taken = new HashSet<>(homeSlots);
        for (Button button : List.of(previous, next, close)) {
            if (!taken.add(button.slot())) {
                wrong.add(path + " uses slot " + button.slot() + " twice");
            }
        }
        if (fail(path, wrong, problems)) {
            return new ListMenu(fallback.rows(), fallback.homeSlots(), fallback.empty().withMaterialOf(empty),
                    fallback.previous().withMaterialOf(previous), fallback.next().withMaterialOf(next),
                    fallback.close().withMaterialOf(close));
        }
        return new ListMenu(rows, homeSlots, empty, previous, next, close);
    }

    private static EditMenu edit(ConfigurationNode node, List<String> problems) {
        String path = "menu.edit";
        EditMenu fallback = DEFAULT.edit();
        List<String> wrong = new ArrayList<>();
        int rows = rows(node.node("rows"), path, fallback.rows(), wrong);
        int preview = slot(node.node("preview"), path + ".preview", fallback.preview(), rows, wrong);
        Button icon = button(node.node("icon"), path + ".icon", fallback.icon(), rows, wrong, problems);
        Button rename = button(node.node("rename"), path + ".rename", fallback.rename(), rows, wrong, problems);
        Button move = button(node.node("move"), path + ".move", fallback.move(), rows, wrong, problems);
        Button delete = button(node.node("delete"), path + ".delete", fallback.delete(), rows, wrong, problems);
        Button back = button(node.node("back"), path + ".back", fallback.back(), rows, wrong, problems);
        Button close = button(node.node("close"), path + ".close", fallback.close(), rows, wrong, problems);
        distinct(path, Stream.of(preview, icon.slot(), rename.slot(), move.slot(), delete.slot(), back.slot(),
                close.slot()).toList(), wrong);
        if (fail(path, wrong, problems)) {
            return new EditMenu(fallback.rows(), fallback.preview(), fallback.icon().withMaterialOf(icon),
                    fallback.rename().withMaterialOf(rename), fallback.move().withMaterialOf(move),
                    fallback.delete().withMaterialOf(delete), fallback.back().withMaterialOf(back),
                    fallback.close().withMaterialOf(close));
        }
        return new EditMenu(rows, preview, icon, rename, move, delete, back, close);
    }

    private static ConfirmMenu confirm(ConfigurationNode node, List<String> problems) {
        String path = "menu.confirm";
        ConfirmMenu fallback = DEFAULT.confirm();
        List<String> wrong = new ArrayList<>();
        int rows = rows(node.node("rows"), path, fallback.rows(), wrong);
        int preview = slot(node.node("preview"), path + ".preview", fallback.preview(), rows, wrong);
        Button confirm = button(node.node("confirm"), path + ".confirm", fallback.confirm(), rows, wrong, problems);
        Button cancel = button(node.node("cancel"), path + ".cancel", fallback.cancel(), rows, wrong, problems);
        distinct(path, List.of(preview, confirm.slot(), cancel.slot()), wrong);
        if (fail(path, wrong, problems)) {
            return new ConfirmMenu(fallback.rows(), fallback.preview(), fallback.confirm().withMaterialOf(confirm),
                    fallback.cancel().withMaterialOf(cancel));
        }
        return new ConfirmMenu(rows, preview, confirm, cancel);
    }

    private static boolean fail(String path, List<String> wrong, List<String> problems) {
        if (wrong.isEmpty()) {
            return false;
        }
        wrong.forEach(problem -> problems.add(problem + ", " + path + " uses its default layout"));
        return true;
    }

    private static void distinct(String path, List<Integer> slots, List<String> wrong) {
        Set<Integer> seen = new HashSet<>();
        for (int slot : slots) {
            if (!seen.add(slot)) {
                wrong.add(path + " uses slot " + slot + " twice");
            }
        }
    }

    private static int rows(ConfigurationNode node, String path, int fallback, List<String> wrong) {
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

    private static int slot(ConfigurationNode node, String path, int fallback, int rows, List<String> wrong) {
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

    private static Button button(ConfigurationNode node, String path, Button fallback, int rows, List<String> wrong,
                                 List<String> problems) {
        int slot = slot(node.node("slot"), path + ".slot", fallback.slot(), rows, wrong);
        String material = material(TravelYaml.text(node.node("material"), fallback.material()),
                path + ".material", fallback.material(), problems);
        return new Button(slot, material);
    }

    private static String filler(ConfigurationNode node, List<String> problems) {
        Object raw = node.raw();
        if (raw == null) {
            return DEFAULT.filler();
        }
        String text = raw.toString().strip();
        if (Boolean.FALSE.equals(raw) || text.isEmpty() || text.equalsIgnoreCase(NO_FILLER)
                || text.equalsIgnoreCase("false")) {
            return "";
        }
        return material(text, "menu.filler", DEFAULT.filler(), problems);
    }

    static String material(String raw, String path, String fallback, List<String> problems) {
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

    private static boolean fillButton(ConfigurationNode node, Button button) throws SerializationException {
        boolean changed = TravelYaml.setIfAbsent(node.node("slot"), button.slot());
        changed |= TravelYaml.setIfAbsent(node.node("material"), button.material());
        return changed;
    }
}

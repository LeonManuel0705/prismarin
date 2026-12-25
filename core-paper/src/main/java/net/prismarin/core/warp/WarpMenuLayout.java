// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.warp;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import net.prismarin.core.travel.MenuYaml;
import net.prismarin.core.travel.MenuYaml.Button;
import net.prismarin.core.travel.TravelYaml;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;

public record WarpMenuLayout(String filler, ListMenu list, EditMenu edit, ConfirmMenu confirm) {

    static final List<String> DEFAULT_TAB_SLOTS = List.of("1-7");
    static final List<String> DEFAULT_WARP_SLOTS = List.of("10-16", "19-25", "28-34", "37-43");

    public record ListMenu(int rows, List<Integer> tabSlots, String allTab, List<Integer> warpSlots,
                           String unavailable, Button empty, Button previous, Button next, Button close) {

        public ListMenu {
            tabSlots = List.copyOf(tabSlots);
            Objects.requireNonNull(allTab, "allTab");
            warpSlots = List.copyOf(warpSlots);
            Objects.requireNonNull(unavailable, "unavailable");
        }

        public int perPage() {
            return warpSlots.size();
        }
    }

    public record EditMenu(int rows, int preview, Button icon, Button category, Button name, Button description,
                           Button permission, Button cost, Button rules, Button rename, Button move, Button delete,
                           Button back, Button close) {
    }

    public record ConfirmMenu(int rows, int preview, Button confirm, Button cancel) {
    }

    public static final WarpMenuLayout DEFAULT = new WarpMenuLayout("BLACK_STAINED_GLASS_PANE",
            new ListMenu(6, List.of(1, 2, 3, 4, 5, 6, 7), "NETHER_STAR", WarpLayout.slots(), "GRAY_DYE",
                    new Button(22, "LIGHT_GRAY_DYE"), new Button(45, "ARROW"), new Button(53, "ARROW"),
                    new Button(49, "BARRIER")),
            new EditMenu(4, 4, new Button(10, "ITEM_FRAME"), new Button(11, "BOOKSHELF"), new Button(12, "NAME_TAG"),
                    new Button(13, "WRITABLE_BOOK"), new Button(14, "TRIPWIRE_HOOK"), new Button(15, "GOLD_INGOT"),
                    new Button(16, "MAP"), new Button(22, "ANVIL"), new Button(21, "ENDER_PEARL"),
                    new Button(23, "BARRIER"), new Button(27, "ARROW"), new Button(35, "BARRIER")),
            new ConfirmMenu(3, 13, new Button(11, "LIME_DYE"), new Button(15, "RED_DYE")));

    public WarpMenuLayout {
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
        names.add(list.allTab());
        names.add(list.unavailable());
        Stream.of(list.empty(), list.previous(), list.next(), list.close(), edit.icon(), edit.category(),
                        edit.name(), edit.description(), edit.permission(), edit.cost(), edit.rules(), edit.rename(),
                        edit.move(), edit.delete(), edit.back(), edit.close(), confirm.confirm(), confirm.cancel())
                .map(Button::material)
                .forEach(names::add);
        return names;
    }

    static WarpMenuLayout read(ConfigurationNode node, List<String> problems) {
        String filler = MenuYaml.filler(node.node("filler"), "menu.filler", DEFAULT.filler(), problems);
        return new WarpMenuLayout(filler, list(node.node("list"), problems), edit(node.node("edit"), problems),
                confirm(node.node("confirm"), problems));
    }

    static boolean fillDefaults(ConfigurationNode node) throws SerializationException {
        WarpMenuLayout layout = DEFAULT;
        boolean changed = TravelYaml.setIfAbsent(node.node("filler"), layout.filler());
        ConfigurationNode list = node.node("list");
        changed |= TravelYaml.setIfAbsent(list.node("rows"), layout.list().rows());
        changed |= TravelYaml.setListIfAbsent(list.node("tab-slots"), DEFAULT_TAB_SLOTS);
        changed |= TravelYaml.setIfAbsent(list.node("all-tab"), layout.list().allTab());
        changed |= TravelYaml.setListIfAbsent(list.node("warp-slots"), DEFAULT_WARP_SLOTS);
        changed |= TravelYaml.setIfAbsent(list.node("unavailable"), layout.list().unavailable());
        changed |= MenuYaml.fillButton(list.node("empty"), layout.list().empty());
        changed |= MenuYaml.fillButton(list.node("previous"), layout.list().previous());
        changed |= MenuYaml.fillButton(list.node("next"), layout.list().next());
        changed |= MenuYaml.fillButton(list.node("close"), layout.list().close());
        ConfigurationNode edit = node.node("edit");
        EditMenu shape = layout.edit();
        changed |= TravelYaml.setIfAbsent(edit.node("rows"), shape.rows());
        changed |= TravelYaml.setIfAbsent(edit.node("preview"), shape.preview());
        changed |= MenuYaml.fillButton(edit.node("icon"), shape.icon());
        changed |= MenuYaml.fillButton(edit.node("category"), shape.category());
        changed |= MenuYaml.fillButton(edit.node("name"), shape.name());
        changed |= MenuYaml.fillButton(edit.node("description"), shape.description());
        changed |= MenuYaml.fillButton(edit.node("permission"), shape.permission());
        changed |= MenuYaml.fillButton(edit.node("cost"), shape.cost());
        changed |= MenuYaml.fillButton(edit.node("rules"), shape.rules());
        changed |= MenuYaml.fillButton(edit.node("rename"), shape.rename());
        changed |= MenuYaml.fillButton(edit.node("move"), shape.move());
        changed |= MenuYaml.fillButton(edit.node("delete"), shape.delete());
        changed |= MenuYaml.fillButton(edit.node("back"), shape.back());
        changed |= MenuYaml.fillButton(edit.node("close"), shape.close());
        ConfigurationNode confirm = node.node("confirm");
        changed |= TravelYaml.setIfAbsent(confirm.node("rows"), layout.confirm().rows());
        changed |= TravelYaml.setIfAbsent(confirm.node("preview"), layout.confirm().preview());
        changed |= MenuYaml.fillButton(confirm.node("confirm"), layout.confirm().confirm());
        changed |= MenuYaml.fillButton(confirm.node("cancel"), layout.confirm().cancel());
        return changed;
    }

    static Map<String, List<String>> comments(String path) {
        Map<String, List<String>> comments = new LinkedHashMap<>();
        comments.put(path, List.of(
                "Layout of the warps menus. Slots count from 0 (top left) to rows * 9 - 1, a row has 9 slots.",
                "Materials are item names such as ARROW. A menu whose slots do not fit (outside the rows, two",
                "buttons on one slot) is logged and uses its default layout."));
        comments.put(path + ".filler", List.of("Item in the empty slots, none leaves them empty."));
        comments.put(path + ".list", List.of(
                "The list of /warps, also used by the admin menu. tab-slots hold the category tabs, \"All\" first",
                "(an empty list hides the tabs), all-tab is the item of that first tab. warp-slots takes single",
                "slots or ranges such as 10-16, one warp per slot; with more warps than slots the arrows turn",
                "pages. unavailable is the grey item of a warp the player cannot use right now (locked or blocked",
                "where he stands). empty shows when a tab has no warp."));
        comments.put(path + ".edit", List.of(
                "The menu of one warp for staff. preview shows the warp itself, rename gives the warp a new name.",
                "Move here and delete only show while /setwarp and /delwarp are on."));
        comments.put(path + ".confirm", List.of("The question before a warp is deleted."));
        return comments;
    }

    private static ListMenu list(ConfigurationNode node, List<String> problems) {
        String path = "menu.list";
        ListMenu fallback = DEFAULT.list();
        List<String> wrong = new ArrayList<>();
        int rows = MenuYaml.rows(node.node("rows"), path, fallback.rows(), wrong);
        List<Integer> tabSlots = MenuYaml.slots(TravelYaml.list(node.node("tab-slots"), path + ".tab-slots",
                DEFAULT_TAB_SLOTS, wrong), rows, path + ".tab-slots", wrong);
        List<Integer> warpSlots = MenuYaml.slots(TravelYaml.list(node.node("warp-slots"), path + ".warp-slots",
                DEFAULT_WARP_SLOTS, wrong), rows, path + ".warp-slots", wrong);
        if (warpSlots.isEmpty()) {
            wrong.add(path + ".warp-slots has no slot");
        }
        String allTab = MenuYaml.material(TravelYaml.text(node.node("all-tab"), fallback.allTab()),
                path + ".all-tab", fallback.allTab(), problems);
        String unavailable = MenuYaml.material(TravelYaml.text(node.node("unavailable"), fallback.unavailable()),
                path + ".unavailable", fallback.unavailable(), problems);
        Button empty = MenuYaml.button(node.node("empty"), path + ".empty", fallback.empty(), rows, wrong, problems);
        Button previous = MenuYaml.button(node.node("previous"), path + ".previous", fallback.previous(), rows, wrong,
                problems);
        Button next = MenuYaml.button(node.node("next"), path + ".next", fallback.next(), rows, wrong, problems);
        Button close = MenuYaml.button(node.node("close"), path + ".close", fallback.close(), rows, wrong, problems);
        Set<Integer> taken = new HashSet<>(warpSlots);
        for (int slot : tabSlots) {
            if (!taken.add(slot)) {
                wrong.add(path + " uses slot " + slot + " twice");
            }
        }
        for (Button button : List.of(previous, next, close)) {
            if (!taken.add(button.slot())) {
                wrong.add(path + " uses slot " + button.slot() + " twice");
            }
        }
        if (tabSlots.contains(empty.slot()) || List.of(previous.slot(), next.slot(), close.slot())
                .contains(empty.slot())) {
            wrong.add(path + " uses slot " + empty.slot() + " twice");
        }
        if (MenuYaml.fail(path, wrong, problems)) {
            return new ListMenu(fallback.rows(), fallback.tabSlots(), allTab, fallback.warpSlots(), unavailable,
                    fallback.empty().withMaterialOf(empty), fallback.previous().withMaterialOf(previous),
                    fallback.next().withMaterialOf(next), fallback.close().withMaterialOf(close));
        }
        return new ListMenu(rows, tabSlots, allTab, warpSlots, unavailable, empty, previous, next, close);
    }

    private static EditMenu edit(ConfigurationNode node, List<String> problems) {
        String path = "menu.edit";
        EditMenu fallback = DEFAULT.edit();
        List<String> wrong = new ArrayList<>();
        int rows = MenuYaml.rows(node.node("rows"), path, fallback.rows(), wrong);
        int preview = MenuYaml.slot(node.node("preview"), path + ".preview", fallback.preview(), rows, wrong);
        Button icon = button(node, "icon", fallback.icon(), rows, wrong, problems);
        Button category = button(node, "category", fallback.category(), rows, wrong, problems);
        Button name = button(node, "name", fallback.name(), rows, wrong, problems);
        Button description = button(node, "description", fallback.description(), rows, wrong, problems);
        Button permission = button(node, "permission", fallback.permission(), rows, wrong, problems);
        Button cost = button(node, "cost", fallback.cost(), rows, wrong, problems);
        Button rules = button(node, "rules", fallback.rules(), rows, wrong, problems);
        Button rename = button(node, "rename", fallback.rename(), rows, wrong, problems);
        Button move = button(node, "move", fallback.move(), rows, wrong, problems);
        Button delete = button(node, "delete", fallback.delete(), rows, wrong, problems);
        Button back = button(node, "back", fallback.back(), rows, wrong, problems);
        Button close = button(node, "close", fallback.close(), rows, wrong, problems);
        MenuYaml.distinct(path, Stream.of(preview, icon.slot(), category.slot(), name.slot(), description.slot(),
                permission.slot(), cost.slot(), rules.slot(), rename.slot(), move.slot(), delete.slot(), back.slot(),
                close.slot()).toList(), wrong);
        if (MenuYaml.fail(path, wrong, problems)) {
            return new EditMenu(fallback.rows(), fallback.preview(), fallback.icon().withMaterialOf(icon),
                    fallback.category().withMaterialOf(category), fallback.name().withMaterialOf(name),
                    fallback.description().withMaterialOf(description),
                    fallback.permission().withMaterialOf(permission), fallback.cost().withMaterialOf(cost),
                    fallback.rules().withMaterialOf(rules), fallback.rename().withMaterialOf(rename),
                    fallback.move().withMaterialOf(move),
                    fallback.delete().withMaterialOf(delete), fallback.back().withMaterialOf(back),
                    fallback.close().withMaterialOf(close));
        }
        return new EditMenu(rows, preview, icon, category, name, description, permission, cost, rules, rename, move,
                delete, back, close);
    }

    private static ConfirmMenu confirm(ConfigurationNode node, List<String> problems) {
        String path = "menu.confirm";
        ConfirmMenu fallback = DEFAULT.confirm();
        List<String> wrong = new ArrayList<>();
        int rows = MenuYaml.rows(node.node("rows"), path, fallback.rows(), wrong);
        int preview = MenuYaml.slot(node.node("preview"), path + ".preview", fallback.preview(), rows, wrong);
        Button confirm = MenuYaml.button(node.node("confirm"), path + ".confirm", fallback.confirm(), rows, wrong,
                problems);
        Button cancel = MenuYaml.button(node.node("cancel"), path + ".cancel", fallback.cancel(), rows, wrong,
                problems);
        MenuYaml.distinct(path, List.of(preview, confirm.slot(), cancel.slot()), wrong);
        if (MenuYaml.fail(path, wrong, problems)) {
            return new ConfirmMenu(fallback.rows(), fallback.preview(), fallback.confirm().withMaterialOf(confirm),
                    fallback.cancel().withMaterialOf(cancel));
        }
        return new ConfirmMenu(rows, preview, confirm, cancel);
    }

    private static Button button(ConfigurationNode node, String key, Button fallback, int rows, List<String> wrong,
                                 List<String> problems) {
        return MenuYaml.button(node.node(key), "menu.edit." + key, fallback, rows, wrong, problems);
    }
}

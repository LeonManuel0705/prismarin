// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.warp;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.prismarin.api.admin.NoticeText;
import net.prismarin.api.warp.Warp;
import net.prismarin.api.warp.WarpRules;
import net.prismarin.core.travel.PlaceRules;
import net.prismarin.core.travel.TravelSettings;
import net.prismarin.core.travel.TravelYaml;
import net.prismarin.shared.reward.RewardConfig;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;

public record WarpSettings(TravelSettings teleport, PlaceRules use, boolean showLocked, List<WarpCategory> categories,
                           String defaultIcon, WarpMenuLayout menu, Set<String> commandsOff, List<String> problems) {

    public static final String FILE_NAME = "warps.yml";
    public static final List<String> COMMANDS = List.of("warp", "setwarp", "delwarp", "warps");
    public static final String DEFAULT_ICON = "ENDER_EYE";
    public static final String DEFAULT_CATEGORY_ICON = "BOOK";

    private static final Pattern ICON = Pattern.compile("[A-Z0-9_]{1,64}");

    private record Seed(String id, String icon, String english, String german) {
    }

    private static final List<Seed> SEEDS = List.of(
            new Seed("general", "COMPASS", "<color:#22D3EE>General</color>", "<color:#22D3EE>Allgemein</color>"),
            new Seed("farms", "WHEAT", "<color:#A3E635>Farms</color>", "<color:#A3E635>Farmen</color>"),
            new Seed("shops", "EMERALD", "<color:#FBBF24>Shops</color>", "<color:#FBBF24>Shops</color>"));

    private static final List<String> HEADER = List.of(
            "Warps: /warp, /setwarp, /delwarp and /warps. The warps themselves are kept in the PRISMARIN storage,",
            "not in this file: with storage.mode MYSQL (also MARIADB) or MONGO in config.yml every server shares",
            "them, and a warp on another server sends the player there like /play. With LOCAL or SQLITE every",
            "server has its own warps. This file holds the defaults, the categories and the menus. modules.warps",
            "in config.yml turns the feature off, /prismarin reload reads this file again.");

    public WarpSettings {
        Objects.requireNonNull(teleport, "teleport");
        Objects.requireNonNull(use, "use");
        categories = List.copyOf(categories);
        defaultIcon = defaultIcon == null || defaultIcon.isBlank() ? DEFAULT_ICON : defaultIcon;
        Objects.requireNonNull(menu, "menu");
        commandsOff = Set.copyOf(commandsOff);
        problems = List.copyOf(problems);
    }

    public static WarpSettings load(Path file, String currency) {
        return TravelYaml.load(file, HEADER, comments(), root -> fillDefaults(root, currency),
                (root, problems) -> read(root, currency, problems));
    }

    public static WarpSettings defaults(String currency) {
        return TravelYaml.defaults(root -> fillDefaults(root, currency), (root, problems) -> read(root, currency,
                problems));
    }

    public boolean command(String name) {
        return !commandsOff.contains(name);
    }

    public Optional<WarpCategory> category(String id) {
        return categories.stream().filter(category -> category.id().equals(id)).findFirst();
    }

    public List<String> categoryIds() {
        return categories.stream().map(WarpCategory::id).toList();
    }

    public TravelSettings teleport(Warp warp) {
        return warp.cost().map(cost -> new TravelSettings(teleport.warmupSeconds(), teleport.cooldownSeconds(),
                teleport.cancelOnMove(), teleport.cancelOnDamage(), cost.amount(), cost.currency()))
                .orElse(teleport);
    }

    public PlaceRules rules(Warp warp) {
        return warp.rules().map(WarpSettings::placeRules).orElse(use);
    }

    public WarpRules generalRules() {
        WarpRules.Mode mode = use.mode() == PlaceRules.Mode.WHITELIST ? WarpRules.Mode.WHITELIST
                : WarpRules.Mode.BLACKLIST;
        return new WarpRules(mode, use.entries().stream().map(WarpSettings::place).toList());
    }

    public WarpRules ownRules(Warp warp) {
        return warp.rules().orElseGet(this::generalRules);
    }

    static PlaceRules placeRules(WarpRules rules) {
        PlaceRules.Mode mode = rules.mode() == WarpRules.Mode.WHITELIST ? PlaceRules.Mode.WHITELIST
                : PlaceRules.Mode.BLACKLIST;
        return PlaceRules.of(mode, rules.places(), "rules", new ArrayList<>());
    }

    static String place(PlaceRules.Entry entry) {
        String place = switch (entry.target()) {
            case ANY_SERVER -> "*";
            case SERVER -> entry.name();
            case GROUP -> "group:" + entry.name();
        };
        return entry.world().map(world -> place + "/" + world).orElse(place);
    }

    static WarpSettings read(ConfigurationNode root, String currency, List<String> problems) {
        TravelSettings teleport = TravelSettings.read(root.node("teleport"), "teleport", currency, problems);
        PlaceRules use = capped(TravelYaml.rules(root.node("rules", "use"), "rules.use", problems), problems);
        boolean showLocked = TravelYaml.bool(root.node("show-locked"), "show-locked", false, problems);
        String defaultIcon = icon(TravelYaml.text(root.node("default-icon"), DEFAULT_ICON), "default-icon",
                problems);
        if (defaultIcon == null) {
            defaultIcon = DEFAULT_ICON;
        }
        List<WarpCategory> categories = categories(root.node("categories"), problems);
        WarpMenuLayout menu = WarpMenuLayout.read(root.node("menu"), problems);
        int room = menu.list().tabSlots().size() - 1;
        if (room > 0 && categories.size() > room) {
            problems.add("categories has " + categories.size() + " entries, but menu.list.tab-slots has room for "
                    + room + " next to All, the others only show under All");
        }
        Set<String> off = new LinkedHashSet<>();
        for (String command : COMMANDS) {
            if (!TravelYaml.bool(root.node("commands", command), "commands." + command, true, problems)) {
                off.add(command);
            }
        }
        root.node("commands").childrenMap().keySet().forEach(key -> {
            if (!COMMANDS.contains(key.toString())) {
                problems.add("commands." + key + " is unknown, known are " + COMMANDS);
            }
        });
        return new WarpSettings(teleport, use, showLocked, categories, defaultIcon, menu, off, problems);
    }

    static boolean fillDefaults(ConfigurationNode root, String currency) throws SerializationException {
        boolean changed = TravelSettings.fillDefaults(root.node("teleport"), currency);
        changed |= TravelYaml.fillRules(root.node("rules", "use"));
        changed |= TravelYaml.setIfAbsent(root.node("show-locked"), false);
        changed |= TravelYaml.setIfAbsent(root.node("default-icon"), DEFAULT_ICON);
        ConfigurationNode categories = root.node("categories");
        if (categories.virtual()) {
            for (Seed seed : SEEDS) {
                ConfigurationNode node = categories.node(seed.id());
                node.node("name", "en").set(seed.english());
                node.node("name", "de").set(seed.german());
                node.node("icon").set(seed.icon());
            }
            changed = true;
        }
        changed |= WarpMenuLayout.fillDefaults(root.node("menu"));
        for (String command : COMMANDS) {
            changed |= TravelYaml.setIfAbsent(root.node("commands", command), true);
        }
        return changed;
    }

    static Map<String, List<String>> comments() {
        Map<String, List<String>> comments = new LinkedHashMap<>();
        comments.putAll(TravelSettings.comments("teleport"));
        comments.put("teleport.cost", List.of(
                "What a teleport to a warp costs, unless the warp has its own price (/warp edit <name> cost).",
                "The player needs the amount before the warmup starts and pays it after the arrival. 0 is free.",
                "Without the economy system costs are ignored."));
        comments.put("rules", Stream.concat(Stream.of(
                "Where warps work. use: where a player may stand to teleport to a warp with /warp or the menu.",
                "A warp can have its own list (/warp edit <name> rules ...), which replaces this one for that warp.",
                "Both lists hold at most 64 places. prismarin.warps.bypass-rules (op) ignores both."),
                TravelYaml.RULE_HELP.stream()).toList());
        comments.put("show-locked", List.of(
                "A warp can need its own permission (/warp edit <name> permission <node>). Players without it do",
                "not see the warp. true shows it to them in grey with a lock instead."));
        comments.put("default-icon", List.of("Item of a warp without a chosen icon, a material name."));
        comments.put("categories", List.of(
                "Categories of the menu, each one a tab next to \"All\". The key is the id for",
                "/warp edit <name> category <id>, name is MiniMessage, one text or one per language (de, en, ...),",
                "icon a material name. Players only see the tabs of categories that hold a warp they can see.",
                "Warps without a category, or with one that is not listed here, show under \"All\"."));
        comments.putAll(WarpMenuLayout.comments("menu"));
        comments.put("commands", List.of(
                "false removes a single command everywhere: it neither runs nor shows up in suggestions.",
                "Needs a restart, /prismarin reload does not add or remove commands."));
        return comments;
    }

    static PlaceRules capped(PlaceRules use, List<String> problems) {
        if (use.entries().size() <= WarpRules.MAX_PLACES) {
            return use;
        }
        problems.add("rules.use.list has " + use.entries().size() + " places, warps take the first "
                + WarpRules.MAX_PLACES + " and leave out the rest");
        return new PlaceRules(use.mode(), use.entries().subList(0, WarpRules.MAX_PLACES));
    }

    private static List<WarpCategory> categories(ConfigurationNode node, List<String> problems) {
        List<WarpCategory> categories = new ArrayList<>();
        if (node.virtual() || node.empty()) {
            return categories;
        }
        if (!node.isMap()) {
            problems.add("categories is no map of ids, it is ignored");
            return categories;
        }
        node.childrenMap().forEach((key, child) -> {
            String id = key.toString().strip().toLowerCase(Locale.ROOT);
            String path = "categories." + key;
            if (!Warp.validCategory(id)) {
                problems.add(path + " is no id of up to 32 of a-z, 0-9, _ and -, it is left out");
                return;
            }
            if (categories.stream().anyMatch(category -> category.id().equals(id))) {
                problems.add(path + " is listed twice, the first one counts");
                return;
            }
            NoticeText name;
            String icon = DEFAULT_CATEGORY_ICON;
            if (child.isMap()) {
                name = RewardConfig.text(child.node("name"), path + ".name", problems)
                        .orElseGet(() -> NoticeText.of(id));
                String chosen = icon(TravelYaml.text(child.node("icon"), DEFAULT_CATEGORY_ICON), path + ".icon",
                        problems);
                if (chosen != null) {
                    icon = chosen;
                }
            } else {
                name = RewardConfig.text(child, path, problems).orElseGet(() -> NoticeText.of(id));
            }
            categories.add(new WarpCategory(id, name, icon));
        });
        return categories;
    }

    private static String icon(String raw, String path, List<String> problems) {
        String icon = raw == null ? "" : raw.strip().toUpperCase(Locale.ROOT);
        if (icon.startsWith("MINECRAFT:")) {
            icon = icon.substring("MINECRAFT:".length());
        }
        if (!ICON.matcher(icon).matches()) {
            problems.add(path + " '" + raw + "' is no material name such as " + DEFAULT_ICON + ", it is ignored");
            return null;
        }
        return icon;
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.home;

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
import net.prismarin.core.travel.PlaceRules;
import net.prismarin.core.travel.TravelSettings;
import net.prismarin.core.travel.TravelYaml;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;

public record HomeSettings(HomeScope scope, int defaultLimit, TravelSettings teleport, PlaceRules use,
                           PlaceRules set, String defaultIcon, List<String> icons, HomeMenuLayout menu,
                           Set<String> commandsOff, List<String> problems) {

    public static final String FILE_NAME = "homes.yml";
    public static final List<String> COMMANDS = List.of("home", "sethome", "delhome", "homes");
    public static final int DEFAULT_LIMIT = 3;
    public static final int MAX_LIMIT = 10_000;
    public static final String DEFAULT_ICON = "RED_BED";
    public static final List<String> DEFAULT_ICONS = List.of("RED_BED", "OAK_DOOR", "CHEST", "CRAFTING_TABLE",
            "FURNACE", "ANVIL", "ENCHANTING_TABLE", "BEACON", "DIAMOND_PICKAXE", "IRON_SWORD", "WHEAT", "OAK_LOG",
            "GRASS_BLOCK", "STONE_BRICKS", "WATER_BUCKET", "NETHERRACK", "END_STONE", "COMPASS", "EMERALD",
            "GOLD_INGOT", "TNT");
    public static final List<String> DEFAULT_SET_BLACKLIST = List.of("group:lobby", "group:game");

    private static final Pattern ICON = Pattern.compile("[A-Z0-9_]{1,64}");

    private static final List<String> HEADER = List.of(
            "Homes: /home, /sethome, /delhome and /homes. Players keep their homes in the PRISMARIN storage.",
            "Homes on other servers need shared storage (storage.mode MYSQL, MARIADB or MONGO in config.yml) and",
            "the PRISMARIN proxy, the player is sent there like with /play and teleported on arrival. With LOCAL",
            "or SQLITE every server keeps its own storage and only knows its own homes.",
            "modules.homes in config.yml turns the feature off, /prismarin reload reads this file again.");

    public HomeSettings {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(teleport, "teleport");
        Objects.requireNonNull(use, "use");
        Objects.requireNonNull(set, "set");
        Objects.requireNonNull(menu, "menu");
        defaultIcon = defaultIcon == null || defaultIcon.isBlank() ? DEFAULT_ICON : defaultIcon;
        icons = List.copyOf(icons);
        commandsOff = Set.copyOf(commandsOff);
        problems = List.copyOf(problems);
    }

    public static HomeSettings load(Path file, String currency) {
        return TravelYaml.load(file, HEADER, comments(), root -> fillDefaults(root, currency),
                (root, problems) -> read(root, currency, problems));
    }

    public static Optional<HomeSettings> peek(Path file, String currency) {
        return TravelYaml.peek(file, root -> fillDefaults(root, currency), (root, problems) -> read(root, currency,
                problems));
    }

    public static HomeSettings defaults(String currency) {
        return TravelYaml.defaults(root -> fillDefaults(root, currency), (root, problems) -> read(root, currency,
                problems));
    }

    public boolean command(String name) {
        return !commandsOff.contains(name);
    }

    static HomeSettings read(ConfigurationNode root, String currency, List<String> problems) {
        String scopeText = TravelYaml.text(root.node("scope"), HomeScope.NETWORK.id());
        HomeScope scope = HomeScope.byId(scopeText).orElseGet(() -> {
            problems.add("scope '" + scopeText + "' is none of network, group or server, using network");
            return HomeScope.NETWORK;
        });
        int limit = (int) TravelYaml.whole(root.node("default-limit"), "default-limit", DEFAULT_LIMIT, 0, MAX_LIMIT,
                problems);
        TravelSettings teleport = TravelSettings.read(root.node("teleport"), "teleport", currency, problems);
        PlaceRules use = TravelYaml.rules(root.node("rules", "use"), "rules.use", problems);
        PlaceRules set = TravelYaml.rules(root.node("rules", "set"), "rules.set", problems);
        HomeMenuLayout menu = HomeMenuLayout.read(root.node("menu"), problems);
        String defaultIcon = icon(TravelYaml.text(root.node("default-icon"), DEFAULT_ICON), "default-icon",
                problems);
        if (defaultIcon == null) {
            defaultIcon = DEFAULT_ICON;
        }
        List<String> icons = new ArrayList<>();
        for (String line : TravelYaml.list(root.node("icons"), "icons", DEFAULT_ICONS, problems)) {
            String icon = icon(line, "icons", problems);
            if (icon != null && !icons.contains(icon)) {
                icons.add(icon);
            }
        }
        if (icons.size() > HomeLayout.PER_PAGE) {
            problems.add("icons has " + icons.size() + " entries, the menu shows the first " + HomeLayout.PER_PAGE);
            icons = new ArrayList<>(icons.subList(0, HomeLayout.PER_PAGE));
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
        return new HomeSettings(scope, limit, teleport, use, set, defaultIcon, icons, menu, off, problems);
    }

    static boolean fillDefaults(ConfigurationNode root, String currency) throws SerializationException {
        boolean changed = TravelYaml.setIfAbsent(root.node("scope"), HomeScope.NETWORK.id());
        changed |= TravelYaml.setIfAbsent(root.node("default-limit"), DEFAULT_LIMIT);
        changed |= TravelSettings.fillDefaults(root.node("teleport"), currency);
        changed |= TravelYaml.fillRules(root.node("rules", "use"));
        changed |= TravelYaml.fillRules(root.node("rules", "set"), DEFAULT_SET_BLACKLIST);
        changed |= TravelYaml.setIfAbsent(root.node("default-icon"), DEFAULT_ICON);
        changed |= TravelYaml.setListIfAbsent(root.node("icons"), DEFAULT_ICONS);
        changed |= HomeMenuLayout.fillDefaults(root.node("menu"));
        for (String command : COMMANDS) {
            changed |= TravelYaml.setIfAbsent(root.node("commands", command), true);
        }
        return changed;
    }

    static Map<String, List<String>> comments() {
        Map<String, List<String>> comments = new LinkedHashMap<>();
        comments.put("scope", List.of(
                "Which homes a player sees and uses on this server:",
                "network: every home on every server. group: the homes on servers of this server's group",
                "(servers.<name>.group in servers.yml). server: only the homes on this server.",
                "The limit and the names count within the scope, so with server or group every server or group",
                "has its own set of homes."));
        comments.put("default-limit", List.of(
                "Homes a player may have without a limit permission. prismarin.homes.limit.<n> sets another",
                "limit (the highest one wins), prismarin.homes.limit.unlimited removes it. 0 allows none."));
        comments.putAll(TravelSettings.comments("teleport"));
        comments.put("rules", Stream.concat(Stream.of(
                "Where homes work. use: where a player may stand to teleport to a home with /home or the menu.",
                "set: where /sethome and \"move here\" in the menu are allowed.",
                "prismarin.homes.bypass-rules (op) ignores both.",
                "By default set blocks the groups lobby and game of the default servers.yml, so that after an",
                "update from 1.1 nobody sets homes inside lobbies or minigame arenas. Put your own groups here."),
                TravelYaml.RULE_HELP.stream()).toList());
        comments.put("default-icon", List.of("Item of a home without a chosen icon, a material name."));
        comments.put("icons", List.of(
                "Icons players can choose for a home in the menu (right click, change icon), material names."));
        comments.putAll(HomeMenuLayout.comments("menu"));
        comments.put("commands", List.of(
                "false removes a single command everywhere: it neither runs nor shows up in suggestions.",
                "Needs a restart, /prismarin reload does not add or remove commands."));
        return comments;
    }

    private static String icon(String raw, String path, List<String> problems) {
        String icon = raw == null ? "" : raw.strip().toUpperCase(Locale.ROOT);
        if (icon.startsWith("MINECRAFT:")) {
            icon = icon.substring("MINECRAFT:".length());
        }
        if (!ICON.matcher(icon).matches()) {
            problems.add(path + " '" + raw + "' is no material name such as " + DEFAULT_ICON
                    + ", it is ignored");
            return null;
        }
        return icon;
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.npc;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import net.prismarin.lobby.action.ItemAction;
import net.prismarin.lobby.api.LobbyNpc;
import net.prismarin.lobby.api.LobbyNpcClick;
import net.prismarin.lobby.leaderboard.LeaderboardsFile;
import net.prismarin.lobby.util.KeptNumbers;
import net.prismarin.lobby.util.YamlKeys;
import net.prismarin.shared.config.YamlComments;
import net.prismarin.shared.config.YamlFiles;
import net.prismarin.shared.skin.SkinTextures;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

public final class NpcsFile {

    public static final String FILE_NAME = "npcs.yml";

    static final int DEFAULT_REFRESH_SECONDS = 5;
    static final long DEFAULT_CLICK_COOLDOWN_MILLIS = 500L;
    static final double DEFAULT_LOOK_RADIUS = 8.0d;
    static final double DEFAULT_OFFSET = 0.3d;
    static final List<String> DEFAULT_LINES = List.of("lobby.npc.line.name", "lobby.npc.line.players",
            "lobby.npc.line.queue");
    static final LeaderboardsFile.Display DEFAULT_DISPLAY = new LeaderboardsFile.Display("center", "default", true,
            200, 1.0d);

    static final String OTHER_LANGUAGES = "default";

    private static final Object IO = new Object();
    private static final List<String> HEADER = header();
    private static final Map<String, List<String>> COMMENTS = comments();

    public record Settings(int refreshSeconds, long clickCooldownMillis, String fallbackEntity, boolean lookAtPlayers,
                           double lookRadius, List<String> lines, double offset, LeaderboardsFile.Display display) {

        public static final Settings DEFAULT = new Settings(DEFAULT_REFRESH_SECONDS, DEFAULT_CLICK_COOLDOWN_MILLIS,
                NpcBodyType.ARMOR_STAND, true, DEFAULT_LOOK_RADIUS, DEFAULT_LINES, DEFAULT_OFFSET, DEFAULT_DISPLAY);

        public Settings {
            refreshSeconds = Math.clamp(refreshSeconds, 1, 300);
            clickCooldownMillis = Math.clamp(clickCooldownMillis, NpcClicks.MIN_COOLDOWN_MILLIS,
                    NpcClicks.MAX_COOLDOWN_MILLIS);
            fallbackEntity = fallbackEntity == null || fallbackEntity.isBlank() ? NpcBodyType.ARMOR_STAND
                    : NpcBodyType.normalize(fallbackEntity);
            lookRadius = Math.clamp(lookRadius, 1.0d, 32.0d);
            lines = List.copyOf(lines);
            offset = Math.clamp(offset, -2.0d, 5.0d);
            display = display == null ? DEFAULT_DISPLAY : display;
        }
    }

    private final Path file;
    private final Settings settings;
    private final List<String> warnings;
    private final String problem;
    private final Map<String, ConfigurationNode> skipped;
    private final KeptNumbers numbers;
    private volatile Map<String, LobbyNpc> npcs;

    private NpcsFile(Path file, Settings settings, Map<String, LobbyNpc> npcs, Map<String, ConfigurationNode> skipped,
                     KeptNumbers numbers, List<String> warnings, String problem) {
        this.file = file;
        this.settings = settings;
        this.npcs = Collections.unmodifiableMap(new LinkedHashMap<>(npcs));
        this.skipped = new LinkedHashMap<>(skipped);
        this.numbers = numbers;
        this.warnings = List.copyOf(warnings);
        this.problem = problem;
    }

    public static NpcsFile load(Path file) {
        synchronized (IO) {
            return read(file);
        }
    }

    private static NpcsFile read(Path file) {
        List<String> warnings = new ArrayList<>();
        YamlConfigurationLoader loader = loader(file);
        ConfigurationNode root;
        String problem = "";
        try {
            root = Files.exists(file) ? loader.load() : loader.createNode();
        } catch (ConfigurateException e) {
            problem = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage().strip();
            warnings.add(FILE_NAME + " could not be read and stays as it is until it is fixed: " + problem);
            root = loader.createNode();
        }
        Optional<String> twice = problem.isEmpty() ? YamlKeys.twice(root.node("npcs")) : Optional.empty();
        if (twice.isPresent()) {
            problem = "the id " + twice.get() + " stands twice, once as a number and once as text";
            warnings.add(FILE_NAME + " could not be read and stays as it is until it is fixed: " + problem);
            root = loader.createNode();
        }
        KeptNumbers numbers = new KeptNumbers(warnings);
        Settings settings = settings(root, numbers, warnings);
        Map<String, LobbyNpc> npcs = new LinkedHashMap<>();
        Map<String, ConfigurationNode> skipped = new LinkedHashMap<>();
        Map<String, Map.Entry<String, ConfigurationNode>> written = new LinkedHashMap<>();
        for (Map.Entry<Object, ? extends ConfigurationNode> entry : root.node("npcs").childrenMap().entrySet()) {
            String id = entry.getKey().toString();
            ConfigurationNode original = entry.getValue().copy();
            Optional<LobbyNpc> npc = npc(id, entry.getValue(), warnings);
            if (npc.isEmpty()) {
                skipped.put(id, original);
            } else if (npcs.containsKey(npc.get().id())) {
                warnings.add("npcs." + id + ": the id " + npc.get().id() + " is used twice, the second one is skipped");
                skipped.put(id, original);
            } else {
                npcs.put(npc.get().id(), npc.get());
                written.put(npc.get().id(), Map.entry(id, original));
            }
        }
        for (String key : List.copyOf(skipped.keySet())) {
            if (key.equals(key.toLowerCase(Locale.ROOT)) && npcs.containsKey(key)) {
                npcs.remove(key);
                Map.Entry<String, ConfigurationNode> twin = written.get(key);
                skipped.put(twin.getKey(), twin.getValue());
                warnings.add("npcs." + twin.getKey() + ": another NPC in the file has the same id in other letters,"
                        + " both are skipped and stay in the file until one is renamed");
            }
        }
        List<String> order = root.node("npcs").childrenMap().keySet().stream().map(Object::toString).toList();
        Map<String, ConfigurationNode> ordered = new LinkedHashMap<>();
        for (String key : order) {
            if (skipped.containsKey(key)) {
                ordered.put(key, skipped.get(key));
            }
        }
        skipped.clear();
        skipped.putAll(ordered);
        NpcsFile loaded = new NpcsFile(file, settings, npcs, skipped, numbers, warnings, problem);
        if (loaded.readable()) {
            loaded.save();
        }
        return loaded;
    }

    public boolean readable() {
        return problem.isEmpty();
    }

    public String problem() {
        return problem;
    }

    public Settings settings() {
        return settings;
    }

    public List<String> warnings() {
        return warnings;
    }

    public List<LobbyNpc> npcs() {
        return List.copyOf(npcs.values());
    }

    public Optional<LobbyNpc> npc(String id) {
        return id == null ? Optional.empty() : Optional.ofNullable(npcs.get(id.toLowerCase(Locale.ROOT)));
    }

    public synchronized boolean taken(String id) {
        if (id == null) {
            return false;
        }
        String normalized = id.toLowerCase(Locale.ROOT);
        return npcs.containsKey(normalized) || skipped.keySet().stream()
                .anyMatch(key -> key.toLowerCase(Locale.ROOT).equals(normalized));
    }

    public synchronized void put(LobbyNpc npc) {
        Map<String, LobbyNpc> updated = new LinkedHashMap<>(npcs);
        updated.put(npc.id(), npc);
        skipped.remove(npc.id());
        npcs = Collections.unmodifiableMap(updated);
    }

    public synchronized boolean remove(String id) {
        if (id == null || !npcs.containsKey(id.toLowerCase(Locale.ROOT))) {
            return false;
        }
        Map<String, LobbyNpc> updated = new LinkedHashMap<>(npcs);
        updated.remove(id.toLowerCase(Locale.ROOT));
        npcs = Collections.unmodifiableMap(updated);
        return true;
    }

    public void save() {
        if (!readable()) {
            throw new IllegalStateException(FILE_NAME + " could not be read: " + problem);
        }
        synchronized (IO) {
            Map<String, LobbyNpc> current;
            Map<String, ConfigurationNode> broken;
            synchronized (this) {
                current = npcs;
                broken = new LinkedHashMap<>(skipped);
            }
            store(current, broken);
        }
    }

    private void store(Map<String, LobbyNpc> current, Map<String, ConfigurationNode> broken) {
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            YamlConfigurationLoader loader = loader(file);
            ConfigurationNode root = loader.createNode();
            root.node("refresh-seconds").set(settings.refreshSeconds());
            root.node("click-cooldown-millis").set(settings.clickCooldownMillis());
            root.node("fallback-entity").set(settings.fallbackEntity());
            root.node("look-at-players", "enabled").set(settings.lookAtPlayers());
            root.node("look-at-players", "radius").set(settings.lookRadius());
            ConfigurationNode hologram = root.node("hologram");
            hologram.node("lines").setList(String.class, settings.lines());
            hologram.node("offset").set(settings.offset());
            hologram.node("billboard").set(settings.display().billboard());
            hologram.node("background").set(settings.display().background());
            hologram.node("shadow").set(settings.display().shadow());
            hologram.node("line-width").set(settings.display().lineWidth());
            hologram.node("scale").set(settings.display().scale());
            if (current.isEmpty() && broken.isEmpty()) {
                root.node("npcs").set(Map.of());
            }
            for (LobbyNpc npc : current.values()) {
                write(root.node("npcs", npc.id()), npc);
            }
            for (Map.Entry<String, ConfigurationNode> entry : broken.entrySet()) {
                root.node("npcs", entry.getKey()).from(entry.getValue());
            }
            numbers.writeBack(root);
            YamlFiles.save(file, root);
            YamlComments.apply(file, HEADER, COMMENTS);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Settings settings(ConfigurationNode root, KeptNumbers numbers, List<String> warnings) {
        Settings defaults = Settings.DEFAULT;
        ConfigurationNode hologram = root.node("hologram");
        LeaderboardsFile.Display display = new LeaderboardsFile.Display(
                hologram.node("billboard").getString(DEFAULT_DISPLAY.billboard()),
                hologram.node("background").getString(DEFAULT_DISPLAY.background()),
                hologram.node("shadow").getBoolean(DEFAULT_DISPLAY.shadow()),
                numbers.whole(hologram.node("line-width"), DEFAULT_DISPLAY.lineWidth()),
                numbers.decimal(hologram.node("scale"), DEFAULT_DISPLAY.scale()));
        ConfigurationNode linesNode = hologram.node("lines");
        List<String> lines = linesNode.virtual() ? defaults.lines()
                : strings(linesNode, "hologram.lines", warnings);
        String fallback = root.node("fallback-entity").getString(defaults.fallbackEntity());
        if (!NpcBodyType.wellFormed(fallback)) {
            warnings.add("fallback-entity: '" + fallback + "' is no entity type, using " + NpcBodyType.ARMOR_STAND);
            fallback = NpcBodyType.ARMOR_STAND;
        }
        return new Settings(numbers.whole(root.node("refresh-seconds"), defaults.refreshSeconds()),
                numbers.whole(root.node("click-cooldown-millis"), defaults.clickCooldownMillis()),
                fallback,
                root.node("look-at-players", "enabled").getBoolean(defaults.lookAtPlayers()),
                numbers.decimal(root.node("look-at-players", "radius"), defaults.lookRadius()),
                lines,
                numbers.decimal(hologram.node("offset"), defaults.offset()),
                display);
    }

    private static Optional<LobbyNpc> npc(String id, ConfigurationNode node, List<String> warnings) {
        String path = "npcs." + id;
        String world = node.node("world").getString("");
        boolean placed = !node.node("x").virtual() && !node.node("y").virtual() && !node.node("z").virtual();
        if (!LobbyNpc.validId(id) || world.isBlank() || !placed) {
            warnings.add(path + " needs an id of letters, digits and dashes, a world and x, y and z; it is skipped "
                    + "and stays in the file");
            return Optional.empty();
        }
        String group = node.node("group").getString("").strip();
        if (group.chars().anyMatch(Character::isWhitespace)) {
            warnings.add(path + ".group: '" + group + "' is no group name, the NPC shows no numbers");
            group = "";
        }
        String entity = node.node("entity").getString("");
        if (!NpcBodyType.wellFormed(entity)) {
            warnings.add(path + ".entity: '" + entity + "' is no entity type and is ignored");
        }
        String pose = node.node("pose").getString("");
        if (NpcBodyType.pose(pose).isEmpty()) {
            warnings.add(path + ".pose: '" + pose + "' is unknown, use standing, crouching, swimming, fall_flying "
                    + "or sleeping");
        }
        double yaw = KeptNumbers.decimalOrNaN(node.node("yaw"), 0.0);
        double pitch = KeptNumbers.decimalOrNaN(node.node("pitch"), 0.0);
        if (Double.isNaN(yaw) || Double.isNaN(pitch)) {
            warnings.add(path + ": yaw and pitch must be numbers; it is skipped and stays in the file");
            return Optional.empty();
        }
        try {
            LobbyNpc.Position position = new LobbyNpc.Position(world, node.node("x").getDouble(Double.NaN),
                    node.node("y").getDouble(Double.NaN), node.node("z").getDouble(Double.NaN),
                    (float) yaw, (float) pitch);
            return Optional.of(new LobbyNpc(id, position, group, node.node("name").getString(""),
                    skin(node.node("skin"), path, warnings), entity, pose,
                    node.node("look-at-players").getBoolean(true), equipment(node.node("equipment"), path, warnings),
                    lines(node.node("lines"), path, warnings), actions(node.node("actions"), path, warnings)));
        } catch (IllegalArgumentException e) {
            warnings.add(path + ": " + e.getMessage() + "; it is skipped and stays in the file");
            return Optional.empty();
        }
    }

    private static LobbyNpc.Skin skin(ConfigurationNode node, String path, List<String> warnings) {
        if (node.virtual()) {
            return LobbyNpc.Skin.NONE;
        }
        if (!node.isMap()) {
            String player = node.getString("").strip();
            if (!player.isEmpty() && !NpcArguments.PLAYER_NAME.matcher(player).matches()) {
                warnings.add(path + ".skin: '" + player + "' is no player name");
            }
            return LobbyNpc.Skin.player(player);
        }
        String player = node.node("player").getString("").strip();
        String value = node.node("value").getString("").strip();
        if (!player.isEmpty() && !NpcArguments.PLAYER_NAME.matcher(player).matches()) {
            warnings.add(path + ".skin.player: '" + player + "' is no player name");
        }
        if (!value.isEmpty() && SkinTextures.parse(value).isEmpty()) {
            warnings.add(path + ".skin.value: is no skin texture of Mojang, the NPC shows the default skin");
        }
        return new LobbyNpc.Skin(player, value, node.node("signature").getString(""));
    }

    private static Map<String, String> equipment(ConfigurationNode node, String path, List<String> warnings) {
        Map<String, String> equipment = new LinkedHashMap<>();
        if (!node.virtual() && !node.isMap() && !node.getString("").isBlank()) {
            warnings.add(path + ".equipment: expected slots with item names such as hand: DIAMOND_SWORD");
        }
        for (Map.Entry<Object, ? extends ConfigurationNode> entry : node.childrenMap().entrySet()) {
            String slot = entry.getKey().toString();
            String material = entry.getValue().getString("");
            if (NpcBodyType.slot(slot).isEmpty()) {
                warnings.add(path + ".equipment." + slot + ": unknown slot, use head, chest, legs, feet, hand or "
                        + "off-hand");
            }
            if (!material.isBlank()) {
                equipment.put(slot, material);
            }
        }
        return equipment;
    }

    private static Map<String, List<String>> lines(ConfigurationNode node, String path, List<String> warnings) {
        Map<String, List<String>> lines = new LinkedHashMap<>();
        if (node.virtual()) {
            return lines;
        }
        if (!node.isMap()) {
            List<String> every = strings(node, path + ".lines", warnings);
            if (!every.isEmpty()) {
                lines.put(LobbyNpc.EVERY_LANGUAGE, every);
            }
            return lines;
        }
        for (Map.Entry<Object, ? extends ConfigurationNode> entry : node.childrenMap().entrySet()) {
            String key = entry.getKey().toString();
            try {
                String language = OTHER_LANGUAGES.equalsIgnoreCase(key.strip()) ? LobbyNpc.EVERY_LANGUAGE
                        : LobbyNpc.language(key);
                List<String> list = strings(entry.getValue(), path + ".lines." + key, warnings);
                if (!list.isEmpty()) {
                    lines.put(language, list);
                }
            } catch (IllegalArgumentException e) {
                warnings.add(path + ".lines." + key + ": " + e.getMessage() + ", these lines are left out");
            }
        }
        return lines;
    }

    private static Map<LobbyNpcClick, List<String>> actions(ConfigurationNode node, String path,
                                                            List<String> warnings) {
        Map<LobbyNpcClick, List<String>> actions = new EnumMap<>(LobbyNpcClick.class);
        if (node.virtual()) {
            return actions;
        }
        if (node.isList() || (!node.isMap() && node.getString() != null)) {
            actions.put(LobbyNpcClick.RIGHT_CLICK, checked(path + ".actions",
                    strings(node, path + ".actions", warnings), warnings));
            return actions;
        }
        for (Map.Entry<Object, ? extends ConfigurationNode> entry : node.childrenMap().entrySet()) {
            String key = entry.getKey().toString();
            Optional<LobbyNpcClick> click = LobbyNpcClick.byId(key);
            if (click.isEmpty()) {
                warnings.add(path + ".actions." + key + ": unknown click, use right-click, left-click, "
                        + "shift-right-click or shift-left-click");
                continue;
            }
            String clickPath = path + ".actions." + key;
            actions.put(click.get(), checked(clickPath, strings(entry.getValue(), clickPath, warnings), warnings));
        }
        return actions;
    }

    private static List<String> checked(String path, List<String> raws, List<String> warnings) {
        for (String raw : raws) {
            try {
                ItemAction.parse(raw);
            } catch (IllegalArgumentException e) {
                warnings.add(path + ": " + e.getMessage() + ", the action is ignored");
            }
        }
        return raws;
    }

    private static List<String> strings(ConfigurationNode node, String path, List<String> warnings) {
        if (node.virtual()) {
            return List.of();
        }
        if (!node.isList()) {
            Optional<String> single = text(node);
            if (single.isEmpty()) {
                warnings.add(path + ": expected a text or a list of texts, put the value in quotes");
            }
            return single.filter(value -> !value.isBlank()).map(List::of).orElse(List.of());
        }
        List<String> values = new ArrayList<>();
        List<? extends ConfigurationNode> children = node.childrenList();
        for (int index = 0; index < children.size(); index++) {
            Optional<String> value = text(children.get(index));
            if (value.isPresent()) {
                values.add(value.get());
            } else {
                warnings.add(path + " entry " + (index + 1) + ": could not be read, put the whole entry in quotes");
            }
        }
        return values;
    }

    private static Optional<String> text(ConfigurationNode node) {
        if (node.isMap()) {
            Map<Object, ? extends ConfigurationNode> children = node.childrenMap();
            if (children.size() != 1) {
                return Optional.empty();
            }
            Map.Entry<Object, ? extends ConfigurationNode> entry = children.entrySet().iterator().next();
            String value = entry.getValue().getString();
            return value == null ? Optional.empty() : Optional.of(entry.getKey() + ": " + value);
        }
        return Optional.ofNullable(node.getString());
    }

    private static void write(ConfigurationNode node, LobbyNpc npc) throws SerializationException {
        LobbyNpc.Position position = npc.position();
        node.node("world").set(position.world());
        node.node("x").set(round(position.x()));
        node.node("y").set(round(position.y()));
        node.node("z").set(round(position.z()));
        node.node("yaw").set(round(position.yaw()));
        node.node("pitch").set(round(position.pitch()));
        node.node("group").set(npc.group());
        node.node("name").set(npc.name());
        node.node("skin", "player").set(npc.skin().player());
        node.node("skin", "value").set(npc.skin().value());
        node.node("skin", "signature").set(npc.skin().signature());
        node.node("entity").set(npc.entity());
        node.node("pose").set(npc.pose());
        node.node("look-at-players").set(npc.lookAtPlayers());
        if (npc.equipment().isEmpty()) {
            node.node("equipment").set(Map.of());
        }
        for (Map.Entry<String, String> entry : npc.equipment().entrySet()) {
            node.node("equipment", entry.getKey()).set(entry.getValue());
        }
        Map<String, List<String>> lines = npc.lines();
        if (lines.isEmpty()) {
            node.node("lines").setList(String.class, List.of());
        } else if (lines.size() == 1 && lines.containsKey(LobbyNpc.EVERY_LANGUAGE)) {
            node.node("lines").setList(String.class, lines.get(LobbyNpc.EVERY_LANGUAGE));
        } else {
            for (Map.Entry<String, List<String>> entry : lines.entrySet()) {
                String language = entry.getKey().isEmpty() ? OTHER_LANGUAGES : entry.getKey();
                node.node("lines", language).setList(String.class, entry.getValue());
            }
        }
        if (npc.actions().isEmpty()) {
            node.node("actions").set(Map.of());
        }
        for (Map.Entry<LobbyNpcClick, List<String>> entry : npc.actions().entrySet()) {
            node.node("actions", entry.getKey().id()).setList(String.class, entry.getValue());
        }
    }

    private static double round(double value) {
        return Math.round(value * 100.0d) / 100.0d;
    }

    private static YamlConfigurationLoader loader(Path file) {
        return YamlConfigurationLoader.builder()
                .path(file)
                .nodeStyle(NodeStyle.BLOCK)
                .indent(2)
                .build();
    }

    private static List<String> header() {
        List<String> lines = new ArrayList<>(List.of(
                "NPCs in the lobby: player figures with a floating text that send players to a server group.",
                "Place them with /lobbynpc create <id> [group] where you stand and look, then use /lobbynpc move,",
                "skin, name, remove and list. Actions, lines and equipment are changed here, /lobbynpc reload",
                "applies them. On 1.21.9 and newer an NPC is a mannequin with a player skin, older servers use",
                "fallback-entity. Every player reads the floating text in his own language, the default texts",
                "are lobby.npc.* in the PrismarinCore messages files.",
                ""));
        lines.addAll(YamlComments.TEXT_HELP);
        return List.copyOf(lines);
    }

    private static Map<String, List<String>> comments() {
        Map<String, List<String>> comments = new LinkedHashMap<>();
        comments.put("refresh-seconds", List.of("How often the floating text shows new numbers, 1 to 300."));
        comments.put("click-cooldown-millis", List.of(
                "Time a player waits between two NPC clicks, 200 to 10000 milliseconds."));
        comments.put("fallback-entity", List.of(
                "Servers before 1.21.9 have no mannequins. Their NPCs use this living entity instead:",
                "armor_stand wears the skin as a player head, villager or zombie work as well."));
        comments.put("look-at-players", List.of("NPCs turn their head to the nearest player."));
        comments.put("look-at-players.enabled", List.of(
                "false keeps every NPC still. look-at-players of a single NPC switches it off for that one."));
        comments.put("look-at-players.radius", List.of("How close a player has to be, 1 to 32 blocks."));
        comments.put("hologram", List.of("Floating text above every NPC, one per language in use."));
        comments.put("hologram.lines", List.of(
                "Lines of every NPC without own lines, as message keys of the messages files or as texts.",
                "%name%, %group%, %online%, %joinable%, %state% and %queue% are filled in. A line is left out",
                "while a placeholder in it has nothing to show: %queue% while nobody waits, the numbers of the",
                "group on an NPC without group, %name% on an NPC without name and group."));
        comments.put("hologram.offset", List.of("Gap in blocks between the head of the NPC and the lowest line."));
        comments.put("hologram.billboard", List.of(
                "center turns the text towards every player, fixed keeps the direction of the NPC,",
                "vertical and horizontal turn it around one axis only."));
        comments.put("hologram.background", List.of(
                "Background colour as #AARRGGBB (alpha first) or #RRGGBB, default for the grey Minecraft",
                "background, none for no background."));
        comments.put("hologram.shadow", List.of("Shadow behind the letters."));
        comments.put("hologram.line-width", List.of("Width in pixels after which a line wraps."));
        comments.put("hologram.scale", List.of("Size of the text, 1.0 is normal."));
        comments.put("npcs", List.of(
                "Written by /lobbynpc. group: the servers.yml group whose numbers the text shows. name: %name% in",
                "the text, empty shows the display name of the group. skin: set by /lobbynpc skin, a player name",
                "in skin.player alone is fetched on the next start. entity: empty for a mannequin or a living",
                "entity type such as villager. pose: standing, crouching, swimming, fall_flying or sleeping, only",
                "for mannequins. equipment: head, chest, legs, feet, hand or off-hand with an item name.",
                "lines: own lines instead of hologram.lines, one list for every language or one list per",
                "language (de, en, ...) with default for all other languages. actions: like custom-items in",
                "config.yml, per right-click, left-click, shift-right-click and shift-left-click; a plain list",
                "means right click."));
        return Map.copyOf(comments);
    }
}

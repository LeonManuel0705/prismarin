// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.importer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

public final class EssentialsFiles {

    static final String BROKEN_PLACE = "the position is incomplete or broken";

    private static final String SUFFIX = ".yml";
    private static final String DEFAULT_SPAWN = "default";
    private static final double WORLD_LIMIT = 30_000_000;
    private static final Pattern UUID_TEXT = Pattern.compile("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}");

    public enum WarpPermissions {
        OFF,
        ON,
        UNKNOWN
    }

    public record Place(String world, String worldName, double x, double y, double z, float yaw, float pitch) {
    }

    public record Problem(String entry, String reason) {
    }

    public record HomeEntry(String name, Place place) {
    }

    public record WarpEntry(String name, Place place, Optional<UUID> owner) {

        public String key() {
            return name.toLowerCase(Locale.ROOT);
        }
    }

    public record UserFile(Optional<UUID> owner, String playerName, List<HomeEntry> homes, List<Problem> problems) {

        public String label() {
            String id = owner.map(UUID::toString).orElse("?");
            return playerName.isEmpty() ? id : id + " (" + playerName + ")";
        }
    }

    public record WarpFiles(List<WarpEntry> warps, List<Problem> problems) {
    }

    public record SpawnFile(Optional<Place> spawn, boolean broken, List<Problem> problems) {
    }

    private final Path folder;

    public EssentialsFiles(Path folder) {
        this.folder = folder;
    }

    public Path folder() {
        return folder;
    }

    public boolean present() {
        return Files.isDirectory(folder);
    }

    public List<Path> users() {
        return files(folder.resolve("userdata"));
    }

    public UserFile user(Path file) {
        String name = file.getFileName().toString();
        Optional<UUID> owner = uuid(name.substring(0, name.length() - SUFFIX.length()));
        if (owner.isEmpty()) {
            return new UserFile(owner, "", List.of(), List.of(new Problem(name, "the file name is no player id")));
        }
        ConfigurationNode root;
        try {
            root = read(file);
        } catch (IOException e) {
            return new UserFile(owner, "", List.of(), List.of(new Problem(name, unreadable(e))));
        }
        if (Boolean.TRUE.equals(bool(root.node("npc")))) {
            return new UserFile(owner, "", List.of(), List.of());
        }
        String player = text(root.node("last-account-name"));
        if (player.isEmpty()) {
            player = text(root.node("lastAccountName"));
        }
        List<HomeEntry> homes = new ArrayList<>();
        List<Problem> problems = new ArrayList<>();
        ConfigurationNode entries = root.node("homes");
        if (!entries.empty() && !entries.isMap()) {
            problems.add(new Problem(name, "homes is no list of homes"));
        }
        for (Map.Entry<Object, ? extends ConfigurationNode> entry : entries.childrenMap().entrySet()) {
            String home = entry.getKey().toString();
            place(entry.getValue()).ifPresentOrElse(place -> homes.add(new HomeEntry(home, place)),
                    () -> problems.add(new Problem(home, BROKEN_PLACE)));
        }
        if (root.node("home", "worlds").isMap()) {
            problems.add(new Problem(name, "the homes are in the old format, start a current EssentialsX once"));
        }
        return new UserFile(owner, player, List.copyOf(homes), List.copyOf(problems));
    }

    public WarpFiles warps() {
        List<WarpEntry> warps = new ArrayList<>();
        List<Problem> problems = new ArrayList<>();
        Set<String> known = new HashSet<>();
        for (Path file : files(folder.resolve("warps"))) {
            String fileName = file.getFileName().toString();
            ConfigurationNode root;
            try {
                root = read(file);
            } catch (IOException e) {
                problems.add(new Problem(fileName, unreadable(e)));
                continue;
            }
            String name = text(root.node("name"));
            Optional<Place> place = place(root);
            if (name.isEmpty()) {
                problems.add(new Problem(fileName, "the warp has no name"));
            } else if (place.isEmpty()) {
                problems.add(new Problem(name, BROKEN_PLACE));
            } else if (!known.add(name.toLowerCase(Locale.ROOT))) {
                problems.add(new Problem(name, "another file holds a warp with the same name"));
            } else {
                warps.add(new WarpEntry(name, place.get(), uuid(text(root.node("lastowner")))));
            }
        }
        return new WarpFiles(List.copyOf(warps), List.copyOf(problems));
    }

    public WarpPermissions warpPermissions() {
        Path file = folder.resolve("config.yml");
        if (Files.notExists(file)) {
            return WarpPermissions.UNKNOWN;
        }
        try {
            ConfigurationNode node = read(file).node("per-warp-permission");
            if (node.raw() == null) {
                return WarpPermissions.OFF;
            }
            Boolean value = bool(node);
            return value == null ? WarpPermissions.UNKNOWN : value ? WarpPermissions.ON : WarpPermissions.OFF;
        } catch (IOException e) {
            return WarpPermissions.UNKNOWN;
        }
    }

    public SpawnFile spawn() {
        Path file = folder.resolve("spawn.yml");
        if (Files.notExists(file)) {
            return new SpawnFile(Optional.empty(), false, List.of());
        }
        ConfigurationNode root;
        try {
            root = read(file);
        } catch (IOException e) {
            return new SpawnFile(Optional.empty(), true, List.of(new Problem("spawn.yml", unreadable(e))));
        }
        Optional<Place> spawn = Optional.empty();
        boolean broken = false;
        List<Problem> problems = new ArrayList<>();
        for (Map.Entry<Object, ? extends ConfigurationNode> entry : root.node("spawns").childrenMap().entrySet()) {
            String group = entry.getKey().toString();
            if (!group.equalsIgnoreCase(DEFAULT_SPAWN)) {
                problems.add(new Problem(group, "only the default spawn is imported"));
                continue;
            }
            spawn = place(entry.getValue());
            broken = spawn.isEmpty();
            if (broken) {
                problems.add(new Problem(group, BROKEN_PLACE));
            }
        }
        return new SpawnFile(spawn, broken, List.copyOf(problems));
    }

    static Optional<UUID> uuid(String text) {
        return text != null && UUID_TEXT.matcher(text).matches() ? Optional.of(UUID.fromString(text))
                : Optional.empty();
    }

    private static Optional<Place> place(ConfigurationNode node) {
        String world = text(node.node("world"));
        String worldName = text(node.node("world-name"));
        Optional<Double> x = coordinate(node.node("x"));
        Optional<Double> y = coordinate(node.node("y"));
        Optional<Double> z = coordinate(node.node("z"));
        if (world.isEmpty() && worldName.isEmpty() || x.isEmpty() || y.isEmpty() || z.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new Place(world, worldName, x.get(), y.get(), z.get(), angle(node.node("yaw")),
                angle(node.node("pitch"))));
    }

    private static Optional<Double> coordinate(ConfigurationNode node) {
        return number(node).filter(value -> Math.abs(value) <= WORLD_LIMIT);
    }

    private static float angle(ConfigurationNode node) {
        float value = number(node).orElse(0d).floatValue();
        return Float.isFinite(value) ? value : 0f;
    }

    private static Optional<Double> number(ConfigurationNode node) {
        Object raw = node.raw();
        if (raw instanceof Number number) {
            return Optional.of(number.doubleValue()).filter(Double::isFinite);
        }
        try {
            return raw instanceof String text ? Optional.of(Double.valueOf(text.strip())).filter(Double::isFinite)
                    : Optional.empty();
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    private static String text(ConfigurationNode node) {
        Object raw = node.raw();
        return raw == null || raw instanceof Map<?, ?> || raw instanceof List<?> ? "" : raw.toString().strip();
    }

    private static Boolean bool(ConfigurationNode node) {
        return switch (text(node).toLowerCase(Locale.ROOT)) {
            case "true", "yes", "on" -> Boolean.TRUE;
            case "false", "no", "off" -> Boolean.FALSE;
            default -> null;
        };
    }

    private static ConfigurationNode read(Path file) throws IOException {
        try {
            return YamlConfigurationLoader.builder().path(file).build().load();
        } catch (RuntimeException e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    private static String unreadable(IOException error) {
        String message = String.valueOf(error.getMessage()).lines().findFirst().orElse("");
        return "the file cannot be read: " + message;
    }

    private static List<Path> files(Path directory) {
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(directory)) {
            return files.filter(file -> file.getFileName().toString().endsWith(SUFFIX))
                    .filter(Files::isRegularFile)
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

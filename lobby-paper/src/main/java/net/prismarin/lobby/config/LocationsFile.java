// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import net.prismarin.lobby.util.KeptNumbers;
import net.prismarin.shared.config.LastWorking;
import net.prismarin.shared.config.YamlComments;
import net.prismarin.shared.config.YamlFiles;
import net.prismarin.shared.platform.StartFailure;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

public final class LocationsFile {

    static final SpawnPoint SEEDED_SPAWN = new SpawnPoint("world", 0.5, 4.0, 0.5, 0.0f, 0.0f);
    static final double SEEDED_VOID_HEIGHT = 0.0;
    private static final List<String> HEADER = List.of(
            "Lobby spawns and void teleport heights per world.",
            "Written by /setspawn and /setvoid, you rarely need to edit this file by hand.");

    private final Path file;
    private final boolean readable;
    private final KeptNumbers numbers;
    private final List<String> warnings;
    private volatile Map<String, SpawnPoint> spawns;
    private volatile Map<String, Double> voidHeights;

    private LocationsFile(Path file, boolean readable, Map<String, SpawnPoint> spawns,
                          Map<String, Double> voidHeights, KeptNumbers numbers, List<String> warnings) {
        this.file = file;
        this.readable = readable;
        this.spawns = Collections.unmodifiableMap(new LinkedHashMap<>(spawns));
        this.voidHeights = Collections.unmodifiableMap(new LinkedHashMap<>(voidHeights));
        this.numbers = numbers;
        this.warnings = List.copyOf(warnings);
    }

    public static LocationsFile load(Path file) {
        List<String> warnings = new ArrayList<>();
        KeptNumbers numbers = new KeptNumbers(warnings);
        if (Files.notExists(file)) {
            return new LocationsFile(file, true, Map.of(), Map.of(), numbers, warnings);
        }
        Path source;
        try {
            source = LastWorking.choose(file, LastWorking.YAML);
        } catch (StartFailure e) {
            warnings.add(e.getMessage() + " No lobby spawn is known until it is corrected.");
            return new LocationsFile(file, false, Map.of(), Map.of(), numbers, warnings);
        }
        boolean readable = source.equals(file);
        try {
            ConfigurationNode root = loader(source).load();
            Map<String, SpawnPoint> spawns = new LinkedHashMap<>();
            for (Map.Entry<Object, ? extends ConfigurationNode> entry : root.node("spawns").childrenMap().entrySet()) {
                String world = entry.getKey().toString();
                spawns.put(world, read(world, entry.getValue(), numbers));
            }
            Map<String, Double> voidHeights = new LinkedHashMap<>();
            for (Map.Entry<Object, ? extends ConfigurationNode> entry
                    : root.node("void-heights").childrenMap().entrySet()) {
                String world = entry.getKey().toString();
                double height = numbers.decimal(entry.getValue(), Double.NaN, "void teleport stays off in " + world);
                if (!Double.isNaN(height)) {
                    voidHeights.put(world, height);
                }
            }
            ConfigurationNode legacy = root.node("spawn");
            boolean migrate = !legacy.virtual() || !root.node("void-teleport-y").virtual();
            if (!legacy.virtual()) {
                SpawnPoint old = read(legacy.node("world").getString("world"), legacy, numbers);
                numbers.forget("spawn");
                if (!old.equals(SEEDED_SPAWN)) {
                    spawns.putIfAbsent(old.world(), old);
                    ConfigurationNode legacyVoid = root.node("void-teleport-y");
                    double height = legacyVoid.getDouble(SEEDED_VOID_HEIGHT);
                    if (!legacyVoid.virtual() && height != SEEDED_VOID_HEIGHT) {
                        voidHeights.putIfAbsent(old.world(), height);
                    }
                }
            }
            LocationsFile locations = new LocationsFile(file, readable, spawns, voidHeights, numbers, warnings);
            if (readable && migrate) {
                locations.save();
            } else if (readable) {
                YamlComments.apply(file, HEADER, Map.of());
                LastWorking.remember(file);
            }
            return locations;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public synchronized void save() {
        if (!readable) {
            throw new IllegalStateException("the file on the disk is broken, correct it and restart first");
        }
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            YamlConfigurationLoader loader = loader(file);
            ConfigurationNode root = loader.createNode();
            for (Map.Entry<String, SpawnPoint> entry : spawns.entrySet()) {
                write(root.node("spawns", entry.getKey()), entry.getValue());
            }
            if (spawns.isEmpty()) {
                root.node("spawns").set(Map.of());
            }
            for (Map.Entry<String, Double> entry : voidHeights.entrySet()) {
                root.node("void-heights", entry.getKey()).set(entry.getValue());
            }
            if (voidHeights.isEmpty()) {
                root.node("void-heights").set(Map.of());
            }
            numbers.writeBack(root);
            YamlFiles.save(file, root);
            YamlComments.apply(file, HEADER, Map.of());
            LastWorking.remember(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public List<String> warnings() {
        return warnings;
    }

    public Map<String, SpawnPoint> spawns() {
        return spawns;
    }

    public Optional<SpawnPoint> spawn(String world) {
        return Optional.ofNullable(spawns.get(world));
    }

    public synchronized void spawn(SpawnPoint point) {
        Map<String, SpawnPoint> updated = new LinkedHashMap<>(spawns);
        updated.put(point.world(), point);
        spawns = Collections.unmodifiableMap(updated);
        numbers.forget("spawns", point.world());
    }

    public synchronized boolean removeSpawn(String world) {
        if (!spawns.containsKey(world)) {
            return false;
        }
        Map<String, SpawnPoint> updated = new LinkedHashMap<>(spawns);
        updated.remove(world);
        spawns = Collections.unmodifiableMap(updated);
        numbers.forget("spawns", world);
        return true;
    }

    public Map<String, Double> voidHeights() {
        return voidHeights;
    }

    public OptionalDouble voidHeight(String world) {
        Double height = voidHeights.get(world);
        return height == null ? OptionalDouble.empty() : OptionalDouble.of(height);
    }

    public synchronized void voidHeight(String world, OptionalDouble height) {
        Map<String, Double> updated = new LinkedHashMap<>(voidHeights);
        if (height.isPresent()) {
            updated.put(world, height.getAsDouble());
        } else {
            updated.remove(world);
        }
        voidHeights = Collections.unmodifiableMap(updated);
        numbers.forget("void-heights", world);
    }

    public Optional<String> firstSpawnWorld() {
        return spawns.keySet().stream().findFirst();
    }

    private static SpawnPoint read(String world, ConfigurationNode node, KeptNumbers numbers) {
        return new SpawnPoint(world,
                numbers.decimal(node.node("x"), 0.5),
                numbers.decimal(node.node("y"), 64.0),
                numbers.decimal(node.node("z"), 0.5),
                (float) numbers.decimal(node.node("yaw"), 0.0),
                (float) numbers.decimal(node.node("pitch"), 0.0));
    }

    private static void write(ConfigurationNode node, SpawnPoint point) throws SerializationException {
        node.node("x").set(point.x());
        node.node("y").set(point.y());
        node.node("z").set(point.z());
        node.node("yaw").set((double) point.yaw());
        node.node("pitch").set((double) point.pitch());
    }

    private static YamlConfigurationLoader loader(Path file) {
        return YamlConfigurationLoader.builder()
                .path(file)
                .nodeStyle(NodeStyle.BLOCK)
                .indent(2)
                .build();
    }
}

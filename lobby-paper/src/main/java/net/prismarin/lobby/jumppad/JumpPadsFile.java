// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.jumppad;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import net.prismarin.lobby.action.SoundSpec;
import net.prismarin.lobby.util.KeptNumbers;
import net.prismarin.shared.config.YamlComments;
import net.prismarin.shared.config.YamlFiles;
import net.prismarin.shared.config.YamlProblem;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

public final class JumpPadsFile {

    public static final String FILE_NAME = "jumppads.yml";

    static final int DEFAULT_COOLDOWN_MILLIS = 800;
    static final int DEFAULT_FALL_PROTECTION_SECONDS = 10;

    private static final String COMBINATIONS = "combinations";
    private static final String PADS = "pads";

    private static final int MAX_HORIZONTAL = 30_000_000;
    private static final int MIN_HEIGHT = -2048;
    private static final int MAX_HEIGHT = 2047;

    private static final List<String> HEADER = List.of(
            "Jump pads in the lobby: pressure plates that launch players forward and up.",
            "/jumppad create <id> [power] [height] turns the pressure plate you stand on, or look at up to five",
            "blocks away, into a pad that always launches in the direction you looked. Combinations below turn",
            "every plate of one kind on one block into a pad that launches where the player looks.",
            "power is the forward and height the upward speed, both from 0 to 3.9 (height 1.0 lifts about six",
            "blocks). sound is '<key> [volume] [pitch]' or empty, particle is '<name> [count]' or none.",
            "Pads only work in lobby worlds, never during a parkour run, and a launched player takes no fall damage.",
            "The texts are lobby.jump-pad.* in the PrismarinCore messages files.");

    private static final Map<String, List<String>> COMMENTS = Map.ofEntries(
            Map.entry("cooldown-millis", List.of("Time before the same player can be launched again.")),
            Map.entry("fall-protection-seconds", List.of(
                    "How long after a launch the landing does no fall damage.")),
            Map.entry("defaults", List.of(
                    "Values for new pads of /jumppad create and for combinations that leave a value out.")),
            Map.entry("combinations", List.of(
                    "Pads by block combination: a plate material on a block material. They ship switched off,",
                    "set enabled to true to use one.")),
            Map.entry("pads", List.of("Written by /jumppad create, yaw is the launch direction.")));

    private record Kept(String section, String key) {

        boolean pad(String id) {
            return section.equals(PADS) && key.toLowerCase(Locale.ROOT).equals(id);
        }
    }

    private final Path file;
    private final boolean readable;
    private final int cooldownMillis;
    private final int fallProtectionSeconds;
    private final JumpPadStyle defaults;
    private final List<JumpPadCombination> combinations;
    private final List<String> warnings;
    private final Map<Kept, ConfigurationNode> skipped;
    private final KeptNumbers numbers;
    private volatile Map<String, JumpPad> pads;

    private JumpPadsFile(Path file, boolean readable, int cooldownMillis, int fallProtectionSeconds,
                         JumpPadStyle defaults, List<JumpPadCombination> combinations, Map<String, JumpPad> pads,
                         Map<Kept, ConfigurationNode> skipped, KeptNumbers numbers, List<String> warnings) {
        this.file = file;
        this.readable = readable;
        this.cooldownMillis = cooldownMillis;
        this.fallProtectionSeconds = fallProtectionSeconds;
        this.defaults = defaults;
        this.combinations = List.copyOf(combinations);
        this.pads = Collections.unmodifiableMap(new LinkedHashMap<>(pads));
        this.skipped = new LinkedHashMap<>(skipped);
        this.numbers = numbers;
        this.warnings = new ArrayList<>(warnings);
    }

    public static JumpPadsFile load(Path file) {
        List<String> warnings = new ArrayList<>();
        YamlConfigurationLoader loader = loader(file);
        ConfigurationNode root;
        boolean fresh = !Files.exists(file);
        boolean readable = true;
        try {
            root = fresh ? loader.createNode() : loader.load();
        } catch (ConfigurateException e) {
            warnings.add(FILE_NAME + " could not be read, no pad works and the file is left alone until it is"
                    + " fixed and reloaded: " + YamlProblem.describe(e));
            root = loader.createNode();
            readable = false;
        }
        KeptNumbers numbers = new KeptNumbers(warnings);
        int cooldown = numbers.whole(root.node("cooldown-millis"), DEFAULT_COOLDOWN_MILLIS);
        if (cooldown < 0 || cooldown > 60_000) {
            warnings.add("cooldown-millis must be between 0 and 60000, using " + Math.clamp(cooldown, 0, 60_000));
            cooldown = Math.clamp(cooldown, 0, 60_000);
        }
        int protection = numbers.whole(root.node("fall-protection-seconds"), DEFAULT_FALL_PROTECTION_SECONDS);
        if (protection < 0 || protection > 120) {
            warnings.add("fall-protection-seconds must be between 0 and 120, using " + Math.clamp(protection, 0, 120));
            protection = Math.clamp(protection, 0, 120);
        }
        JumpPadStyle defaults = style(root.node("defaults"), "defaults", JumpPadStyle.DEFAULT, warnings);
        List<JumpPadCombination> combinations = new ArrayList<>();
        Map<Kept, ConfigurationNode> skipped = new LinkedHashMap<>();
        if (fresh && readable) {
            combinations.add(new JumpPadCombination("slime", false, "LIGHT_WEIGHTED_PRESSURE_PLATE", "SLIME_BLOCK",
                    defaults.withLaunch(1.6, 1.2)));
        }
        for (Map.Entry<Object, ? extends ConfigurationNode> entry : root.node(COMBINATIONS).childrenMap()
                .entrySet()) {
            String key = entry.getKey().toString();
            ConfigurationNode original = entry.getValue().copy();
            Optional<JumpPadCombination> combination = combination(key, entry.getValue(), defaults, warnings);
            if (combination.isEmpty()) {
                warnings.add("combinations." + key + " is skipped until it is fixed, it stays in " + FILE_NAME
                        + " as it is");
                skipped.put(new Kept(COMBINATIONS, key), original);
                continue;
            }
            combinations.add(combination.get());
        }
        Map<String, JumpPad> pads = new LinkedHashMap<>();
        for (Map.Entry<Object, ? extends ConfigurationNode> entry : root.node(PADS).childrenMap().entrySet()) {
            String key = entry.getKey().toString();
            ConfigurationNode original = entry.getValue().copy();
            Optional<JumpPad> pad = pad(key, entry.getValue(), defaults, warnings);
            if (pad.isEmpty() || pads.containsKey(pad.get().id())) {
                if (pad.isPresent()) {
                    warnings.add("pads." + key + " uses the id " + pad.get().id() + " a second time");
                }
                warnings.add("pads." + key + " is skipped until it is fixed, it stays in " + FILE_NAME + " as it is");
                skipped.put(new Kept(PADS, key), original);
                continue;
            }
            pads.put(pad.get().id(), pad.get());
        }
        JumpPadsFile loaded = new JumpPadsFile(file, readable, cooldown, protection, defaults, combinations, pads,
                skipped, numbers, warnings);
        if (readable) {
            try {
                loaded.save();
            } catch (UncheckedIOException e) {
                loaded.warnings.add(FILE_NAME + " could not be written: " + e.getMessage());
            }
        }
        return loaded;
    }

    public Path path() {
        return file;
    }

    public boolean readable() {
        return readable;
    }

    public int cooldownMillis() {
        return cooldownMillis;
    }

    public int fallProtectionSeconds() {
        return fallProtectionSeconds;
    }

    public JumpPadStyle defaults() {
        return defaults;
    }

    public List<JumpPadCombination> combinations() {
        return combinations;
    }

    public List<String> warnings() {
        return List.copyOf(warnings);
    }

    public List<JumpPad> pads() {
        return List.copyOf(pads.values());
    }

    public Optional<JumpPad> pad(String id) {
        return id == null ? Optional.empty() : Optional.ofNullable(pads.get(id.toLowerCase(Locale.ROOT)));
    }

    public synchronized boolean taken(String id) {
        if (id == null) {
            return false;
        }
        String normalized = id.toLowerCase(Locale.ROOT);
        return pads.containsKey(normalized) || skipped.keySet().stream().anyMatch(kept -> kept.pad(normalized));
    }

    public synchronized void put(JumpPad pad) {
        Map<String, JumpPad> updated = new LinkedHashMap<>(pads);
        updated.put(pad.id(), pad);
        skipped.keySet().removeIf(kept -> kept.pad(pad.id()));
        pads = Collections.unmodifiableMap(updated);
    }

    public synchronized boolean remove(String id) {
        if (id == null) {
            return false;
        }
        String normalized = id.toLowerCase(Locale.ROOT);
        boolean removed = skipped.keySet().removeIf(kept -> kept.pad(normalized));
        if (pads.containsKey(normalized)) {
            Map<String, JumpPad> updated = new LinkedHashMap<>(pads);
            updated.remove(normalized);
            pads = Collections.unmodifiableMap(updated);
            removed = true;
        }
        return removed;
    }

    public synchronized void save() {
        if (!readable) {
            return;
        }
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            YamlConfigurationLoader loader = loader(file);
            ConfigurationNode root = loader.createNode();
            root.node("cooldown-millis").set(cooldownMillis);
            root.node("fall-protection-seconds").set(fallProtectionSeconds);
            writeStyle(root.node("defaults"), defaults);
            if (combinations.isEmpty() && !keeps(COMBINATIONS)) {
                root.node(COMBINATIONS).set(Map.of());
            }
            for (JumpPadCombination combination : combinations) {
                ConfigurationNode node = root.node(COMBINATIONS, combination.id());
                node.node("enabled").set(combination.enabled());
                node.node("plate").set(combination.plate());
                node.node("block").set(combination.block());
                writeStyle(node, combination.style());
            }
            if (pads.isEmpty() && !keeps(PADS)) {
                root.node(PADS).set(Map.of());
            }
            for (JumpPad pad : pads.values()) {
                ConfigurationNode node = root.node(PADS, pad.id());
                node.node("world").set(pad.world());
                node.node("x").set(pad.x());
                node.node("y").set(pad.y());
                node.node("z").set(pad.z());
                node.node("yaw").set(pad.yaw());
                writeStyle(node, pad.style());
            }
            for (Map.Entry<Kept, ConfigurationNode> entry : skipped.entrySet()) {
                root.node(entry.getKey().section(), entry.getKey().key()).from(entry.getValue());
            }
            numbers.writeBack(root);
            YamlFiles.save(file, root);
            YamlComments.apply(file, HEADER, COMMENTS);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private boolean keeps(String section) {
        return skipped.keySet().stream().anyMatch(kept -> kept.section().equals(section));
    }

    private static Optional<JumpPadCombination> combination(String id, ConfigurationNode node, JumpPadStyle defaults,
                                                            List<String> warnings) {
        String path = "combinations." + id;
        String plate = node.node("plate").getString("");
        String block = node.node("block").getString("");
        if (!node.isMap() || plate.isBlank() || block.isBlank()) {
            warnings.add(path + " needs a plate and a block material and is left out");
            return Optional.empty();
        }
        return Optional.of(new JumpPadCombination(id, node.node("enabled").getBoolean(false), plate, block,
                style(node, path, defaults, warnings)));
    }

    private static Optional<JumpPad> pad(String id, ConfigurationNode node, JumpPadStyle defaults,
                                         List<String> warnings) {
        String path = "pads." + id;
        if (!JumpPad.validId(id)) {
            warnings.add(path + ": the id must match " + JumpPad.ID.pattern());
            return Optional.empty();
        }
        String world = node.node("world").getString("").strip();
        double x = number(node.node("x"));
        double y = number(node.node("y"));
        double z = number(node.node("z"));
        if (!node.isMap() || world.isEmpty() || Double.isNaN(x) || Double.isNaN(y) || Double.isNaN(z)) {
            warnings.add(path + " needs a world and the numbers x, y and z");
            return Optional.empty();
        }
        if (Math.abs(x) > MAX_HORIZONTAL || Math.abs(z) > MAX_HORIZONTAL || y < MIN_HEIGHT || y > MAX_HEIGHT) {
            warnings.add(path + " lies outside of the world");
            return Optional.empty();
        }
        double yaw = KeptNumbers.decimalOrNaN(node.node("yaw"), 0.0);
        if (Double.isNaN(yaw)) {
            warnings.add(path + ".yaw must be a number");
            return Optional.empty();
        }
        return Optional.of(new JumpPad(id, world, (int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z),
                (float) yaw, style(node, path, defaults, warnings)));
    }

    private static JumpPadStyle style(ConfigurationNode node, String path, JumpPadStyle fallback,
                                      List<String> warnings) {
        double power = launchValue(node.node("power"), path + ".power", fallback.power(), warnings);
        double height = launchValue(node.node("height"), path + ".height", fallback.height(), warnings);
        String sound = node.node("sound").getString(fallback.sound()).strip();
        if (!sound.isEmpty()) {
            try {
                SoundSpec.parse(sound);
            } catch (IllegalArgumentException e) {
                warnings.add(path + ".sound: " + e.getMessage() + ", using " + fallback.sound());
                sound = fallback.sound();
            }
        }
        String particle = node.node("particle").getString(fallback.particle()).strip();
        try {
            ParticleSpec.parse(particle);
        } catch (IllegalArgumentException e) {
            warnings.add(path + ".particle: " + e.getMessage() + ", using " + fallback.particle());
            particle = fallback.particle();
        }
        return new JumpPadStyle(power, height, sound, particle);
    }

    private static double launchValue(ConfigurationNode node, String path, double fallback, List<String> warnings) {
        if (node.virtual()) {
            return fallback;
        }
        double value = number(node);
        if (Double.isNaN(value) || value < 0.0 || value > JumpPadMath.MAX_SPEED) {
            warnings.add(path + " must be a number from 0 to " + JumpPadMath.MAX_SPEED + ", using "
                    + (Double.isNaN(value) ? fallback : JumpPadMath.limit(value)));
            return Double.isNaN(value) ? fallback : JumpPadMath.limit(value);
        }
        return value;
    }

    private static double number(ConfigurationNode node) {
        if (node.virtual()) {
            return Double.NaN;
        }
        double value = node.getDouble(Double.NaN);
        return Double.isFinite(value) ? value : Double.NaN;
    }

    private static void writeStyle(ConfigurationNode node, JumpPadStyle style) throws SerializationException {
        node.node("power").set(style.power());
        node.node("height").set(style.height());
        node.node("sound").set(style.sound());
        node.node("particle").set(style.particle().isEmpty() ? ParticleSpec.NONE : style.particle());
    }

    private static YamlConfigurationLoader loader(Path file) {
        return YamlConfigurationLoader.builder()
                .path(file)
                .nodeStyle(NodeStyle.BLOCK)
                .indent(2)
                .build();
    }
}

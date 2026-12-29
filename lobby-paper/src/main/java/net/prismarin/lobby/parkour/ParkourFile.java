// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.parkour;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalLong;
import java.util.TreeMap;
import net.prismarin.api.admin.NoticeText;
import net.prismarin.api.reward.Reward;
import net.prismarin.lobby.action.SoundSpec;
import net.prismarin.lobby.api.ParkourGoal;
import net.prismarin.lobby.util.KeptNumbers;
import net.prismarin.shared.config.YamlComments;
import net.prismarin.shared.config.YamlFiles;
import net.prismarin.shared.config.YamlProblem;
import net.prismarin.shared.reward.RewardConfig;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

public final class ParkourFile {

    public static final String FILE_NAME = "parkour.yml";

    private static final int HOTBAR_SLOTS = 9;
    private static final int MAX_HORIZONTAL = 30_000_000;
    private static final int MIN_HEIGHT = -2048;
    private static final int MAX_HEIGHT = 2047;
    private static final long MIN_GOAL_MILLIS = 1_000L;

    private static final List<String> HEADER = List.of(
            "Parkour courses in the lobby, built in game with /parkour. Nothing runs until a course has a start",
            "and a finish. /parkour create <id> starts a course in your world. Then stand on a pressure plate, or",
            "look at one up to five blocks away, and use /parkour setstart <id>, /parkour addcheckpoint <id> for",
            "every checkpoint in order and /parkour setfinish <id>. Players start by stepping on the start plate,",
            "the clock runs from the moment they step off it. Falling below fall-y or into the void brings them",
            "back to their last checkpoint. Flying, teleports, game mode and world changes, riptide launches and",
            "the blocked-effects end a run, ender pearls, elytra and mounts are blocked during it.",
            "Best times are the stat parkour.<id> (fastest first) and finishes the stat parkour.<id>.completions,",
            "so /stats and /leaderboard create <name> parkour.<id> show them. Best times, records and rewards need",
            "the stats module of PrismarinCore. The texts are lobby.parkour.* in the PrismarinCore messages files.");

    private static final Map<String, List<String>> COMMENTS = Map.ofEntries(
            Map.entry("timer-ticks", List.of(
                    "How often the clock in the action bar updates, in ticks (20 ticks are one second, 1 to 20).")),
            Map.entry("announce-records", List.of(
                    "Tells every player in the lobby worlds when someone sets a new course record.")),
            Map.entry("hologram", List.of(
                    "Floating text above the start plate with the course name and the record.",
                    "Switch it per course with hologram: true or false.")),
            Map.entry("hologram.height", List.of("Height above the start plate in blocks.")),
            Map.entry("hologram.background", List.of(
                    "Background colour as #AARRGGBB (alpha first) or #RRGGBB, default for the grey Minecraft",
                    "background, none for no background.")),
            Map.entry("items", List.of(
                    "Hotbar items during a run, the lobby items come back when it ends. Slots go from 0 to 8,",
                    "materials are item names, enabled: false leaves an item out.")),
            Map.entry("sounds", List.of("Sounds as '<key> [volume] [pitch]', an empty text plays nothing.")),
            Map.entry("blocked-effects", List.of(
                    "Potion effects that help on a course. A run does not start while one of them is active, and",
                    "getting one during a run ends it. Effect names such as jump_boost, levitation, slow_falling or",
                    "speed. Speed is not in the list on purpose, many lobbies give it to everyone.")),
            Map.entry("courses", List.of(
                    "Written by /parkour. name is one text or one text per language (en, de, ...), without a name",
                    "the id shows. fall-y is optional. Rewards are written by hand, all in the reward format of",
                    "daily-rewards.yml (currencies, xp, levels, commands, message, custom):",
                    "rewards.first is paid once, for the first finish of a player.",
                    "rewards.best is paid for a later new best time, at most once per player and course within",
                    "rewards.best-cooldown-hours (default 24, 1 to 8760), so running slowly first and then",
                    "improving step by step pays nothing extra.",
                    "rewards.goals maps a time to a reward, for example 1m30s, 45s, 45.5s or a number of",
                    "milliseconds. Each goal is paid once per player and course for the first run at or under",
                    "that time; one fast run pays every goal it reached.",
                    "A course with a mistake is skipped with a warning and stays in this file as it is.")));

    private final Path file;
    private final boolean readable;
    private final ParkourSettings settings;
    private final List<String> warnings;
    private final Map<String, ConfigurationNode> skipped;
    private final Map<String, ConfigurationNode> rewards;
    private final KeptNumbers numbers;
    private volatile Map<String, ParkourCourse> courses;

    private ParkourFile(Path file, boolean readable, ParkourSettings settings, Map<String, ParkourCourse> courses,
                        Map<String, ConfigurationNode> skipped, Map<String, ConfigurationNode> rewards,
                        KeptNumbers numbers, List<String> warnings) {
        this.file = file;
        this.readable = readable;
        this.settings = settings;
        this.courses = Collections.unmodifiableMap(new LinkedHashMap<>(courses));
        this.skipped = new LinkedHashMap<>(skipped);
        this.rewards = new LinkedHashMap<>(rewards);
        this.numbers = numbers;
        this.warnings = new ArrayList<>(warnings);
    }

    public static ParkourFile load(Path file) {
        List<String> warnings = new ArrayList<>();
        YamlConfigurationLoader loader = loader(file);
        ConfigurationNode root;
        boolean readable = true;
        try {
            root = Files.exists(file) ? loader.load() : loader.createNode();
        } catch (ConfigurateException e) {
            warnings.add(FILE_NAME + " could not be read, no course is loaded and the file is left alone until it"
                    + " is fixed and reloaded: " + YamlProblem.describe(e));
            root = loader.createNode();
            readable = false;
        }
        KeptNumbers numbers = new KeptNumbers(warnings);
        ParkourSettings settings = settings(root, numbers, warnings);
        Map<String, ParkourCourse> courses = new LinkedHashMap<>();
        Map<String, ConfigurationNode> skipped = new LinkedHashMap<>();
        Map<String, ConfigurationNode> rewards = new LinkedHashMap<>();
        for (Map.Entry<Object, ? extends ConfigurationNode> entry : root.node("courses").childrenMap().entrySet()) {
            String key = entry.getKey().toString();
            ConfigurationNode node = entry.getValue();
            ConfigurationNode original = node.copy();
            Optional<ParkourCourse> course = course(key, node, warnings);
            if (course.isEmpty() || courses.containsKey(course.get().id())) {
                if (course.isPresent()) {
                    warnings.add("courses." + key + " uses the id " + course.get().id() + " a second time");
                }
                warnings.add("courses." + key + " is skipped until it is fixed, it stays in " + FILE_NAME
                        + " as it is");
                skipped.put(key, original);
                continue;
            }
            courses.put(course.get().id(), course.get());
            ConfigurationNode reward = original.node("rewards");
            if (!reward.virtual()) {
                rewards.put(course.get().id(), reward.copy());
            }
        }
        ParkourFile loaded = new ParkourFile(file, readable, settings, courses, skipped, rewards, numbers, warnings);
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

    public ParkourSettings settings() {
        return settings;
    }

    public List<String> warnings() {
        return List.copyOf(warnings);
    }

    public List<ParkourCourse> courses() {
        return List.copyOf(courses.values());
    }

    public Optional<ParkourCourse> course(String id) {
        return id == null ? Optional.empty() : Optional.ofNullable(courses.get(id.toLowerCase(Locale.ROOT)));
    }

    public synchronized boolean taken(String id) {
        if (id == null) {
            return false;
        }
        String normalized = id.toLowerCase(Locale.ROOT);
        return courses.containsKey(normalized) || skipped.keySet().stream()
                .anyMatch(key -> key.toLowerCase(Locale.ROOT).equals(normalized));
    }

    public synchronized void put(ParkourCourse course) {
        Map<String, ParkourCourse> updated = new LinkedHashMap<>(courses);
        updated.put(course.id(), course);
        skipped.keySet().removeIf(key -> key.toLowerCase(Locale.ROOT).equals(course.id()));
        courses = Collections.unmodifiableMap(updated);
    }

    public synchronized boolean remove(String id) {
        if (id == null) {
            return false;
        }
        String normalized = id.toLowerCase(Locale.ROOT);
        boolean removed = skipped.keySet().removeIf(key -> key.toLowerCase(Locale.ROOT).equals(normalized));
        if (courses.containsKey(normalized)) {
            Map<String, ParkourCourse> updated = new LinkedHashMap<>(courses);
            updated.remove(normalized);
            courses = Collections.unmodifiableMap(updated);
            rewards.remove(normalized);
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
            root.node("timer-ticks").set(settings.timerTicks());
            root.node("announce-records").set(settings.announceRecords());
            root.node("hologram", "height").set(settings.hologram().height());
            root.node("hologram", "background").set(settings.hologram().background());
            for (ParkourSettings.Item item : settings.items()) {
                ConfigurationNode node = root.node("items", item.id());
                node.node("enabled").set(item.enabled());
                node.node("slot").set(item.slot());
                node.node("material").set(item.material());
            }
            for (String sound : ParkourSettings.SOUND_IDS) {
                root.node("sounds", sound).set(settings.sounds().getOrDefault(sound, ""));
            }
            root.node("blocked-effects").setList(String.class, settings.blockedEffects());
            if (courses.isEmpty() && skipped.isEmpty()) {
                root.node("courses").set(Map.of());
            }
            for (ParkourCourse course : courses.values()) {
                write(root.node("courses", course.id()), course, rewards.get(course.id()));
            }
            for (Map.Entry<String, ConfigurationNode> entry : skipped.entrySet()) {
                root.node("courses", entry.getKey()).from(entry.getValue());
            }
            numbers.writeBack(root);
            YamlFiles.save(file, root);
            YamlComments.apply(file, HEADER, COMMENTS);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static ParkourSettings settings(ConfigurationNode root, KeptNumbers numbers, List<String> warnings) {
        int timer = numbers.whole(root.node("timer-ticks"), ParkourSettings.DEFAULT_TIMER_TICKS);
        if (timer < 1 || timer > 20) {
            warnings.add("timer-ticks must be between 1 and 20, using " + Math.clamp(timer, 1, 20));
        }
        ParkourSettings.Hologram hologram = new ParkourSettings.Hologram(
                numbers.decimal(root.node("hologram", "height"), ParkourSettings.Hologram.DEFAULT.height()),
                root.node("hologram", "background").getString(ParkourSettings.Hologram.DEFAULT_BACKGROUND));
        List<ParkourSettings.Item> items = new ArrayList<>();
        Map<Integer, List<String>> slots = new TreeMap<>();
        for (ParkourSettings.Item fallback : ParkourSettings.DEFAULT_ITEMS) {
            ConfigurationNode node = root.node("items", fallback.id());
            int slot = numbers.whole(node.node("slot"), fallback.slot());
            if (slot < 0 || slot >= HOTBAR_SLOTS) {
                warnings.add("items." + fallback.id() + ".slot: " + slot + " is no hotbar slot (0-8), using "
                        + fallback.slot());
                slot = fallback.slot();
            }
            ParkourSettings.Item item = new ParkourSettings.Item(fallback.id(),
                    node.node("enabled").getBoolean(fallback.enabled()), slot,
                    node.node("material").getString(fallback.material()).strip());
            items.add(item);
            if (item.enabled()) {
                slots.computeIfAbsent(slot, key -> new ArrayList<>()).add(item.id());
            }
        }
        slots.forEach((slot, ids) -> {
            if (ids.size() > 1) {
                warnings.add("items: slot " + slot + " is used by " + String.join(", ", ids)
                        + ", the last one wins");
            }
        });
        Map<String, String> sounds = new LinkedHashMap<>();
        for (String id : ParkourSettings.SOUND_IDS) {
            String fallback = ParkourSettings.DEFAULT_SOUNDS.get(id);
            String text = root.node("sounds", id).getString(fallback).strip();
            if (!text.isEmpty()) {
                try {
                    SoundSpec.parse(text);
                } catch (IllegalArgumentException e) {
                    warnings.add("sounds." + id + ": " + e.getMessage() + ", using " + fallback);
                    text = fallback;
                }
            }
            sounds.put(id, text);
        }
        return new ParkourSettings(timer, root.node("announce-records").getBoolean(true), hologram, items, sounds,
                effects(root.node("blocked-effects"), warnings));
    }

    private static List<String> effects(ConfigurationNode node, List<String> warnings) {
        if (node.virtual()) {
            return ParkourEffects.DEFAULT_BLOCKED;
        }
        if (!node.isList() && !node.empty()) {
            warnings.add("blocked-effects must be a list of effect names, using "
                    + String.join(", ", ParkourEffects.DEFAULT_BLOCKED));
            return ParkourEffects.DEFAULT_BLOCKED;
        }
        List<String> effects = new ArrayList<>();
        for (ConfigurationNode entry : node.childrenList()) {
            String raw = entry.getString("");
            Optional<String> effect = ParkourEffects.normalize(raw);
            if (effect.isEmpty()) {
                warnings.add("blocked-effects: '" + raw + "' is no effect name such as jump_boost");
            } else if (!effects.contains(effect.get())) {
                effects.add(effect.get());
            }
        }
        return effects;
    }

    private static Optional<ParkourCourse> course(String key, ConfigurationNode node, List<String> warnings) {
        String path = "courses." + key;
        if (!ParkourCourse.validId(key)) {
            warnings.add(path + ": the id must match " + ParkourCourse.ID.pattern());
            return Optional.empty();
        }
        if (!node.isMap()) {
            warnings.add(path + " must be a section with world, start, checkpoints and finish");
            return Optional.empty();
        }
        List<String> problems = new ArrayList<>();
        String world = node.node("world").getString("").strip();
        if (world.isEmpty()) {
            problems.add(path + ".world is missing");
        }
        Optional<NoticeText> name = RewardConfig.text(node.node("name"), path + ".name", problems);
        Optional<ParkourPoint> start = optionalPoint(node.node("start"), path + ".start", problems);
        Optional<ParkourPoint> finish = optionalPoint(node.node("finish"), path + ".finish", problems);
        List<ParkourPoint> checkpoints = new ArrayList<>();
        ConfigurationNode list = node.node("checkpoints");
        if (!list.virtual() && !list.empty() && !list.isList()) {
            problems.add(path + ".checkpoints must be a list");
        }
        List<? extends ConfigurationNode> entries = list.childrenList();
        for (int index = 0; index < entries.size(); index++) {
            point(entries.get(index), path + ".checkpoints entry " + (index + 1), problems)
                    .ifPresent(checkpoints::add);
        }
        OptionalDouble fallY = OptionalDouble.empty();
        ConfigurationNode fall = node.node("fall-y");
        if (!fall.virtual() && !fall.empty()) {
            double value = fall.getDouble(Double.NaN);
            if (!Double.isFinite(value)) {
                problems.add(path + ".fall-y must be a number");
            } else {
                fallY = OptionalDouble.of(value);
            }
        }
        List<ParkourPoint> plates = new ArrayList<>();
        start.ifPresent(plates::add);
        plates.addAll(checkpoints);
        finish.ifPresent(plates::add);
        for (int first = 0; first < plates.size(); first++) {
            for (int second = first + 1; second < plates.size(); second++) {
                ParkourPoint plate = plates.get(first);
                if (plate.samePlate(plates.get(second))) {
                    problems.add(path + " uses the plate at " + plate.x() + " " + plate.y() + " " + plate.z()
                            + " twice");
                }
            }
        }
        if (!problems.isEmpty()) {
            warnings.addAll(problems);
            return Optional.empty();
        }
        return Optional.of(new ParkourCourse(key, name.orElse(null), world, start, checkpoints, finish, fallY,
                node.node("hologram").getBoolean(true), rewards(node.node("rewards"), path + ".rewards", warnings)));
    }

    private static ParkourRewards rewards(ConfigurationNode node, String path, List<String> warnings) {
        if (node.virtual() || node.empty()) {
            return ParkourRewards.NONE;
        }
        Reward first = RewardConfig.read(node.node("first"), path + ".first", warnings);
        Reward best = RewardConfig.read(node.node("best"), path + ".best", warnings);
        Duration cooldown = ParkourRewards.DEFAULT_BEST_COOLDOWN;
        ConfigurationNode hours = node.node("best-cooldown-hours");
        if (!hours.virtual()) {
            int value = hours.getInt(-1);
            long longest = ParkourRewards.MAX_BEST_COOLDOWN.toHours();
            if (value < 1 || value > longest) {
                warnings.add(path + ".best-cooldown-hours must be a whole number from 1 to " + longest
                        + ", using " + ParkourRewards.DEFAULT_BEST_COOLDOWN.toHours());
            } else {
                cooldown = Duration.ofHours(value);
            }
        }
        List<ParkourGoal> goals = new ArrayList<>();
        for (Map.Entry<Object, ? extends ConfigurationNode> entry : node.node("goals").childrenMap().entrySet()) {
            String time = entry.getKey().toString();
            String goalPath = path + ".goals." + time;
            OptionalLong millis = ParkourGoalTimes.parse(time);
            if (millis.isEmpty()) {
                warnings.add(goalPath + ": '" + time + "' is no time such as 1m30s, 45s or a number of milliseconds,"
                        + " the goal is left out");
                continue;
            }
            if (goals.stream().anyMatch(goal -> goal.timeMillis() == millis.getAsLong())) {
                warnings.add(goalPath + " is the same time as another goal and is left out");
                continue;
            }
            Reward reward = RewardConfig.read(entry.getValue(), goalPath, warnings);
            if (reward.isEmpty()) {
                warnings.add(goalPath + " has no reward and is left out");
                continue;
            }
            if (millis.getAsLong() < MIN_GOAL_MILLIS) {
                warnings.add(goalPath + " is only " + millis.getAsLong() + " milliseconds, write 45s or 1m30s for"
                        + " seconds and minutes");
            }
            goals.add(new ParkourGoal(millis.getAsLong(), reward));
        }
        return new ParkourRewards(first, best, cooldown, goals);
    }

    private static Optional<ParkourPoint> optionalPoint(ConfigurationNode node, String path, List<String> problems) {
        if (node.virtual() || node.empty()) {
            return Optional.empty();
        }
        return point(node, path, problems);
    }

    private static Optional<ParkourPoint> point(ConfigurationNode node, String path, List<String> problems) {
        double x = number(node.node("x"));
        double y = number(node.node("y"));
        double z = number(node.node("z"));
        if (!node.isMap() || Double.isNaN(x) || Double.isNaN(y) || Double.isNaN(z)) {
            problems.add(path + " needs the numbers x, y and z");
            return Optional.empty();
        }
        if (Math.abs(x) > MAX_HORIZONTAL || Math.abs(z) > MAX_HORIZONTAL || y < MIN_HEIGHT || y > MAX_HEIGHT) {
            problems.add(path + " lies outside of the world");
            return Optional.empty();
        }
        double yaw = KeptNumbers.decimalOrNaN(node.node("yaw"), 0.0);
        if (Double.isNaN(yaw)) {
            problems.add(path + ".yaw must be a number");
            return Optional.empty();
        }
        return Optional.of(new ParkourPoint((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z),
                (float) yaw));
    }

    private static double number(ConfigurationNode node) {
        if (node.virtual()) {
            return Double.NaN;
        }
        double value = node.getDouble(Double.NaN);
        return Double.isFinite(value) ? value : Double.NaN;
    }

    private static void write(ConfigurationNode node, ParkourCourse course, ConfigurationNode reward)
            throws SerializationException {
        if (course.named()) {
            RewardConfig.writeText(node.node("name"), course.name());
        }
        node.node("world").set(course.world());
        node.node("hologram").set(course.hologram());
        if (course.fallY().isPresent()) {
            node.node("fall-y").set(round(course.fallY().getAsDouble()));
        }
        if (course.start().isPresent()) {
            point(node.node("start"), course.start().get(), true);
        }
        ConfigurationNode list = node.node("checkpoints");
        if (course.checkpoints().isEmpty()) {
            list.raw(List.of());
        }
        for (ParkourPoint checkpoint : course.checkpoints()) {
            point(list.appendListNode(), checkpoint, true);
        }
        if (course.finish().isPresent()) {
            point(node.node("finish"), course.finish().get(), false);
        }
        if (reward != null) {
            node.node("rewards").from(reward);
        }
    }

    private static void point(ConfigurationNode node, ParkourPoint point, boolean facing)
            throws SerializationException {
        node.node("x").set(point.x());
        node.node("y").set(point.y());
        node.node("z").set(point.z());
        if (facing) {
            node.node("yaw").set(point.yaw());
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
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.mention;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;
import net.kyori.adventure.key.InvalidKeyException;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.prismarin.shared.config.YamlComments;
import net.prismarin.shared.config.YamlFiles;
import net.prismarin.shared.config.YamlProblem;
import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

public record MentionSettings(MentionRules rules, Duration cooldown, String highlight, Optional<Sound> sound,
                              boolean actionBar, List<String> problems) {

    public static final String FILE_NAME = "mentions.yml";

    static final int DEFAULT_MIN_LENGTH = 3;
    static final int DEFAULT_MAX_TARGETS = 5;
    static final int DEFAULT_COOLDOWN_SECONDS = 3;
    static final String DEFAULT_HIGHLIGHT = "<brand_accent><b>%mention%</b></brand_accent>";
    static final String DEFAULT_SOUND = "minecraft:block.note_block.pling";
    static final double DEFAULT_VOLUME = 0.8d;
    static final double DEFAULT_PITCH = 1.6d;
    static final String DEFAULT_WORD = "everyone";

    private static final int MAX_WORD_LENGTH = 32;
    private static final List<String> MENTION_TAGS = List.of("%mention%", "<mention>");

    private static final List<String> HEADER = Stream.concat(Stream.of(
            "Chat mentions. When a chat message contains the name of a player who gets the message, that player",
            "hears a sound and sees in the action bar who wrote it. With PRISMARIN's chat format (modules.chat)",
            "the name is also highlighted in the line, only in the view of the mentioned player.",
            "Names count as other players see them: a nicked player is found by the nick, never by the real name.",
            "Players turn mentions off for themselves with /mentions, modules.mentions in config.yml turns the",
            "feature off. Every server reads its own copy.",
            ""), YamlComments.TEXT_HELP.stream()).toList();

    private static final Map<String, List<String>> COMMENTS = Map.ofEntries(
            Map.entry("require-at", List.of(
                    "true: only @Name mentions a player. false: the name alone works too, as a whole word.")),
            Map.entry("min-length", List.of(
                    "Names shorter than this only count with @ in front, so short names do not fire on normal words.")),
            Map.entry("max-targets", List.of(
                    "Most players one message can mention by name. @everyone is not limited by it.")),
            Map.entry("cooldown-seconds", List.of(
                    "Seconds before the same writer can ping the same player again with sound and action bar.",
                    "The highlight still shows. 0 turns the cooldown off.")),
            Map.entry("highlight", List.of(
                    "How the name looks in the chat line of the mentioned player, %mention% is the name as written.",
                    "Empty turns the highlight off. Chat plugins that format the chat themselves keep their look.")),
            Map.entry("sound", List.of("Sound for the mentioned player. An empty key plays no sound.")),
            Map.entry("sound.key", List.of("For example minecraft:block.note_block.pling or a sound of a resource pack.")),
            Map.entry("sound.volume", List.of("0 to 1.")),
            Map.entry("sound.pitch", List.of("0.5 to 2.")),
            Map.entry("action-bar", List.of(
                    "Shows the mentioned player who wrote the name, text mentions.actionbar in the language files.")),
            Map.entry("everyone", List.of(
                    "@everyone pings every player who gets the message and has mentions on.",
                    "Needs the permission prismarin.mentions.everyone.")),
            Map.entry("everyone.enabled", List.of("false: @everyone stays plain text, even with the permission.")),
            Map.entry("everyone.word", List.of(
                    "The word after the @, for example everyone or all. The @ is always needed.")));

    public MentionSettings {
        Objects.requireNonNull(rules, "rules");
        Objects.requireNonNull(cooldown, "cooldown");
        highlight = highlight == null ? "" : highlight;
        sound = sound == null ? Optional.empty() : sound;
        problems = List.copyOf(problems);
    }

    public static MentionSettings load(Path file) {
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            YamlConfigurationLoader loader = loader(file);
            CommentedConfigurationNode root;
            try {
                root = Files.exists(file) ? loader.load() : loader.createNode();
            } catch (ConfigurateException e) {
                return read(filled(), List.of(FILE_NAME + " could not be read, using the defaults: "
                        + YamlProblem.describe(e)));
            }
            if (fillDefaults(root)) {
                YamlFiles.save(file, root);
            }
            YamlComments.apply(file, HEADER, COMMENTS);
            return read(root, List.of());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static MentionSettings defaults() {
        return read(filled(), List.of());
    }

    static MentionSettings read(ConfigurationNode root, List<String> initial) {
        List<String> problems = new ArrayList<>(initial);
        boolean requireAt = bool(root.node("require-at"), "require-at", false, problems);
        int minLength = (int) number(root.node("min-length"), "min-length", DEFAULT_MIN_LENGTH, 1, 16, true,
                problems);
        int maxTargets = (int) number(root.node("max-targets"), "max-targets", DEFAULT_MAX_TARGETS, 1, 100, true,
                problems);
        double cooldownSeconds = number(root.node("cooldown-seconds"), "cooldown-seconds", DEFAULT_COOLDOWN_SECONDS,
                0, 3_600, false, problems);
        ConfigurationNode everyone = root.node("everyone");
        boolean everyoneEnabled = section(everyone, "everyone", problems)
                && bool(everyone.node("enabled"), "everyone.enabled", true, problems);
        MentionRules rules = new MentionRules(requireAt, minLength, maxTargets, everyoneEnabled,
                word(everyone.node("word"), problems));
        return new MentionSettings(rules, Duration.ofMillis(Math.round(cooldownSeconds * 1_000d)),
                highlight(root.node("highlight"), problems), sound(root.node("sound"), problems),
                bool(root.node("action-bar"), "action-bar", true, problems), problems);
    }

    static boolean fillDefaults(ConfigurationNode root) throws SerializationException {
        boolean changed = false;
        changed |= setIfAbsent(root.node("require-at"), false);
        changed |= setIfAbsent(root.node("min-length"), DEFAULT_MIN_LENGTH);
        changed |= setIfAbsent(root.node("max-targets"), DEFAULT_MAX_TARGETS);
        changed |= setIfAbsent(root.node("cooldown-seconds"), DEFAULT_COOLDOWN_SECONDS);
        changed |= setIfAbsent(root.node("highlight"), DEFAULT_HIGHLIGHT);
        if (mapOrMissing(root.node("sound"))) {
            changed |= setIfAbsent(root.node("sound", "key"), DEFAULT_SOUND);
            changed |= setIfAbsent(root.node("sound", "volume"), DEFAULT_VOLUME);
            changed |= setIfAbsent(root.node("sound", "pitch"), DEFAULT_PITCH);
        }
        changed |= setIfAbsent(root.node("action-bar"), true);
        if (mapOrMissing(root.node("everyone"))) {
            changed |= setIfAbsent(root.node("everyone", "enabled"), true);
            changed |= setIfAbsent(root.node("everyone", "word"), DEFAULT_WORD);
        }
        return changed;
    }

    private static Optional<Sound> sound(ConfigurationNode node, List<String> problems) {
        if (!section(node, "sound", problems)) {
            return Optional.empty();
        }
        String text = node.node("key").getString(DEFAULT_SOUND).strip();
        if (text.isEmpty()) {
            return Optional.empty();
        }
        Key key;
        try {
            key = Key.key(text.toLowerCase(Locale.ROOT));
        } catch (InvalidKeyException e) {
            problems.add("sound.key '" + text + "' is no sound key such as " + DEFAULT_SOUND + ", using that one");
            key = Key.key(DEFAULT_SOUND);
        }
        float volume = (float) number(node.node("volume"), "sound.volume", DEFAULT_VOLUME, 0, 1, false, problems);
        float pitch = (float) number(node.node("pitch"), "sound.pitch", DEFAULT_PITCH, 0.5d, 2, false, problems);
        return Optional.of(Sound.sound(key, Sound.Source.MASTER, volume, pitch));
    }

    private static String highlight(ConfigurationNode node, List<String> problems) {
        String text = node.getString(DEFAULT_HIGHLIGHT);
        if (text.isBlank()) {
            return "";
        }
        if (MENTION_TAGS.stream().noneMatch(text::contains)) {
            problems.add("highlight has no %mention%, the name would disappear from the line, using "
                    + DEFAULT_HIGHLIGHT);
            return DEFAULT_HIGHLIGHT;
        }
        return text;
    }

    private static String word(ConfigurationNode node, List<String> problems) {
        String raw = node.getString(DEFAULT_WORD).strip();
        String word = raw.startsWith("@") ? raw.substring(1) : raw;
        if (word.isEmpty() || word.length() > MAX_WORD_LENGTH || !word.chars().allMatch(MentionSettings::wordChar)) {
            problems.add("everyone.word '" + raw + "' must be one word of letters, digits or _, using "
                    + DEFAULT_WORD);
            return DEFAULT_WORD;
        }
        return word;
    }

    private static boolean section(ConfigurationNode node, String path, List<String> problems) {
        if (mapOrMissing(node)) {
            return true;
        }
        Object raw = node.raw();
        if (Boolean.FALSE.equals(raw) || raw instanceof String text && (text.isBlank()
                || text.strip().equalsIgnoreCase("false") || text.strip().equalsIgnoreCase("off"))) {
            return false;
        }
        problems.add(path + " '" + raw + "' is no section, use the keys below it");
        return true;
    }

    private static boolean bool(ConfigurationNode node, String path, boolean fallback, List<String> problems) {
        Object raw = node.raw();
        if (raw == null) {
            return fallback;
        }
        if (raw instanceof Boolean value) {
            return value;
        }
        String text = raw.toString().strip().toLowerCase(Locale.ROOT);
        if (text.equals("true") || text.equals("on") || text.equals("yes")) {
            return true;
        }
        if (text.equals("false") || text.equals("off") || text.equals("no")) {
            return false;
        }
        problems.add(path + " '" + raw + "' is neither true nor false, using " + fallback);
        return fallback;
    }

    private static double number(ConfigurationNode node, String path, double fallback, double min, double max,
                                 boolean whole, List<String> problems) {
        Object raw = node.raw();
        if (raw == null) {
            return fallback;
        }
        Double value = raw instanceof Number number ? Double.valueOf(number.doubleValue()) : parse(raw.toString());
        if (value == null || !Double.isFinite(value) || whole && value != Math.rint(value)) {
            problems.add(path + " '" + raw + "' is no " + (whole ? "whole " : "") + "number, using "
                    + text(fallback));
            return fallback;
        }
        if (value < min || value > max) {
            double clamped = Math.clamp(value, min, max);
            problems.add(path + " " + text(value) + " is outside " + text(min) + " to " + text(max) + ", using "
                    + text(clamped));
            return clamped;
        }
        return value;
    }

    private static Double parse(String text) {
        try {
            return Double.valueOf(text.strip());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String text(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    private static boolean wordChar(int character) {
        return Character.isLetterOrDigit(character) || character == '_';
    }

    private static boolean mapOrMissing(ConfigurationNode node) {
        return node.virtual() || node.isMap() || node.raw() == null;
    }

    private static CommentedConfigurationNode filled() {
        CommentedConfigurationNode root = CommentedConfigurationNode.root();
        try {
            fillDefaults(root);
        } catch (SerializationException e) {
            throw new IllegalStateException(e);
        }
        return root;
    }

    private static boolean setIfAbsent(ConfigurationNode node, Object value) throws SerializationException {
        if (!node.virtual()) {
            return false;
        }
        node.set(value);
        return true;
    }

    private static YamlConfigurationLoader loader(Path file) {
        return YamlConfigurationLoader.builder()
                .path(file)
                .nodeStyle(NodeStyle.BLOCK)
                .indent(2)
                .build();
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.settings;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.kyori.adventure.key.InvalidKeyException;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.prismarin.core.api.settings.PlayerSettingsService;
import net.prismarin.shared.config.YamlComments;
import net.prismarin.shared.config.YamlFiles;
import net.prismarin.shared.config.YamlProblem;
import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

public record SettingsFile(Optional<Sound> sound, List<String> groupOrder, Set<String> hidden,
                           List<String> problems) {

    public static final String FILE_NAME = "settings.yml";

    static final String DEFAULT_SOUND = "minecraft:block.note_block.pling";
    static final double DEFAULT_VOLUME = 0.5d;
    static final double DEFAULT_PITCH = 1.6d;
    static final List<String> DEFAULT_ORDER = List.of(PlayerSettingsService.GROUP_SOCIAL,
            PlayerSettingsService.GROUP_CHAT, PlayerSettingsService.GROUP_GAME);

    private static final List<String> HEADER = List.of(
            "The settings menu, /settings (also /options). It bundles the choices every player makes for",
            "himself: who may contact him (the personal settings of the proxy's friends module), chat",
            "mentions, the automatic announcements of the proxy and whatever other plugins add.",
            "A click switches a setting to the next option, a right click to the one before.",
            "Every server reads its own copy, /prismarin reload reads it again. Texts are under settings",
            "in messages_de.yml and messages_en.yml.");

    private static final Map<String, List<String>> COMMENTS = Map.ofEntries(
            Map.entry("sound", List.of("Sound when a player changes a setting. An empty key plays no sound.")),
            Map.entry("sound.key", List.of(
                    "For example minecraft:block.note_block.pling or a sound of a resource pack.")),
            Map.entry("sound.volume", List.of("0 to 1.")),
            Map.entry("sound.pitch", List.of("0.5 to 2.")),
            Map.entry("group-order", List.of(
                    "Order of the groups in the menu, each group starts a new row. social holds the settings of",
                    "the proxy (friend requests, notices, jump, party invites, private messages, clan invites),",
                    "chat holds mentions and announcements, game the settings of game features. Groups of",
                    "plugins and groups left out here follow in their own order.")),
            Map.entry("hidden", List.of(
                    "Settings left out of the menu, by key, for example mentions or announcements. Settings of",
                    "the proxy are written as social.<key>: social.requests, social.notifications, social.jump,",
                    "social.party-invites, social.messages and social.clan-invites. A hidden setting keeps the",
                    "value the player chose before.")));

    public SettingsFile {
        sound = sound == null ? Optional.empty() : sound;
        groupOrder = List.copyOf(groupOrder);
        hidden = Set.copyOf(hidden);
        problems = List.copyOf(problems);
    }

    public static SettingsFile load(Path file) {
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

    public static SettingsFile defaults() {
        return read(filled(), List.of());
    }

    static SettingsFile read(ConfigurationNode root, List<String> initial) {
        List<String> problems = new ArrayList<>(initial);
        return new SettingsFile(sound(root.node("sound"), problems),
                keys(root.node("group-order"), "group-order", problems), Set.copyOf(keys(root.node("hidden"),
                "hidden", problems)), problems);
    }

    static boolean fillDefaults(ConfigurationNode root) throws SerializationException {
        boolean changed = false;
        ConfigurationNode sound = root.node("sound");
        if (sound.virtual() || sound.isMap()) {
            changed |= fill(sound.node("key"), DEFAULT_SOUND);
            changed |= fill(sound.node("volume"), DEFAULT_VOLUME);
            changed |= fill(sound.node("pitch"), DEFAULT_PITCH);
        }
        if (root.node("group-order").virtual()) {
            root.node("group-order").setList(String.class, DEFAULT_ORDER);
            changed = true;
        }
        if (root.node("hidden").virtual()) {
            root.node("hidden").setList(String.class, List.of());
            changed = true;
        }
        return changed;
    }

    private static Optional<Sound> sound(ConfigurationNode node, List<String> problems) {
        Object raw = node.raw();
        if (!node.isMap() && raw != null) {
            if (!Boolean.FALSE.equals(raw) && !(raw instanceof String text && (text.isBlank()
                    || text.strip().equalsIgnoreCase("false") || text.strip().equalsIgnoreCase("off")))) {
                problems.add("sound '" + raw + "' is no section, use the keys below it");
            }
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
        float volume = (float) number(node.node("volume"), "sound.volume", DEFAULT_VOLUME, 0, 1, problems);
        float pitch = (float) number(node.node("pitch"), "sound.pitch", DEFAULT_PITCH, 0.5d, 2, problems);
        return Optional.of(Sound.sound(key, Sound.Source.MASTER, volume, pitch));
    }

    private static List<String> keys(ConfigurationNode node, String path, List<String> problems) {
        if (node.virtual() || node.raw() == null) {
            return List.of();
        }
        List<Object> raws = new ArrayList<>();
        if (node.isList()) {
            node.childrenList().forEach(child -> raws.add(child.raw()));
        } else if (node.isMap()) {
            problems.add(path + " is a section, write a list such as [mentions, announcements]");
            return List.of();
        } else {
            raws.add(node.raw());
        }
        Set<String> keys = new LinkedHashSet<>();
        for (Object raw : raws) {
            String key = raw == null ? "" : raw.toString().strip().toLowerCase(Locale.ROOT);
            if (key.isEmpty()) {
                continue;
            }
            if (!key.matches("[a-z0-9][a-z0-9._-]{0,63}")) {
                problems.add(path + ": '" + raw + "' is no key, use lower case letters, digits, '.', '_' and '-'");
                continue;
            }
            keys.add(key);
        }
        return List.copyOf(keys);
    }

    private static double number(ConfigurationNode node, String path, double fallback, double min, double max,
                                 List<String> problems) {
        Object raw = node.raw();
        if (raw == null) {
            return fallback;
        }
        Double value;
        try {
            value = raw instanceof Number number ? number.doubleValue() : Double.parseDouble(raw.toString().strip());
        } catch (NumberFormatException e) {
            value = null;
        }
        if (value == null || !Double.isFinite(value)) {
            problems.add(path + " '" + raw + "' is no number, using " + fallback);
            return fallback;
        }
        if (value < min || value > max) {
            double clamped = Math.clamp(value, min, max);
            problems.add(path + " " + value + " is outside " + min + " to " + max + ", using " + clamped);
            return clamped;
        }
        return value;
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

    private static boolean fill(ConfigurationNode node, Object value) throws SerializationException {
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

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.config;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.spongepowered.configurate.ConfigurationNode;

public record LobbyUpgrade(boolean found, Map<String, String> kept) {

    public static final LobbyUpgrade NONE = new LobbyUpgrade(false, Map.of());

    private static final List<String> V1_1_COMMANDS = List.of("lobbybuild", "setspawn", "setvoid", "leaderboard");

    private static final List<String> V1_2_FEATURES = List.of(LobbySettings.NPCS, LobbySettings.PARKOUR,
            LobbySettings.JUMP_PADS);

    public LobbyUpgrade {
        kept = Collections.unmodifiableMap(new LinkedHashMap<>(kept));
    }

    static LobbyUpgrade detect(ConfigurationNode root, Function<String, Optional<String>> rival) {
        ConfigurationNode features = root.node("features");
        if (!root.node(LobbySettings.COMPATIBILITY).virtual() || !features.isMap()
                || V1_2_FEATURES.stream().anyMatch(feature -> !features.node(feature).virtual())) {
            return NONE;
        }
        Map<String, String> kept = new LinkedHashMap<>();
        for (String command : V1_1_COMMANDS) {
            if (command.equals("leaderboard") && !features.node(LobbySettings.LEADERBOARDS).getBoolean(true)) {
                continue;
            }
            rival.apply(command).ifPresent(plugin -> kept.put(command, plugin));
        }
        return new LobbyUpgrade(true, kept);
    }

    public static Set<String> labels(Map<String, Map<String, Object>> declared) {
        Set<String> labels = new HashSet<>();
        declared.forEach((name, properties) -> {
            labels.add(name.toLowerCase(Locale.ROOT));
            Object aliases = properties == null ? null : properties.get("aliases");
            if (aliases instanceof Collection<?> list) {
                list.forEach(alias -> labels.add(String.valueOf(alias).toLowerCase(Locale.ROOT)));
            } else if (aliases != null) {
                labels.add(aliases.toString().toLowerCase(Locale.ROOT));
            }
        });
        return labels;
    }

    public static Optional<String> rival(Collection<String> labels, Map<String, ? extends Collection<String>> others) {
        Set<String> wanted = labels.stream().map(label -> label.toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
        Map<String, Collection<String>> sorted = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        sorted.putAll(others);
        return sorted.entrySet().stream()
                .filter(entry -> entry.getValue().stream()
                        .anyMatch(label -> wanted.contains(label.toLowerCase(Locale.ROOT))))
                .map(Map.Entry::getKey)
                .findFirst();
    }

    public boolean warns() {
        return !kept.isEmpty();
    }

    public List<String> notice() {
        List<String> lines = new ArrayList<>();
        if (kept.isEmpty()) {
            return lines;
        }
        lines.add("PrismarinLobby 1.2 leaves a command name to another plugin that registers it too. This config.yml"
                + " comes from 1.1, so compatibility was set to keep and the lobby keeps its command names:");
        kept.forEach((command, plugin) -> lines.add("  /" + command + " (" + plugin + " registers it too)"));
        lines.add("To leave such names to the other plugin, set compatibility to auto in this config.yml and restart."
                + " /prismarin compat lists where each name went.");
        return lines;
    }
}

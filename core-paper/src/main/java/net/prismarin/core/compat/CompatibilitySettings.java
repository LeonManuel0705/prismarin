// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.compat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import net.prismarin.core.CoreModules;
import net.prismarin.shared.config.YamlFiles;
import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

public record CompatibilitySettings(Map<String, CompatibilityMode> modes, boolean legacyKeep, List<String> warnings,
                                    CompatibilityUpgrade upgrade) {

    public static final String SECTION = "compatibility";
    public static final String LEGACY_KEY = "auto-detect";

    private static final Set<String> WITHOUT_RIVALS = Set.of(CoreModules.MUTE_ENFORCEMENT, CoreModules.NETEXEC,
            CoreModules.PLACEHOLDER_API, CoreModules.QUEUE);

    public static final List<String> MODULES = CoreModules.ALL.stream()
            .filter(module -> !WITHOUT_RIVALS.contains(module))
            .toList();

    public static final CompatibilitySettings DEFAULT = new CompatibilitySettings(Map.of(), false, List.of());

    public CompatibilitySettings {
        modes = Map.copyOf(modes);
        warnings = List.copyOf(warnings);
    }

    public CompatibilitySettings(Map<String, CompatibilityMode> modes, boolean legacyKeep, List<String> warnings) {
        this(modes, legacyKeep, warnings, CompatibilityUpgrade.NONE);
    }

    public CompatibilityMode mode(String module) {
        return modes.getOrDefault(module, legacyKeep ? CompatibilityMode.KEEP : CompatibilityMode.AUTO);
    }

    public static CompatibilitySettings allKeep() {
        return new CompatibilitySettings(Map.of(), true, List.of());
    }

    public static CompatibilitySettings load(Path file, Predicate<String> installed) {
        try {
            YamlConfigurationLoader loader = YamlConfigurationLoader.builder()
                    .path(file)
                    .nodeStyle(NodeStyle.BLOCK)
                    .indent(2)
                    .build();
            CommentedConfigurationNode root = Files.exists(file) ? loader.load() : loader.createNode();
            CommentedConfigurationNode section = root.node(SECTION);
            CompatibilityUpgrade upgrade = detectUpgrade(section, installed);
            boolean legacyKeep = upgrade.everyModule();
            boolean changed = upgrade.found();
            section.removeChild(LEGACY_KEY);
            CompatibilityMode fallback = legacyKeep ? CompatibilityMode.KEEP : CompatibilityMode.AUTO;
            for (String module : MODULES) {
                CommentedConfigurationNode node = section.node(module);
                if (node.virtual()) {
                    node.set(upgrade.kept().containsKey(module) ? CompatibilityMode.KEEP.id() : fallback.id());
                    changed = true;
                } else if (node.raw() instanceof Boolean value) {
                    node.set(parse(value).orElseThrow().id());
                    changed = true;
                }
            }
            if (changed) {
                YamlFiles.save(file, root);
            }
            CompatibilitySettings read = read(section);
            return new CompatibilitySettings(read.modes(), legacyKeep, read.warnings(), upgrade);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static CompatibilityUpgrade detectUpgrade(ConfigurationNode section, Predicate<String> installed) {
        if (section.node(LEGACY_KEY).virtual()) {
            return CompatibilityUpgrade.NONE;
        }
        if (migrate(section)) {
            return CompatibilityUpgrade.keepEveryModule();
        }
        return CompatibilityUpgrade.compute(MODULES.stream().filter(module -> section.node(module).virtual())
                .toList(), installed);
    }

    static CompatibilitySettings read(ConfigurationNode section) {
        boolean legacyKeep = migrate(section);
        Map<String, CompatibilityMode> modes = new LinkedHashMap<>();
        List<String> warnings = new ArrayList<>();
        for (String module : MODULES) {
            ConfigurationNode node = section.node(module);
            if (node.virtual()) {
                continue;
            }
            Optional<CompatibilityMode> mode = parse(node.raw());
            if (mode.isPresent()) {
                modes.put(module, mode.get());
            } else {
                warnings.add(SECTION + "." + module + ": '" + node.raw() + "' is no mode, use auto, keep or off."
                        + " Using auto.");
            }
        }
        return new CompatibilitySettings(modes, legacyKeep, warnings);
    }

    static Optional<CompatibilityMode> parse(Object raw) {
        if (raw instanceof Boolean value) {
            return Optional.of(value ? CompatibilityMode.AUTO : CompatibilityMode.OFF);
        }
        return raw == null ? Optional.empty() : CompatibilityMode.parse(raw.toString());
    }

    private static boolean migrate(ConfigurationNode section) {
        ConfigurationNode legacy = section.node(LEGACY_KEY);
        return !legacy.virtual() && !legacy.getBoolean(true);
    }
}

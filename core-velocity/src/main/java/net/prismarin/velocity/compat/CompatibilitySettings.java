// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.compat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.prismarin.shared.config.YamlFiles;
import net.prismarin.velocity.ProxyModules;
import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

public record CompatibilitySettings(Map<String, CompatibilityMode> modes, boolean autoDetect, List<String> warnings,
                                    CompatibilityUpgrade upgrade) {

    public static final String SECTION = "compatibility";
    static final String AUTO_DETECT = "auto-detect";
    public static final List<String> MODULES = ProxyModules.ALL.stream()
            .filter(module -> Competitors.modules().contains(module)
                    || ProxyCommands.YIELDING_MODULES.contains(module))
            .toList();
    public static final CompatibilitySettings DEFAULT = new CompatibilitySettings(Map.of(), true, List.of());

    public CompatibilitySettings {
        modes = Map.copyOf(modes);
        warnings = List.copyOf(warnings);
    }

    public CompatibilitySettings(Map<String, CompatibilityMode> modes, boolean autoDetect, List<String> warnings) {
        this(modes, autoDetect, warnings, CompatibilityUpgrade.NONE);
    }

    public CompatibilityMode mode(String module) {
        return modes.getOrDefault(module, CompatibilityMode.AUTO);
    }

    public static CompatibilitySettings load(Path file, Collection<String> modules, Predicate<String> loaded,
                                             Predicate<String> enabled) {
        try {
            YamlConfigurationLoader loader = YamlConfigurationLoader.builder()
                    .path(file)
                    .nodeStyle(NodeStyle.BLOCK)
                    .indent(2)
                    .build();
            CommentedConfigurationNode root = Files.exists(file) ? loader.load() : loader.createNode();
            CompatibilityUpgrade upgrade = CompatibilityUpgrade.detect(root.node(SECTION), loaded, enabled);
            if (fill(root, upgrade)) {
                YamlFiles.save(file, root);
            }
            CompatibilitySettings read = read(root, modules);
            return new CompatibilitySettings(read.modes(), read.autoDetect(), read.warnings(), upgrade);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static boolean fill(ConfigurationNode root, CompatibilityUpgrade upgrade) throws SerializationException {
        boolean changed = false;
        for (Map.Entry<Object, ? extends ConfigurationNode> child : root.node(SECTION).childrenMap().entrySet()) {
            if (!AUTO_DETECT.equals(child.getKey()) && child.getValue().raw() instanceof Boolean value) {
                child.getValue().set((value ? CompatibilityMode.AUTO : CompatibilityMode.OFF).id());
                changed = true;
            }
        }
        for (String module : MODULES) {
            ConfigurationNode node = root.node(SECTION, module);
            if (node.virtual()) {
                node.set((upgrade.kept().containsKey(module) ? CompatibilityMode.KEEP : CompatibilityMode.AUTO).id());
                changed = true;
            }
        }
        return changed;
    }

    static CompatibilitySettings read(ConfigurationNode root, Collection<String> modules) {
        ConfigurationNode section = root.node(SECTION);
        Map<String, CompatibilityMode> modes = new LinkedHashMap<>();
        List<String> warnings = new ArrayList<>();
        for (String module : modules) {
            ConfigurationNode node = section.node(module);
            if (node.virtual()) {
                continue;
            }
            String raw = node.getString();
            CompatibilityMode.parse(raw).ifPresentOrElse(mode -> modes.put(module, mode), () -> warnings.add(
                    SECTION + "." + module + ": '" + raw + "' is not auto, keep or off, using auto"));
        }
        return new CompatibilitySettings(modes, section.node(AUTO_DETECT).getBoolean(true), warnings);
    }
}

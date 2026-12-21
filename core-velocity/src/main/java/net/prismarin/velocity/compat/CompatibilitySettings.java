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
import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

public record CompatibilitySettings(Map<String, CompatibilityMode> modes, boolean autoDetect, List<String> warnings) {

    public static final String SECTION = "compatibility";
    static final String AUTO_DETECT = "auto-detect";
    public static final CompatibilitySettings DEFAULT = new CompatibilitySettings(Map.of(), true, List.of());

    public CompatibilitySettings {
        modes = Map.copyOf(modes);
        warnings = List.copyOf(warnings);
    }

    public CompatibilityMode mode(String module) {
        return modes.getOrDefault(module, CompatibilityMode.AUTO);
    }

    public static CompatibilitySettings load(Path file, Collection<String> modules) {
        try {
            YamlConfigurationLoader loader = YamlConfigurationLoader.builder()
                    .path(file)
                    .nodeStyle(NodeStyle.BLOCK)
                    .indent(2)
                    .build();
            CommentedConfigurationNode root = Files.exists(file) ? loader.load() : loader.createNode();
            if (fill(root)) {
                loader.save(root);
            }
            return read(root, modules);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static boolean fill(ConfigurationNode root) throws SerializationException {
        boolean changed = false;
        for (Map.Entry<Object, ? extends ConfigurationNode> child : root.node(SECTION).childrenMap().entrySet()) {
            if (!AUTO_DETECT.equals(child.getKey()) && child.getValue().raw() instanceof Boolean value) {
                child.getValue().set((value ? CompatibilityMode.AUTO : CompatibilityMode.OFF).id());
                changed = true;
            }
        }
        for (String module : Competitors.modules()) {
            ConfigurationNode node = root.node(SECTION, module);
            if (node.virtual()) {
                node.set(CompatibilityMode.AUTO.id());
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

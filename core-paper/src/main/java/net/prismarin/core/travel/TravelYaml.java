// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.travel;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import net.prismarin.shared.config.YamlComments;
import net.prismarin.shared.config.YamlFiles;
import net.prismarin.shared.config.YamlProblem;
import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

public final class TravelYaml {

    public static final List<String> RULE_HELP = List.of(
            "Each list entry names a place:",
            "  lobby-1                  the server lobby-1",
            "  group:survival           every server of the group survival",
            "  survival-1/world_nether  only the world world_nether on survival-1",
            "  group:survival/world     the world world on every server of the group survival",
            "  */world_nether           the world world_nether on every server",
            "  *                        everywhere",
            "Server names and groups come from servers.yml (servers.<name>.group), case does not matter.",
            "mode: blacklist allows everywhere except the listed places, an empty blacklist allows everywhere.",
            "mode: whitelist allows only the listed places, an empty whitelist allows nowhere.");

    @FunctionalInterface
    public interface Filler {

        boolean fill(ConfigurationNode root) throws SerializationException;
    }

    @FunctionalInterface
    public interface Reader<T> {

        T read(ConfigurationNode root, List<String> problems);
    }

    private TravelYaml() {
        throw new AssertionError();
    }

    public static <T> T load(Path file, List<String> header, Map<String, List<String>> comments, Filler filler,
                             Reader<T> reader) {
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            YamlConfigurationLoader loader = YamlConfigurationLoader.builder()
                    .path(file)
                    .nodeStyle(NodeStyle.BLOCK)
                    .indent(2)
                    .build();
            CommentedConfigurationNode root;
            try {
                root = Files.exists(file) ? loader.load() : loader.createNode();
            } catch (ConfigurateException e) {
                List<String> problems = new ArrayList<>();
                problems.add(file.getFileName() + " could not be read, using the defaults: " + YamlProblem.describe(e));
                return reader.read(filled(filler), problems);
            }
            if (filler.fill(root)) {
                YamlFiles.save(file, root);
            }
            YamlComments.apply(file, header, comments);
            return reader.read(root, new ArrayList<>());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static <T> Optional<T> peek(Path file, Filler filler, Reader<T> reader) {
        YamlConfigurationLoader loader = YamlConfigurationLoader.builder().path(file).build();
        try {
            CommentedConfigurationNode root = Files.exists(file) ? loader.load() : loader.createNode();
            filler.fill(root);
            return Optional.of(reader.read(root, new ArrayList<>()));
        } catch (ConfigurateException e) {
            return Optional.empty();
        }
    }

    public static void replaceText(Path file, String key, String value) {
        try {
            CommentedConfigurationNode root = YamlConfigurationLoader.builder().path(file).build().load();
            root.node(key).set(value);
            YamlFiles.save(file, root);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static <T> T defaults(Filler filler, Reader<T> reader) {
        return reader.read(filled(filler), new ArrayList<>());
    }

    public static CommentedConfigurationNode filled(Filler filler) {
        CommentedConfigurationNode root = CommentedConfigurationNode.root();
        try {
            filler.fill(root);
        } catch (SerializationException e) {
            throw new IllegalStateException(e);
        }
        return root;
    }

    public static boolean setIfAbsent(ConfigurationNode node, Object value) throws SerializationException {
        if (!node.virtual()) {
            return false;
        }
        node.set(value);
        return true;
    }

    public static boolean setListIfAbsent(ConfigurationNode node, List<String> values) throws SerializationException {
        if (!node.virtual()) {
            return false;
        }
        node.setList(String.class, values);
        return true;
    }

    public static boolean bool(ConfigurationNode node, String path, boolean fallback, List<String> problems) {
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

    public static long whole(ConfigurationNode node, String path, long fallback, long min, long max,
                             List<String> problems) {
        Object raw = node.raw();
        if (raw == null) {
            return fallback;
        }
        Double value = raw instanceof Number number ? Double.valueOf(number.doubleValue()) : parse(raw.toString());
        if (value == null || !Double.isFinite(value) || value != Math.rint(value)) {
            problems.add(path + " '" + raw + "' is no whole number, using " + fallback);
            return fallback;
        }
        if (value < min || value > max) {
            long clamped = (long) Math.clamp(value, (double) min, (double) max);
            problems.add(path + " " + text(value) + " is outside " + min + " to " + max + ", using " + clamped);
            return clamped;
        }
        return value.longValue();
    }

    public static String text(ConfigurationNode node, String fallback) {
        Object raw = node.raw();
        return raw == null || raw instanceof Map<?, ?> || raw instanceof List<?> ? fallback : raw.toString().strip();
    }

    public static List<String> list(ConfigurationNode node, String path, List<String> fallback,
                                    List<String> problems) {
        Object raw = node.raw();
        if (raw == null) {
            return fallback;
        }
        if (raw instanceof List<?> values) {
            List<String> lines = new ArrayList<>();
            for (Object value : values) {
                if (value == null || value instanceof Map<?, ?> || value instanceof List<?>) {
                    problems.add(path + " has an entry that is no text, it is left out");
                    continue;
                }
                lines.add(value.toString());
            }
            return lines;
        }
        if (raw instanceof Map<?, ?>) {
            problems.add(path + " is no list, using " + fallback);
            return fallback;
        }
        String single = raw.toString().strip();
        return single.isEmpty() ? List.of() : List.of(single);
    }

    public static PlaceRules rules(ConfigurationNode node, String path, List<String> problems) {
        String modeText = text(node.node("mode"), PlaceRules.Mode.BLACKLIST.id());
        PlaceRules.Mode mode = PlaceRules.Mode.byId(modeText).orElseGet(() -> {
            problems.add(path + ".mode '" + modeText + "' is neither whitelist nor blacklist, using blacklist");
            return PlaceRules.Mode.BLACKLIST;
        });
        return PlaceRules.of(mode, list(node.node("list"), path + ".list", List.of(), problems), path + ".list",
                problems);
    }

    public static boolean fillRules(ConfigurationNode node) throws SerializationException {
        return fillRules(node, List.of());
    }

    public static boolean fillRules(ConfigurationNode node, List<String> blacklist) throws SerializationException {
        boolean changed = setIfAbsent(node.node("mode"), PlaceRules.Mode.BLACKLIST.id());
        changed |= setListIfAbsent(node.node("list"), blacklist);
        return changed;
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
}

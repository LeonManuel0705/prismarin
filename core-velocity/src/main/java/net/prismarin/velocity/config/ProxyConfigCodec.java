package net.prismarin.velocity.config;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.prismarin.shared.config.YamlComments;
import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

public final class ProxyConfigCodec {

    private static final String RESOURCE_NAME = "proxy.yml";

    private static final List<String> HEADER = List.of(
            "Proxy settings of PRISMARIN. /maintenance does not change this file, see maintenance.yml.",
            "",
            YamlComments.TEXT_HELP.get(0), YamlComments.TEXT_HELP.get(1), YamlComments.TEXT_HELP.get(2));

    private static final Map<String, List<String>> COMMENTS = Map.of(
            "motd", List.of("Two lines in the server list."),
            "maintenance", List.of("The server list while the network is under maintenance."),
            "maintenance.version-name", List.of("Text shown instead of the player count in the server list."),
            "max-players", List.of("Player limit shown in the server list."),
            "lobby-server", List.of("Fallback lobby when no lobby of the lobby group in servers.yml is free."));

    private static final Map<String, List<String>> NEW_FILE_COMMENTS = Map.of(
            "maintenance.motd", List.of(
                    "%end% is the end (18:00), %end_relative% the time left, to follow the word in (in 1 h 20 min),",
                    "%reason% the reason. When one is not known, its part of the line is left out, up to the next",
                    "separator such as · or |."));

    private static final Map<String, String> OUTDATED = Map.of(
            "# Proxy settings of PRISMARIN. /maintenance on|off writes this file, so keep your own notes elsewhere.",
            "# " + HEADER.getFirst(),
            "# While enabled only players with prismarin.maintenance.bypass can join.",
            "# " + COMMENTS.get("maintenance").getFirst());

    private ProxyConfigCodec() {
        throw new AssertionError();
    }

    public static ProxyConfig defaults() {
        try (InputStream resource = ProxyConfigCodec.class.getClassLoader().getResourceAsStream(RESOURCE_NAME)) {
            if (resource == null) {
                throw new IllegalStateException("bundled " + RESOURCE_NAME + " is missing from the jar");
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(resource, StandardCharsets.UTF_8));
            ConfigurationNode root = YamlConfigurationLoader.builder().source(() -> reader).build().load();
            return fromNode(root, null);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static ProxyConfig load(Path file) {
        try {
            ProxyConfig defaults = defaults();
            if (Files.notExists(file)) {
                save(file, defaults);
                return defaults;
            }
            ConfigurationNode root = loaderFor(file).load();
            renewComments(file);
            YamlComments.apply(file, HEADER, COMMENTS);
            return fromNode(root, defaults);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static Optional<Boolean> legacySwitch(Path file) {
        try {
            ConfigurationNode enabled = loaderFor(file).load().node("maintenance", "enabled");
            return enabled.virtual() ? Optional.empty() : Optional.of(enabled.getBoolean(false));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static void dropLegacySwitch(Path file) {
        try {
            YamlConfigurationLoader loader = loaderFor(file);
            CommentedConfigurationNode root = loader.load();
            root.node("maintenance").removeChild("enabled");
            loader.save(root);
            YamlComments.apply(file, HEADER, COMMENTS);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void renewComments(Path file) throws IOException {
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        List<String> renewed = lines.stream().map(line -> OUTDATED.getOrDefault(line, line)).toList();
        if (!renewed.equals(lines)) {
            Files.write(file, renewed, StandardCharsets.UTF_8);
        }
    }

    public static void save(Path file, ProxyConfig config) {
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            YamlConfigurationLoader loader = loaderFor(file);
            CommentedConfigurationNode root = loader.createNode();
            root.node("motd", "line1").set(config.motdLine1());
            root.node("motd", "line2").set(config.motdLine2());
            root.node("maintenance", "motd", "line1").set(config.maintenanceMotdLine1());
            root.node("maintenance", "motd", "line2").set(config.maintenanceMotdLine2());
            root.node("maintenance", "version-name").set(config.maintenanceVersionName());
            root.node("max-players").set(config.maxPlayers());
            root.node("lobby-server").set(config.lobbyServer());
            loader.save(root);
            YamlComments.apply(file, HEADER, COMMENTS);
            YamlComments.apply(file, List.of(), NEW_FILE_COMMENTS);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static ProxyConfig fromNode(ConfigurationNode root, ProxyConfig defaults) {
        return new ProxyConfig(
                root.node("motd", "line1").getString(defaults == null ? "" : defaults.motdLine1()),
                root.node("motd", "line2").getString(defaults == null ? "" : defaults.motdLine2()),
                root.node("maintenance", "motd", "line1")
                        .getString(defaults == null ? "" : defaults.maintenanceMotdLine1()),
                root.node("maintenance", "motd", "line2")
                        .getString(defaults == null ? "" : defaults.maintenanceMotdLine2()),
                root.node("maintenance", "version-name")
                        .getString(defaults == null ? "" : defaults.maintenanceVersionName()),
                root.node("max-players").getInt(defaults == null ? 0 : defaults.maxPlayers()),
                root.node("lobby-server").getString(defaults == null ? "" : defaults.lobbyServer())
        );
    }

    private static YamlConfigurationLoader loaderFor(Path file) {
        return YamlConfigurationLoader.builder()
                .path(file)
                .nodeStyle(NodeStyle.BLOCK)
                .indent(2)
                .build();
    }
}

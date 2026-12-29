// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import net.prismarin.api.admin.MaintenanceState;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.shared.config.YamlComments;
import net.prismarin.shared.config.YamlFiles;
import net.prismarin.shared.config.YamlProblem;
import net.prismarin.shared.moderation.Durations;
import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

public record MaintenanceSettings(Set<String> kinds, List<Long> countdown, long joinNotice, long joinLock,
                                  int bossBarSeconds, int graceSeconds, ZoneId zone,
                                  Map<String, List<String>> stopCommands, List<String> problems) {

    public static final String FILE_NAME = "maintenance.yml";
    public static final Set<String> RESERVED = Set.of("on", "off", "in", "for", "until", "reason", "confirm",
            "network", "server", "group");
    static final int MAX_BOSS_BAR_SECONDS = 3_600;
    static final int MAX_GRACE_SECONDS = 300;
    private static final Pattern KIND = Pattern.compile("[a-z0-9_-]{1,32}");
    private static final List<String> COUNTDOWN = List.of("10m", "5m", "1m", "30s", "10s");

    private static final List<String> HEADER = List.of(
            "Maintenance of the network, of single servers and of server groups, see /maintenance. Switch it off in",
            "config.yml under modules: maintenance (network) and server-maintenance (servers and groups).",
            "/prismarinproxy reload reads this file again. A file that cannot be read keeps the running settings.");

    private static final Map<String, List<String>> COMMENTS = Map.of(
            "kinds", List.of(
                    "Kinds of maintenance for /maintenance on <kind>. During one of them players with",
                    "prismarin.maintenance.join.<kind> can join, or only for one target with",
                    "prismarin.maintenance.join.<kind>.server.<name> and .group.<name>.",
                    "Allowed are a-z, 0-9, - and _, but not on, off, in, for, until, reason, confirm, network,",
                    "server and group. Without a kind only prismarin.maintenance.bypass and the players of",
                    "/maintenance add can join."),
            "countdown", List.of(
                    "When players are told that a planned maintenance is about to start, for example 10m or 30s.",
                    "[] switches these messages off."),
            "join-notice", List.of(
                    "Whoever joins a server that closes within this time is told so on arrival, for the network",
                    "whoever logs in. 0 switches it off."),
            "join-lock", List.of(
                    "From this time before the start nobody without access can join a server or group that is about",
                    "to close. Players who are already there stay until the start. Lobbies and the login to the",
                    "network stay open until then. 0 switches it off."),
            "boss-bar-seconds", List.of("A boss bar counts down the last seconds before the start. 0 switches it off."),
            "grace-seconds", List.of(
                    "Time between the start and the moment players without access are moved to a lobby or, for",
                    "the network, disconnected. 0 to 300."),
            "timezone", List.of(
                    "Time zone of the times in commands and messages, for example Europe/Berlin.",
                    "Empty uses the time zone of the machine."),
            "stop-commands", List.of(
                    "Console commands for the game servers when a maintenance started by /maintenance begins, one",
                    "command or a list. The most specific entry of a server counts, [] means none for it. Example:",
                    "stop-commands:",
                    "  network: save-all",
                    "  group:bedwars: [bw stop, save-all]",
                    "  server:lobby-1: []",
                    "Each command runs at most once per maintenance. It needs Redis or a storage shared with the",
                    "game servers (MYSQL or MONGO), and the module netexec switched on there."));

    public MaintenanceSettings {
        kinds = Collections.unmodifiableSet(new LinkedHashSet<>(kinds));
        countdown = List.copyOf(countdown);
        stopCommands = Map.copyOf(stopCommands);
        problems = List.copyOf(problems);
    }

    List<String> stopCommands(String server, String group) {
        List<String> targets = new ArrayList<>();
        if (MaintenanceState.validName(server)) {
            targets.add(MaintenanceTarget.server(server).id());
        }
        if (MaintenanceState.validName(group)) {
            targets.add(MaintenanceTarget.group(group).id());
        }
        targets.add(MaintenanceTarget.NETWORK_ID);
        return targets.stream().filter(stopCommands::containsKey).findFirst().map(stopCommands::get)
                .orElse(List.of());
    }

    public static MaintenanceSettings load(Path file) {
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            YamlConfigurationLoader loader = YamlConfigurationLoader.builder().path(file).nodeStyle(NodeStyle.BLOCK)
                    .indent(2).build();
            CommentedConfigurationNode root;
            try {
                root = Files.exists(file) ? loader.load() : loader.createNode();
            } catch (ConfigurateException e) {
                throw new IllegalStateException(FILE_NAME + " could not be read: " + YamlProblem.describe(e), e);
            }
            if (fillDefaults(root)) {
                YamlFiles.save(file, root);
            }
            YamlComments.apply(file, HEADER, COMMENTS);
            return read(root);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static MaintenanceSettings defaults() {
        try {
            CommentedConfigurationNode root = CommentedConfigurationNode.root();
            fillDefaults(root);
            return read(root);
        } catch (SerializationException e) {
            throw new IllegalStateException(e);
        }
    }

    static MaintenanceSettings read(ConfigurationNode root) {
        List<String> problems = new ArrayList<>();
        Set<String> kinds = new LinkedHashSet<>();
        for (String value : strings(root.node("kinds"))) {
            String kind = value.strip().toLowerCase(Locale.ROOT);
            // YAML reads an unquoted on or off as true or false.
            if (RESERVED.contains(kind) || kind.equals("true") || kind.equals("false")) {
                problems.add("kinds: '" + value + "' is a word of the command, use another name");
            } else if (!KIND.matcher(kind).matches()) {
                problems.add("kinds: '" + value + "' is no kind, use " + KIND.pattern());
            } else {
                kinds.add(kind);
            }
        }
        Set<Long> steps = new TreeSet<>(Collections.reverseOrder());
        for (String value : strings(root.node("countdown"))) {
            Durations.parse(value.strip()).map(Duration::toMillis).ifPresentOrElse(steps::add,
                    () -> problems.add("countdown: '" + value + "' is no time such as 10m or 30s"));
        }
        return new MaintenanceSettings(kinds, List.copyOf(steps), time(root, "join-notice", problems),
                time(root, "join-lock", problems),
                Math.clamp(root.node("boss-bar-seconds").getInt(60), 0, MAX_BOSS_BAR_SECONDS),
                Math.clamp(root.node("grace-seconds").getInt(10), 0, MAX_GRACE_SECONDS),
                zone(root.node("timezone").getString("").strip(), problems),
                stopCommands(root.node("stop-commands"), problems), problems);
    }

    private static long time(ConfigurationNode root, String key, List<String> problems) {
        String value = root.node(key).getString("").strip();
        if (value.isEmpty() || value.equals("0") || value.equals("false") || value.equalsIgnoreCase("off")) {
            return 0L;
        }
        Optional<Duration> time = Durations.parse(value);
        if (time.isEmpty()) {
            problems.add(key + ": '" + value + "' is no time such as 10m or 30s, it is off");
        }
        return time.map(Duration::toMillis).orElse(0L);
    }

    private static Map<String, List<String>> stopCommands(ConfigurationNode node, List<String> problems) {
        Map<String, List<String>> commands = new HashMap<>();
        if (!node.isMap() && !node.empty()) {
            problems.add("stop-commands: name the targets, for example network: save-all");
        }
        node.childrenMap().forEach((key, value) -> MaintenanceTarget.parse(String.valueOf(key))
                .ifPresentOrElse(target -> commands.put(target.id(), strings(value).stream()
                                .map(MaintenanceSettings::withoutSlash).filter(line -> !line.isEmpty()).toList()),
                        () -> problems.add("stop-commands: '" + key
                                + "' is no target, use server:<name>, group:<name> or network")));
        return commands;
    }

    private static String withoutSlash(String line) {
        String command = line.strip();
        return command.startsWith("/") ? command.substring(1).strip() : command;
    }

    private static ZoneId zone(String name, List<String> problems) {
        if (name.isEmpty()) {
            return ZoneId.systemDefault();
        }
        try {
            return ZoneId.of(name);
        } catch (DateTimeException e) {
            problems.add("timezone: '" + name + "' is no time zone, using the one of the machine");
            return ZoneId.systemDefault();
        }
    }

    private static List<String> strings(ConfigurationNode node) {
        if (!node.isList()) {
            String single = node.getString("").strip();
            return single.isEmpty() ? List.of() : List.of(single);
        }
        return node.childrenList().stream().map(child -> child.getString("")).filter(value -> !value.isBlank())
                .toList();
    }

    private static boolean fillDefaults(ConfigurationNode root) throws SerializationException {
        boolean changed = false;
        if (root.node("kinds").virtual()) {
            root.node("kinds").setList(String.class, List.of("build"));
            changed = true;
        }
        if (root.node("countdown").virtual()) {
            root.node("countdown").setList(String.class, COUNTDOWN);
            changed = true;
        }
        changed |= setIfAbsent(root.node("join-notice"), "20m");
        changed |= setIfAbsent(root.node("join-lock"), "10m");
        changed |= setIfAbsent(root.node("boss-bar-seconds"), 60);
        changed |= setIfAbsent(root.node("grace-seconds"), 10);
        changed |= setIfAbsent(root.node("timezone"), "");
        changed |= setIfAbsent(root.node("stop-commands"), Map.of());
        return changed;
    }

    private static boolean setIfAbsent(ConfigurationNode node, Object value) throws SerializationException {
        if (!node.virtual()) {
            return false;
        }
        node.set(value);
        return true;
    }
}

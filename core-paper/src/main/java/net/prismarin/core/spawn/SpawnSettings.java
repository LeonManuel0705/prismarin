// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.spawn;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.prismarin.api.queue.QueueTarget;
import net.prismarin.core.travel.PlaceRules;
import net.prismarin.core.travel.TravelSettings;
import net.prismarin.core.travel.TravelYaml;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;

public record SpawnSettings(TravelSettings teleport, PlaceRules use, Optional<QueueTarget> target,
                            boolean teleportOnJoin, boolean teleportOnFirstJoin, boolean respawnAtSpawn,
                            String defaultWorld, List<String> lobbyWorlds, Set<String> commandsOff,
                            List<String> problems) {

    public static final String FILE_NAME = "spawn.yml";
    public static final List<String> COMMANDS = List.of("spawn", "setspawn");
    public static final List<String> DEFAULT_LOBBY_WORLDS = List.of("lobby", "world");
    public static final List<String> DEFAULT_USE_BLACKLIST = List.of("group:game");

    private static final String DEFAULT_WORLD = "default-world";
    private static final Pattern NAME = Pattern.compile("[^\\s:/]{1,64}");

    private static final List<String> HEADER = List.of(
            "Spawn: /spawn and /setspawn. Every server keeps one spawn per world in the PRISMARIN storage.",
            "/spawn takes a player to the spawn of the world he stands in, else to the spawn of the default world",
            "(default-world, else the first world of the server), else to the world spawn of Minecraft there. Join",
            "and respawn only move players on a server where a spawn was set with /setspawn (or a lobby spawn of",
            "PrismarinLobby).",
            "modules.spawn in config.yml turns the feature off, /prismarin reload reads this file again.");

    public SpawnSettings {
        Objects.requireNonNull(teleport, "teleport");
        Objects.requireNonNull(use, "use");
        target = target == null ? Optional.empty() : target;
        defaultWorld = defaultWorld == null ? "" : defaultWorld.strip();
        lobbyWorlds = List.copyOf(lobbyWorlds);
        commandsOff = Set.copyOf(commandsOff);
        problems = List.copyOf(problems);
    }

    public static SpawnSettings load(Path file, String currency) {
        return TravelYaml.load(file, HEADER, comments(), root -> fillDefaults(root, currency),
                (root, problems) -> read(root, currency, problems));
    }

    public static Optional<SpawnSettings> peek(Path file, String currency) {
        return TravelYaml.peek(file, root -> fillDefaults(root, currency), (root, problems) -> read(root, currency,
                problems));
    }

    public static boolean setDefaultWorld(Path file, String currency, String world) {
        if (!load(file, currency).defaultWorld().isEmpty()) {
            return false;
        }
        TravelYaml.replaceText(file, DEFAULT_WORLD, world);
        return peek(file, currency).filter(written -> written.defaultWorld().equals(world)).isPresent();
    }

    public static SpawnSettings defaults(String currency) {
        return TravelYaml.defaults(root -> fillDefaults(root, currency), (root, problems) -> read(root, currency,
                problems));
    }

    public boolean command(String name) {
        return !commandsOff.contains(name);
    }

    public boolean lobbyWorld(String world) {
        return world != null && lobbyWorlds.stream().anyMatch(name -> name.equalsIgnoreCase(world.strip()));
    }

    static Optional<QueueTarget> target(String raw, List<String> problems) {
        String text = raw == null ? "" : raw.strip();
        if (text.isEmpty()) {
            return Optional.empty();
        }
        Optional<QueueTarget> target = text.indexOf(':') >= 0 ? QueueTarget.parse(text)
                .filter(parsed -> NAME.matcher(parsed.name()).matches())
                : Optional.of(text).filter(name -> NAME.matcher(name).matches()).map(QueueTarget::server);
        if (target.isEmpty()) {
            problems.add("target '" + text + "' is neither a server name nor group:<name>, /spawn stays on this "
                    + "server");
        }
        return target;
    }

    static SpawnSettings read(ConfigurationNode root, String currency, List<String> problems) {
        TravelSettings teleport = TravelSettings.read(root.node("teleport"), "teleport", currency, problems);
        PlaceRules use = TravelYaml.rules(root.node("rules", "use"), "rules.use", problems);
        Optional<QueueTarget> target = target(TravelYaml.text(root.node("target"), ""), problems);
        boolean join = TravelYaml.bool(root.node("teleport-on-join"), "teleport-on-join", false, problems);
        boolean firstJoin = TravelYaml.bool(root.node("teleport-on-first-join"), "teleport-on-first-join", true,
                problems);
        boolean respawn = TravelYaml.bool(root.node("respawn-at-spawn"), "respawn-at-spawn", true, problems);
        String defaultWorld = TravelYaml.text(root.node(DEFAULT_WORLD), "");
        List<String> worlds = new ArrayList<>();
        for (String line : TravelYaml.list(root.node("lobby-worlds"), "lobby-worlds", DEFAULT_LOBBY_WORLDS,
                problems)) {
            String world = line.strip();
            if (world.isEmpty()) {
                problems.add("lobby-worlds has an empty entry, it is left out");
            } else if (worlds.stream().noneMatch(known -> known.equalsIgnoreCase(world))) {
                worlds.add(world);
            }
        }
        Set<String> off = new LinkedHashSet<>();
        for (String command : COMMANDS) {
            if (!TravelYaml.bool(root.node("commands", command), "commands." + command, true, problems)) {
                off.add(command);
            }
        }
        root.node("commands").childrenMap().keySet().forEach(key -> {
            if (!COMMANDS.contains(key.toString().toLowerCase(Locale.ROOT))) {
                problems.add("commands." + key + " is unknown, known are " + COMMANDS);
            }
        });
        return new SpawnSettings(teleport, use, target, join, firstJoin, respawn, defaultWorld, worlds, off,
                problems);
    }

    static boolean fillDefaults(ConfigurationNode root, String currency) throws SerializationException {
        boolean changed = TravelSettings.fillDefaults(root.node("teleport"), currency);
        changed |= TravelYaml.fillRules(root.node("rules", "use"), DEFAULT_USE_BLACKLIST);
        changed |= TravelYaml.setIfAbsent(root.node("target"), "");
        changed |= TravelYaml.setIfAbsent(root.node(DEFAULT_WORLD), "");
        changed |= TravelYaml.setIfAbsent(root.node("teleport-on-join"), false);
        changed |= TravelYaml.setIfAbsent(root.node("teleport-on-first-join"), true);
        changed |= TravelYaml.setIfAbsent(root.node("respawn-at-spawn"), true);
        changed |= TravelYaml.setListIfAbsent(root.node("lobby-worlds"), DEFAULT_LOBBY_WORLDS);
        for (String command : COMMANDS) {
            changed |= TravelYaml.setIfAbsent(root.node("commands", command), true);
        }
        return changed;
    }

    static Map<String, List<String>> comments() {
        Map<String, List<String>> comments = new LinkedHashMap<>();
        comments.putAll(TravelSettings.comments("teleport"));
        comments.put("rules", Stream.concat(Stream.of(
                "Where /spawn works. use: where a player may stand to use /spawn.",
                "prismarin.spawn.bypass-rules (op) ignores it.",
                "By default it blocks the group game of the default servers.yml, so that /spawn cannot be used to",
                "leave a minigame round. Put your own game groups here, or empty the list to allow it everywhere."),
                TravelYaml.RULE_HELP.stream()).toList());
        comments.put("target", List.of(
                "Where /spawn leads. Empty: the spawn on this server.",
                "A server name (lobby-1) or group:<name> (group:lobby) sends the player there through the queue of",
                "the proxy, like /play, and he lands on the spawn of the default world of the server he gets.",
                "That needs shared storage (storage.mode MYSQL, MARIADB or MONGO in config.yml) and the PRISMARIN",
                "proxy. With LOCAL or SQLITE every server keeps its own storage and the target server cannot see",
                "the teleport. The name or group of this server itself keeps /spawn here."));
        comments.put(DEFAULT_WORLD, List.of(
                "The world whose spawn counts everywhere on this server: in worlds without a spawn of their own, on",
                "arrival from another server and after leaving the End. Empty: the main world, the first world of",
                "the server. Set it when your spawn has a world of its own, for example spawn. While that world is",
                "not loaded, the main world counts. /prismarin import essentials fills it when it is empty, the",
                "spawn of EssentialsX is not in the main world and the main world has no spawn of its own."));
        comments.put("teleport-on-join", List.of(
                "true takes every player to the spawn when he joins this server, where /spawn would take him here.",
                "Only when a spawn is set on this server, in his world or the default world (also a lobby spawn).",
                "Never when a home, warp or spawn teleport from another server brings him here."));
        comments.put("teleport-on-first-join", List.of(
                "true takes a player to the spawn the first time he joins this server, with the same condition."));
        comments.put("respawn-at-spawn", List.of(
                "true lets players respawn at the spawn after death, unless they have a bed, a respawn anchor or",
                "a respawn point set by a command or another plugin. Only when a spawn is set on this server;",
                "without one Minecraft decides. Game plugins that set the respawn point at priority NORMAL win.",
                "Leaving the End through its portal leads to the spawn of the default world."));
        comments.put("lobby-worlds", List.of(
                "Worlds in which PrismarinLobby keeps the spawn, when it runs on this server. Every world the lobby",
                "counts as a lobby world (its worlds, world lobbies and worlds with a lobby spawn) counts as well.",
                "There /spawn leads to the lobby spawn and /setspawn sets the lobby spawn (with the permission",
                "prismarin.lobby.setspawn of the lobby). Join and respawn are left to the lobby only in its own",
                "lobby worlds; in a world that is only listed here the join and respawn options above apply and",
                "lead to the lobby spawn as well. Without PrismarinLobby this list does nothing."));
        comments.put("commands", List.of(
                "false removes a single command everywhere: it neither runs nor shows up in suggestions.",
                "Needs a restart, /prismarin reload does not add or remove commands. Without /setspawn here,",
                "PrismarinLobby keeps its own /setspawn."));
        return comments;
    }
}

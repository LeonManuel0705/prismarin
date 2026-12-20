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
import net.prismarin.api.queue.QueueTarget;
import net.prismarin.core.travel.TravelSettings;
import net.prismarin.core.travel.TravelYaml;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;

public record SpawnSettings(TravelSettings teleport, Optional<QueueTarget> target, boolean teleportOnJoin,
                            boolean teleportOnFirstJoin, boolean respawnAtSpawn, List<String> lobbyWorlds,
                            Set<String> commandsOff, List<String> problems) {

    public static final String FILE_NAME = "spawn.yml";
    public static final List<String> COMMANDS = List.of("spawn", "setspawn");
    public static final List<String> DEFAULT_LOBBY_WORLDS = List.of("lobby", "world");

    private static final Pattern NAME = Pattern.compile("[^\\s:/]{1,64}");

    private static final List<String> HEADER = List.of(
            "Spawn: /spawn and /setspawn. Every server keeps one spawn per world in the PRISMARIN storage.",
            "/spawn takes a player to the spawn of the world he stands in, else to the spawn of the main world",
            "(the first world of the server), else to the world spawn of Minecraft.",
            "modules.spawn in config.yml turns the feature off, /prismarin reload reads this file again.");

    public SpawnSettings {
        Objects.requireNonNull(teleport, "teleport");
        target = target == null ? Optional.empty() : target;
        lobbyWorlds = List.copyOf(lobbyWorlds);
        commandsOff = Set.copyOf(commandsOff);
        problems = List.copyOf(problems);
    }

    public static SpawnSettings load(Path file, String currency) {
        return TravelYaml.load(file, HEADER, comments(), root -> fillDefaults(root, currency),
                (root, problems) -> read(root, currency, problems));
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
        Optional<QueueTarget> target = target(TravelYaml.text(root.node("target"), ""), problems);
        boolean join = TravelYaml.bool(root.node("teleport-on-join"), "teleport-on-join", false, problems);
        boolean firstJoin = TravelYaml.bool(root.node("teleport-on-first-join"), "teleport-on-first-join", true,
                problems);
        boolean respawn = TravelYaml.bool(root.node("respawn-at-spawn"), "respawn-at-spawn", true, problems);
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
        return new SpawnSettings(teleport, target, join, firstJoin, respawn, worlds, off, problems);
    }

    static boolean fillDefaults(ConfigurationNode root, String currency) throws SerializationException {
        boolean changed = TravelSettings.fillDefaults(root.node("teleport"), currency);
        changed |= TravelYaml.setIfAbsent(root.node("target"), "");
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
        comments.put("target", List.of(
                "Where /spawn leads. Empty: the spawn on this server.",
                "A server name (lobby-1) or group:<name> (group:lobby) sends the player there through the queue of",
                "the proxy, like /play, and he lands on the spawn of the main world of the server he gets.",
                "That needs shared storage (storage.mode MYSQL or MONGO in config.yml) and the PRISMARIN proxy.",
                "The name or group of this server itself keeps /spawn here."));
        comments.put("teleport-on-join", List.of(
                "true takes every player to the spawn when he joins this server, where /spawn would take him here.",
                "Never when a home, warp or spawn teleport from another server brings him here."));
        comments.put("teleport-on-first-join", List.of(
                "true takes a player to the spawn the first time he joins this server."));
        comments.put("respawn-at-spawn", List.of(
                "true lets players respawn at the spawn after death, unless they have a bed or respawn anchor.",
                "Leaving the End through its portal leads to the spawn of the main world."));
        comments.put("lobby-worlds", List.of(
                "Worlds in which PrismarinLobby keeps the spawn, when it runs on this server and counts the world",
                "as a lobby world: /spawn leads to the lobby spawn, /setspawn sets the lobby spawn (with the",
                "permission prismarin.lobby.setspawn of the lobby), join and respawn are left to the lobby.",
                "Add the worlds of further world lobbies here. Without PrismarinLobby this list does nothing."));
        comments.put("commands", List.of(
                "false removes a single command everywhere: it neither runs nor shows up in suggestions.",
                "Needs a restart, /prismarin reload does not add or remove commands. Without /setspawn here,",
                "PrismarinLobby keeps its own /setspawn."));
        return comments;
    }
}

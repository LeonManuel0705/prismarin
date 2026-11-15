package net.prismarin.core.playtime;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Stream;
import net.prismarin.api.playtime.PlaytimeMilestone;
import net.prismarin.api.reward.Reward;
import net.prismarin.shared.config.YamlComments;
import net.prismarin.shared.reward.RewardConfig;
import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

public record PlaytimeSettings(int intervalSeconds, int afkMinutes, boolean countAfk, boolean perGroup,
                               Activity activity, int topGroups, List<PlaytimeMilestone> milestones,
                               List<String> problems) {

    public static final String FILE_NAME = "playtime.yml";

    static final int DEFAULT_INTERVAL = 60;
    static final int MIN_INTERVAL = 10;
    static final int MAX_INTERVAL = 3_600;
    static final int DEFAULT_AFK_MINUTES = 5;
    static final int MAX_AFK_MINUTES = 1_440;
    static final int DEFAULT_TOP_GROUPS = 3;
    static final int MAX_TOP_GROUPS = 20;

    public record Activity(boolean move, boolean look, boolean chat, boolean commands, boolean interact) {

        public static final Activity ALL = new Activity(true, true, true, true, true);
    }

    private record Seed(long hours, long amount) {
    }

    private static final List<Seed> SEEDS = List.of(new Seed(1L, 100L), new Seed(10L, 500L), new Seed(50L, 1_500L),
            new Seed(100L, 3_000L));

    private static final List<String> HEADER = Stream.concat(Stream.of(
            "Playtime of every player. Each server adds the time the players on it actually play to the stats",
            "playtime.total and playtime.<group> (the group of this server in servers.yml) every interval-seconds,",
            "so /stats, weekly and monthly totals, ranks, %prismarin_stat_playtime.total% and the lobby",
            "leaderboards (/leaderboard create most-played playtime.total weekly) work for playtime as well.",
            "With MONGO or MYSQL storage every server counts into the same numbers, with LOCAL or SQLITE each its own.",
            "Every server reads its own copy, keep it the same on every server.",
            "",
            "A milestone reward is written like in daily-rewards.yml: currencies (any currency of",
            "economy.currencies), xp, levels, commands (run by the console, %player%, %uuid% and %hours% are",
            "replaced), message (a text, a message key or one text per language) and custom (rewards other",
            "plugins register through the API).",
            "%player% is the real name, also while the player is nicked. Vanilla commands such as give also",
            "take %uuid%, which finds the player under a nick too.",
            ""), YamlComments.TEXT_HELP.stream()).toList();

    private static final Map<String, List<String>> COMMENTS = Map.ofEntries(
            Map.entry("interval-seconds", List.of(
                    "How often the counted time of the players on this server is written, 10 to 3600.",
                    "Nothing is lost in between, a player who leaves is written at once.")),
            Map.entry("afk-minutes", List.of(
                    "Minutes without activity after which a player counts as AFK. 0 never marks anyone as AFK.")),
            Map.entry("count-afk", List.of("true counts the time a player is AFK as playtime too.")),
            Map.entry("per-group", List.of(
                    "Keeps one stat per server group next to the total, for example playtime.bedwars.",
                    "false counts playtime.total only.")),
            Map.entry("activity", List.of(
                    "What counts as activity. move: walking, swimming or flying, not while riding.",
                    "look: turning the head. chat and commands. interact: clicks on blocks, entities, items and",
                    "inventories, sneaking and changing the hotbar slot. Turn move off when water streams or",
                    "pistons push AFK players around.")),
            Map.entry("command", List.of("Layout of /playtime.")),
            Map.entry("command.top-groups", List.of(
                    "Server groups listed under \"Most played\", 0 to 20. 0 hides the list.")),
            Map.entry("milestones", List.of(
                    "Rewards when the total playtime of a player reaches this many hours. Each milestone is given",
                    "once per player, with MONGO or MYSQL once in the whole network. A milestone added later is",
                    "given to everyone who is past it the next time they play. milestones: {} turns them off.")));

    public PlaytimeSettings {
        activity = activity == null ? Activity.ALL : activity;
        milestones = milestones.stream().sorted(Comparator.comparingLong(PlaytimeMilestone::hours)).toList();
        problems = List.copyOf(problems);
    }

    public long afkMillis() {
        return afkMinutes * 60_000L;
    }

    public static PlaytimeSettings load(Path file, String currency) {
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
                return read(filled(currency), List.of(FILE_NAME + " could not be read, using the defaults: "
                        + e.getMessage()));
            }
            if (fillDefaults(root, currency)) {
                loader.save(root);
            }
            YamlComments.apply(file, HEADER, COMMENTS);
            return read(root, List.of());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static PlaytimeSettings defaults(String currency) {
        return read(filled(currency), List.of());
    }

    static PlaytimeSettings read(ConfigurationNode root, List<String> initial) {
        List<String> problems = new ArrayList<>(initial);
        int interval = bounded(root.node("interval-seconds"), "interval-seconds", DEFAULT_INTERVAL, MIN_INTERVAL,
                MAX_INTERVAL, problems);
        int afk = bounded(root.node("afk-minutes"), "afk-minutes", DEFAULT_AFK_MINUTES, 0, MAX_AFK_MINUTES,
                problems);
        int top = bounded(root.node("command", "top-groups"), "command.top-groups", DEFAULT_TOP_GROUPS, 0,
                MAX_TOP_GROUPS, problems);
        ConfigurationNode activity = root.node("activity");
        Activity counted = new Activity(activity.node("move").getBoolean(true),
                activity.node("look").getBoolean(true), activity.node("chat").getBoolean(true),
                activity.node("commands").getBoolean(true), activity.node("interact").getBoolean(true));
        ConfigurationNode section = root.node("milestones");
        if (!section.virtual() && !section.empty() && !section.isMap()) {
            problems.add("milestones must be a section with the hours as keys, using none");
        }
        Map<Long, PlaytimeMilestone> milestones = new TreeMap<>();
        section.childrenMap().forEach((key, node) -> hours(key, problems).ifPresent(hours -> {
            if (milestones.containsKey(hours)) {
                problems.add("milestones." + key + " repeats the milestone of " + hours + " hours, the last one wins");
            }
            milestones.put(hours, new PlaytimeMilestone(hours, RewardConfig.read(node, "milestones." + key,
                    problems)));
        }));
        return new PlaytimeSettings(interval, afk, root.node("count-afk").getBoolean(false),
                root.node("per-group").getBoolean(true), counted, top, List.copyOf(milestones.values()), problems);
    }

    static boolean fillDefaults(ConfigurationNode root, String currency) throws SerializationException {
        boolean changed = false;
        changed |= setIfAbsent(root.node("interval-seconds"), DEFAULT_INTERVAL);
        changed |= setIfAbsent(root.node("afk-minutes"), DEFAULT_AFK_MINUTES);
        changed |= setIfAbsent(root.node("count-afk"), false);
        changed |= setIfAbsent(root.node("per-group"), true);
        changed |= setIfAbsent(root.node("activity", "move"), true);
        changed |= setIfAbsent(root.node("activity", "look"), true);
        changed |= setIfAbsent(root.node("activity", "chat"), true);
        changed |= setIfAbsent(root.node("activity", "commands"), true);
        changed |= setIfAbsent(root.node("activity", "interact"), true);
        changed |= setIfAbsent(root.node("command", "top-groups"), DEFAULT_TOP_GROUPS);
        if (root.node("milestones").virtual()) {
            for (Seed seed : SEEDS) {
                RewardConfig.write(root.node("milestones", Long.toString(seed.hours())),
                        Reward.currency(currency, seed.amount()));
            }
            changed = true;
        }
        return changed;
    }

    private static int bounded(ConfigurationNode node, String path, int fallback, int min, int max,
                               List<String> problems) {
        if (node.virtual()) {
            return fallback;
        }
        String text = node.getString("");
        int value;
        try {
            value = Integer.parseInt(text.strip());
        } catch (NumberFormatException e) {
            problems.add(path + " '" + text + "' is no whole number, using " + fallback);
            return fallback;
        }
        if (value < min || value > max) {
            int clamped = Math.clamp(value, min, max);
            problems.add(path + " " + value + " is outside " + min + " to " + max + ", using " + clamped);
            return clamped;
        }
        return value;
    }

    private static Optional<Long> hours(Object key, List<String> problems) {
        String text = key.toString().strip();
        if (!text.matches("\\d{1,7}") || Long.parseLong(text) < 1L
                || Long.parseLong(text) > PlaytimeMilestone.MAX_HOURS) {
            problems.add("milestones." + key + " is no number of hours from 1 to " + PlaytimeMilestone.MAX_HOURS);
            return Optional.empty();
        }
        return Optional.of(Long.parseLong(text));
    }

    private static CommentedConfigurationNode filled(String currency) {
        CommentedConfigurationNode root = CommentedConfigurationNode.root();
        try {
            fillDefaults(root, currency);
        } catch (SerializationException e) {
            throw new IllegalStateException(e);
        }
        return root;
    }

    private static boolean setIfAbsent(ConfigurationNode node, Object value) throws SerializationException {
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

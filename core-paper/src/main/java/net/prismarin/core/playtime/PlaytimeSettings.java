// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.playtime;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;
import net.prismarin.api.playtime.ActivityKind;
import net.prismarin.api.playtime.PlaytimeMilestone;
import net.prismarin.api.reward.Reward;
import net.prismarin.shared.config.YamlComments;
import net.prismarin.shared.config.YamlFiles;
import net.prismarin.shared.config.YamlProblem;
import net.prismarin.shared.reward.RewardConfig;
import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

public record PlaytimeSettings(int intervalSeconds, int afkMinutes, boolean perGroup, Activity activity,
                               Breaks breaks, AutoKick kick, int topGroups, List<PlaytimeMilestone> milestones,
                               List<String> problems) {

    public static final String FILE_NAME = "playtime.yml";

    static final int DEFAULT_INTERVAL = 60;
    static final int MIN_INTERVAL = 10;
    static final int MAX_INTERVAL = 3_600;
    static final int DEFAULT_AFK_MINUTES = 5;
    static final int MAX_AFK_MINUTES = 1_440;
    static final int DEFAULT_TOP_GROUPS = 3;
    static final int MAX_TOP_GROUPS = 20;
    static final int DEFAULT_REQUIRED = 2;
    static final int DEFAULT_LOOK_DEGREES = 15;
    static final int MAX_LOOK_DEGREES = 180;
    static final int DEFAULT_PAUSE_MINUTES = 15;
    static final int MAX_MINUTES = 10_080;
    static final int DEFAULT_REPEAT_MINUTES = 30;
    static final int DEFAULT_WARNING_MINUTES = 5;
    static final int MAX_KICK_OPTIONS = 8;
    static final String GENTLE = "playtime.break.gentle";
    static final String STRONG = "playtime.break.strong";

    public record Activity(int required, int lookDegrees, Set<ActivityKind> kinds) {

        public static final Activity DEFAULT = new Activity(DEFAULT_REQUIRED, DEFAULT_LOOK_DEGREES,
                EnumSet.allOf(ActivityKind.class));

        public Activity {
            kinds = kinds == null || kinds.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(kinds));
            required = Math.clamp(required, 1, Math.max(1, kinds.size()));
            lookDegrees = Math.clamp(lookDegrees, 0, MAX_LOOK_DEGREES);
        }

        public boolean counts(ActivityKind kind) {
            return kinds.contains(kind);
        }
    }

    public record Breaks(boolean enabled, int pauseMinutes, Map<Long, String> reminders, int repeatMinutes) {

        public static final Breaks DEFAULT = new Breaks(true, DEFAULT_PAUSE_MINUTES,
                Map.of(120L, GENTLE, 180L, STRONG, 240L, STRONG), DEFAULT_REPEAT_MINUTES);

        public Breaks {
            pauseMinutes = Math.clamp(pauseMinutes, 0, MAX_MINUTES);
            repeatMinutes = Math.clamp(repeatMinutes, 0, MAX_MINUTES);
            reminders = Collections.unmodifiableMap(new TreeMap<>(reminders == null ? Map.of() : reminders));
        }

        public long pauseMillis() {
            return pauseMinutes * 60_000L;
        }
    }

    public enum Basis {
        STREAK("streak"),
        TODAY("today");

        private final String id;

        Basis(String id) {
            this.id = id;
        }

        public String id() {
            return id;
        }

        static Optional<Basis> byId(String text) {
            String normalized = text == null ? "" : text.strip().toLowerCase(Locale.ROOT);
            for (Basis basis : values()) {
                if (basis.id.equals(normalized)) {
                    return Optional.of(basis);
                }
            }
            return Optional.empty();
        }
    }

    public record AutoKick(boolean enabled, Basis counts, List<Integer> options, int warningMinutes,
                           boolean waitForRound) {

        public static final AutoKick DEFAULT = new AutoKick(true, Basis.STREAK, List.of(60, 120, 180, 240),
                DEFAULT_WARNING_MINUTES, true);

        public AutoKick {
            counts = counts == null ? Basis.STREAK : counts;
            options = List.copyOf(new TreeSet<>(options == null ? List.of() : options));
            warningMinutes = Math.clamp(warningMinutes, 0, MAX_MINUTES);
        }

        public boolean offered() {
            return enabled && !options.isEmpty();
        }
    }

    private record Seed(long hours, long amount) {
    }

    private static final List<Seed> SEEDS = List.of(new Seed(1L, 100L), new Seed(10L, 500L), new Seed(50L, 1_500L),
            new Seed(100L, 3_000L));

    private static final List<String> HEADER = Stream.concat(Stream.of(
            "Playtime of every player. Each server adds the time the players on it actually play to the stats",
            "playtime.total and playtime.<group> (the group of this server in servers.yml) every interval-seconds,",
            "and the time they are AFK to playtime.afk. So /stats, weekly and monthly totals, ranks,",
            "%prismarin_stat_playtime.total% and the lobby leaderboards (/leaderboard create most-played",
            "playtime.total weekly) work for playtime as well. The time of today is kept apart and starts again",
            "at the reset time of stats.yml (periods.reset-time).",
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
                    "A player counts as active while at least activity.required different kinds of activity",
                    "happened within this many minutes. Otherwise the time runs into the AFK timer playtime.afk",
                    "instead of the playtime. 0 never marks anyone as AFK.")),
            Map.entry("per-group", List.of(
                    "Keeps one stat per server group next to the total, for example playtime.bedwars.",
                    "false counts playtime.total only.")),
            Map.entry("activity", List.of(
                    "What counts as activity. keys: the movement keys, jump, sneak and sprint as the client reports",
                    "them, so water streams, pistons, minecarts and being pushed do not count. ViaBackwards makes up",
                    "the keys of old versions from their movement, for them being pushed counts too. Clients that",
                    "never report keys count real movement instead.",
                    "look: turning the head by at least look-degrees. chat and commands. clicks: clicks on blocks,",
                    "entities, items and inventories, swinging and changing the hotbar slot.")),
            Map.entry("activity.required", List.of(
                    "How many different kinds have to happen within afk-minutes, 1 to the number of kinds that",
                    "are on. With 2 a player who only clicks (an auto clicker) or only turns the head counts as AFK.")),
            Map.entry("activity.look-degrees", List.of(
                    "How far the head has to turn before it counts, 0 to 180. Keeps mouse jigglers out.")),
            Map.entry("breaks", List.of(
                    "Reminders in the chat after a long time of playing without a break. The time counts over the",
                    "whole network, a change of server does not reset it. Players can turn them off in /settings.")),
            Map.entry("breaks.pause-minutes", List.of(
                    "This many minutes without activity, offline or AFK, count as a break and start the count",
                    "again. They are counted from the last activity, the minutes until AFK is noticed included.")),
            Map.entry("breaks.reminders", List.of(
                    "Minutes of playing without a break and the message shown then: a message key of",
                    "messages_<language>.yml or a text. reminders: {} turns them off.")),
            Map.entry("breaks.repeat-minutes", List.of(
                    "After the last reminder it comes again every this many minutes. 0 shows it only once.")),
            Map.entry("auto-kick", List.of(
                    "Players can choose in /settings to be sent off the network after a time of their choice.",
                    "It never happens on their own, it is off for everyone until they pick a time.")),
            Map.entry("auto-kick.counts", List.of(
                    "streak counts the time without a break (see breaks.pause-minutes), today the playtime of",
                    "today. Who comes back before the break is over or on the same day is sent off again.")),
            Map.entry("auto-kick.options", List.of(
                    "The minutes a player can choose from, at most 8. options: [] hides the setting.")),
            Map.entry("auto-kick.warning-minutes", List.of(
                    "Minutes before the time is up when the player gets a warning. 0 sends no warning.")),
            Map.entry("auto-kick.wait-for-round", List.of(
                    "true waits until the round on this server is over (game state RUNNING) before sending a",
                    "player off. Game plugins can also hold it back through the PlaytimeKickEvent.")),
            Map.entry("command", List.of("Layout of /playtime.")),
            Map.entry("command.top-groups", List.of(
                    "Server groups listed under \"Most played\", 0 to 20. 0 hides the list.")),
            Map.entry("milestones", List.of(
                    "Rewards when the total playtime of a player reaches this many hours. Each milestone is given",
                    "once per player, with MONGO or MYSQL once in the whole network. A milestone added later is",
                    "given to everyone who is past it the next time they play. milestones: {} turns them off.")));

    public PlaytimeSettings {
        activity = activity == null ? Activity.DEFAULT : activity;
        breaks = breaks == null ? Breaks.DEFAULT : breaks;
        kick = kick == null ? AutoKick.DEFAULT : kick;
        milestones = milestones.stream().sorted(Comparator.comparingLong(PlaytimeMilestone::hours)).toList();
        problems = List.copyOf(problems);
    }

    public long afkMillis() {
        return afkMinutes * 60_000L;
    }

    public ActivityTracker.Rules rules() {
        return new ActivityTracker.Rules(afkMillis(), activity.required(), activity.kinds(), breaks.pauseMillis());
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
                        + YamlProblem.describe(e)));
            }
            List<String> notes = new ArrayList<>();
            if (fillDefaults(root, currency, notes)) {
                YamlFiles.save(file, root);
            }
            YamlComments.apply(file, HEADER, COMMENTS);
            return read(root, notes);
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
        Map<Long, PlaytimeMilestone> milestones = new TreeMap<>();
        ConfigurationNode section = root.node("milestones");
        if (!section.virtual() && !section.empty() && !section.isMap()) {
            problems.add("milestones must be a section with the hours as keys, using none");
        }
        section.childrenMap().forEach((key, node) -> hours(key, problems).ifPresent(hours -> {
            if (milestones.containsKey(hours)) {
                problems.add("milestones." + key + " repeats the milestone of " + hours + " hours, the last one wins");
            }
            milestones.put(hours, new PlaytimeMilestone(hours, RewardConfig.read(node, "milestones." + key,
                    problems)));
        }));
        Breaks breaks = breaks(root.node("breaks"), problems);
        if (interval * 2L > breaks.pauseMinutes() * 60L) {
            problems.add("interval-seconds " + interval + " is not clearly shorter than breaks.pause-minutes "
                    + breaks.pauseMinutes() + ", a change of server can then end the time without a break");
        }
        return new PlaytimeSettings(interval, afk, root.node("per-group").getBoolean(true),
                activity(root.node("activity"), problems), breaks, kick(root.node("auto-kick"), problems), top,
                List.copyOf(milestones.values()), problems);
    }

    private static Activity activity(ConfigurationNode node, List<String> problems) {
        Set<ActivityKind> kinds = EnumSet.noneOf(ActivityKind.class);
        for (ActivityKind kind : ActivityKind.values()) {
            if (node.node(kind.id()).getBoolean(true)) {
                kinds.add(kind);
            }
        }
        int required = bounded(node.node("required"), "activity.required", DEFAULT_REQUIRED, 1,
                ActivityKind.values().length, problems);
        if (!kinds.isEmpty() && required > kinds.size()) {
            problems.add("activity.required " + required + " is more than the " + kinds.size()
                    + " kinds that are on, using " + kinds.size());
        }
        if (kinds.isEmpty()) {
            problems.add("activity turns every kind off, nobody is ever marked as AFK");
        }
        int degrees = bounded(node.node("look-degrees"), "activity.look-degrees", DEFAULT_LOOK_DEGREES, 0,
                MAX_LOOK_DEGREES, problems);
        return new Activity(required, degrees, kinds);
    }

    private static Breaks breaks(ConfigurationNode node, List<String> problems) {
        int pause = bounded(node.node("pause-minutes"), "breaks.pause-minutes", DEFAULT_PAUSE_MINUTES, 1,
                MAX_MINUTES, problems);
        int repeat = bounded(node.node("repeat-minutes"), "breaks.repeat-minutes", DEFAULT_REPEAT_MINUTES, 0,
                MAX_MINUTES, problems);
        ConfigurationNode section = node.node("reminders");
        Map<Long, String> reminders = new LinkedHashMap<>();
        if (!section.virtual() && !section.empty() && !section.isMap()) {
            problems.add("breaks.reminders must be a section with the minutes as keys, using none");
        }
        section.childrenMap().forEach((key, value) -> minutes(key, "breaks.reminders.", problems)
                .ifPresent(minutes -> {
                    String text = value.getString("");
                    if (text.isBlank()) {
                        problems.add("breaks.reminders." + key + " has no message, skipped");
                        return;
                    }
                    reminders.put(minutes, text);
                }));
        return new Breaks(node.node("enabled").getBoolean(true), pause, reminders, repeat);
    }

    private static AutoKick kick(ConfigurationNode node, List<String> problems) {
        String basisText = node.node("counts").getString(Basis.STREAK.id());
        Basis basis = Basis.byId(basisText).orElseGet(() -> {
            problems.add("auto-kick.counts '" + basisText + "' is neither streak nor today, using streak");
            return Basis.STREAK;
        });
        List<Integer> options = new ArrayList<>();
        ConfigurationNode list = node.node("options");
        if (!list.virtual() && !list.isList() && !list.empty()) {
            problems.add("auto-kick.options must be a list of minutes, using none");
        }
        for (ConfigurationNode entry : list.childrenList()) {
            minutes(entry.getString(""), "auto-kick.options: ", problems).ifPresent(value -> {
                if (options.contains(value.intValue())) {
                    return;
                }
                if (options.size() >= MAX_KICK_OPTIONS) {
                    problems.add("auto-kick.options takes at most " + MAX_KICK_OPTIONS + " times, " + value
                            + " is skipped");
                    return;
                }
                options.add(value.intValue());
            });
        }
        int warning = bounded(node.node("warning-minutes"), "auto-kick.warning-minutes", DEFAULT_WARNING_MINUTES,
                0, MAX_MINUTES, problems);
        return new AutoKick(node.node("enabled").getBoolean(true), basis, options, warning,
                node.node("wait-for-round").getBoolean(true));
    }

    static boolean fillDefaults(ConfigurationNode root, String currency, List<String> notes)
            throws SerializationException {
        boolean changed = migrate(root, notes);
        changed |= setIfAbsent(root.node("interval-seconds"), DEFAULT_INTERVAL);
        changed |= setIfAbsent(root.node("afk-minutes"), DEFAULT_AFK_MINUTES);
        changed |= setIfAbsent(root.node("per-group"), true);
        changed |= setIfAbsent(root.node("activity", "required"), DEFAULT_REQUIRED);
        changed |= setIfAbsent(root.node("activity", "look-degrees"), DEFAULT_LOOK_DEGREES);
        for (ActivityKind kind : ActivityKind.values()) {
            changed |= setIfAbsent(root.node("activity", kind.id()), true);
        }
        changed |= setIfAbsent(root.node("breaks", "enabled"), true);
        changed |= setIfAbsent(root.node("breaks", "pause-minutes"), DEFAULT_PAUSE_MINUTES);
        if (root.node("breaks", "reminders").virtual()) {
            Breaks.DEFAULT.reminders().forEach((minutes, message) -> {
                try {
                    root.node("breaks", "reminders", Long.toString(minutes)).set(message);
                } catch (SerializationException e) {
                    throw new IllegalStateException(e);
                }
            });
            changed = true;
        }
        changed |= setIfAbsent(root.node("breaks", "repeat-minutes"), DEFAULT_REPEAT_MINUTES);
        changed |= setIfAbsent(root.node("auto-kick", "enabled"), true);
        changed |= setIfAbsent(root.node("auto-kick", "counts"), Basis.STREAK.id());
        if (root.node("auto-kick", "options").virtual()) {
            root.node("auto-kick", "options").setList(Integer.class, AutoKick.DEFAULT.options());
            changed = true;
        }
        changed |= setIfAbsent(root.node("auto-kick", "warning-minutes"), DEFAULT_WARNING_MINUTES);
        changed |= setIfAbsent(root.node("auto-kick", "wait-for-round"), true);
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

    private static boolean migrate(ConfigurationNode root, List<String> notes) throws SerializationException {
        boolean changed = false;
        ConfigurationNode activity = root.node("activity");
        changed |= rename(activity, "move", ActivityKind.KEYS.id());
        changed |= rename(activity, "interact", ActivityKind.CLICKS.id());
        ConfigurationNode countAfk = root.node("count-afk");
        if (!countAfk.virtual()) {
            if (countAfk.getBoolean(false)) {
                notes.add("count-afk: true was removed, AFK time is no playtime any more and counts into its own "
                        + "timer playtime.afk");
            }
            root.removeChild("count-afk");
            changed = true;
        }
        return changed;
    }

    private static boolean rename(ConfigurationNode parent, String old, String fresh) throws SerializationException {
        ConfigurationNode previous = parent.node(old);
        if (previous.virtual()) {
            return false;
        }
        if (parent.node(fresh).virtual()) {
            parent.node(fresh).set(previous.raw());
        }
        parent.removeChild(old);
        return true;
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

    private static Optional<Long> minutes(Object key, String path, List<String> problems) {
        String text = key == null ? "" : key.toString().strip();
        if (!text.matches("\\d{1,5}") || Long.parseLong(text) < 1L || Long.parseLong(text) > MAX_MINUTES) {
            problems.add(path + key + " is no number of minutes from 1 to " + MAX_MINUTES);
            return Optional.empty();
        }
        return Optional.of(Long.parseLong(text));
    }

    private static CommentedConfigurationNode filled(String currency) {
        CommentedConfigurationNode root = CommentedConfigurationNode.root();
        try {
            fillDefaults(root, currency, new ArrayList<>());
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

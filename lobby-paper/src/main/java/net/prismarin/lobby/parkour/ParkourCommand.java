// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.parkour;

import com.google.inject.Inject;
import com.google.inject.Provider;
import com.google.inject.Singleton;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalLong;
import java.util.logging.Level;
import java.util.stream.IntStream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.api.reward.Reward;
import net.prismarin.api.stats.LeaderboardEntry;
import net.prismarin.api.stats.StatPeriod;
import net.prismarin.core.locale.PlayerLocales;
import net.prismarin.core.reward.RewardSummary;
import net.prismarin.lobby.LobbyPlugin;
import net.prismarin.lobby.api.ParkourGoal;
import net.prismarin.lobby.util.PressurePlates;
import net.prismarin.lobby.world.LobbyWorlds;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.text.Numbers;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

@Singleton
public final class ParkourCommand implements TabExecutor {

    public static final String ADMIN_PERMISSION = "prismarin.lobby.parkour.admin";

    private static final int TOP_SIZE = 10;

    private enum Placement {
        START,
        CHECKPOINT,
        FINISH
    }

    private final LobbyPlugin plugin;
    private final PaperParkour parkour;
    private final ParkourStats stats;
    private final LobbyWorlds worlds;
    private final LocaleService locale;
    private final ProfileService profiles;
    private final CoreConfig config;
    private final Provider<RewardSummary> summary;

    @Inject
    public ParkourCommand(LobbyPlugin plugin, PaperParkour parkour, ParkourStats stats, LobbyWorlds worlds,
                          LocaleService locale, ProfileService profiles, CoreConfig config,
                          Provider<RewardSummary> summary) {
        this.plugin = plugin;
        this.parkour = parkour;
        this.stats = stats;
        this.worlds = worlds;
        this.locale = locale;
        this.profiles = profiles;
        this.config = config;
        this.summary = summary;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        boolean admin = sender.hasPermission(ADMIN_PERMISSION);
        ParkourArguments.Result result = ParkourArguments.parse(args);
        if (result instanceof ParkourArguments.Invalid invalid) {
            if (invalid.admin() && !admin) {
                send(sender, "general.no-permission");
            } else if (invalid.messageKey().equals("lobby.parkour.usage")) {
                usage(sender, admin);
            } else {
                send(sender, invalid.messageKey(), Placeholder.unparsed("id", invalid.value()),
                        Placeholder.unparsed("value", invalid.value()));
            }
            return true;
        }
        ParkourArguments.Action action = (ParkourArguments.Action) result;
        if (action.kind().admin() && !admin) {
            send(sender, "general.no-permission");
            return true;
        }
        switch (action.kind()) {
            case CREATE -> create(sender, action.course());
            case SET_START -> place(sender, action.course(), Placement.START);
            case ADD_CHECKPOINT -> place(sender, action.course(), Placement.CHECKPOINT);
            case SET_FINISH -> place(sender, action.course(), Placement.FINISH);
            case REMOVE_CHECKPOINT -> removeCheckpoint(sender, action.course(), action.number());
            case SET_FALL -> setFall(sender, action.course(), action.height());
            case REMOVE -> remove(sender, action.course());
            case LIST -> list(sender);
            case INFO -> info(sender, action.course());
            case RELOAD -> reload(sender);
            case LEAVE -> self(sender).ifPresent(parkour::leave);
            case CHECKPOINT -> self(sender).ifPresent(parkour::toCheckpoint);
            case RESTART -> self(sender).ifPresent(parkour::restart);
            case TOP -> top(sender, action.course());
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        boolean admin = sender.hasPermission(ADMIN_PERMISSION);
        List<ParkourArguments.Kind> kinds = admin ? List.of(ParkourArguments.Kind.values())
                : ParkourArguments.Kind.forPlayers();
        if (args.length == 1) {
            return filter(kinds.stream().map(ParkourArguments.Kind::id).toList(), args[0]);
        }
        Optional<ParkourArguments.Kind> kind = ParkourArguments.Kind.byId(args[0]).filter(kinds::contains);
        if (kind.isEmpty() || !kind.get().takesCourse() || kind.get() == ParkourArguments.Kind.CREATE) {
            return List.of();
        }
        List<ParkourCourse> courses = parkour.file().courses();
        if (args.length == 2) {
            return filter(courses.stream()
                    .filter(course -> kind.get() != ParkourArguments.Kind.TOP || course.ready())
                    .map(ParkourCourse::id).toList(), args[1]);
        }
        if (args.length != 3) {
            return List.of();
        }
        Optional<ParkourCourse> course = parkour.file().course(args[1]);
        if (kind.get() == ParkourArguments.Kind.REMOVE_CHECKPOINT) {
            int size = course.map(ParkourCourse::size).orElse(0);
            return filter(IntStream.rangeClosed(1, size).mapToObj(Integer::toString).toList(), args[2]);
        }
        if (kind.get() == ParkourArguments.Kind.SET_FALL) {
            List<String> options = new ArrayList<>(List.of(ParkourArguments.OFF));
            if (sender instanceof Player player) {
                options.add(Integer.toString(player.getLocation().getBlockY()));
            }
            return filter(options, args[2]);
        }
        return List.of();
    }

    private void create(CommandSender sender, String id) {
        Optional<Player> found = self(sender);
        if (found.isEmpty() || !writable(sender)) {
            return;
        }
        Player player = found.get();
        if (parkour.file().taken(id)) {
            send(sender, "lobby.parkour.exists", Placeholder.unparsed("id", id));
            return;
        }
        parkour.update(ParkourCourse.create(id, player.getWorld().getName()));
        List<Component> replies = new ArrayList<>();
        replies.add(render(sender, "lobby.parkour.created", Placeholder.unparsed("id", id)));
        if (!worlds.isLobbyWorld(player.getWorld())) {
            replies.add(render(sender, "lobby.parkour.not-lobby-world",
                    Placeholder.unparsed("world", player.getWorld().getName())));
        }
        save(sender, replies);
    }

    private void place(CommandSender sender, String id, Placement placement) {
        Optional<Player> found = self(sender);
        if (found.isEmpty() || !writable(sender)) {
            return;
        }
        Player player = found.get();
        Optional<ParkourCourse> course = course(sender, id);
        if (course.isEmpty()) {
            return;
        }
        if (!course.get().world().equals(player.getWorld().getName())) {
            send(sender, "lobby.parkour.other-world", Placeholder.unparsed("id", id),
                    Placeholder.unparsed("world", course.get().world()));
            return;
        }
        Optional<Block> plate = PressurePlates.find(player);
        if (plate.isEmpty()) {
            send(sender, "lobby.parkour.no-plate");
            return;
        }
        Block block = plate.get();
        ParkourPoint point = new ParkourPoint(block.getX(), block.getY(), block.getZ(), player.getLocation().getYaw());
        Optional<ParkourCourse.Role> role = course.get().role(point);
        if (role.isPresent() && !sameRole(role.get(), placement)) {
            send(sender, "lobby.parkour.plate-taken", Placeholder.unparsed("id", id),
                    Placeholder.component("role", role(sender, role.get())));
            return;
        }
        if (placement == Placement.CHECKPOINT && course.get().size() >= ParkourCourse.MAX_CHECKPOINTS) {
            send(sender, "lobby.parkour.too-many", Placeholder.unparsed("id", id),
                    Placeholder.unparsed("max", Numbers.format(ParkourCourse.MAX_CHECKPOINTS, language(sender))));
            return;
        }
        ParkourCourse updated = switch (placement) {
            case START -> course.get().withStart(point);
            case CHECKPOINT -> course.get().withCheckpoint(point);
            case FINISH -> course.get().withFinish(point);
        };
        parkour.update(updated);
        TagResolver[] where = {Placeholder.unparsed("id", id), Placeholder.unparsed("x", Integer.toString(point.x())),
                Placeholder.unparsed("y", Integer.toString(point.y())),
                Placeholder.unparsed("z", Integer.toString(point.z())),
                Placeholder.unparsed("number", Numbers.format(updated.size(), language(sender)))};
        List<Component> replies = new ArrayList<>();
        replies.add(render(sender, switch (placement) {
            case START -> "lobby.parkour.start-set";
            case CHECKPOINT -> "lobby.parkour.checkpoint-added";
            case FINISH -> "lobby.parkour.finish-set";
        }, where));
        if (updated.fallY().isPresent() && point.y() < updated.fallY().getAsDouble()) {
            replies.add(belowFall(sender, updated));
        }
        if (!course.get().ready() && updated.ready()) {
            replies.add(render(sender, "lobby.parkour.ready", Placeholder.unparsed("id", id)));
        }
        save(sender, replies);
    }

    private void removeCheckpoint(CommandSender sender, String id, int number) {
        if (!writable(sender)) {
            return;
        }
        Optional<ParkourCourse> course = course(sender, id);
        if (course.isEmpty()) {
            return;
        }
        if (course.get().checkpoint(number).isEmpty()) {
            send(sender, "lobby.parkour.no-checkpoint", Placeholder.unparsed("id", id),
                    Placeholder.unparsed("number", Numbers.format(number, language(sender))),
                    Placeholder.unparsed("checkpoints", Numbers.format(course.get().size(), language(sender))));
            return;
        }
        parkour.update(course.get().withoutCheckpoint(number));
        save(sender, List.of(render(sender, "lobby.parkour.checkpoint-removed", Placeholder.unparsed("id", id),
                Placeholder.unparsed("number", Numbers.format(number, language(sender))))));
    }

    private void setFall(CommandSender sender, String id, OptionalDouble height) {
        if (!writable(sender)) {
            return;
        }
        Optional<ParkourCourse> course = course(sender, id);
        if (course.isEmpty()) {
            return;
        }
        ParkourCourse updated = course.get().withFallY(height);
        parkour.update(updated);
        List<Component> replies = new ArrayList<>();
        if (height.isPresent()) {
            replies.add(render(sender, "lobby.parkour.fall-set", Placeholder.unparsed("id", id),
                    Placeholder.unparsed("y", formatHeight(height.getAsDouble()))));
            if (updated.lowestPlate().isPresent() && updated.lowestPlate().getAsDouble() < height.getAsDouble()) {
                replies.add(belowFall(sender, updated));
            }
        } else {
            replies.add(render(sender, "lobby.parkour.fall-cleared", Placeholder.unparsed("id", id)));
        }
        save(sender, replies);
    }

    private void remove(CommandSender sender, String id) {
        if (!writable(sender)) {
            return;
        }
        if (!parkour.file().taken(id)) {
            send(sender, "lobby.parkour.unknown", Placeholder.unparsed("id", id));
            return;
        }
        parkour.remove(id);
        save(sender, List.of(render(sender, "lobby.parkour.removed", Placeholder.unparsed("id", id))));
    }

    private void list(CommandSender sender) {
        List<ParkourCourse> courses = parkour.file().courses();
        if (courses.isEmpty()) {
            send(sender, "lobby.parkour.list-empty");
            return;
        }
        Locale language = language(sender);
        sender.sendMessage(locale.render("lobby.parkour.list-header", language,
                Placeholder.unparsed("count", Numbers.format(courses.size(), language))));
        for (ParkourCourse course : courses) {
            sender.sendMessage(locale.render("lobby.parkour.list-entry", language,
                    Placeholder.unparsed("id", course.id()),
                    Placeholder.component("course", parkour.name(course, language)),
                    Placeholder.unparsed("checkpoints", Numbers.format(course.size(), language)),
                    Placeholder.component("state", state(course, language)),
                    Placeholder.unparsed("world", course.world())));
        }
    }

    private void info(CommandSender sender, String id) {
        Optional<ParkourCourse> found = course(sender, id);
        if (found.isEmpty()) {
            return;
        }
        ParkourCourse course = found.get();
        Locale language = language(sender);
        List<Component> lines = new ArrayList<>();
        lines.add(locale.render("lobby.parkour.info.header", language, Placeholder.unparsed("id", course.id()),
                Placeholder.component("course", parkour.name(course, language)),
                Placeholder.component("state", state(course, language))));
        lines.add(locale.render("lobby.parkour.info.world", language, Placeholder.unparsed("world", course.world())));
        lines.add(locale.render("lobby.parkour.info.start", language,
                Placeholder.component("value", point(course.start(), language))));
        lines.add(locale.render("lobby.parkour.info.checkpoints", language,
                Placeholder.unparsed("count", Numbers.format(course.size(), language))));
        for (int number = 1; number <= course.size(); number++) {
            lines.add(locale.render("lobby.parkour.info.checkpoint", language,
                    Placeholder.unparsed("number", Numbers.format(number, language)),
                    Placeholder.component("value", point(course.checkpoint(number), language))));
        }
        lines.add(locale.render("lobby.parkour.info.finish", language,
                Placeholder.component("value", point(course.finish(), language))));
        lines.add(locale.render("lobby.parkour.info.fall", language, Placeholder.component("value",
                course.fallY().isPresent()
                        ? Component.text(formatHeight(course.fallY().getAsDouble()))
                        : locale.render("lobby.parkour.info.void", language))));
        lines.add(locale.render(course.hologram() ? "lobby.parkour.info.hologram-on"
                : "lobby.parkour.info.hologram-off", language));
        lines.add(locale.render("lobby.parkour.info.stats", language,
                Placeholder.unparsed("best", course.bestTimeKey()),
                Placeholder.unparsed("completions", course.completionsKey())));
        Optional<LeaderboardEntry> record = stats.record(course.id());
        lines.add(record.isPresent()
                ? locale.render("lobby.parkour.info.record", language,
                        Placeholder.unparsed("player", record.get().name()),
                        Placeholder.unparsed("time", ParkourTimes.format(record.get().value())))
                : locale.render("lobby.parkour.info.no-record", language));
        ParkourRewards rewards = course.rewards();
        rewards(lines, locale.render("lobby.parkour.info.reward-first", language), rewards.first(), language);
        rewards(lines, locale.render("lobby.parkour.info.reward-best", language, Placeholder.unparsed("hours",
                Numbers.format(rewards.bestCooldown().toHours(), language))), rewards.best(), language);
        if (rewards.goals().isEmpty()) {
            lines.add(locale.render("lobby.parkour.info.goals-none", language));
        }
        for (ParkourGoal goal : rewards.goals()) {
            rewards(lines, locale.render("lobby.parkour.info.goal", language,
                    Placeholder.unparsed("goal", ParkourTimes.format(goal.timeMillis()))), goal.reward(), language);
        }
        lines.forEach(sender::sendMessage);
    }

    private void reload(CommandSender sender) {
        parkour.reload().whenComplete((fresh, error) -> plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (error != null) {
                plugin.getLogger().log(Level.WARNING, "Could not reload " + ParkourFile.FILE_NAME, error);
                send(sender, "lobby.parkour.reload-failed");
                return;
            }
            parkour.use(fresh);
            Locale language = language(sender);
            if (!fresh.readable()) {
                send(sender, "lobby.parkour.unreadable");
                return;
            }
            sender.sendMessage(locale.render("lobby.parkour.reloaded", language,
                    Placeholder.unparsed("count", Numbers.format(fresh.courses().size(), language))));
            if (!fresh.warnings().isEmpty()) {
                sender.sendMessage(locale.render("lobby.parkour.reload-problems", language,
                        Placeholder.unparsed("count", Numbers.format(fresh.warnings().size(), language))));
            }
        }));
    }

    private void top(CommandSender sender, String id) {
        Optional<ParkourCourse> found = course(sender, id);
        if (found.isEmpty()) {
            return;
        }
        if (stats.service().isEmpty()) {
            send(sender, "lobby.parkour.stats-off");
            return;
        }
        ParkourCourse course = found.get();
        parkour.bestTimes(course.id(), StatPeriod.ALL_TIME, TOP_SIZE).whenComplete((entries, error) ->
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    Locale language = language(sender);
                    Component name = parkour.name(course, language);
                    if (error != null) {
                        plugin.getLogger().log(Level.WARNING, "Could not load the best times of " + course.id(),
                                error);
                        send(sender, "lobby.parkour.top.failed");
                        return;
                    }
                    if (entries.isEmpty()) {
                        send(sender, "lobby.parkour.top.empty", Placeholder.component("course", name));
                        return;
                    }
                    sender.sendMessage(locale.render("lobby.parkour.top.header", language,
                            Placeholder.component("course", name)));
                    for (LeaderboardEntry entry : entries) {
                        sender.sendMessage(locale.render("lobby.parkour.top.line", language,
                                Placeholder.unparsed("rank", Numbers.format(entry.rank(), language)),
                                Placeholder.unparsed("player", entry.name()),
                                Placeholder.unparsed("time", ParkourTimes.format(entry.value()))));
                    }
                    if (sender instanceof Player player) {
                        OptionalLong own = stats.cachedBest(player.getUniqueId(), course.id());
                        if (own.isPresent()) {
                            sender.sendMessage(locale.render("lobby.parkour.top.own", language,
                                    Placeholder.unparsed("time", ParkourTimes.format(own.getAsLong()))));
                        }
                    }
                }));
    }

    private void rewards(List<Component> lines, Component heading, Reward reward, Locale language) {
        lines.add(heading);
        List<Component> parts = summary.get().lines(reward, language);
        lines.addAll(parts.isEmpty() ? List.of(locale.render("lobby.parkour.info.reward-none", language)) : parts);
    }

    private Component point(Optional<ParkourPoint> point, Locale language) {
        return point.map(found -> locale.render("lobby.parkour.info.point", language,
                        Placeholder.unparsed("x", Integer.toString(found.x())),
                        Placeholder.unparsed("y", Integer.toString(found.y())),
                        Placeholder.unparsed("z", Integer.toString(found.z()))))
                .orElseGet(() -> locale.render("lobby.parkour.info.unset", language));
    }

    private Component state(ParkourCourse course, Locale language) {
        String key;
        if (course.ready()) {
            key = "ready";
        } else if (course.start().isEmpty() && course.finish().isEmpty()) {
            key = "empty";
        } else {
            key = course.start().isEmpty() ? "no-start" : "no-finish";
        }
        return locale.render("lobby.parkour.state." + key, language);
    }

    private Component role(CommandSender sender, ParkourCourse.Role role) {
        return switch (role.kind()) {
            case START -> render(sender, "lobby.parkour.role.start");
            case FINISH -> render(sender, "lobby.parkour.role.finish");
            case CHECKPOINT -> render(sender, "lobby.parkour.role.checkpoint",
                    Placeholder.unparsed("number", Numbers.format(role.number(), language(sender))));
        };
    }

    private Component belowFall(CommandSender sender, ParkourCourse course) {
        return render(sender, "lobby.parkour.below-fall", Placeholder.unparsed("id", course.id()),
                Placeholder.unparsed("y", formatHeight(course.fallY().orElse(0.0))));
    }

    private static boolean sameRole(ParkourCourse.Role role, Placement placement) {
        return role.kind() == ParkourCourse.Role.Kind.START && placement == Placement.START
                || role.kind() == ParkourCourse.Role.Kind.FINISH && placement == Placement.FINISH;
    }

    private Optional<ParkourCourse> course(CommandSender sender, String id) {
        Optional<ParkourCourse> course = parkour.file().course(id);
        if (course.isEmpty()) {
            send(sender, "lobby.parkour.unknown", Placeholder.unparsed("id", id));
        }
        return course;
    }

    private boolean writable(CommandSender sender) {
        if (parkour.file().readable()) {
            return true;
        }
        send(sender, "lobby.parkour.unreadable");
        return false;
    }

    private Optional<Player> self(CommandSender sender) {
        if (sender instanceof Player player) {
            return Optional.of(player);
        }
        send(sender, "general.players-only");
        return Optional.empty();
    }

    private void save(CommandSender sender, List<Component> replies) {
        parkour.save().whenComplete((done, error) -> plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (sender instanceof Player player && !player.isOnline()) {
                return;
            }
            if (error != null) {
                plugin.getLogger().log(Level.WARNING, "Could not save " + ParkourFile.FILE_NAME, error);
                send(sender, "lobby.parkour.failed");
                return;
            }
            replies.forEach(sender::sendMessage);
        }));
    }

    private void usage(CommandSender sender, boolean admin) {
        send(sender, "lobby.parkour.usage");
        if (admin) {
            send(sender, "lobby.parkour.usage-admin");
        }
    }

    private Locale language(CommandSender sender) {
        return sender instanceof Player player ? PlayerLocales.of(player, profiles)
                : Locale.forLanguageTag(config.defaultLocale());
    }

    private Component render(CommandSender sender, String key, TagResolver... resolvers) {
        return locale.render(key, language(sender), resolvers);
    }

    private void send(CommandSender sender, String key, TagResolver... resolvers) {
        sender.sendMessage(render(sender, key, resolvers));
    }

    private static String formatHeight(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    private static List<String> filter(List<String> options, String input) {
        String lower = input.toLowerCase(Locale.ROOT);
        return options.stream().filter(option -> option.toLowerCase(Locale.ROOT).startsWith(lower)).toList();
    }
}

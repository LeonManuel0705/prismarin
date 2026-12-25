// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.parkour;

import com.google.inject.Inject;
import com.google.inject.Provider;
import com.google.inject.Singleton;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.logging.Level;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.event.EventBus;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.player.PlayerService;
import net.prismarin.api.profile.PlayerProfile;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.api.reward.Reward;
import net.prismarin.api.reward.RewardContext;
import net.prismarin.api.stats.LeaderboardEntry;
import net.prismarin.api.stats.StatPeriod;
import net.prismarin.core.locale.ConfiguredText;
import net.prismarin.core.locale.PlayerLocales;
import net.prismarin.core.reward.RewardGranter;
import net.prismarin.core.reward.RewardSummary;
import net.prismarin.core.vanish.VanishService;
import net.prismarin.lobby.LobbyPlugin;
import net.prismarin.lobby.action.SoundSpec;
import net.prismarin.lobby.api.ParkourCancelEvent;
import net.prismarin.lobby.api.ParkourCheckpointEvent;
import net.prismarin.lobby.api.ParkourCourseInfo;
import net.prismarin.lobby.api.ParkourFinishEvent;
import net.prismarin.lobby.api.ParkourRunInfo;
import net.prismarin.lobby.api.ParkourService;
import net.prismarin.lobby.api.ParkourStartEvent;
import net.prismarin.lobby.config.LobbySettings;
import net.prismarin.lobby.item.LobbyItems;
import net.prismarin.lobby.player.BuildModeService;
import net.prismarin.lobby.player.LobbyPlayerSetup;
import net.prismarin.lobby.util.CooldownTracker;
import net.prismarin.lobby.world.LobbyWorlds;
import net.prismarin.shared.network.NetworkCalls;
import net.prismarin.shared.text.Numbers;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

@Singleton
public final class PaperParkour implements ParkourService {

    public static final String REWARD_SOURCE = "parkour";

    private static final long RECORD_REFRESH_TICKS = 20L * 60L;
    private static final long QUIET_MILLIS = 1_500L;
    private static final double SAME_SPOT = 0.01;

    private final LobbyPlugin plugin;
    private final ParkourTracker tracker;
    private final LobbyWorlds worlds;
    private final LobbySettings settings;
    private final LobbyItems lobbyItems;
    private final LobbyPlayerSetup setup;
    private final BuildModeService buildMode;
    private final VanishService vanish;
    private final LocaleService locale;
    private final ProfileService profiles;
    private final ConfiguredText texts;
    private final PlayerService players;
    private final EventBus events;
    private final ExecutorService executor;
    private final Provider<RewardGranter> granter;
    private final Provider<RewardSummary> summary;
    private final ParkourItems items;
    private final ParkourHolograms holograms;
    private final ParkourStats stats;
    private final Provider<ParkourListener> listener;
    private final ParkourRewardLedger ledger;
    private final CooldownTracker notices = new CooldownTracker(Duration.ofMillis(QUIET_MILLIS));
    private final CooldownTracker refusals = new CooldownTracker(Duration.ofSeconds(1));
    private final CooldownTracker clicks = new CooldownTracker(Duration.ofMillis(250));
    private final Map<UUID, Location> expected = new HashMap<>();
    private final Map<UUID, Boolean> flight = new HashMap<>();
    private final Map<UUID, Long> quiet = new HashMap<>();
    private volatile ParkourFile file;
    private volatile ParkourPlates plates = ParkourPlates.EMPTY;
    private CompletableFuture<Void> writes = CompletableFuture.completedFuture(null);
    private BukkitTask timer;
    private BukkitTask recordTask;
    private boolean running;

    @Inject
    public PaperParkour(LobbyPlugin plugin, ParkourTracker tracker, LobbyWorlds worlds, LobbySettings settings,
                        LobbyItems lobbyItems, LobbyPlayerSetup setup, BuildModeService buildMode,
                        VanishService vanish, LocaleService locale, ProfileService profiles, ConfiguredText texts,
                        PlayerService players, EventBus events, ExecutorService executor,
                        Provider<RewardGranter> granter, Provider<RewardSummary> summary, ParkourItems items,
                        ParkourHolograms holograms, ParkourStats stats, Provider<ParkourListener> listener,
                        ParkourRewardLedger ledger, ParkourFile file) {
        this.plugin = plugin;
        this.tracker = tracker;
        this.worlds = worlds;
        this.settings = settings;
        this.lobbyItems = lobbyItems;
        this.setup = setup;
        this.buildMode = buildMode;
        this.vanish = vanish;
        this.locale = locale;
        this.profiles = profiles;
        this.texts = texts;
        this.players = players;
        this.events = events;
        this.executor = executor;
        this.granter = granter;
        this.summary = summary;
        this.items = items;
        this.holograms = holograms;
        this.stats = stats;
        this.listener = listener;
        this.ledger = ledger;
        this.file = file;
    }

    public void start() {
        running = true;
        warn(file);
        plugin.getServer().getPluginManager().registerEvents(listener.get(), plugin);
        holograms.start(stats::record);
        apply();
        refreshRecords(file.courses());
        if (!file.courses().isEmpty() && stats.service().isEmpty()) {
            plugin.getLogger().info("Parkour runs work, but best times, records and rewards need the stats module"
                    + " of PrismarinCore, which is off");
        }
    }

    public void stop() {
        running = false;
        for (ParkourRun run : tracker.runs()) {
            Player player = plugin.getServer().getPlayer(run.player());
            if (player != null) {
                cancel(player, ParkourCancelEvent.Reason.SHUTDOWN);
            } else {
                tracker.cancel(run.player(), ParkourCancelEvent.Reason.SHUTDOWN).ifPresent(events::publish);
            }
        }
        stopTimer();
        if (recordTask != null) {
            recordTask.cancel();
            recordTask = null;
        }
        holograms.stop();
        stats.undefine();
        HandlerList.unregisterAll(listener.get());
        expected.clear();
        flight.clear();
        quiet.clear();
    }

    public ParkourFile file() {
        return file;
    }

    public void update(ParkourCourse course) {
        cancelRuns(course.id());
        file.put(course);
        apply();
    }

    public boolean remove(String id) {
        cancelRuns(id);
        boolean removed = file.remove(id);
        stats.forget(id);
        apply();
        return removed;
    }

    public CompletableFuture<Void> save() {
        ParkourFile current = file;
        CompletableFuture<Void> next = writes.thenRunAsync(current::save, executor);
        writes = next.exceptionally(error -> null);
        return next;
    }

    public CompletableFuture<ParkourFile> reload() {
        Path path = file.path();
        CompletableFuture<ParkourFile> loaded = writes.thenApplyAsync(done -> ParkourFile.load(path), executor);
        writes = loaded.handle((done, error) -> null);
        return loaded;
    }

    public void use(ParkourFile fresh) {
        for (ParkourRun run : tracker.runs()) {
            Player player = plugin.getServer().getPlayer(run.player());
            if (player != null) {
                cancel(player, ParkourCancelEvent.Reason.COURSE_CHANGED);
            }
        }
        file = fresh;
        warn(fresh);
        stats.forgetMissing(fresh.courses());
        apply();
        stopTimer();
        refreshRecords(fresh.courses());
    }

    public boolean touch(Player player, Block block) {
        List<ParkourPlates.Plate> found = plates.at(block.getWorld().getName(), block.getX(), block.getY(),
                block.getZ());
        if (found.isEmpty() || !worlds.isLobbyWorld(block.getWorld())) {
            return false;
        }
        Optional<ParkourRun> current = tracker.run(player.getUniqueId());
        if (current.isPresent()) {
            for (ParkourPlates.Plate plate : found) {
                if (plate.course().equals(current.get().course().id())) {
                    progress(player, current.get(), plate.role());
                    return true;
                }
            }
        }
        found.stream().filter(plate -> plate.role().kind() == ParkourCourse.Role.Kind.START).findFirst()
                .ifPresent(plate -> begin(player, plate.course()));
        return true;
    }

    public void moved(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        Optional<ParkourRun> found = tracker.run(player.getUniqueId());
        if (found.isEmpty()) {
            return;
        }
        ParkourRun run = found.get();
        if (player.isFlying()) {
            cancel(player, ParkourCancelEvent.Reason.FLIGHT);
            return;
        }
        Location to = event.getTo();
        if (run.atStart() && run.course().start().filter(start -> start.at(to.getBlockX(), to.getBlockY(),
                to.getBlockZ())).isEmpty()) {
            run.leftStart(tracker.now());
        }
        if (run.below(to.getY())) {
            ParkourPoint point = run.respawn();
            Location target = location(to.getWorld(), point);
            expected.put(player.getUniqueId(), target);
            event.setTo(target);
            player.setFallDistance(0.0f);
            back(player, run);
            play(player, ParkourSettings.FALL_SOUND);
        }
    }

    public void teleported(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        if (!tracker.running(player.getUniqueId())) {
            return;
        }
        Location target = expected.remove(player.getUniqueId());
        Location to = event.getTo();
        if (target != null && sameSpot(target, to)) {
            return;
        }
        Location from = event.getFrom();
        boolean sameWorld = Objects.equals(from.getWorld(), to.getWorld());
        double distance = sameWorld ? from.distance(to) : Double.MAX_VALUE;
        switch (ParkourGuard.teleport(event.getCause().name(), sameWorld, distance)) {
            case ALLOW -> {
            }
            case BLOCK -> {
                event.setCancelled(true);
                notice(player, "lobby.parkour.blocked.pearl");
            }
            case CANCEL -> cancel(player, ParkourCancelEvent.Reason.TELEPORT);
        }
    }

    public void flightToggled(PlayerToggleFlightEvent event) {
        Player player = event.getPlayer();
        if (!event.isFlying() || !tracker.running(player.getUniqueId())) {
            return;
        }
        event.setCancelled(true);
        player.setAllowFlight(false);
        notice(player, "lobby.parkour.blocked.flight");
    }

    public boolean block(Player player, String key) {
        if (!tracker.running(player.getUniqueId())) {
            return false;
        }
        notice(player, key);
        return true;
    }

    public boolean click(Player player, ItemStack item, boolean right) {
        Optional<String> action = items.action(item);
        if (action.isEmpty()) {
            return false;
        }
        if (!right || !clicks.tryUse(player.getUniqueId(), tracker.now())) {
            return true;
        }
        if (!tracker.running(player.getUniqueId())) {
            lobbyItems.removeAll(player);
            if (worlds.isLobbyWorld(player.getWorld())) {
                setup.refreshItems(player);
            }
            return true;
        }
        switch (action.get()) {
            case ParkourSettings.CHECKPOINT_ITEM -> toCheckpoint(player);
            case ParkourSettings.RESTART_ITEM -> restart(player);
            case ParkourSettings.LEAVE_ITEM -> leave(player);
            default -> {
            }
        }
        return true;
    }

    public boolean toCheckpoint(Player player) {
        Optional<ParkourRun> run = tracker.run(player.getUniqueId());
        if (run.isEmpty()) {
            send(player, "lobby.parkour.not-running");
            return false;
        }
        if (teleport(player, run.get().respawn())) {
            back(player, run.get());
        }
        return true;
    }

    public boolean restart(Player player) {
        Optional<ParkourRun> run = tracker.run(player.getUniqueId());
        if (run.isEmpty()) {
            send(player, "lobby.parkour.not-running");
            return false;
        }
        return restart(player, run.get(), true);
    }

    public boolean leave(Player player) {
        if (!cancel(player, ParkourCancelEvent.Reason.LEFT)) {
            send(player, "lobby.parkour.not-running");
            return false;
        }
        return true;
    }

    public void quit(Player player) {
        UUID id = player.getUniqueId();
        cancel(player, ParkourCancelEvent.Reason.QUIT);
        notices.clear(id);
        refusals.clear(id);
        clicks.clear(id);
    }

    public boolean cancel(Player player, ParkourCancelEvent.Reason reason) {
        return cancel(player, reason, TagResolver.empty());
    }

    public void effectChanged(Player player, String action, PotionEffectType type) {
        if (tracker.running(player.getUniqueId())
                && ParkourEffects.endsRun(action, effectKey(type), file.settings().blockedEffects())) {
            cancel(player, ParkourCancelEvent.Reason.EFFECT,
                    Placeholder.component("effect", Component.translatable(type)));
        }
    }

    private boolean cancel(Player player, ParkourCancelEvent.Reason reason, TagResolver extra) {
        Optional<ParkourCancelEvent> ended = end(player, reason, true);
        if (ended.isEmpty()) {
            return false;
        }
        if (reason != ParkourCancelEvent.Reason.QUIT && reason != ParkourCancelEvent.Reason.OTHER_COURSE) {
            Locale language = PlayerLocales.of(player, profiles);
            Component name = file.course(ended.get().course()).map(course -> name(course, language))
                    .orElseGet(() -> Component.text(ended.get().course()));
            player.sendMessage(locale.render("lobby.parkour.cancelled." + reason.id(), language,
                    Placeholder.component("course", name), extra));
            play(player, ParkourSettings.CANCEL_SOUND);
        }
        return true;
    }

    public Component name(ParkourCourse course, Locale language) {
        return texts.render(course.name(), language, null);
    }

    @Override
    public List<ParkourCourseInfo> courses() {
        return file.courses().stream().map(PaperParkour::info).toList();
    }

    @Override
    public Optional<ParkourCourseInfo> course(String id) {
        return file.course(id).map(PaperParkour::info);
    }

    @Override
    public Optional<ParkourRunInfo> run(UUID player) {
        return tracker.info(player);
    }

    @Override
    public boolean running(UUID player) {
        return tracker.running(player);
    }

    @Override
    public boolean cancel(UUID player) {
        Player online = player == null ? null : plugin.getServer().getPlayer(player);
        return online != null && cancel(online, ParkourCancelEvent.Reason.PLUGIN);
    }

    @Override
    public CompletableFuture<OptionalLong> bestTime(UUID player, String course) {
        return stats.best(player, course == null ? "" : course.toLowerCase(Locale.ROOT));
    }

    @Override
    public CompletableFuture<List<LeaderboardEntry>> bestTimes(String course, StatPeriod period, int size) {
        return stats.top(course == null ? "" : course.toLowerCase(Locale.ROOT),
                period == null ? StatPeriod.ALL_TIME : period, Math.max(1, size));
    }

    @Override
    public Optional<LeaderboardEntry> record(String course) {
        return stats.record(course);
    }

    private void begin(Player player, String id) {
        Optional<ParkourCourse> course = file.course(id).filter(ParkourCourse::ready);
        if (course.isEmpty() || !eligible(player)) {
            return;
        }
        UUID uuid = player.getUniqueId();
        long now = tracker.now();
        if (refusals.remainingMillis(uuid, now) > 0L) {
            return;
        }
        if (player.isFlying() || player.isGliding()) {
            notice(player, "lobby.parkour.no-flight-start");
            return;
        }
        Optional<PotionEffectType> effect = blockedEffect(player);
        if (effect.isPresent()) {
            notice(player, "lobby.parkour.effect-start",
                    Placeholder.component("effect", Component.translatable(effect.get())));
            return;
        }
        ParkourStartEvent event = new ParkourStartEvent(uuid, course.get().id(), false);
        events.publish(event);
        if (event.isCancelled()) {
            refusals.tryUse(uuid, now);
            return;
        }
        boolean switching = end(player, ParkourCancelEvent.Reason.OTHER_COURSE, false).isPresent();
        tracker.start(uuid, course.get(), fallLimit(player.getWorld(), course.get()));
        if (!switching) {
            flight.put(uuid, player.getAllowFlight());
        }
        player.setFlying(false);
        player.setAllowFlight(false);
        player.setFallDistance(0.0f);
        lobbyItems.removeAll(player);
        items.give(player, file.settings());
        send(player, "lobby.parkour.started", Placeholder.component("course",
                name(course.get(), PlayerLocales.of(player, profiles))));
        play(player, ParkourSettings.START_SOUND);
        startTimer();
    }

    private void progress(Player player, ParkourRun run, ParkourCourse.Role role) {
        long now = tracker.now();
        switch (role.kind()) {
            case START -> {
                if (run.touchStart(now) == ParkourRun.Touch.RESTART
                        && refusals.remainingMillis(player.getUniqueId(), now) == 0L) {
                    restart(player, run, false);
                }
            }
            case CHECKPOINT -> {
                ParkourRun.Touch touch = run.touchCheckpoint(role.number());
                if (touch == ParkourRun.Touch.CHECKPOINT) {
                    reached(player, run, now);
                } else if (touch == ParkourRun.Touch.SKIPPED) {
                    notice(player, "lobby.parkour.skipped", number("checkpoint", role.number(), player),
                            number("missing", run.missing(), player));
                }
            }
            case FINISH -> {
                ParkourRun.Touch touch = run.touchFinish(now);
                if (touch == ParkourRun.Touch.FINISHED) {
                    finish(player, run);
                } else if (touch == ParkourRun.Touch.INCOMPLETE) {
                    notice(player, "lobby.parkour.incomplete", number("missing", run.missing(), player),
                            number("checkpoints", run.course().size(), player));
                }
            }
        }
    }

    private void reached(Player player, ParkourRun run, long now) {
        long elapsed = run.elapsed(now);
        events.publish(new ParkourCheckpointEvent(player.getUniqueId(), run.course().id(), run.reached(),
                run.course().size(), elapsed));
        send(player, "lobby.parkour.checkpoint", number("checkpoint", run.reached(), player),
                number("checkpoints", run.course().size(), player),
                Placeholder.unparsed("time", ParkourTimes.format(elapsed)));
        play(player, ParkourSettings.CHECKPOINT_SOUND);
    }

    private boolean restart(Player player, ParkourRun run, boolean teleport) {
        UUID uuid = player.getUniqueId();
        if (teleport && !teleport(player, run.course().start().orElseThrow())) {
            return false;
        }
        ParkourStartEvent event = new ParkourStartEvent(uuid, run.course().id(), true);
        events.publish(event);
        if (event.isCancelled()) {
            refusals.tryUse(uuid, tracker.now());
            return false;
        }
        run.restart(tracker.now());
        send(player, "lobby.parkour.restarted", Placeholder.component("course",
                name(run.course(), PlayerLocales.of(player, profiles))));
        play(player, ParkourSettings.START_SOUND);
        return true;
    }

    private void finish(Player player, ParkourRun run) {
        UUID uuid = player.getUniqueId();
        if (tracker.finish(uuid, run).isEmpty()) {
            return;
        }
        restore(player, true);
        ParkourCourse course = run.course();
        long time = run.time();
        String name = profiles.getCached(uuid).map(PlayerProfile::getName).orElse(player.getName());
        CompletableFuture<Optional<ParkourStats.Stored>> stored = stats.service().isEmpty()
                ? CompletableFuture.completedFuture(Optional.empty())
                : stats.store(uuid, course, time).handle((found, error) -> {
                    if (error != null) {
                        plugin.getLogger().log(Level.WARNING, "Could not store the parkour time of " + name, error);
                    }
                    return Optional.ofNullable(found);
                });
        stored.thenApplyAsync(found -> new Finished(found, claim(uuid, name, course, time, found)), executor)
                .whenComplete((finished, error) -> {
                    if (!plugin.isEnabled()) {
                        return;
                    }
                    plugin.getServer().getScheduler().runTask(plugin, () -> {
                        if (error != null) {
                            plugin.getLogger().log(Level.WARNING, "Could not finish the parkour run of " + name,
                                    error);
                            complete(uuid, name, course, time, new Finished(Optional.empty(),
                                    ParkourRewardLedger.Claim.NONE));
                            return;
                        }
                        complete(uuid, name, course, time, finished);
                    });
                });
    }

    private ParkourRewardLedger.Claim claim(UUID uuid, String name, ParkourCourse course, long time,
                                            Optional<ParkourStats.Stored> stored) {
        ParkourRewardLedger.Request request = course.rewards().request(stored.map(found -> ParkourResult.of(time,
                found.bestBefore(), found.completionsBefore(), OptionalLong.empty())), time);
        try {
            return ledger.claim(uuid, name, course.id(), request, course.rewards().bestCooldown());
        } catch (RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "Could not store the parkour rewards of " + name, e);
            return ParkourRewardLedger.Claim.NONE;
        }
    }

    private void complete(UUID uuid, String name, ParkourCourse course, long time, Finished finished) {
        Optional<ParkourResult> result = finished.stored().map(found -> ParkourResult.of(time, found.bestBefore(),
                found.completionsBefore(), stats.recordTime(course.id())));
        boolean record = result.map(ParkourResult::courseRecord).orElse(false);
        if (record) {
            stats.offer(course.id(), new LeaderboardEntry(1, uuid, shownName(uuid, name), time));
        }
        boolean first = result.map(ParkourResult::firstCompletion).orElse(false);
        ParkourRewardLedger.Claim claim = finished.claim();
        ParkourFinishEvent event = new ParkourFinishEvent(uuid, course.id(), time,
                result.map(ParkourResult::previousBest).orElse(OptionalLong.empty()),
                result.map(ParkourResult::personalBest).orElse(false), record, first, claim.best(), claim.goals(),
                course.rewards().reward(first, claim));
        events.publish(event);
        Player player = plugin.getServer().getPlayer(uuid);
        if (player != null) {
            tell(player, course, result, claim, event);
        }
        Reward reward = event.reward();
        if (!reward.isEmpty()) {
            String formatted = ParkourTimes.format(time);
            granter.get().give(uuid, reward, new RewardContext(REWARD_SOURCE, uuid, name, 0, course.id()),
                    Map.of("course", course.id(), "time", formatted));
        }
        if (record) {
            holograms.refresh(course.id());
            if (file.settings().announceRecords() && player != null && !vanish.vanished(player)) {
                announce(player, course, time);
            }
        }
    }

    private void tell(Player player, ParkourCourse course, Optional<ParkourResult> result,
                      ParkourRewardLedger.Claim claim, ParkourFinishEvent event) {
        Locale language = PlayerLocales.of(player, profiles);
        Component name = name(course, language);
        List<Component> lines = new ArrayList<>();
        lines.add(locale.render("lobby.parkour.finished", language, Placeholder.component("course", name),
                Placeholder.unparsed("time", ParkourTimes.format(event.timeMillis()))));
        result.ifPresent(found -> {
            if (found.firstCompletion()) {
                lines.add(locale.render("lobby.parkour.first", language));
            } else if (found.personalBest()) {
                lines.add(locale.render("lobby.parkour.best", language,
                        Placeholder.unparsed("previous", ParkourTimes.format(found.previousBest().orElse(0L))),
                        Placeholder.unparsed("difference", ParkourTimes.format(found.difference()))));
            } else {
                lines.add(locale.render("lobby.parkour.slower", language,
                        Placeholder.unparsed("best", ParkourTimes.format(found.best())),
                        Placeholder.unparsed("difference", ParkourTimes.format(found.difference()))));
            }
            if (event.courseRecord()) {
                lines.add(locale.render("lobby.parkour.record-new", language));
            } else {
                stats.record(course.id()).ifPresent(entry -> lines.add(locale.render("lobby.parkour.record-line",
                        language, Placeholder.unparsed("player", entry.name()),
                        Placeholder.unparsed("time", ParkourTimes.format(entry.value())))));
            }
        });
        for (long goal : event.reachedGoals()) {
            lines.add(locale.render("lobby.parkour.goal", language,
                    Placeholder.unparsed("goal", ParkourTimes.format(goal))));
        }
        lines.addAll(summary.get().lines(event.reward(), language));
        if (claim.bestAgainAt() > 0L) {
            lines.add(locale.render("lobby.parkour.best-wait", language,
                    Placeholder.component("time", waiting(claim.bestAgainAt() - System.currentTimeMillis(),
                            language))));
        }
        player.sendMessage(Component.join(JoinConfiguration.newlines(), lines));
        play(player, event.courseRecord() ? ParkourSettings.RECORD_SOUND : ParkourSettings.FINISH_SOUND);
    }

    private String shownName(UUID uuid, String realName) {
        Player online = plugin.getServer().getPlayer(uuid);
        if (online == null || vanish.vanished(online)) {
            return realName;
        }
        String shown = players.displayName(NetworkCalls.NOBODY, uuid);
        return shown.isBlank() ? realName : shown;
    }

    private void announce(Player runner, ParkourCourse course, long time) {
        for (Player viewer : plugin.getServer().getOnlinePlayers()) {
            if (viewer.equals(runner) || !worlds.isLobbyWorld(viewer.getWorld())) {
                continue;
            }
            Locale language = PlayerLocales.of(viewer, profiles);
            viewer.sendMessage(locale.render("lobby.parkour.record-broadcast", language, viewer.getUniqueId(),
                    Placeholder.unparsed("player", players.displayName(viewer.getUniqueId(), runner.getUniqueId())),
                    Placeholder.component("course", name(course, language)),
                    Placeholder.unparsed("time", ParkourTimes.format(time))));
        }
    }

    private Optional<ParkourCancelEvent> end(Player player, ParkourCancelEvent.Reason reason, boolean restore) {
        Optional<ParkourCancelEvent> ended = tracker.cancel(player.getUniqueId(), reason);
        ended.ifPresent(event -> {
            if (restore) {
                restore(player, reason != ParkourCancelEvent.Reason.QUIT);
            }
            events.publish(event);
        });
        return ended;
    }

    private void restore(Player player, boolean giveItems) {
        UUID uuid = player.getUniqueId();
        Boolean allowed = flight.remove(uuid);
        expected.remove(uuid);
        quiet.remove(uuid);
        lobbyItems.removeAll(player);
        if (!giveItems || !player.isOnline() || !worlds.isLobbyWorld(player.getWorld())) {
            return;
        }
        GameMode mode = player.getGameMode();
        if (allowed != null && mode != GameMode.CREATIVE && mode != GameMode.SPECTATOR) {
            player.setAllowFlight(allowed);
        }
        setup.refreshItems(player);
    }

    private void cancelRuns(String course) {
        for (ParkourRun run : tracker.runs(course)) {
            Player player = plugin.getServer().getPlayer(run.player());
            if (player != null) {
                cancel(player, ParkourCancelEvent.Reason.COURSE_CHANGED);
            }
        }
    }

    private void apply() {
        ParkourFile current = file;
        plates = ParkourPlates.of(current.courses());
        stats.define(current.courses());
        holograms.show(current.courses(), current.settings().hologram());
        boolean wanted = running && stats.service().isPresent()
                && current.courses().stream().anyMatch(ParkourCourse::hologram);
        if (wanted && recordTask == null) {
            recordTask = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> refreshRecords(
                    file.courses().stream().filter(ParkourCourse::hologram).toList()), RECORD_REFRESH_TICKS,
                    RECORD_REFRESH_TICKS);
        } else if (!wanted && recordTask != null) {
            recordTask.cancel();
            recordTask = null;
        }
    }

    private void refreshRecords(List<ParkourCourse> courses) {
        stats.loadRecords(courses).whenComplete((done, error) -> {
            if (error != null) {
                plugin.getLogger().log(Level.WARNING, "Could not load the parkour records", error);
            }
            if (plugin.isEnabled()) {
                plugin.getServer().getScheduler().runTask(plugin, holograms::refreshAll);
            }
        });
    }

    private void startTimer() {
        if (timer == null && running) {
            long period = file.settings().timerTicks();
            timer = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, period, period);
        }
    }

    private void stopTimer() {
        if (timer != null) {
            timer.cancel();
            timer = null;
        }
    }

    private void tick() {
        if (tracker.isEmpty()) {
            stopTimer();
            return;
        }
        long now = tracker.now();
        for (ParkourRun run : tracker.runs()) {
            Player player = plugin.getServer().getPlayer(run.player());
            Long until = quiet.get(run.player());
            if (player == null || until != null && until > now) {
                continue;
            }
            Locale language = PlayerLocales.of(player, profiles);
            TagResolver course = Placeholder.component("course", name(run.course(), language));
            TagResolver time = Placeholder.unparsed("time", ParkourTimes.live(run.elapsed(now)));
            if (run.course().size() == 0) {
                player.sendActionBar(locale.render("lobby.parkour.timer-direct", language, course, time));
            } else {
                player.sendActionBar(locale.render("lobby.parkour.timer", language, course, time,
                        number("checkpoint", run.reached(), player),
                        number("checkpoints", run.course().size(), player)));
            }
        }
    }

    private void back(Player player, ParkourRun run) {
        quiet.put(player.getUniqueId(), tracker.now() + QUIET_MILLIS);
        Locale language = PlayerLocales.of(player, profiles);
        if (run.reached() == 0) {
            player.sendActionBar(locale.render("lobby.parkour.back-start", language));
        } else {
            player.sendActionBar(locale.render("lobby.parkour.back-checkpoint", language,
                    number("checkpoint", run.reached(), player)));
        }
    }

    private void notice(Player player, String key, TagResolver... resolvers) {
        long now = tracker.now();
        if (!notices.tryUse(player.getUniqueId(), now)) {
            return;
        }
        quiet.put(player.getUniqueId(), now + QUIET_MILLIS);
        player.sendActionBar(locale.render(key, PlayerLocales.of(player, profiles), resolvers));
    }

    private void send(Player player, String key, TagResolver... resolvers) {
        player.sendMessage(locale.render(key, PlayerLocales.of(player, profiles), resolvers));
    }

    private void play(Player player, String sound) {
        Optional<SoundSpec> spec = file.settings().sound(sound);
        spec.ifPresent(found -> player.playSound(Sound.sound(Key.key(found.key()), Sound.Source.MASTER,
                found.volume(), found.pitch()), Sound.Emitter.self()));
    }

    private boolean teleport(Player player, ParkourPoint point) {
        Location target = location(player.getWorld(), point);
        expected.put(player.getUniqueId(), target);
        player.setFallDistance(0.0f);
        player.setVelocity(new Vector());
        if (player.teleport(target)) {
            return true;
        }
        expected.remove(player.getUniqueId());
        return false;
    }

    private boolean eligible(Player player) {
        GameMode mode = player.getGameMode();
        return (mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE) && !buildMode.active(player)
                && !player.isInsideVehicle() && worlds.isLobbyWorld(player.getWorld());
    }

    private double fallLimit(World world, ParkourCourse course) {
        double voidHeight = settings.enabled(LobbySettings.VOID_TELEPORT)
                ? worlds.voidHeight(world).orElse(Double.NEGATIVE_INFINITY) : Double.NEGATIVE_INFINITY;
        return ParkourGuard.fallLimit(world.getMinHeight(), voidHeight, course.fallY().orElse(Double.NEGATIVE_INFINITY),
                course.lowestPlate().orElse(Double.POSITIVE_INFINITY));
    }

    private void warn(ParkourFile current) {
        current.warnings().forEach(warning -> plugin.getLogger().warning(ParkourFile.FILE_NAME + ": " + warning));
        items.check(current.settings());
    }

    private Optional<PotionEffectType> blockedEffect(Player player) {
        List<String> blocked = file.settings().blockedEffects();
        if (blocked.isEmpty()) {
            return Optional.empty();
        }
        Map<String, PotionEffectType> active = new LinkedHashMap<>();
        for (PotionEffect effect : player.getActivePotionEffects()) {
            active.putIfAbsent(effectKey(effect.getType()), effect.getType());
        }
        return ParkourEffects.firstBlocked(blocked, active.keySet()).map(active::get);
    }

    private Component waiting(long millis, Locale language) {
        long minutes = Math.max(1L, (millis + 59_999L) / 60_000L);
        if (minutes < 60L) {
            return locale.render("lobby.parkour.wait.minutes", language,
                    Placeholder.unparsed("minutes", Numbers.format(minutes, language)));
        }
        return locale.render("lobby.parkour.wait.hours", language,
                Placeholder.unparsed("hours", Numbers.format(minutes / 60L, language)),
                Placeholder.unparsed("minutes", Long.toString(minutes % 60L)));
    }

    private static String effectKey(PotionEffectType type) {
        NamespacedKey key = type.getKey();
        return ParkourEffects.key(key.getNamespace(), key.getKey());
    }

    private TagResolver number(String key, long value, Player player) {
        return Placeholder.unparsed(key, Numbers.format(value, PlayerLocales.of(player, profiles)));
    }

    private static Location location(World world, ParkourPoint point) {
        return new Location(world, point.x() + 0.5, point.y(), point.z() + 0.5, point.yaw(), 0.0f);
    }

    private static boolean sameSpot(Location first, Location second) {
        return second != null && Objects.equals(first.getWorld(), second.getWorld())
                && first.distanceSquared(second) < SAME_SPOT;
    }

    private record Finished(Optional<ParkourStats.Stored> stored, ParkourRewardLedger.Claim claim) {
    }

    private static ParkourCourseInfo info(ParkourCourse course) {
        ParkourRewards rewards = course.rewards();
        return new ParkourCourseInfo(course.id(), course.name(), course.world(), course.size(), course.ready(),
                course.hologram(), course.fallY(), rewards.first(), rewards.best(), rewards.bestCooldown(),
                rewards.goals(), course.bestTimeKey(), course.completionsKey());
    }
}

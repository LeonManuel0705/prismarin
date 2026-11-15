package net.prismarin.core.playtime;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.prismarin.api.admin.NoticeText;
import net.prismarin.api.event.EventBus;
import net.prismarin.api.event.Subscription;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.playtime.AfkChangedEvent;
import net.prismarin.api.playtime.Playtime;
import net.prismarin.api.playtime.PlaytimeMilestone;
import net.prismarin.api.playtime.PlaytimeMilestoneEvent;
import net.prismarin.api.playtime.PlaytimeService;
import net.prismarin.api.playtime.PlaytimeSession;
import net.prismarin.api.profile.PlayerProfile;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.api.reward.Reward;
import net.prismarin.api.reward.RewardContext;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.api.server.ServerGroup;
import net.prismarin.api.stats.PlayerStats;
import net.prismarin.api.stats.StatChange;
import net.prismarin.api.stats.StatDefinition;
import net.prismarin.api.stats.StatFormat;
import net.prismarin.api.stats.StatGame;
import net.prismarin.api.stats.StatKeys;
import net.prismarin.api.stats.StatOrder;
import net.prismarin.api.stats.StatPeriod;
import net.prismarin.api.stats.StatsService;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.locale.PlayerLocales;
import net.prismarin.core.reward.RewardGranter;
import net.prismarin.core.reward.RewardSummary;
import net.prismarin.core.stats.PaperStats;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.platform.CoreServices;
import net.prismarin.shared.text.Numbers;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.scheduler.BukkitTask;

@Singleton
public final class PaperPlaytime implements PlaytimeService, Listener {

    static final String GAME_ICON = "CLOCK";
    static final String GAME_COLOR = "#a78bfa";
    static final int GAME_ORDER = 5;

    private static final long AFK_CHECK_TICKS = 20L;
    private static final long PROBLEM_PAUSE_MILLIS = TimeUnit.MINUTES.toMillis(5);
    private static final long SHUTDOWN_WAIT_SECONDS = 10L;

    private final PrismarinCorePlugin plugin;
    private final CoreServices services;
    private final ExecutorService executor;
    private final PaperStats stats;
    private final ProfileService profiles;
    private final ServerDirectory directory;
    private final CoreConfig config;
    private final LocaleService locale;
    private final EventBus events;
    private final RewardGranter granter;
    private final RewardSummary summary;
    private final Map<UUID, Set<Long>> reached = new ConcurrentHashMap<>();
    private final Set<UUID> checking = ConcurrentHashMap.newKeySet();
    private final List<Subscription> definitions = new ArrayList<>();
    private volatile Map<String, String> groupNames = Map.of();
    private volatile PlaytimeSettings settings;
    private volatile ActivityTracker tracker;
    private volatile MilestoneLedger ledger;
    private volatile StatsService statsService;
    private volatile Optional<String> groupKey = Optional.empty();
    private volatile String group = NetworkServer.GROUP_DEFAULT;
    private volatile long lastProblem;
    private BukkitTask flushTask;
    private BukkitTask afkTask;

    @Inject
    public PaperPlaytime(PrismarinCorePlugin plugin, CoreServices services, ExecutorService executor,
                         PaperStats stats, ProfileService profiles, ServerDirectory directory, CoreConfig config,
                         LocaleService locale, EventBus events, RewardGranter granter, RewardSummary summary,
                         PlaytimeSettings settings) {
        this.plugin = plugin;
        this.services = services;
        this.executor = executor;
        this.stats = stats;
        this.profiles = profiles;
        this.directory = directory;
        this.config = config;
        this.locale = locale;
        this.events = events;
        this.granter = granter;
        this.summary = summary;
        this.settings = settings;
    }

    public synchronized void start() {
        if (tracker != null) {
            return;
        }
        PlaytimeSettings current = settings;
        current.problems().forEach(this::warn);
        statsService = stats.service().orElseThrow(() -> new IllegalStateException("playtime needs the stats module"));
        group = directory.byName(config.serverId()).map(NetworkServer::group).orElse(NetworkServer.GROUP_DEFAULT);
        groupNames = Collections.unmodifiableMap(knownGroups());
        if (current.perGroup() && PlaytimeKeys.group(group).isEmpty()) {
            plugin.getLogger().info("The server group '" + group + "' gives no stat key of its own, the playtime of "
                    + "this server counts into " + TOTAL + " only");
        }
        groupKey = current.perGroup() ? PlaytimeKeys.group(group) : Optional.empty();
        ledger = new MilestoneLedger(services.documents(), Clock.systemUTC());
        tracker = new ActivityTracker(Clock.systemUTC(), current.afkMillis(), current.countAfk());
        defineStats(current);
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        plugin.getServer().getOnlinePlayers().forEach(this::joined);
        schedule(current);
    }

    public synchronized void stop() {
        cancelTasks();
        HandlerList.unregisterAll(this);
        reached.clear();
        ActivityTracker current = tracker;
        tracker = null;
        if (current != null) {
            List<CompletableFuture<Void>> writes = new ArrayList<>();
            for (UUID player : current.players()) {
                writes.add(write(current, player, current.quit(player)));
            }
            current.drain().credits().forEach(credit -> writes.add(write(current, credit.player(),
                    credit.seconds())));
            await(writes);
        }
        definitions.forEach(Subscription::unsubscribe);
        definitions.clear();
        checking.clear();
    }

    public synchronized void reload() {
        PlaytimeSettings fresh = PlaytimeSettings.load(file(), config.primaryCurrency().id());
        fresh.problems().forEach(this::warn);
        PlaytimeSettings previous = settings;
        settings = fresh;
        ActivityTracker current = tracker;
        if (current == null) {
            return;
        }
        publish(current.configure(fresh.afkMillis(), fresh.countAfk()));
        groupKey = fresh.perGroup() ? PlaytimeKeys.group(group) : Optional.empty();
        defineStats(fresh);
        if (previous.intervalSeconds() != fresh.intervalSeconds()
                || previous.afkMinutes() > 0 != fresh.afkMinutes() > 0) {
            schedule(fresh);
        }
    }

    public boolean running() {
        return tracker != null;
    }

    public PlaytimeSettings settings() {
        return settings;
    }

    public Set<StatPeriod> periods() {
        StatsService service = statsService;
        return service == null ? Set.of(StatPeriod.ALL_TIME) : service.periods();
    }

    public Component groupLabel(String id) {
        String name = groupNames.get(PlaytimeKeys.PREFIX + id);
        Optional<ServerGroup> configured = name == null ? Optional.empty() : directory.group(name);
        return configured.map(found -> locale.format(found.displayName()))
                .orElseGet(() -> Component.text(StatKeys.humanize(PlaytimeKeys.PREFIX + id)));
    }

    public String serverName() {
        return directory.byName(config.serverId()).map(NetworkServer::displayName).map(this::plain)
                .orElse(config.serverId());
    }

    @Override
    public CompletableFuture<Playtime> playtime(UUID player) {
        Objects.requireNonNull(player, "player");
        StatsService service = statsService;
        if (service == null) {
            return CompletableFuture.failedFuture(new IllegalStateException("playtime is off"));
        }
        return service.stats(player).thenApply(values -> view(service, values));
    }

    @Override
    public Optional<Playtime> cached(UUID player) {
        StatsService service = statsService;
        if (player == null || service == null) {
            return Optional.empty();
        }
        return service.cached(player).map(values -> view(service, values));
    }

    @Override
    public CompletableFuture<OptionalInt> rank(UUID player) {
        Objects.requireNonNull(player, "player");
        StatsService service = statsService;
        if (service == null) {
            return CompletableFuture.completedFuture(OptionalInt.empty());
        }
        return service.rank(player, TOTAL, StatPeriod.ALL_TIME);
    }

    @Override
    public Optional<PlaytimeSession> session(UUID player) {
        ActivityTracker current = tracker;
        return current == null ? Optional.empty() : current.session(player);
    }

    @Override
    public boolean afk(UUID player) {
        ActivityTracker current = tracker;
        return current != null && current.afk(player);
    }

    @Override
    public void markActive(UUID player) {
        ActivityTracker current = tracker;
        if (current != null && player != null) {
            publish(current.activity(player));
        }
    }

    @Override
    public String group() {
        return group;
    }

    @Override
    public Optional<String> groupKey(String name) {
        return settings.perGroup() ? PlaytimeKeys.group(name) : Optional.empty();
    }

    @Override
    public List<PlaytimeMilestone> milestones() {
        return settings.milestones();
    }

    @Override
    public CompletableFuture<Set<Long>> reachedMilestones(UUID player) {
        Objects.requireNonNull(player, "player");
        MilestoneLedger book = ledger;
        if (book == null) {
            return CompletableFuture.failedFuture(new IllegalStateException("playtime is off"));
        }
        return CompletableFuture.supplyAsync(() -> Set.copyOf(book.reached(player)), executor);
    }

    @Override
    public Duration afkAfter() {
        return Duration.ofMinutes(settings.afkMinutes());
    }

    @Override
    public boolean countsAfk() {
        return settings.countAfk();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        joined(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        reached.remove(uuid);
        ActivityTracker current = tracker;
        if (current != null) {
            write(current, uuid, current.quit(uuid));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onMove(PlayerMoveEvent event) {
        PlaytimeSettings.Activity counted = settings.activity();
        if (!counted.move() && !counted.look()) {
            return;
        }
        Location from = event.getFrom();
        Location to = event.getTo();
        boolean looked = counted.look() && (from.getYaw() != to.getYaw() || from.getPitch() != to.getPitch());
        boolean walked = counted.move() && event.hasChangedPosition() && !event.getPlayer().isInsideVehicle();
        if (looked || walked) {
            active(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChat(AsyncChatEvent event) {
        if (settings.activity().chat()) {
            active(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        if (settings.activity().commands()) {
            active(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteract(PlayerInteractEvent event) {
        if (settings.activity().interact() && event.getAction() != Action.PHYSICAL) {
            active(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (settings.activity().interact()) {
            active(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClick(InventoryClickEvent event) {
        if (settings.activity().interact() && event.getWhoClicked() instanceof Player player) {
            active(player);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSneak(PlayerToggleSneakEvent event) {
        if (settings.activity().interact()) {
            active(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onHotbar(PlayerItemHeldEvent event) {
        if (settings.activity().interact()) {
            active(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSwing(PlayerAnimationEvent event) {
        if (settings.activity().interact()) {
            active(event.getPlayer());
        }
    }

    private void active(Player player) {
        ActivityTracker current = tracker;
        if (current != null) {
            publish(current.activity(player.getUniqueId()));
        }
    }

    private void joined(Player player) {
        ActivityTracker current = tracker;
        MilestoneLedger book = ledger;
        StatsService service = statsService;
        if (current == null || book == null || service == null) {
            return;
        }
        UUID uuid = player.getUniqueId();
        String name = player.getName();
        current.join(uuid);
        CompletableFuture.supplyAsync(() -> book.reached(uuid), executor)
                .thenCombine(service.value(uuid, TOTAL, StatPeriod.ALL_TIME), (found, total) -> {
                    remember(current, uuid, found);
                    checkMilestones(uuid, total);
                    return null;
                })
                .exceptionally(error -> {
                    problem("Could not load the playtime milestones of " + name, error);
                    return null;
                });
    }

    private void remember(ActivityTracker current, UUID uuid, Set<Long> found) {
        if (!current.tracked(uuid)) {
            return;
        }
        Set<Long> known = ConcurrentHashMap.newKeySet();
        known.addAll(found);
        reached.put(uuid, known);
        if (!current.tracked(uuid)) {
            reached.remove(uuid, known);
        }
    }

    private void flush() {
        ActivityTracker current = tracker;
        if (current == null) {
            return;
        }
        ActivityTracker.Drain drain = current.drain();
        publish(drain.changes());
        drain.credits().forEach(credit -> write(current, credit.player(), credit.seconds()));
    }

    private void checkAfk() {
        ActivityTracker current = tracker;
        if (current != null) {
            publish(current.tick());
        }
    }

    private CompletableFuture<Void> write(ActivityTracker current, UUID player, long seconds) {
        StatsService service = statsService;
        if (service == null || seconds <= 0L) {
            return CompletableFuture.completedFuture(null);
        }
        Optional<String> key = groupKey;
        return increment(service, player, TOTAL, seconds).<CompletableFuture<Void>>handle((change, error) -> {
            if (error != null) {
                current.restore(player, seconds);
                problem("Could not write the playtime of " + player + ", it is kept for the next interval", error);
                return CompletableFuture.completedFuture(null);
            }
            current.confirm(player, seconds);
            checkMilestones(player, change.value());
            return key.map(found -> increment(service, player, found, seconds).<Void>handle((done, failure) -> {
                if (failure != null) {
                    problem("Could not write the group playtime of " + player, failure);
                }
                return null;
            })).orElseGet(() -> CompletableFuture.completedFuture(null));
        }).thenCompose(next -> next);
    }

    private static CompletableFuture<StatChange> increment(StatsService service, UUID player, String key,
                                                           long seconds) {
        try {
            return service.increment(player, key, seconds);
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    private void await(List<CompletableFuture<Void>> writes) {
        if (writes.isEmpty()) {
            return;
        }
        try {
            CompletableFuture.allOf(writes.toArray(CompletableFuture[]::new)).get(SHUTDOWN_WAIT_SECONDS,
                    TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            plugin.getLogger().warning("Interrupted while writing the playtime of " + writes.size() + " players");
        } catch (ExecutionException | TimeoutException e) {
            plugin.getLogger().warning("Could not write the playtime of every player on shutdown: " + e.getMessage());
        }
    }

    private void checkMilestones(UUID player, long total) {
        Set<Long> known = reached.get(player);
        MilestoneLedger book = ledger;
        if (known == null || book == null) {
            return;
        }
        List<PlaytimeMilestone> due = PlaytimeMilestones.due(settings.milestones(), total, known);
        if (due.isEmpty() || !checking.add(player)) {
            return;
        }
        List<Long> hours = due.stream().map(PlaytimeMilestone::hours).toList();
        String name = profiles.getCached(player).map(PlayerProfile::getName).orElse("");
        CompletableFuture.supplyAsync(() -> book.claim(player, name, hours), executor)
                .whenComplete((claimed, error) -> {
                    checking.remove(player);
                    if (error != null) {
                        problem("Could not store the playtime milestones of " + player, error);
                        return;
                    }
                    known.addAll(hours);
                    List<PlaytimeMilestone> won = due.stream()
                            .filter(milestone -> claimed.contains(milestone.hours()))
                            .toList();
                    if (!won.isEmpty()) {
                        sync(() -> grant(player, won, total));
                    }
                });
    }

    private void grant(UUID uuid, List<PlaytimeMilestone> won, long total) {
        Player online = plugin.getServer().getPlayer(uuid);
        String name = profiles.getCached(uuid).map(PlayerProfile::getName)
                .orElse(online != null ? online.getName() : "");
        for (PlaytimeMilestone milestone : won) {
            PlaytimeMilestoneEvent event = new PlaytimeMilestoneEvent(uuid, milestone, total);
            events.publish(event);
            if (event.isCancelled()) {
                continue;
            }
            Reward reward = event.reward();
            if (online != null && online.isOnline()) {
                tell(online, milestone, reward);
            }
            String hours = Long.toString(milestone.hours());
            granter.give(uuid, reward, new RewardContext(RewardContext.PLAYTIME, uuid, name, 0, hours),
                    Map.of("hours", hours));
        }
    }

    private void tell(Player player, PlaytimeMilestone milestone, Reward reward) {
        Locale language = PlayerLocales.of(player, profiles);
        List<Component> lines = new ArrayList<>();
        lines.add(locale.render("playtime.milestone", language,
                Placeholder.unparsed("hours", Numbers.format(milestone.hours(), language))));
        lines.addAll(summary.lines(reward, language));
        player.sendMessage(Component.join(JoinConfiguration.newlines(), lines));
    }

    private Playtime view(StatsService service, PlayerStats values) {
        ActivityTracker current = tracker;
        long extra = current == null ? 0L : current.unflushed(values.player());
        Map<String, Long> groups = new LinkedHashMap<>();
        for (String key : values.keys()) {
            PlaytimeKeys.groupOf(key).ifPresent(id -> groups.put(id, values.value(key)));
        }
        Optional<String> own = groupKey.flatMap(PlaytimeKeys::groupOf);
        if (extra > 0L && own.isPresent()) {
            groups.merge(own.get(), extra, Long::sum);
        }
        Set<StatPeriod> periods = service.periods();
        long weekly = values.value(TOTAL, StatPeriod.WEEKLY) + (periods.contains(StatPeriod.WEEKLY) ? extra : 0L);
        long monthly = values.value(TOTAL, StatPeriod.MONTHLY) + (periods.contains(StatPeriod.MONTHLY) ? extra : 0L);
        return new Playtime(values.player(), values.value(TOTAL) + extra, weekly, monthly, groups);
    }

    private void defineStats(PlaytimeSettings current) {
        definitions.forEach(Subscription::unsubscribe);
        definitions.clear();
        StatsService service = statsService;
        if (service == null) {
            return;
        }
        definitions.add(service.defineGame(StatGame.of(GAME).withName(NoticeText.of(PlaytimeKeys.GAME_TEXT))
                .withIcon(GAME_ICON).withColor(GAME_COLOR).withOrder(GAME_ORDER).withFeatured(TOTAL)));
        definitions.add(service.define(new StatDefinition(TOTAL, NoticeText.of(PlaytimeKeys.TOTAL_TEXT),
                StatFormat.DURATION, StatOrder.HIGHEST, true, true)));
        if (!current.perGroup()) {
            return;
        }
        groupNames.forEach((key, name) -> definitions.add(service.define(new StatDefinition(key, groupName(name),
                StatFormat.DURATION, StatOrder.HIGHEST, true, false))));
    }

    private Map<String, String> knownGroups() {
        List<String> names = new ArrayList<>();
        names.add(group);
        directory.groups().forEach(found -> names.add(found.name()));
        directory.servers().forEach(server -> names.add(server.group()));
        Map<String, String> known = new LinkedHashMap<>();
        for (String name : names) {
            PlaytimeKeys.group(name).ifPresent(key -> known.putIfAbsent(key, name));
        }
        return known;
    }

    private NoticeText groupName(String name) {
        String shown = MiniMessage.miniMessage().escapeTags(plain(directory.group(name)
                .map(ServerGroup::displayName)
                .orElseGet(() -> PlaytimeKeys.group(name).map(StatKeys::humanize).orElse(name))));
        Map<String, String> templates = new LinkedHashMap<>();
        templates.put(NoticeText.ANY_LANGUAGE, groupTemplate(Locale.forLanguageTag(config.defaultLocale()), shown));
        for (String language : locale.languages()) {
            if (templates.size() >= NoticeText.MAX_LANGUAGES) {
                break;
            }
            if (NoticeText.LANGUAGE.matcher(language).matches()) {
                templates.putIfAbsent(language, groupTemplate(Locale.forLanguageTag(language), shown));
            }
        }
        try {
            return NoticeText.of(templates);
        } catch (IllegalArgumentException e) {
            return NoticeText.of(shown.isBlank() ? name : shown);
        }
    }

    private String groupTemplate(Locale language, String shown) {
        return locale.raw(PlaytimeKeys.GROUP_TEXT, language).replace("%group%", shown);
    }

    private void schedule(PlaytimeSettings current) {
        cancelTasks();
        long period = current.intervalSeconds() * 20L;
        flushTask = plugin.getServer().getScheduler().runTaskTimerAsynchronously(plugin, this::flush, period, period);
        if (current.afkMinutes() > 0) {
            afkTask = plugin.getServer().getScheduler().runTaskTimer(plugin, this::checkAfk, AFK_CHECK_TICKS,
                    AFK_CHECK_TICKS);
        }
    }

    private void cancelTasks() {
        if (flushTask != null) {
            flushTask.cancel();
            flushTask = null;
        }
        if (afkTask != null) {
            afkTask.cancel();
            afkTask = null;
        }
    }

    private void publish(List<AfkChangedEvent> changes) {
        if (!changes.isEmpty()) {
            sync(() -> changes.forEach(events::publish));
        }
    }

    private void sync(Runnable task) {
        if (plugin.getServer().isPrimaryThread()) {
            task.run();
        } else if (plugin.isEnabled()) {
            plugin.getServer().getScheduler().runTask(plugin, task);
        }
    }

    private String plain(String text) {
        return PlainTextComponentSerializer.plainText().serialize(locale.format(text));
    }

    private Path file() {
        return plugin.getDataFolder().toPath().resolve(PlaytimeSettings.FILE_NAME);
    }

    private void warn(String problem) {
        plugin.getLogger().warning(PlaytimeSettings.FILE_NAME + ": " + problem);
    }

    private void problem(String message, Throwable error) {
        long now = System.currentTimeMillis();
        if (now - lastProblem < PROBLEM_PAUSE_MILLIS) {
            return;
        }
        lastProblem = now;
        plugin.getLogger().log(Level.WARNING, message, error);
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.queue;

import com.velocitypowered.api.event.PostOrder;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.event.player.ServerPreConnectEvent;
import com.velocitypowered.api.proxy.ConnectionRequestBuilder;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.scheduler.ScheduledTask;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.event.EventBus;
import net.prismarin.api.event.PrismarinEvent;
import net.prismarin.api.player.NetworkPlayer;
import net.prismarin.api.player.PlayerApi;
import net.prismarin.api.player.PlayerService;
import net.prismarin.api.queue.QueueEntry;
import net.prismarin.api.queue.QueueInfo;
import net.prismarin.api.queue.QueueJoinEvent;
import net.prismarin.api.queue.QueueJoinedEvent;
import net.prismarin.api.queue.QueueLeftEvent;
import net.prismarin.api.queue.QueuePausedEvent;
import net.prismarin.api.queue.QueuePosition;
import net.prismarin.api.queue.QueueResult;
import net.prismarin.api.queue.QueueSendEvent;
import net.prismarin.api.queue.QueueSentEvent;
import net.prismarin.api.queue.QueueService;
import net.prismarin.api.queue.QueueStatus;
import net.prismarin.api.queue.QueueTarget;
import net.prismarin.api.server.GameState;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.api.server.ServerGroup;
import net.prismarin.api.server.ServerStatus;
import net.prismarin.api.social.Party;
import net.prismarin.api.social.PartyService;
import net.prismarin.api.social.SocialApi;
import net.prismarin.shared.status.NetworkStatusService;
import net.prismarin.velocity.admin.ProxyRemote;
import net.prismarin.velocity.locale.ProxyMessages;
import net.prismarin.velocity.server.LobbyRescue;
import net.prismarin.velocity.server.TravelGate;
import org.slf4j.Logger;

public final class QueueManager implements QueueService {

    static final long FLIGHT_TIMEOUT_MILLIS = 30_000L;
    static final long EXPECT_MILLIS = 15_000L;
    static final long IDLE_REFRESH_MILLIS = 10_000L;
    private static final BiConsumer<QueueTarget, List<UUID>> NOBODY = (target, players) -> { };
    private static final JoinAnswers UNHEARD = (player, target, result) -> { };

    @FunctionalInterface
    public interface JoinAnswers {

        void answered(UUID player, QueueTarget target, QueueResult result);
    }

    private record Expected(String server, long until, boolean forced) {
    }

    private record Unit(List<UUID> party, boolean refused) {

        static final Unit SOLO = new Unit(List.of(), false);
        static final Unit REFUSED = new Unit(List.of(), true);
    }

    private final Object plugin;
    private final ProxyServer proxy;
    private final Logger logger;
    private final ServerDirectory directory;
    private final NetworkStatusService status;
    private final ProxyMessages messages;
    private final EventBus events;
    private final Path file;
    private final Clock clock;
    private final QueueBook book = new QueueBook();
    private final QueueDisplay display;
    private final Map<String, Integer> probed = new ConcurrentHashMap<>();
    private final Set<String> closed = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Expected> expected = new ConcurrentHashMap<>();
    private final Map<UUID, String> names = new ConcurrentHashMap<>();
    private final Map<UUID, String> publicNames = new ConcurrentHashMap<>();
    static final long CLOCK_MARGIN_MILLIS = 3_000L;
    private final Map<UUID, Long> gone = new ConcurrentHashMap<>();
    private final AtomicBoolean refreshing = new AtomicBoolean();
    private final AtomicBoolean pending = new AtomicBoolean();
    private volatile QueueSettings settings;
    private volatile TravelGate gate = TravelGate.OPEN;
    private volatile Predicate<String> follows = group -> false;
    private volatile BiConsumer<QueueTarget, List<UUID>> requeueListener = NOBODY;
    private volatile JoinAnswers joinAnswers = UNHEARD;
    private volatile LobbyRescue rescue;
    private volatile boolean refreshed;
    private volatile long lastRefresh;
    private volatile long lastDisplay;
    private volatile ScheduledTask ticker;

    public QueueManager(Object plugin, ProxyServer proxy, Logger logger, ServerDirectory directory,
                        NetworkStatusService status, ProxyMessages messages, EventBus events, QueueSettings settings,
                        Path file, Clock clock) {
        this.plugin = plugin;
        this.proxy = proxy;
        this.logger = logger;
        this.directory = directory;
        this.status = status;
        this.messages = messages;
        this.events = events;
        this.settings = settings;
        this.file = file;
        this.clock = clock;
        this.display = new QueueDisplay(proxy, messages, this::targetName);
    }

    public void start(TravelGate maintenance, Predicate<String> partyFollows) {
        this.gate = maintenance == null ? TravelGate.OPEN : maintenance;
        this.follows = partyFollows == null ? group -> false : partyFollows;
        proxy.getEventManager().register(plugin, this);
        schedule(settings.tickMillis());
        refresh(clock.millis());
    }

    public void stop() {
        ScheduledTask task = ticker;
        if (task != null) {
            task.cancel();
            ticker = null;
        }
        display.clear();
    }

    public void reload() {
        QueueSettings loaded = QueueSettings.load(file);
        loaded.warnings().forEach(warning -> logger.warn("{}: {}", QueueSettings.FILE_NAME, warning));
        int before = settings.tickMillis();
        settings = loaded;
        if (loaded.tickMillis() != before) {
            ScheduledTask task = ticker;
            if (task != null) {
                task.cancel();
            }
            schedule(loaded.tickMillis());
        }
        later();
    }

    public QueueSettings settings() {
        return settings;
    }

    public void onRequeue(BiConsumer<QueueTarget, List<UUID>> listener) {
        requeueListener = listener == null ? NOBODY : listener;
    }

    public void onJoinAnswer(JoinAnswers listener) {
        joinAnswers = listener == null ? UNHEARD : listener;
    }

    public void rescueWith(LobbyRescue lobbyRescue) {
        rescue = lobbyRescue;
    }

    @Override
    public CompletableFuture<QueueResult> join(UUID player, QueueTarget target) {
        QueueResult result;
        try {
            result = request(player, target);
        } catch (RuntimeException e) {
            logger.warn("Queue join of {} for {} failed", player, target.id(), e);
            result = QueueResult.of(QueueStatus.FAILED);
        }
        try {
            joinAnswers.answered(player, target, result);
        } catch (RuntimeException e) {
            logger.warn("Queue answer hook for {} failed", player, e);
        }
        return CompletableFuture.completedFuture(result);
    }

    @Override
    public CompletableFuture<Boolean> leave(UUID player) {
        List<QueueBook.Removal> removed = book.leave(player, null, QueueLeftEvent.Reason.LEFT);
        announce(removed);
        return CompletableFuture.completedFuture(!removed.isEmpty());
    }

    @Override
    public CompletableFuture<Boolean> leave(UUID player, QueueTarget target) {
        List<QueueBook.Removal> removed = book.leave(player, target, QueueLeftEvent.Reason.LEFT);
        announce(removed);
        return CompletableFuture.completedFuture(!removed.isEmpty());
    }

    @Override
    public CompletableFuture<List<QueuePosition>> positions(UUID player) {
        return CompletableFuture.completedFuture(book.positions(player));
    }

    @Override
    public CompletableFuture<List<QueueInfo>> queues() {
        List<QueueInfo> infos = new ArrayList<>();
        for (QueueTarget target : book.targets()) {
            infos.add(info(target, false));
        }
        return CompletableFuture.completedFuture(List.copyOf(infos));
    }

    @Override
    public CompletableFuture<Optional<QueueInfo>> queue(QueueTarget target) {
        if (!exists(target) && !book.targets().contains(target)) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        return CompletableFuture.completedFuture(Optional.of(info(target, true)));
    }

    @Override
    public CompletableFuture<Boolean> pause(QueueTarget target, String actor) {
        boolean changed = book.pause(target);
        if (changed) {
            fire(new QueuePausedEvent(target, true, actor));
            tellQueued(target, "queue.paused");
        }
        return CompletableFuture.completedFuture(changed);
    }

    @Override
    public CompletableFuture<Boolean> resume(QueueTarget target, String actor) {
        boolean changed = book.resume(target);
        if (changed) {
            fire(new QueuePausedEvent(target, false, actor));
            tellQueued(target, "queue.resumed");
            later();
        }
        return CompletableFuture.completedFuture(changed);
    }

    @Override
    public CompletableFuture<Integer> clear(QueueTarget target) {
        List<QueueBook.Removal> removed = book.clear(target, QueueLeftEvent.Reason.CLEARED);
        announce(removed);
        return CompletableFuture.completedFuture(removed.size());
    }

    @Override
    public CompletableFuture<Optional<UUID>> sendNext(QueueTarget target) {
        Optional<QueueBook.Assignment> assignment = book.force(target, forcedSlots(target), clock.millis());
        assignment.ifPresent(found -> send(found, false));
        return CompletableFuture.completedFuture(assignment.map(QueueBook.Assignment::owner));
    }

    @Override
    public CompletableFuture<Boolean> joinable(String server, boolean joinable) {
        Optional<RegisteredServer> registered = proxy.getServer(server);
        if (registered.isEmpty()) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("there is no server called " + server));
        }
        String key = lower(registered.get().getServerInfo().getName());
        boolean changed = joinable ? closed.remove(key) : closed.add(key);
        if (changed && joinable) {
            later();
        }
        return CompletableFuture.completedFuture(changed);
    }

    @Override
    public CompletableFuture<Set<String>> closedServers() {
        return CompletableFuture.completedFuture(Set.copyOf(closed));
    }

    @Subscribe(order = PostOrder.LATE)
    public void onPreConnect(ServerPreConnectEvent event) {
        if (!event.getResult().isAllowed()) {
            return;
        }
        Optional<RegisteredServer> target = event.getResult().getServer();
        Player player = event.getPlayer();
        if (target.isEmpty() || player.getCurrentServer().isEmpty()) {
            return;
        }
        try {
            if (intercept(player, target.get().getServerInfo().getName())) {
                event.setResult(ServerPreConnectEvent.ServerResult.denied());
            }
        } catch (RuntimeException e) {
            logger.warn("Queue check for {} failed", player.getUsername(), e);
        }
    }

    @Subscribe
    public void onPostConnect(ServerPostConnectEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        String server = current(player);
        boolean forced = arrivedForced(id, server);
        if (book.flightOf(id).isPresent()) {
            return;
        }
        if (event.getPreviousServer() == null) {
            gone.remove(id);
            List<QueuePosition> back = book.online(id);
            if (!back.isEmpty()) {
                messages.send(player, "queue.reconnected", display.resolvers(back.getFirst()));
                later();
            }
            return;
        }
        if (settings.leaveOnServerSwitch() && book.queued(id) && !withLeader(id, server)) {
            announce(forced ? leavePlacesFor(id, server)
                    : book.leave(id, null, QueueLeftEvent.Reason.SWITCHED_SERVER));
        }
    }

    private boolean arrivedForced(UUID player, String server) {
        Expected entry = expected.get(player);
        return entry != null && entry.server().equalsIgnoreCase(server) && expected.remove(player, entry)
                && entry.forced();
    }

    private List<QueueBook.Removal> leavePlacesFor(UUID player, String server) {
        List<QueueBook.Removal> removed = new ArrayList<>(book.leave(player, QueueTarget.server(server),
                QueueLeftEvent.Reason.SWITCHED_SERVER));
        directory.byName(server).map(NetworkServer::group).ifPresent(group -> removed.addAll(book.leave(player,
                QueueTarget.group(group), QueueLeftEvent.Reason.SWITCHED_SERVER)));
        return removed;
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        names.put(id, event.getPlayer().getUsername());
        expected.remove(id);
        display.forget(id);
        boolean queued = book.queued(id);
        if (book.tracks(id)) {
            gone.put(id, clock.millis());
        }
        if (!queued) {
            return;
        }
        if (settings.graceSeconds() == 0 || gate.lockedOut(event.getPlayer())) {
            announce(book.leave(id, null, QueueLeftEvent.Reason.DISCONNECTED));
        } else {
            announce(book.offline(id, clock.millis()));
        }
    }

    Optional<QueueTarget> resolve(String input) {
        if (input == null || input.isBlank()) {
            return Optional.empty();
        }
        Optional<QueueTarget> explicit = QueueTarget.parse(input);
        if (explicit.isPresent()) {
            return explicit.filter(this::exists);
        }
        String name = lower(input.strip());
        if (!directory.byGroup(name).isEmpty()) {
            return Optional.of(QueueTarget.group(name));
        }
        return proxy.getServer(name).map(server -> QueueTarget.server(server.getServerInfo().getName()));
    }

    List<String> targetNames() {
        Set<String> options = new LinkedHashSet<>();
        for (ServerGroup group : directory.groups()) {
            if (!directory.byGroup(group.name()).isEmpty()) {
                options.add(group.name());
            }
        }
        for (NetworkServer server : directory.servers()) {
            options.add(server.group());
        }
        for (RegisteredServer server : proxy.getAllServers()) {
            options.add(lower(server.getServerInfo().getName()));
        }
        return List.copyOf(options);
    }

    List<String> queuedNames() {
        List<String> options = new ArrayList<>();
        for (QueueTarget target : book.targets()) {
            options.add(target.id());
        }
        return options;
    }

    Component targetName(QueueTarget target) {
        return messages.locale().format(rawName(target));
    }

    TagResolver[] resolvers(QueuePosition position) {
        return display.resolvers(position);
    }

    String nameOf(UUID player) {
        return proxy.getPlayer(player).map(Player::getUsername)
                .orElseGet(() -> names.getOrDefault(player, player.toString().substring(0, 8)));
    }

    String shownTo(UUID viewer, UUID player) {
        Optional<PlayerService> players = PlayerApi.service();
        if (players.isEmpty() || players.get().revealsRealName(viewer, player)) {
            return nameOf(player);
        }
        return players.get().online(player).map(NetworkPlayer::shownName)
                .orElseGet(() -> publicNames.getOrDefault(player, nameOf(player)));
    }

    private void remember(Player player) {
        UUID id = player.getUniqueId();
        names.put(id, player.getUsername());
        publicNames.put(id, PlayerApi.service().flatMap(players -> players.online(id)).map(NetworkPlayer::shownName)
                .orElse(player.getUsername()));
    }

    boolean away(UUID player) {
        return book.away(player);
    }

    long seenUntil(UUID player) {
        if (proxy.getPlayer(player).isPresent()) {
            return Long.MAX_VALUE;
        }
        Long left = gone.get(player);
        return left == null ? Long.MAX_VALUE : left + CLOCK_MARGIN_MILLIS;
    }

    private boolean withLeader(UUID member, String server) {
        for (QueuePosition position : book.positions(member)) {
            if (!position.owner().equals(member) && proxy.getPlayer(position.owner()).map(this::current)
                    .filter(server::equalsIgnoreCase).isPresent()) {
                return true;
            }
        }
        return false;
    }

    private QueueResult request(UUID id, QueueTarget target) {
        Optional<Player> online = proxy.getPlayer(id);
        if (online.isEmpty()) {
            return QueueResult.of(QueueStatus.OFFLINE);
        }
        Player player = online.get();
        if (!exists(target)) {
            return QueueResult.of(QueueStatus.UNKNOWN_TARGET);
        }
        String current = current(player);
        if (target.isServer() && target.name().equalsIgnoreCase(current)) {
            return QueueResult.of(QueueStatus.ALREADY_THERE);
        }
        String group = groupOf(target);
        QueueRules rules = settings.rules(target, group);
        boolean bypass = gate.maintained(target) || QueueSettings.bypasses(player::hasPermission, target, group);
        if (!rules.enabled() || bypass) {
            return gate.turnedAway(player, target) ? QueueResult.of(QueueStatus.MAINTENANCE)
                    : direct(player, target, current, bypass);
        }
        if (target.isGroup() && !anyOpen(target.name())) {
            Optional<String> maintained = pickMaintained(player, target.name(), current);
            if (maintained.isPresent()) {
                return connect(player, maintained.get());
            }
        }
        Optional<QueueResult> already = alreadyQueued(player, target);
        if (already.isPresent()) {
            return already.get();
        }
        Unit unit = unit(player, target, group);
        if (unit.refused()) {
            messages.send(player, "queue.not-leader");
            return QueueResult.of(QueueStatus.NOT_LEADER);
        }
        return enqueue(player, target, unit.party(), rules, true);
    }

    private Optional<QueueResult> alreadyQueued(Player player, QueueTarget target) {
        UUID id = player.getUniqueId();
        return positionIn(id, target).or(() -> book.sending(id, target)).map(position -> {
            messages.send(player, "queue.already", display.resolvers(position));
            return QueueResult.waiting(QueueStatus.ALREADY_QUEUED, position);
        });
    }

    private boolean intercept(Player player, String server) {
        UUID id = player.getUniqueId();
        if (server.equalsIgnoreCase(current(player)) || gate.closed(server) || expecting(id, server)) {
            return false;
        }
        if (book.flightOf(id).filter(flight -> flight.server().equalsIgnoreCase(server)).isPresent()) {
            return false;
        }
        String group = directory.byName(server).map(NetworkServer::group).orElse(null);
        QueueTarget target = QueueTarget.server(server);
        QueueRules rules = settings.serverRules(server, group);
        if (!rules.enabled() || QueueSettings.bypasses(player::hasPermission, target, group)) {
            return false;
        }
        Unit unit = unit(player, target, group);
        boolean held = book.holds(target) || group != null && book.holds(QueueTarget.group(group));
        if (!held && room(server, group, unit.party().size() + 1)) {
            unit.party().forEach(member -> expect(member, server));
            return false;
        }
        if (!held && !online(server) && !rules.queueWhenOffline()) {
            return false;
        }
        if (unit.refused()) {
            return false;
        }
        return enqueue(player, target, unit.party(), rules, false).waiting();
    }

    private QueueResult enqueue(Player player, QueueTarget target, List<UUID> party, QueueRules rules,
                                boolean sendNow) {
        UUID id = player.getUniqueId();
        Optional<QueueResult> already = alreadyQueued(player, target);
        if (already.isPresent()) {
            return already.get();
        }
        if (!rules.queueWhenOffline() && !anyOnline(target)) {
            return QueueResult.of(QueueStatus.NO_SERVER);
        }
        QueueJoinEvent event = new QueueJoinEvent(target, id, party);
        events.publish(event);
        if (event.isCancelled()) {
            return QueueResult.of(QueueStatus.CANCELLED);
        }
        QueueSettings current = settings;
        QueueBook.Joined joined = book.join(target, id, party, current.priority(player::hasPermission),
                current.onePerPlayer(), clock.millis());
        remember(player);
        party.forEach(member -> proxy.getPlayer(member).ifPresent(this::remember));
        if (joined.status() == QueueStatus.ALREADY_QUEUED) {
            messages.send(player, "queue.already", display.resolvers(joined.position()));
            return QueueResult.waiting(QueueStatus.ALREADY_QUEUED, joined.position());
        }
        announce(joined.removed());
        if (sendNow) {
            for (QueueBook.Assignment assignment : dispatch(id)) {
                if (assignment.owner().equals(id) && assignment.target().equals(target)) {
                    return QueueResult.sent(assignment.server());
                }
            }
        } else {
            later();
        }
        QueuePosition position = positionIn(id, target).orElse(joined.position());
        tellJoined(player, position);
        fire(new QueueJoinedEvent(target, id, position.party(), position.position(), position.size()));
        return QueueResult.waiting(QueueStatus.QUEUED, position);
    }

    private QueueResult direct(Player player, QueueTarget target, String current, boolean bypass) {
        Predicate<String> open = gate.closed(target) ? server -> gate.mayJoin(player, server)
                : server -> !gate.closed(server);
        Optional<String> server = target.isServer() ? Optional.of(target.name())
                : pickDirect(target.name(), current, bypass, open)
                        .or(() -> pickMaintained(player, target.name(), current));
        return server.map(name -> connect(player, name)).orElseGet(() -> QueueResult.of(QueueStatus.NO_SERVER));
    }

    private Optional<String> pickMaintained(Player player, String group, String current) {
        return pickDirect(group, current, true, server -> gate.maintained(server) && gate.mayJoin(player, server));
    }

    private QueueResult connect(Player player, String server) {
        Optional<RegisteredServer> registered = proxy.getServer(server);
        if (registered.isEmpty()) {
            return QueueResult.of(QueueStatus.NO_SERVER);
        }
        String name = registered.get().getServerInfo().getName();
        expect(player.getUniqueId(), name);
        player.createConnectionRequest(registered.get()).connect().whenComplete((result, error) -> {
            if (LobbyRescue.refused(result, error)) {
                messages.send(player, "queue.connect-failed", server(name));
                rescue(player, name, result, error);
            }
        });
        return QueueResult.sent(name);
    }

    private Optional<String> pickDirect(String group, String current, boolean bypass, Predicate<String> open) {
        QueueBook.Slot best = null;
        String fallback = null;
        for (NetworkServer server : directory.byGroup(group)) {
            if (server.name().equalsIgnoreCase(current) || !open.test(server.name())) {
                continue;
            }
            Optional<QueueBook.Slot> slot = occupancy(server.name(), server.group());
            if (slot.isPresent() && (slot.get().unlimited() || slot.get().free() > book.inFlight(server.name()))) {
                if (best == null || better(slot.get(), best)) {
                    best = slot.get();
                }
            } else if (bypass && fallback == null && online(server.name())) {
                fallback = server.name();
            }
        }
        return best != null ? Optional.of(best.server()) : Optional.ofNullable(fallback);
    }

    private static boolean better(QueueBook.Slot candidate, QueueBook.Slot best) {
        if (candidate.rank() != best.rank()) {
            return candidate.rank() < best.rank();
        }
        if (candidate.players() != best.players()) {
            return candidate.players() > best.players();
        }
        return candidate.server().compareToIgnoreCase(best.server()) < 0;
    }

    private Unit unit(Player player, QueueTarget target, String group) {
        UUID id = player.getUniqueId();
        Optional<Party> party = SocialApi.parties().flatMap(service -> service.partyOf(id));
        if (party.isEmpty() || party.get().size() < 2) {
            return Unit.SOLO;
        }
        QueueSettings.Party rules = settings.party();
        if (!party.get().isLeader(id)) {
            return rules.membersAlone() ? Unit.SOLO : Unit.REFUSED;
        }
        String followGroup = target.isGroup() ? target.name() : group == null ? NetworkServer.GROUP_DEFAULT : group;
        if (!rules.together() || !party.get().settings().follow() || !follows.test(followGroup)) {
            return Unit.SOLO;
        }
        List<UUID> members = new ArrayList<>();
        for (UUID member : party.get().memberIds()) {
            if (member.equals(id)) {
                continue;
            }
            Optional<Player> online = proxy.getPlayer(member);
            if (online.isEmpty() || target.isServer() && target.name().equalsIgnoreCase(current(online.get()))) {
                continue;
            }
            members.add(member);
        }
        return new Unit(List.copyOf(members), false);
    }

    private List<QueueBook.Assignment> dispatch(UUID quiet) {
        List<QueueBook.Assignment> assignments = book.plan(this::slots,
                target -> settings.rules(target, groupOf(target)).holdForParties(), clock.millis());
        for (QueueBook.Assignment assignment : assignments) {
            send(assignment, assignment.owner().equals(quiet));
        }
        return assignments;
    }

    private void send(QueueBook.Assignment assignment, boolean quiet) {
        Optional<RegisteredServer> server = proxy.getServer(assignment.server());
        Optional<Player> owner = proxy.getPlayer(assignment.owner());
        if (server.isEmpty() || owner.isEmpty()) {
            failed(assignment, null);
            return;
        }
        String name = server.get().getServerInfo().getName();
        QueueSendEvent event = new QueueSendEvent(assignment.target(), name, assignment.owner(), assignment.party());
        events.publish(event);
        if (event.isCancelled()) {
            retryLater(assignment, false);
            return;
        }
        List<CompletableFuture<?>> moves = new ArrayList<>();
        Set<UUID> behind = ConcurrentHashMap.newKeySet();
        for (UUID id : assignment.players()) {
            proxy.getPlayer(id).ifPresent(player -> {
                if (!assignment.announced() && (!quiet || !id.equals(assignment.owner()))) {
                    messages.send(player, "queue.sending", server(name));
                }
                display.hide(id, true);
                if (!id.equals(assignment.owner())) {
                    moves.add(player.createConnectionRequest(server.get()).connect().handle((result, error) -> {
                        if (!arrived(result, error) && !busy(result, error)) {
                            behind.add(id);
                        }
                        rescue(player, name, result, error);
                        return null;
                    }));
                }
            });
        }
        CompletableFuture.allOf(moves.toArray(CompletableFuture[]::new))
                .thenCompose(done -> gate.mayJoin(owner.get(), name) || name.equalsIgnoreCase(current(owner.get()))
                        ? owner.get().createConnectionRequest(server.get()).connect()
                        : CompletableFuture.completedFuture(null))
                .whenComplete((result, error) -> {
                    try {
                        boolean here = proxy.getPlayer(assignment.owner()).isPresent();
                        if (here && result == null && error == null) {
                            retryLater(assignment, false);
                            dropClosed();
                        } else if (arrived(result, error)) {
                            landed(assignment, name);
                            behind.forEach(member -> proxy.getPlayer(member).ifPresent(player ->
                                    messages.send(player, "queue.connect-failed", server(name))));
                        } else if (here && busy(result, error)) {
                            retryLater(assignment, true);
                        } else {
                            failed(assignment, name);
                            rescue(owner.get(), name, result, error);
                        }
                    } catch (RuntimeException e) {
                        logger.warn("Queue send of {} failed", assignment.owner(), e);
                    }
                });
    }

    private void landed(QueueBook.Assignment assignment, String server) {
        announce(book.landed(assignment.owner()));
        fire(new QueueSentEvent(assignment.target(), server, assignment.owner(), assignment.party(),
                Math.max(0L, clock.millis() - assignment.joinedAt()), book.size(assignment.target())));
        for (UUID player : assignment.players()) {
            if (!book.queued(player)) {
                display.hide(player, false);
            }
        }
    }

    private static boolean arrived(ConnectionRequestBuilder.Result result, Throwable error) {
        return error == null && result != null && (result.isSuccessful()
                || result.getStatus() == ConnectionRequestBuilder.Status.ALREADY_CONNECTED);
    }

    private static boolean busy(ConnectionRequestBuilder.Result result, Throwable error) {
        return error == null && result != null
                && result.getStatus() == ConnectionRequestBuilder.Status.CONNECTION_IN_PROGRESS;
    }

    private void retryLater(QueueBook.Assignment assignment, boolean announced) {
        QueueSettings current = settings;
        long quiet = announced ? current.retryMillis() + current.tickMillis() : 0L;
        announce(book.retry(assignment.owner(), clock.millis(), current.retryMillis(), quiet,
                current.onePerPlayer()));
        requeued(assignment);
    }

    private void failed(QueueBook.Assignment assignment, String server) {
        long now = clock.millis();
        boolean away = proxy.getPlayer(assignment.owner()).isEmpty();
        if (away) {
            gone.putIfAbsent(assignment.owner(), now);
        }
        QueueSettings current = settings;
        announce(book.failed(assignment.owner(), now, current.retryMillis(), current.maxSendAttempts(),
                current.onePerPlayer()));
        dropClosed();
        if (positionIn(assignment.owner(), assignment.target()).isEmpty()) {
            return;
        }
        requeued(assignment);
        if (away) {
            announce(book.offline(assignment.owner(), now));
            return;
        }
        if (server == null) {
            return;
        }
        for (UUID id : assignment.players()) {
            boolean owner = id.equals(assignment.owner());
            if (owner || positionIn(id, assignment.target()).isPresent()) {
                proxy.getPlayer(id).filter(player -> owner || !server.equalsIgnoreCase(current(player)))
                        .ifPresent(player -> messages.send(player, "queue.send-failed", server(server)));
            }
        }
    }

    private void rescue(Player player, String server, ConnectionRequestBuilder.Result result, Throwable error) {
        LobbyRescue current = rescue;
        if (current == null) {
            return;
        }
        try {
            current.after(player, server, result, error);
        } catch (RuntimeException e) {
            logger.warn("Could not bring {} back to a lobby", player.getUsername(), e);
        }
    }

    private void requeued(QueueBook.Assignment assignment) {
        List<UUID> waiting = assignment.players().stream()
                .filter(player -> positionIn(player, assignment.target()).isPresent())
                .toList();
        if (waiting.isEmpty()) {
            return;
        }
        try {
            requeueListener.accept(assignment.target(), waiting);
        } catch (RuntimeException e) {
            logger.warn("Queue retry hook for {} failed", assignment.owner(), e);
        }
    }

    private void settle(QueueBook.Flight flight) {
        QueueBook.Assignment assignment = new QueueBook.Assignment(flight.target(), flight.owner(),
                flight.players().subList(1, flight.players().size()), flight.server(), 0, flight.since(), false);
        boolean there = proxy.getPlayer(flight.owner()).map(this::current)
                .filter(server -> server.equalsIgnoreCase(flight.server())).isPresent();
        if (there) {
            landed(assignment, flight.server());
        } else {
            failed(assignment, flight.server());
        }
    }

    private void tick() {
        try {
            long now = clock.millis();
            QueueSettings current = settings;
            announce(book.expire(now, current.graceMillis()));
            for (Map<UUID, ?> known : List.of(gone, names, publicNames)) {
                known.keySet().removeIf(player -> !book.tracks(player));
            }
            expected.values().removeIf(entry -> entry.until() <= now);
            refresh(now);
            if (book.empty()) {
                display.clear();
                return;
            }
            dropClosed();
            prune();
            for (QueueBook.Flight flight : book.stale(now, FLIGHT_TIMEOUT_MILLIS)) {
                settle(flight);
            }
            dispatch(null);
            if (now - lastDisplay >= current.display().intervalSeconds() * 1000L) {
                lastDisplay = now;
                display.show(book.shown(), current.display());
            }
        } catch (RuntimeException e) {
            logger.warn("Queue tick failed", e);
        }
    }

    private void dropClosed() {
        for (QueueTarget target : book.targets()) {
            if (gate.maintained(target)) {
                announce(book.clear(target, QueueLeftEvent.Reason.MAINTENANCE));
            }
        }
    }

    private void prune() {
        Optional<PartyService> parties = SocialApi.parties();
        announce(book.prune((owner, member) -> proxy.getPlayer(member).isPresent() && parties
                .flatMap(service -> service.partyOf(owner))
                .map(party -> party.contains(member))
                .orElse(false), QueueLeftEvent.Reason.PARTY_CHANGED));
    }

    private void refresh(long now) {
        long interval = book.empty() ? Math.max(IDLE_REFRESH_MILLIS, settings.statusRefreshSeconds() * 1000L)
                : settings.statusRefreshSeconds() * 1000L;
        if (now - lastRefresh < interval || !refreshing.compareAndSet(false, true)) {
            return;
        }
        lastRefresh = now;
        Map<String, Integer> connected = new HashMap<>();
        for (RegisteredServer server : proxy.getAllServers()) {
            connected.put(lower(server.getServerInfo().getName()), server.getPlayersConnected().size());
        }
        status.refresh().whenComplete((statuses, error) -> {
            if (error == null) {
                probed.putAll(connected);
                refreshed = true;
            }
            refreshing.set(false);
        });
    }

    private void schedule(int tickMillis) {
        ticker = proxy.getScheduler().buildTask(plugin, this::tick)
                .delay(tickMillis, TimeUnit.MILLISECONDS)
                .repeat(tickMillis, TimeUnit.MILLISECONDS)
                .schedule();
    }

    private void later() {
        if (!pending.compareAndSet(false, true)) {
            return;
        }
        proxy.getScheduler().buildTask(plugin, () -> {
            pending.set(false);
            try {
                dispatch(null);
            } catch (RuntimeException e) {
                logger.warn("Queue dispatch failed", e);
            }
        }).schedule();
    }

    private List<QueueBook.Slot> slots(QueueTarget target) {
        if (target.isServer()) {
            String group = directory.byName(target.name()).map(NetworkServer::group).orElse(null);
            if (group != null && book.paused(QueueTarget.group(group))) {
                return List.of();
            }
            return slot(target.name(), group).map(List::of).orElse(List.of());
        }
        List<QueueBook.Slot> slots = new ArrayList<>();
        for (NetworkServer server : directory.byGroup(target.name())) {
            if (!book.paused(QueueTarget.server(server.name()))) {
                slot(server.name(), server.group()).ifPresent(slots::add);
            }
        }
        return slots;
    }

    private Optional<QueueBook.Slot> slot(String server, String group) {
        return gate.closed(server) ? Optional.empty() : occupancy(server, group);
    }

    private Optional<QueueBook.Slot> occupancy(String server, String group) {
        Optional<RegisteredServer> registered = proxy.getServer(server);
        if (registered.isEmpty() || closed.contains(lower(server))) {
            return Optional.empty();
        }
        String name = registered.get().getServerInfo().getName();
        return Occupancy.slot(name, registered.get().getPlayersConnected().size(), status.status(name), refreshed,
                settings.serverRules(name, group), probed.getOrDefault(lower(name), -1));
    }

    private List<QueueBook.Slot> forcedSlots(QueueTarget target) {
        List<String> servers = target.isServer() ? List.of(target.name())
                : directory.byGroup(target.name()).stream().map(NetworkServer::name).toList();
        List<QueueBook.Slot> slots = new ArrayList<>();
        for (String server : servers) {
            Optional<RegisteredServer> registered = proxy.getServer(server);
            if (registered.isEmpty() || !online(server) || gate.closed(server)) {
                continue;
            }
            GameState state = status.status(server).map(ServerStatus::state).orElse(GameState.UNKNOWN);
            slots.add(new QueueBook.Slot(registered.get().getServerInfo().getName(), QueueBook.Slot.UNLIMITED,
                    Occupancy.rank(state), registered.get().getPlayersConnected().size()));
        }
        return slots;
    }

    private boolean room(String server, String group, int size) {
        return slot(server, group).filter(found -> found.unlimited()
                || found.free() - book.inFlight(found.server()) >= size).isPresent();
    }

    private boolean online(String server) {
        if (!refreshed) {
            return true;
        }
        boolean connected = proxy.getServer(server).map(found -> !found.getPlayersConnected().isEmpty())
                .orElse(false);
        return connected || status.status(server).map(ServerStatus::online).orElse(false);
    }

    private boolean anyOnline(QueueTarget target) {
        if (target.isServer()) {
            return online(target.name());
        }
        for (NetworkServer server : directory.byGroup(target.name())) {
            if (!gate.maintained(server.name()) && online(server.name())) {
                return true;
            }
        }
        return false;
    }

    private boolean anyOpen(String group) {
        return directory.byGroup(group).stream().map(NetworkServer::name)
                .anyMatch(server -> !gate.closed(server) && online(server));
    }

    private boolean exists(QueueTarget target) {
        return target.isGroup() ? !directory.byGroup(target.name()).isEmpty()
                : proxy.getServer(target.name()).isPresent();
    }

    private String groupOf(QueueTarget target) {
        return target.isGroup() ? target.name()
                : directory.byName(target.name()).map(NetworkServer::group).orElse(null);
    }

    private Optional<QueuePosition> positionIn(UUID player, QueueTarget target) {
        return book.positions(player).stream().filter(position -> position.target().equals(target)).findFirst();
    }

    public void expectMove(UUID player, String server) {
        expect(player, server, true);
    }

    private void expect(UUID player, String server) {
        expect(player, server, false);
    }

    private void expect(UUID player, String server, boolean forced) {
        expected.put(player, new Expected(server, clock.millis() + EXPECT_MILLIS, forced));
    }

    private boolean expecting(UUID player, String server) {
        Expected entry = expected.get(player);
        return entry != null && entry.server().equalsIgnoreCase(server) && entry.until() > clock.millis();
    }

    private QueueInfo info(QueueTarget target, boolean withEntries) {
        List<QueueEntry> entries = withEntries ? book.entries(target, this::nameOf) : List.of();
        return new QueueInfo(target, rawName(target), book.size(target), book.players(target), book.paused(target),
                entries);
    }

    private void announce(List<QueueBook.Removal> removals) {
        for (QueueBook.Removal removal : removals) {
            fire(new QueueLeftEvent(removal.target(), removal.player(), removal.party(), removal.reason(),
                    book.size(removal.target())));
            tell(removal);
            for (UUID player : removal.players()) {
                if (!book.queued(player)) {
                    display.hide(player, removal.reason() != QueueLeftEvent.Reason.SENT_ELSEWHERE);
                }
            }
        }
    }

    private void tell(QueueBook.Removal removal) {
        if (removal.reason() == QueueLeftEvent.Reason.MAINTENANCE) {
            for (UUID player : removal.players()) {
                proxy.getPlayer(player).ifPresent(online -> gate.leftQueue(online, removal.target()));
            }
            return;
        }
        String own = switch (removal.reason()) {
            case SWITCHED_SERVER -> "queue.left-switch";
            case OTHER_QUEUE -> "queue.left-other";
            case PARTY_CHANGED -> "queue.left-unit";
            case CLEARED -> "queue.left-cleared";
            case FAILED -> "queue.left-failed";
            default -> null;
        };
        String others = switch (removal.reason()) {
            case LEFT, SWITCHED_SERVER, OTHER_QUEUE -> "queue.left-party";
            case DISCONNECTED -> "queue.left-party-offline";
            case CLEARED -> "queue.left-cleared";
            case FAILED -> "queue.left-failed";
            default -> null;
        };
        TagResolver target = Placeholder.component("target", targetName(removal.target()));
        if (own != null) {
            proxy.getPlayer(removal.player()).ifPresent(online -> messages.send(online, own, target,
                    Placeholder.unparsed("player", nameOf(removal.player()))));
        }
        if (others != null) {
            for (UUID member : removal.party()) {
                proxy.getPlayer(member).ifPresent(online -> messages.send(online, others, target,
                        Placeholder.unparsed("player", shownTo(member, removal.player()))));
            }
        }
    }

    private void tellJoined(Player player, QueuePosition position) {
        TagResolver[] resolvers = display.resolvers(position);
        messages.send(player, position.party().isEmpty() ? "queue.joined" : "queue.joined-party", resolvers);
        if (position.paused()) {
            messages.send(player, "queue.joined-paused", resolvers);
        }
        for (UUID member : position.party()) {
            proxy.getPlayer(member).ifPresent(online -> {
                TagResolver[] memberResolvers = new TagResolver[resolvers.length + 1];
                System.arraycopy(resolvers, 0, memberResolvers, 0, resolvers.length);
                memberResolvers[resolvers.length] = Placeholder.unparsed("player",
                        shownTo(member, player.getUniqueId()));
                messages.send(online, "queue.party-queued", memberResolvers);
            });
        }
    }

    private void tellQueued(QueueTarget target, String key) {
        TagResolver name = Placeholder.component("target", targetName(target));
        for (QueueEntry entry : book.entries(target, this::nameOf)) {
            proxy.getPlayer(entry.owner()).ifPresent(player -> messages.send(player, key, name));
            for (UUID member : entry.party()) {
                proxy.getPlayer(member).ifPresent(player -> messages.send(player, key, name));
            }
        }
    }

    private void fire(PrismarinEvent event) {
        events.publish(event);
        ProxyRemote.relay(proxy, event);
    }

    private TagResolver server(String name) {
        return Placeholder.component("server", messages.locale().format(directory.byName(name)
                .map(NetworkServer::displayName).orElse(name)));
    }

    private String rawName(QueueTarget target) {
        if (target.isGroup()) {
            return directory.group(target.name()).map(ServerGroup::displayName).orElse(capitalize(target.name()));
        }
        return directory.byName(target.name()).map(NetworkServer::displayName).orElse(target.name());
    }

    private String current(Player player) {
        return player.getCurrentServer().map(connection -> connection.getServerInfo().getName()).orElse("");
    }

    private static String capitalize(String name) {
        return name.isEmpty() ? name : Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    private static String lower(String value) {
        return value.toLowerCase(Locale.ROOT);
    }
}

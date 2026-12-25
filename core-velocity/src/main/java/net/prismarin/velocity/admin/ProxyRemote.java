// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.prismarin.api.admin.AdminApi;
import net.prismarin.api.admin.MaintenanceService;
import net.prismarin.api.announcement.AnnouncementApi;
import net.prismarin.api.event.PrismarinEvent;
import net.prismarin.api.joinme.JoinMeApi;
import net.prismarin.api.messaging.MessageBus;
import net.prismarin.api.messaging.NetworkMessage;
import net.prismarin.api.moderation.ModerationApi;
import net.prismarin.api.moderation.ReportFiledEvent;
import net.prismarin.api.queue.QueueApi;
import net.prismarin.api.reward.RewardApi;
import net.prismarin.api.social.SocialApi;
import net.prismarin.api.storage.StorageApi;
import net.prismarin.shared.announcement.AnnouncementEndpoint;
import net.prismarin.shared.joinme.JoinMeEndpoint;
import net.prismarin.shared.network.NetworkCalls;
import net.prismarin.shared.network.NetworkEvents;
import net.prismarin.shared.network.RemoteDispatcher;
import net.prismarin.velocity.maintenance.ProxyMaintenance;
import net.prismarin.velocity.queue.QueuedTeleportSync;
import net.prismarin.velocity.server.TravelGate;
import org.slf4j.Logger;

public final class ProxyRemote {

    static final long HANDOFF_MILLIS = 500L;
    static final int TURNS_WITHOUT_MODULE = 4;
    static final Duration CLAIM_HOLD = Duration.ofMinutes(1);
    static final String CLAIM_PREFIX = "prismarin:network-claim:";
    private static final Executor HANDOFF = CompletableFuture.delayedExecutor(HANDOFF_MILLIS, TimeUnit.MILLISECONDS);

    private final AdminContext context;
    private final RemoteDispatcher dispatcher;
    private final Logger logger;
    private final Predicate<NetworkCalls.Request> maintenance;
    private final Predicate<NetworkCalls.Action> unknownHere;

    private ProxyRemote(AdminContext context, RemoteDispatcher dispatcher, Logger logger,
                        Predicate<NetworkCalls.Request> maintenance, Predicate<NetworkCalls.Action> unknownHere) {
        this.context = context;
        this.dispatcher = dispatcher;
        this.logger = logger;
        this.maintenance = maintenance;
        this.unknownHere = unknownHere;
    }

    public static void register(AdminContext context, ProxyMaintenance maintenance, TravelGate gate,
                                Logger logger) {
        ProxyNotifications notifications = new ProxyNotifications(context);
        MaintenanceService available = maintenance.scope().any() ? maintenance : null;
        MaintenanceService remote = maintenance.scope().any() ? maintenance.forBackends() : null;
        AdminApi.register(context.services().auditService(), available, notifications);
        StorageApi.register(context.services().dataStorage());
        RemoteDispatcher dispatcher = new RemoteDispatcher(context.services().auditService(),
                () -> Optional.ofNullable(remote), notifications, ModerationApi::reports, ModerationApi::templates,
                ModerationApi::alts,
                SocialApi::clans, RewardApi::votes, QueueApi::service, () -> JoinMeApi.service()
                        .filter(JoinMeEndpoint.class::isInstance).map(JoinMeEndpoint.class::cast),
                () -> AnnouncementApi.service().filter(AnnouncementEndpoint.class::isInstance)
                        .map(AnnouncementEndpoint.class::cast), gate::turnedAway);
        boolean shared = QueuedTeleportSync.wanted(context.services().config().storageMode());
        new ProxyRemote(context, dispatcher, logger, shared ? request -> switches(maintenance, request) : null,
                remote == null ? withoutMaintenance(shared) : action -> false).start();
    }

    public static void unregister() {
        AdminApi.unregister();
        StorageApi.unregister();
    }

    private void start() {
        context.channel().handleRemote(this::request);
        if (context.services().config().redisEnabled()) {
            context.services().messageBus().subscribe(NetworkCalls.BUS_REQUESTS, this::busRequest);
        }
        context.services().events().subscribe(ReportFiledEvent.class, this::relay);
    }

    private void request(Player carrier, String server, JsonObject message) {
        Optional<NetworkCalls.Request> request = NetworkCalls.parseRequest(message);
        if (request.isEmpty()) {
            int id = NetworkCalls.id(message);
            if (id > 0) {
                answer(carrier, NetworkCalls.failure(id, "invalid request"));
            }
            return;
        }
        dispatcher.dispatch(request.get(), server).thenAccept(answer -> answer(carrier, answer));
    }

    private void answer(Player carrier, JsonObject answer) {
        answer.addProperty("type", NetworkCalls.ANSWER);
        context.channel().sendSocial(carrier, answer);
    }

    private void busRequest(NetworkMessage message) {
        busRequest(message, player -> context.proxy().getPlayer(player).isPresent(), ProxyRemote::queuedHere,
                dispatcher, context.services().messageBus(), HANDOFF, logger, maintenance, unknownHere);
    }

    static void busRequest(NetworkMessage message, Predicate<UUID> connectedHere, Predicate<UUID> queuedHere,
                           RemoteDispatcher dispatcher, MessageBus bus, Executor handoff, Logger logger) {
        busRequest(message, connectedHere, queuedHere, dispatcher, bus, handoff, logger, null, action -> false);
    }

    static void busRequest(NetworkMessage message, Predicate<UUID> connectedHere, Predicate<UUID> queuedHere,
                           RemoteDispatcher dispatcher, MessageBus bus, Executor handoff, Logger logger,
                           Predicate<NetworkCalls.Request> sharedMaintenance,
                           Predicate<NetworkCalls.Action> unknownHere) {
        try {
            JsonObject payload = JsonParser.parseString(message.payloadJson()).getAsJsonObject();
            Optional<NetworkCalls.Request> parsed = NetworkCalls.parseRequest(payload);
            if (parsed.isEmpty()) {
                return;
            }
            NetworkCalls.Request request = parsed.get();
            if (unknownHere.test(request.action())) {
                return;
            }
            Runnable run = () -> dispatcher.dispatch(request, message.sourceServer()).thenAccept(answer -> {
                answer.addProperty("to", message.sourceServer());
                bus.publish(NetworkCalls.BUS_ANSWERS, answer.toString());
            });
            Optional<UUID> subject = NetworkCalls.subject(request);
            boolean holds = subject.isPresent() && connectedHere.test(subject.get());
            boolean switching = sharedMaintenance != null && changesMaintenance(request.action());
            boolean able = !switching || sharedMaintenance.test(request);
            if (switching || NetworkCalls.once(request.action())) {
                String key = CLAIM_PREFIX + message.sourceServer() + ":" + request.id() + ":" + message.id();
                boolean anyway = holds || able && harmlessTwice(request.action());
                Consumer<Throwable> unclaimed = able
                        ? error -> unclaimed(key, error, anyway, subject.isPresent(), run, logger) : error -> { };
                Consumer<Throwable> failed = holds
                        ? error -> handOff(handoff, 2, () -> claim(bus, key, run, unclaimed))
                        : unclaimed;
                Runnable claim = () -> claim(bus, key, run, failed);
                // The player's own proxy claims at once; the others wait a moment and only win when he is on none.
                // When its claim fails it tries again after their turn, so a call that one of them took runs once.
                if (able && (subject.isEmpty() || holds)) {
                    claim.run();
                } else {
                    handOff(handoff, able ? 1 : TURNS_WITHOUT_MODULE, claim);
                }
            } else if (runsHere(request, subject, holds, queuedHere)) {
                run.run();
            }
        } catch (RuntimeException e) {
            logger.warn("Ignoring malformed network request from {}: {}", message.sourceServer(), e.getMessage());
        }
    }

    private static void handOff(Executor handoff, int turns, Runnable task) {
        handoff.execute(turns == 1 ? task : () -> handOff(handoff, turns - 1, task));
    }

    private static void claim(MessageBus bus, String key, Runnable run, Consumer<Throwable> unclaimed) {
        try {
            bus.claim(key, CLAIM_HOLD).whenComplete((won, error) -> {
                if (error != null) {
                    unclaimed.accept(error);
                } else if (Boolean.TRUE.equals(won)) {
                    run.run();
                }
            });
        } catch (RuntimeException e) {
            unclaimed.accept(e);
        }
    }

    private static void unclaimed(String key, Throwable error, boolean anyway, boolean aboutPlayer, Runnable run,
                                  Logger logger) {
        if (anyway) {
            logger.warn("Redis could not claim the network request {} ({}), this proxy runs it without the claim",
                    key, error.getMessage());
            run.run();
        } else if (aboutPlayer) {
            logger.warn("Redis could not claim the network request {} ({}), only the proxy its player is "
                    + "connected to runs it now, so it gets no answer when he is on no proxy", key,
                    error.getMessage());
        } else {
            logger.warn("Redis could not claim the network request {} ({}), it changes shared data that must not "
                    + "change twice, so no proxy runs it and it gets no answer", key, error.getMessage());
        }
    }

    private static boolean switches(ProxyMaintenance maintenance, NetworkCalls.Request request) {
        JsonElement kind = request.body().get("kind");
        boolean network = kind != null && kind.isJsonPrimitive() && "network".equals(kind.getAsString());
        return network ? maintenance.scope().network() : maintenance.scope().servers();
    }

    private static boolean harmlessTwice(NetworkCalls.Action action) {
        return action == NetworkCalls.Action.AUDIT_RECORD || changesMaintenance(action);
    }

    private static boolean changesMaintenance(NetworkCalls.Action action) {
        return action == NetworkCalls.Action.MAINTENANCE_SET || action == NetworkCalls.Action.MAINTENANCE_PLAN;
    }

    static Predicate<NetworkCalls.Action> withoutMaintenance(boolean sharedStorage) {
        return action -> action == NetworkCalls.Action.MAINTENANCE_LIST
                || action == NetworkCalls.Action.MAINTENANCE_STATE || !sharedStorage && changesMaintenance(action);
    }

    private static boolean runsHere(NetworkCalls.Request request, Optional<UUID> subject, boolean holds,
                                    Predicate<UUID> queuedHere) {
        if (subject.isEmpty() || holds) {
            return true;
        }
        // A disconnected owner keeps his place for reconnect-grace-seconds on the proxy he left.
        return switch (request.action()) {
            case QUEUE_LEAVE, QUEUE_POSITIONS -> queuedHere.test(subject.get());
            default -> false;
        };
    }

    private static boolean queuedHere(UUID player) {
        return QueueApi.service()
                .map(queue -> queue.positions(player).exceptionally(error -> List.of()).getNow(List.of()))
                .map(positions -> !positions.isEmpty())
                .orElse(false);
    }

    private void relay(ReportFiledEvent event) {
        relay(context.proxy(), event);
    }

    public static void relay(ProxyServer proxy, PrismarinEvent event) {
        NetworkEvents.encode(event).ifPresent(message -> {
            message.addProperty("type", NetworkCalls.EVENT);
            message.addProperty("uuid", NetworkCalls.NOBODY.toString());
            broadcast(proxy, message);
        });
    }

    public static void broadcast(ProxyServer proxy, JsonObject message) {
        byte[] data = message.toString().getBytes(StandardCharsets.UTF_8);
        for (RegisteredServer server : proxy.getAllServers()) {
            if (!server.getPlayersConnected().isEmpty()) {
                server.sendPluginMessage(ModerationChannel.ID, data);
            }
        }
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.messaging;

import com.google.gson.Gson;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import io.lettuce.core.SetArgs;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.pubsub.RedisPubSubAdapter;
import io.lettuce.core.pubsub.StatefulRedisPubSubConnection;
import io.lettuce.core.resource.ClientResources;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.prismarin.api.messaging.MessageBus;
import net.prismarin.api.messaging.NetworkMessage;

public final class RedisMessageBus implements MessageBus {

    private static final Logger LOGGER = Logger.getLogger(RedisMessageBus.class.getName());

    private static final Duration PING_INTERVAL = Duration.ofSeconds(10);
    private static final Duration SILENCE = Duration.ofSeconds(35);

    private final String serverId;
    private final Gson gson = new Gson();
    private final ClientResources resources;
    private final RedisClient client;
    private final StatefulRedisConnection<String, String> pubConnection;
    private final StatefulRedisPubSubConnection<String, String> subConnection;
    private final Map<String, CopyOnWriteArrayList<Consumer<NetworkMessage>>> subscribers = new ConcurrentHashMap<>();
    private final Set<String> subscribedChannels = ConcurrentHashMap.newKeySet();
    private final Set<String> confirmedChannels = ConcurrentHashMap.newKeySet();
    private final Map<String, CopyOnWriteArrayList<Runnable>> resubscribed = new ConcurrentHashMap<>();
    private final AtomicBoolean failing = new AtomicBoolean();
    private final ScheduledFuture<?> pings;

    public RedisMessageBus(String serverId, String host, int port, String password) {
        this(serverId, host, port, password, PING_INTERVAL, SILENCE);
    }

    RedisMessageBus(String serverId, String host, int port, String password, Duration ping, Duration silence) {
        this.serverId = serverId;
        RedisURI.Builder uri = RedisURI.builder().withHost(host).withPort(port);
        if (password != null && !password.isEmpty()) {
            uri.withPassword(password.toCharArray());
        }
        ClientResources createdResources = ClientResources.builder().nettyCustomizer(new RedisSilence(silence)).build();
        RedisClient createdClient = RedisClient.create(createdResources, uri.build());
        StatefulRedisConnection<String, String> createdPub = null;
        StatefulRedisPubSubConnection<String, String> createdSub = null;
        try {
            createdPub = createdClient.connect();
            createdSub = createdClient.connectPubSub();
        } catch (RuntimeException e) {
            if (createdPub != null) {
                createdPub.close();
            }
            createdClient.shutdown();
            createdResources.shutdown();
            throw e;
        }
        this.resources = createdResources;
        this.client = createdClient;
        this.pubConnection = createdPub;
        this.subConnection = createdSub;
        this.subConnection.addListener(new RedisPubSubAdapter<>() {
            @Override
            public void message(String channel, String message) {
                dispatch(channel, message);
            }

            @Override
            public void subscribed(String channel, long count) {
                if (!confirmedChannels.add(channel)) {
                    resume(channel);
                }
            }
        });
        this.pings = createdResources.eventExecutorGroup()
                .scheduleAtFixedRate(this::ping, ping.toMillis(), ping.toMillis(), TimeUnit.MILLISECONDS);
    }

    // Without a connection Lettuce keeps commands for later, pings would pile up there.
    private void ping() {
        if (pubConnection.isOpen()) {
            pubConnection.async().ping();
        }
        if (subConnection.isOpen()) {
            subConnection.async().ping();
        }
    }

    private void dispatch(String channel, String json) {
        List<Consumer<NetworkMessage>> handlers = subscribers.get(channel);
        if (handlers == null) {
            return;
        }
        NetworkMessage message = parse(channel, json);
        if (message == null) {
            return;
        }
        for (Consumer<NetworkMessage> handler : handlers) {
            try {
                handler.accept(message);
            } catch (Throwable throwable) {
                LOGGER.log(Level.WARNING, "Message handler on channel " + channel + " failed", throwable);
            }
        }
    }

    private void resume(String channel) {
        List<Runnable> actions = resubscribed.get(channel);
        if (actions == null) {
            return;
        }
        for (Runnable action : actions) {
            try {
                action.run();
            } catch (Throwable throwable) {
                LOGGER.log(Level.WARNING, "Catching up on channel " + channel + " failed", throwable);
            }
        }
    }

    private NetworkMessage parse(String channel, String json) {
        try {
            return gson.fromJson(json, NetworkMessage.class);
        } catch (RuntimeException e) {
            LOGGER.log(Level.WARNING, "Ignoring a message on channel {0} that is not from PRISMARIN ({1})",
                    new Object[] {channel, e.getMessage()});
            return null;
        }
    }

    public boolean connected() {
        return pubConnection.isOpen() && subConnection.isOpen();
    }

    @Override
    public void publish(String channel, String payloadJson) {
        send(channel, payloadJson).whenComplete((receivers, throwable) -> {
            if (throwable == null) {
                failing.set(false);
            } else if (failing.compareAndSet(false, true)) {
                LOGGER.log(Level.WARNING, "Could not publish a message on channel {0} ({1}), more failures are not "
                        + "logged until Redis takes messages again", new Object[] {channel, throwable.getMessage()});
            }
        });
    }

    // This is the command itself: one that a caller gave up, with a timeout for example, is not sent after a reconnect.
    public CompletableFuture<Long> send(String channel, String payloadJson) {
        NetworkMessage message = new NetworkMessage(
                UUID.randomUUID().toString(),
                channel,
                serverId,
                System.currentTimeMillis(),
                payloadJson
        );
        return pubConnection.async().publish(channel, gson.toJson(message)).toCompletableFuture();
    }

    @Override
    public CompletableFuture<Boolean> claim(String key, Duration hold) {
        return pubConnection.async().set(key, serverId, SetArgs.Builder.nx().px(Math.max(1L, hold.toMillis())))
                .toCompletableFuture().thenApply("OK"::equals);
    }

    @Override
    public void subscribe(String channel, Consumer<NetworkMessage> handler) {
        subscribers.computeIfAbsent(channel, key -> new CopyOnWriteArrayList<>()).add(handler);
        if (subscribedChannels.add(channel)) {
            try {
                subConnection.sync().subscribe(channel);
            } catch (RuntimeException e) {
                subscribedChannels.remove(channel);
                throw e;
            }
        }
    }

    // Runs after a lost connection is back: messages sent in between never arrived here.
    public void onResubscribe(String channel, Runnable action) {
        resubscribed.computeIfAbsent(channel, key -> new CopyOnWriteArrayList<>()).add(action);
    }

    @Override
    public void close() {
        pings.cancel(false);
        subConnection.close();
        pubConnection.close();
        client.shutdown();
        resources.shutdown();
    }

    @Override
    public String serverId() {
        return serverId;
    }
}

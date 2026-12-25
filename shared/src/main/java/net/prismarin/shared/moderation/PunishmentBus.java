// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.moderation;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.prismarin.api.event.EventBus;
import net.prismarin.api.messaging.MessageBus;
import net.prismarin.api.messaging.NetworkMessage;
import net.prismarin.api.moderation.Punishment;
import net.prismarin.api.moderation.PunishmentIssuedEvent;
import net.prismarin.api.moderation.PunishmentRevokedEvent;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.network.NetworkCalls;

public final class PunishmentBus {

    public static final String CHANNEL = "prismarin:punishments";
    public static final String ISSUED = "issued";
    public static final String LIFTED = "lifted";
    public static final String PUNISHMENT = "punishment";
    public static final String PLAYER = "player";
    public static final String TYPE = "type";
    public static final String ADDRESS = "address";
    public static final Duration CLAIM_HOLD = Duration.ofMinutes(10);

    private static final Logger LOGGER = Logger.getLogger(PunishmentBus.class.getName());
    private static final String CLAIM_PREFIX = "prismarin:punishment-claim:";
    private static final String OP = "op";
    private static final String ORIGIN = "origin";
    private static final String TO = "to";

    private final MessageBus bus;
    private final String origin = UUID.randomUUID().toString();

    public PunishmentBus(MessageBus bus) {
        this.bus = bus;
    }

    public static boolean wanted(CoreConfig config) {
        return config.redisEnabled() && sharedStorage(config.storageMode());
    }

    public static boolean sharedStorage(CoreConfig.StorageMode mode) {
        return mode == CoreConfig.StorageMode.MYSQL || mode == CoreConfig.StorageMode.MONGO;
    }

    public void relay(EventBus events) {
        events.subscribe(PunishmentIssuedEvent.class, event -> send(ISSUED, notice(event.punishment())));
        events.subscribe(PunishmentRevokedEvent.class, event -> send(LIFTED, notice(event.punishment())));
    }

    public void listen(BiConsumer<String, JsonObject> receiver) {
        bus.subscribe(CHANNEL, message -> received(message, receiver));
    }

    public void send(String op, JsonObject payload) {
        payload.addProperty(OP, op);
        payload.addProperty(ORIGIN, origin);
        try {
            bus.publish(CHANNEL, payload.toString());
        } catch (RuntimeException e) {
            LOGGER.log(Level.WARNING, "Could not tell the other proxies about a punishment", e);
        }
    }

    public void answer(String op, JsonObject asked, JsonObject payload) {
        payload.addProperty(TO, NetworkCalls.text(asked.get(ORIGIN)));
        send(op, payload);
    }

    public CompletableFuture<Boolean> claim(String punishment) {
        try {
            return bus.claim(CLAIM_PREFIX + punishment, CLAIM_HOLD);
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    private void received(NetworkMessage message, BiConsumer<String, JsonObject> receiver) {
        try {
            JsonObject payload = JsonParser.parseString(message.payloadJson()).getAsJsonObject();
            String to = NetworkCalls.text(payload.get(TO));
            if (origin.equals(NetworkCalls.text(payload.get(ORIGIN))) || !to.isEmpty() && !to.equals(origin)) {
                return;
            }
            receiver.accept(NetworkCalls.text(payload.get(OP)), payload);
        } catch (RuntimeException e) {
            LOGGER.log(Level.WARNING, "Ignoring a malformed punishment message from " + message.sourceServer(), e);
        }
    }

    private static JsonObject notice(Punishment punishment) {
        JsonObject notice = new JsonObject();
        notice.addProperty(PUNISHMENT, punishment.id());
        notice.addProperty(PLAYER, punishment.target().toString());
        notice.addProperty(TYPE, punishment.type().name());
        if (punishment.addressBound()) {
            notice.addProperty(ADDRESS, true);
        }
        return notice;
    }
}

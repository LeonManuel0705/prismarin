// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.queue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.Optional;
import java.util.UUID;
import net.prismarin.api.queue.QueueTarget;
import net.prismarin.shared.storage.DocumentStore;

public final class QueuedTeleports {

    public static final String COLLECTION = "pending-teleports";
    public static final String TARGET = "target";
    public static final String EXPIRES = "expires";
    public static final String WRITTEN = "written";
    public static final long QUEUED_MILLIS = 600_000L;

    private QueuedTeleports() {
        throw new AssertionError();
    }

    public static boolean cancel(DocumentStore documents, UUID player, QueueTarget target) {
        return cancel(documents, player, target, Long.MAX_VALUE);
    }

    public static boolean cancel(DocumentStore documents, UUID player, QueueTarget target, long writtenBy) {
        return documents.deleteIf(COLLECTION, player.toString(),
                json -> through(json, target) && written(json) <= writtenBy);
    }

    public static long written(String json) {
        return object(json).map(object -> object.get(WRITTEN) instanceof JsonPrimitive value && value.isNumber()
                ? value.getAsLong() : 0L).orElse(0L);
    }

    public static boolean extend(DocumentStore documents, UUID player, QueueTarget target, long now) {
        long expiresAt = now + QUEUED_MILLIS;
        return documents.update(COLLECTION, player.toString(), current -> current == null ? null
                        : extended(current, target, now).orElse(null))
                .filter(json -> target(json).filter(stored -> stored.id().equals(target.id())).isPresent())
                .flatMap(QueuedTeleports::expires)
                .map(expires -> expires >= expiresAt)
                .orElse(false);
    }

    public static boolean through(String json, QueueTarget target) {
        return target(json).map(stored -> stored.id().equals(target.id())).orElse(true);
    }

    static Optional<String> extended(String json, QueueTarget target, long now) {
        Optional<JsonObject> object = object(json);
        if (object.isEmpty() || target(object.get()).filter(stored -> stored.id().equals(target.id())).isEmpty()) {
            return Optional.empty();
        }
        long expiresAt = now + QUEUED_MILLIS;
        Optional<Long> expires = expires(object.get());
        if (expires.isEmpty() || expires.get() <= now || expires.get() >= expiresAt) {
            return Optional.empty();
        }
        object.get().addProperty(EXPIRES, expiresAt);
        return Optional.of(object.get().toString());
    }

    static Optional<QueueTarget> target(String json) {
        return object(json).flatMap(QueuedTeleports::target);
    }

    private static Optional<QueueTarget> target(JsonObject object) {
        if (object.get(TARGET) instanceof JsonPrimitive value && value.isString()) {
            return QueueTarget.parse(value.getAsString());
        }
        return Optional.empty();
    }

    private static Optional<Long> expires(String json) {
        return object(json).flatMap(QueuedTeleports::expires);
    }

    private static Optional<Long> expires(JsonObject object) {
        if (object.get(EXPIRES) instanceof JsonPrimitive value && value.isNumber()) {
            return Optional.of(value.getAsLong());
        }
        return Optional.empty();
    }

    private static Optional<JsonObject> object(String json) {
        try {
            JsonElement root = JsonParser.parseString(json);
            return root.isJsonObject() ? Optional.of(root.getAsJsonObject()) : Optional.empty();
        } catch (JsonParseException | IllegalStateException e) {
            return Optional.empty();
        }
    }
}

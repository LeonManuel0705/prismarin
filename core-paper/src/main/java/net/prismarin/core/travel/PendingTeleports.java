// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.travel;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.Optional;
import java.util.UUID;
import net.prismarin.api.queue.QueueTarget;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.api.teleport.TeleportKind;
import net.prismarin.shared.queue.QueuedTeleports;
import net.prismarin.shared.storage.DocumentStore;

public final class PendingTeleports {

    public static final String COLLECTION = QueuedTeleports.COLLECTION;
    public static final long SENT_MILLIS = 60_000L;
    public static final long QUEUED_MILLIS = QueuedTeleports.QUEUED_MILLIS;

    private final DocumentStore documents;

    public PendingTeleports(DocumentStore documents) {
        this.documents = documents;
    }

    public void write(UUID player, PendingTeleport pending) {
        write(player, pending, System.currentTimeMillis());
    }

    public void write(UUID player, PendingTeleport pending, long written) {
        documents.save(COLLECTION, player.toString(), encode(pending, written));
    }

    public Optional<PendingTeleport> find(UUID player) {
        return documents.find(COLLECTION, player.toString()).flatMap(PendingTeleports::decode);
    }

    public Optional<PendingTeleport> take(UUID player, String server, String group, long now) {
        Optional<String> stored = documents.find(COLLECTION, player.toString());
        if (stored.isEmpty()) {
            return Optional.empty();
        }
        Optional<PendingTeleport> pending = decode(stored.get());
        if (pending.isEmpty() || pending.get().expired(now)) {
            documents.delete(COLLECTION, player.toString());
            return Optional.empty();
        }
        if (!pending.get().arrivesAt(server, group)) {
            return Optional.empty();
        }
        return documents.delete(COLLECTION, player.toString()) ? pending : Optional.empty();
    }

    public boolean extend(UUID player, long expiresAt) {
        return documents.update(COLLECTION, player.toString(), current -> current == null ? null
                        : decode(current).map(pending -> encode(pending.expiringAt(expiresAt),
                                QueuedTeleports.written(current))).orElse(null))
                .flatMap(PendingTeleports::decode)
                .map(pending -> pending.expiresAt() == expiresAt)
                .orElse(false);
    }

    public void delete(UUID player) {
        documents.delete(COLLECTION, player.toString());
    }

    public boolean cancel(UUID player, QueueTarget target) {
        return QueuedTeleports.cancel(documents, player, target);
    }

    public boolean cancel(UUID player, QueueTarget target, long writtenBy) {
        return QueuedTeleports.cancel(documents, player, target, writtenBy);
    }

    static String encode(PendingTeleport pending, long written) {
        JsonObject object = new JsonObject();
        object.addProperty("kind", pending.kind().id());
        object.addProperty("name", pending.name());
        object.addProperty(QueuedTeleports.TARGET, pending.target().id());
        pending.location().ifPresent(location -> {
            JsonObject at = new JsonObject();
            LocationJson.write(at, location);
            object.add("location", at);
        });
        object.addProperty("cost", pending.cost());
        object.addProperty("currency", pending.currency());
        object.addProperty("cooldown", pending.cooldownSeconds());
        object.addProperty(QueuedTeleports.EXPIRES, pending.expiresAt());
        if (!pending.arrival().display().isEmpty()) {
            object.addProperty("display", pending.arrival().display());
        }
        if (!pending.arrival().owner().isEmpty()) {
            object.addProperty("owner", pending.arrival().owner());
        }
        if (pending.unsafe()) {
            object.addProperty("unsafe", true);
        }
        if (written > 0L) {
            object.addProperty(QueuedTeleports.WRITTEN, written);
        }
        return object.toString();
    }

    static Optional<PendingTeleport> decode(String json) {
        JsonObject object;
        try {
            JsonElement element = JsonParser.parseString(json);
            if (!element.isJsonObject()) {
                return Optional.empty();
            }
            object = element.getAsJsonObject();
        } catch (JsonParseException | IllegalStateException e) {
            return Optional.empty();
        }
        Optional<TeleportKind> kind = LocationJson.string(object, "kind").flatMap(TeleportKind::byId);
        Optional<QueueTarget> target = LocationJson.string(object, QueuedTeleports.TARGET)
                .flatMap(QueueTarget::parse);
        Optional<Double> expires = LocationJson.number(object, QueuedTeleports.EXPIRES);
        if (kind.isEmpty() || target.isEmpty() || expires.isEmpty()) {
            return Optional.empty();
        }
        Optional<NetworkLocation> location = Optional.empty();
        JsonElement at = object.get("location");
        if (at != null && at.isJsonObject()) {
            location = LocationJson.read(at.getAsJsonObject());
            if (location.isEmpty()) {
                return Optional.empty();
            }
        }
        return Optional.of(new PendingTeleport(kind.get(), LocationJson.string(object, "name").orElse(""),
                target.get(), location, LocationJson.number(object, "cost").orElse(0d).longValue(),
                LocationJson.string(object, "currency").orElse(""),
                LocationJson.number(object, "cooldown").orElse(0d).intValue(), expires.get().longValue(),
                new ArrivalText(LocationJson.string(object, "display").orElse(""),
                        LocationJson.string(object, "owner").orElse("")),
                object.get("unsafe") instanceof JsonPrimitive unsafe && unsafe.isBoolean() && unsafe.getAsBoolean()));
    }
}

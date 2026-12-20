package net.prismarin.core.travel;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.util.Optional;
import java.util.UUID;
import net.prismarin.api.queue.QueueTarget;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.api.teleport.TeleportKind;
import net.prismarin.shared.storage.DocumentStore;

public final class PendingTeleports {

    public static final String COLLECTION = "pending-teleports";
    public static final long SENT_MILLIS = 60_000L;
    public static final long QUEUED_MILLIS = 600_000L;

    private final DocumentStore documents;

    public PendingTeleports(DocumentStore documents) {
        this.documents = documents;
    }

    public void write(UUID player, PendingTeleport pending) {
        documents.save(COLLECTION, player.toString(), encode(pending));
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
                        : decode(current).map(pending -> encode(pending.expiringAt(expiresAt))).orElse(null))
                .flatMap(PendingTeleports::decode)
                .map(pending -> pending.expiresAt() == expiresAt)
                .orElse(false);
    }

    public void delete(UUID player) {
        documents.delete(COLLECTION, player.toString());
    }

    public boolean cancel(UUID player, QueueTarget target) {
        Optional<String> stored = documents.find(COLLECTION, player.toString());
        if (stored.isEmpty()) {
            return false;
        }
        boolean matches = decode(stored.get())
                .map(pending -> pending.target().id().equalsIgnoreCase(target.id()))
                .orElse(true);
        return matches && documents.delete(COLLECTION, player.toString());
    }

    static String encode(PendingTeleport pending) {
        JsonObject object = new JsonObject();
        object.addProperty("kind", pending.kind().id());
        object.addProperty("name", pending.name());
        object.addProperty("target", pending.target().id());
        pending.location().ifPresent(location -> {
            JsonObject at = new JsonObject();
            LocationJson.write(at, location);
            object.add("location", at);
        });
        object.addProperty("cost", pending.cost());
        object.addProperty("currency", pending.currency());
        object.addProperty("cooldown", pending.cooldownSeconds());
        object.addProperty("expires", pending.expiresAt());
        if (!pending.arrival().display().isEmpty()) {
            object.addProperty("display", pending.arrival().display());
        }
        if (!pending.arrival().owner().isEmpty()) {
            object.addProperty("owner", pending.arrival().owner());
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
        Optional<QueueTarget> target = LocationJson.string(object, "target").flatMap(QueueTarget::parse);
        Optional<Double> expires = LocationJson.number(object, "expires");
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
                        LocationJson.string(object, "owner").orElse(""))));
    }
}

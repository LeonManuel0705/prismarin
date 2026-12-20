package net.prismarin.shared.queue;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.Optional;
import java.util.UUID;
import net.prismarin.api.queue.QueueTarget;
import net.prismarin.shared.storage.DocumentStore;

public final class QueuedTeleports {

    public static final String COLLECTION = "pending-teleports";

    private QueuedTeleports() {
        throw new AssertionError();
    }

    public static boolean cancel(DocumentStore documents, UUID player, QueueTarget target) {
        return documents.deleteIf(COLLECTION, player.toString(), json -> through(json, target));
    }

    public static boolean through(String json, QueueTarget target) {
        return target(json).map(stored -> stored.id().equals(target.id())).orElse(true);
    }

    static Optional<QueueTarget> target(String json) {
        try {
            JsonElement root = JsonParser.parseString(json);
            if (root.isJsonObject() && root.getAsJsonObject().get("target") instanceof JsonPrimitive value
                    && value.isString()) {
                return QueueTarget.parse(value.getAsString());
            }
        } catch (JsonParseException | IllegalStateException e) {
            return Optional.empty();
        }
        return Optional.empty();
    }
}

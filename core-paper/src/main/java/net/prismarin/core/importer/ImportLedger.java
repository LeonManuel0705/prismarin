// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.importer;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.core.travel.LocationJson;
import net.prismarin.shared.storage.DocumentStore;

public final class ImportLedger {

    public static final String COLLECTION = "essentials-import";
    public static final String WARPS = "warps";
    public static final String SPAWN = "spawn";

    public record Entry(String name, NetworkLocation place) {

        boolean moved(Optional<ImportWorlds.Resolved> now) {
            return now.filter(found -> !ImportWorlds.same(found.at(), place)).isPresent();
        }
    }

    private final DocumentStore documents;

    public ImportLedger(DocumentStore documents) {
        this.documents = documents;
    }

    public Optional<Map<String, Entry>> read(String server, String subject) {
        Optional<String> stored = documents.find(COLLECTION, id(server, subject));
        return stored.isEmpty() ? Optional.of(Map.of()) : decode(stored.get());
    }

    public void add(String server, String subject, Map<String, Entry> imported) {
        if (imported.isEmpty()) {
            return;
        }
        documents.update(COLLECTION, id(server, subject), current -> {
            Map<String, Entry> entries = new TreeMap<>(current == null ? Map.of()
                    : decode(current).orElse(Map.of()));
            entries.putAll(imported);
            return encode(server, entries);
        });
    }

    static String id(String server, String subject) {
        return server.strip().toLowerCase(Locale.ROOT) + "/" + subject;
    }

    private static String encode(String server, Map<String, Entry> imported) {
        JsonObject entries = new JsonObject();
        imported.forEach((source, entry) -> {
            JsonObject place = new JsonObject();
            LocationJson.write(place, entry.place());
            JsonObject object = new JsonObject();
            object.addProperty("name", entry.name());
            object.add("place", place);
            entries.add(source, object);
        });
        JsonObject root = new JsonObject();
        root.addProperty("server", server.strip());
        root.add("entries", entries);
        return root.toString();
    }

    private static Optional<Map<String, Entry>> decode(String json) {
        JsonElement root;
        try {
            root = JsonParser.parseString(json);
        } catch (JsonParseException e) {
            return Optional.empty();
        }
        if (!root.isJsonObject() || !(root.getAsJsonObject().get("entries") instanceof JsonObject entries)) {
            return Optional.empty();
        }
        Map<String, Entry> imported = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> stored : entries.entrySet()) {
            Optional<Entry> entry = entry(stored.getValue());
            if (entry.isEmpty()) {
                return Optional.empty();
            }
            imported.put(stored.getKey(), entry.get());
        }
        return Optional.of(imported);
    }

    private static Optional<Entry> entry(JsonElement json) {
        if (json instanceof JsonObject object && object.get("name") instanceof JsonPrimitive name
                && object.get("place") instanceof JsonObject place) {
            return LocationJson.read(place).map(at -> new Entry(name.getAsString(), at));
        }
        return Optional.empty();
    }
}

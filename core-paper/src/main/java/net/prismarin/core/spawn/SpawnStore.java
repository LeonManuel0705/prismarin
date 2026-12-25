// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.spawn;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.core.travel.LocationJson;
import net.prismarin.shared.storage.DocumentStore;

public final class SpawnStore {

    public static final String COLLECTION = "spawns";

    public record Insertion(boolean readable, Optional<NetworkLocation> existing) {
    }

    private final DocumentStore documents;

    public SpawnStore(DocumentStore documents) {
        this.documents = documents;
    }

    public List<NetworkLocation> all(String server) {
        return documents.find(COLLECTION, id(server)).map(SpawnStore::decode).orElse(List.of());
    }

    public Optional<NetworkLocation> find(String server, String world) {
        return all(server).stream().filter(spawn -> sameWorld(spawn, world)).findFirst();
    }

    public Optional<NetworkLocation> set(NetworkLocation spawn) {
        List<Optional<NetworkLocation>> previous = new ArrayList<>(List.of(Optional.empty()));
        documents.update(COLLECTION, id(spawn.server()), current -> {
            List<NetworkLocation> spawns = new ArrayList<>(current == null ? List.of() : decode(current));
            int index = indexOf(spawns, spawn.world());
            if (index >= 0) {
                previous.set(0, Optional.of(spawns.set(index, spawn)));
            } else {
                previous.set(0, Optional.empty());
                spawns.add(spawn);
            }
            return encode(spawns);
        });
        return previous.getFirst();
    }

    public Insertion inspect(String server, String world) {
        return documents.find(COLLECTION, id(server)).map(stored -> inspected(stored, world))
                .orElseGet(() -> new Insertion(true, Optional.empty()));
    }

    public Insertion insert(NetworkLocation spawn) {
        Insertion[] insertion = new Insertion[1];
        documents.update(COLLECTION, id(spawn.server()), current -> {
            insertion[0] = current == null ? new Insertion(true, Optional.empty())
                    : inspected(current, spawn.world());
            if (!insertion[0].readable() || insertion[0].existing().isPresent()) {
                return null;
            }
            return current == null ? encode(List.of(spawn)) : append(current, spawn);
        });
        return insertion[0];
    }

    public Optional<NetworkLocation> clear(String server, String world) {
        List<Optional<NetworkLocation>> removed = new ArrayList<>(List.of(Optional.empty()));
        documents.update(COLLECTION, id(server), current -> {
            removed.set(0, Optional.empty());
            if (current == null) {
                return null;
            }
            List<NetworkLocation> spawns = new ArrayList<>(decode(current));
            int index = indexOf(spawns, world);
            if (index < 0) {
                return null;
            }
            removed.set(0, Optional.of(spawns.remove(index)));
            return encode(spawns);
        });
        return removed.getFirst();
    }

    public static Map<String, NetworkLocation> byWorld(List<NetworkLocation> spawns) {
        Map<String, NetworkLocation> indexed = new LinkedHashMap<>();
        spawns.forEach(spawn -> indexed.putIfAbsent(spawn.world().toLowerCase(Locale.ROOT), spawn));
        return Collections.unmodifiableMap(indexed);
    }

    static String id(String server) {
        return server.strip().toLowerCase(Locale.ROOT);
    }

    static String encode(List<NetworkLocation> spawns) {
        JsonArray array = new JsonArray();
        spawns.forEach(spawn -> array.add(object(spawn)));
        JsonObject root = new JsonObject();
        root.add("spawns", array);
        return root.toString();
    }

    private static String append(String json, NetworkLocation spawn) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        root.getAsJsonArray("spawns").add(object(spawn));
        return root.toString();
    }

    private static JsonObject object(NetworkLocation spawn) {
        JsonObject object = new JsonObject();
        LocationJson.write(object, spawn);
        return object;
    }

    private static Insertion inspected(String json, String world) {
        boolean readable = entries(json).filter(array -> array.asList().stream().allMatch(element ->
                element instanceof JsonObject object && LocationJson.read(object).isPresent())).isPresent();
        return new Insertion(readable, decode(json).stream().filter(spawn -> sameWorld(spawn, world)).findFirst());
    }

    private static Optional<JsonArray> entries(String json) {
        try {
            return JsonParser.parseString(json) instanceof JsonObject root
                    && root.get("spawns") instanceof JsonArray array ? Optional.of(array) : Optional.empty();
        } catch (JsonParseException e) {
            return Optional.empty();
        }
    }

    static List<NetworkLocation> decode(String json) {
        List<NetworkLocation> spawns = new ArrayList<>();
        for (JsonElement element : entries(json).orElseGet(JsonArray::new)) {
            if (!element.isJsonObject()) {
                continue;
            }
            LocationJson.read(element.getAsJsonObject())
                    .filter(spawn -> indexOf(spawns, spawn.world()) < 0)
                    .ifPresent(spawns::add);
        }
        return List.copyOf(spawns);
    }

    private static int indexOf(List<NetworkLocation> spawns, String world) {
        for (int index = 0; index < spawns.size(); index++) {
            if (sameWorld(spawns.get(index), world)) {
                return index;
            }
        }
        return -1;
    }

    private static boolean sameWorld(NetworkLocation spawn, String world) {
        return world != null && spawn.world().equalsIgnoreCase(world.strip());
    }
}

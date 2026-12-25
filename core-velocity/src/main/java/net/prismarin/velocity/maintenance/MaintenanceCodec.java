// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import net.prismarin.api.admin.MaintenanceTarget;

final class MaintenanceCodec {

    static final int VERSION = 1;
    private static final List<String> LISTS = List.of("entries", "blocks", "access", "log");
    private static final Set<String> ROOT_KEYS = Set.of("version", "revision", "network-decided",
            "targets-imported", "trimmed", "entries", "blocks", "access", "log");
    private static final Set<String> ITEM_KEYS = Set.of("id", "target", "active", "kind", "reason", "actor", "start",
            "end", "claims", "remote", "name", "uuid", "revision", "type", "at", "automatic", "block-only",
            "maintenance-id");

    record Document(String json, MaintenanceBook book, boolean newer, List<String> problems) {

        static final Document NONE = new Document(null, MaintenanceBook.EMPTY, false, List.of());
    }

    private MaintenanceCodec() {
        throw new AssertionError();
    }

    static String encode(MaintenanceBook book, Document previous) {
        if (previous.newer()) {
            throw new IllegalStateException("the document " + MaintenanceStore.COLLECTION + "/"
                    + MaintenanceStore.DOCUMENT + " was written by a newer PRISMARIN, this proxy only reads it");
        }
        JsonObject root = new JsonObject();
        root.addProperty("version", VERSION);
        root.addProperty("revision", book.revision());
        root.addProperty("network-decided", book.networkDecided());
        root.addProperty("targets-imported", book.targetsImported());
        root.addProperty("trimmed", book.trimmed());
        root.add("entries", entries(book.entries().values()));
        root.add("blocks", entries(book.blocks().values()));
        root.add("access", access(book.access()));
        JsonArray log = new JsonArray();
        for (MaintenanceBook.Change change : book.log()) {
            log.add(change(change));
        }
        root.add("log", log);
        if (previous.json() != null) {
            JsonObject before = JsonParser.parseString(previous.json()).getAsJsonObject();
            keepUnknown(before, root, ROOT_KEYS);
            LISTS.forEach(key -> keepUnknownOfItems(before, root, key));
        }
        return root.toString();
    }

    static Document read(String json) {
        if (json == null) {
            return Document.NONE;
        }
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            boolean newer = number(root, "version") > VERSION;
            List<String> problems = new ArrayList<>();
            List<MaintenanceGrant> access = readable(root, "access", problems, MaintenanceCodec::grant);
            List<MaintenanceBook.Change> log = readable(root, "log", problems, MaintenanceCodec::change);
            MaintenanceBook book = new MaintenanceBook(root.get("revision").getAsLong(),
                    flag(root, "network-decided"), flag(root, "targets-imported"),
                    entries(root, "entries", newer, problems), entries(root, "blocks", newer, problems), access, log,
                    number(root, "trimmed"));
            return new Document(json, book, newer, List.copyOf(problems));
        } catch (RuntimeException e) {
            throw new IllegalStateException("the document " + MaintenanceStore.COLLECTION + "/"
                    + MaintenanceStore.DOCUMENT + " is damaged: " + e.getMessage(), e);
        }
    }

    private static void keepUnknown(JsonObject before, JsonObject after, Set<String> known) {
        before.entrySet().stream().filter(field -> !known.contains(field.getKey()))
                .forEach(field -> after.add(field.getKey(), field.getValue()));
    }

    private static void keepUnknownOfItems(JsonObject before, JsonObject after, String key) {
        if (!(before.get(key) instanceof JsonArray items)) {
            return;
        }
        Map<String, JsonObject> known = new HashMap<>();
        for (JsonElement item : items) {
            if (item instanceof JsonObject object) {
                identities(object).forEach(identity -> known.putIfAbsent(identity, object));
            }
        }
        for (JsonElement item : after.getAsJsonArray(key)) {
            identities(item.getAsJsonObject()).stream().filter(known::containsKey).findFirst()
                    .ifPresent(identity -> keepUnknown(known.get(identity), item.getAsJsonObject(), ITEM_KEYS));
        }
    }

    private static List<String> identities(JsonObject item) {
        if (item.has("id")) {
            return List.of("id:" + item.get("id"));
        }
        String target = "@" + item.get("target");
        String name = "name:" + String.valueOf(item.get("name")).toLowerCase(Locale.ROOT) + target;
        return item.has("uuid") ? List.of("uuid:" + item.get("uuid") + target, name) : List.of(name);
    }

    private static <T> List<T> readable(JsonObject root, String key, List<String> problems,
                                        Function<JsonObject, T> reader) {
        List<T> values = new ArrayList<>();
        try {
            for (JsonElement item : items(root, key)) {
                try {
                    values.add(reader.apply(item.getAsJsonObject()));
                } catch (RuntimeException e) {
                    problems.add(key + ": " + item + " (" + e.getMessage() + ")");
                }
            }
        } catch (IllegalStateException e) {
            problems.add(e.getMessage());
        }
        return values;
    }

    private static JsonArray access(List<MaintenanceGrant> grants) {
        JsonArray array = new JsonArray();
        for (MaintenanceGrant grant : grants) {
            JsonObject item = new JsonObject();
            item.addProperty("name", grant.name());
            grant.player().ifPresent(player -> item.addProperty("uuid", player.toString()));
            grant.target().ifPresent(target -> item.addProperty("target", target.id()));
            array.add(item);
        }
        return array;
    }

    private static MaintenanceGrant grant(JsonObject item) {
        String name = text(item, "name");
        if (name.isBlank()) {
            throw new IllegalStateException("no name");
        }
        String uuid = text(item, "uuid");
        return new MaintenanceGrant(name, uuid.isEmpty() ? Optional.empty() : Optional.of(UUID.fromString(uuid)),
                item.has("target") ? Optional.of(target(item)) : Optional.empty());
    }

    private static JsonArray entries(Collection<MaintenanceEntry> entries) {
        JsonArray array = new JsonArray();
        for (MaintenanceEntry entry : entries) {
            JsonObject item = new JsonObject();
            item.addProperty("id", entry.id());
            item.addProperty("target", entry.target().id());
            item.addProperty("active", entry.active());
            item.addProperty("kind", entry.kind());
            item.addProperty("reason", entry.reason());
            item.addProperty("actor", entry.actor());
            item.addProperty("start", entry.startAt());
            item.addProperty("end", entry.endAt());
            JsonArray claims = new JsonArray();
            entry.claims().stream().sorted().forEach(claims::add);
            item.add("claims", claims);
            if (entry.remote()) {
                item.addProperty("remote", true);
            }
            array.add(item);
        }
        return array;
    }

    private static Map<MaintenanceTarget, MaintenanceEntry> entries(JsonObject root, String key, boolean newer,
                                                                    List<String> problems) {
        boolean blockOnly = key.equals("blocks");
        List<MaintenanceEntry> read = new ArrayList<>();
        if (newer) {
            read.addAll(readable(root, key, problems, item -> entry(item, blockOnly)));
        } else {
            items(root, key).forEach(item -> read.add(entry(item.getAsJsonObject(), blockOnly)));
        }
        Map<MaintenanceTarget, MaintenanceEntry> entries = new LinkedHashMap<>();
        read.forEach(entry -> entries.put(entry.target(), entry));
        return entries;
    }

    private static MaintenanceEntry entry(JsonObject item, boolean blockOnly) {
        Set<String> claims = new LinkedHashSet<>();
        items(item, "claims").forEach(claim -> claims.add(claim.getAsString()));
        return new MaintenanceEntry(text(item, "id"), target(item), blockOnly || flag(item, "active"), blockOnly,
                text(item, "kind"), text(item, "reason"), text(item, "actor"), number(item, "start"),
                number(item, "end"), claims, flag(item, "remote"));
    }

    private static JsonObject change(MaintenanceBook.Change change) {
        MaintenanceTransition transition = change.transition();
        JsonObject item = new JsonObject();
        item.addProperty("revision", change.revision());
        item.addProperty("id", transition.id());
        item.addProperty("maintenance-id", transition.maintenanceId());
        item.addProperty("type", transition.type().id());
        item.addProperty("target", transition.target().id());
        item.addProperty("kind", transition.kind());
        item.addProperty("reason", transition.reason());
        item.addProperty("start", transition.start());
        item.addProperty("end", transition.end());
        item.addProperty("at", transition.at());
        item.addProperty("actor", transition.actor());
        item.addProperty("automatic", transition.automatic());
        item.addProperty("block-only", transition.blockOnly());
        return item;
    }

    private static MaintenanceBook.Change change(JsonObject item) {
        MaintenanceTransition.Type type = MaintenanceTransition.Type.byId(text(item, "type"))
                .orElseThrow(() -> new IllegalStateException("unknown type"));
        return new MaintenanceBook.Change(number(item, "revision"), new MaintenanceTransition(text(item, "id"),
                text(item, "maintenance-id"), type, target(item), text(item, "kind"), text(item, "reason"),
                number(item, "start"), number(item, "end"), number(item, "at"), text(item, "actor"),
                flag(item, "automatic"), flag(item, "block-only")));
    }

    private static MaintenanceTarget target(JsonObject item) {
        String id = text(item, "target");
        return MaintenanceTarget.parse(id).orElseThrow(() -> new IllegalStateException("unknown target '" + id + "'"));
    }

    private static JsonArray items(JsonObject root, String key) {
        JsonElement items = root.get(key);
        if (items == null || items.isJsonNull()) {
            return new JsonArray();
        }
        if (!items.isJsonArray()) {
            throw new IllegalStateException(key + " is no list");
        }
        return items.getAsJsonArray();
    }

    private static String text(JsonObject item, String key) {
        JsonElement value = item.get(key);
        return value == null || value.isJsonNull() ? "" : value.getAsString();
    }

    private static long number(JsonObject item, String key) {
        JsonElement value = item.get(key);
        return value == null || value.isJsonNull() ? 0L : value.getAsLong();
    }

    private static boolean flag(JsonObject item, String key) {
        JsonElement value = item.get(key);
        return value != null && !value.isJsonNull() && value.getAsBoolean();
    }
}

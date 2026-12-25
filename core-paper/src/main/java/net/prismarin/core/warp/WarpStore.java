// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.warp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.api.warp.Warp;
import net.prismarin.api.warp.WarpCost;
import net.prismarin.api.warp.WarpRules;
import net.prismarin.api.warp.WarpSetResult;
import net.prismarin.core.travel.LocationJson;
import net.prismarin.shared.storage.DocumentStore;

public final class WarpStore {

    public static final String COLLECTION = "warps";

    public record SetOutcome(WarpSetResult result, Optional<Warp> previous, Optional<Warp> stored) {
    }

    public record ChangeOutcome(Optional<Warp> before, Optional<Warp> after) {

        public boolean found() {
            return after.isPresent();
        }
    }

    public enum RenameResult {
        RENAMED,
        NOT_FOUND,
        NAME_TAKEN,
        CHANGED,
        CANCELLED
    }

    public record RenameOutcome(RenameResult result, Optional<Warp> before, Optional<Warp> after) {

        public static RenameOutcome of(RenameResult result, Optional<Warp> before) {
            return new RenameOutcome(result, before, Optional.empty());
        }
    }

    public record Snapshot(String id, String json, Warp warp) {
    }

    private final DocumentStore documents;

    public WarpStore(DocumentStore documents) {
        this.documents = documents;
    }

    public List<Warp> all() {
        List<Warp> warps = new ArrayList<>();
        for (String json : documents.findAll(COLLECTION)) {
            decode(json).ifPresent(warps::add);
        }
        return warps.stream().sorted(Comparator.comparing(Warp::name)).toList();
    }

    public Map<String, Optional<Warp>> index() {
        Map<String, Optional<Warp>> index = new LinkedHashMap<>();
        documents.entries(COLLECTION).forEach((id, json) -> index.put(id, decode(json)));
        return index;
    }

    public Optional<Warp> find(String name) {
        return Warp.normalize(name).flatMap(id -> documents.find(COLLECTION, id)).flatMap(WarpStore::decode);
    }

    public Optional<Snapshot> snapshot(String name) {
        return Warp.normalize(name).flatMap(id -> documents.find(COLLECTION, id)
                .flatMap(json -> decode(json).map(warp -> new Snapshot(id, json, warp))));
    }

    public SetOutcome set(Warp warp) {
        SetOutcome[] outcome = {new SetOutcome(WarpSetResult.CREATED, Optional.empty(), Optional.of(warp))};
        documents.update(COLLECTION, warp.name(), current -> {
            Optional<Warp> previous = current == null ? Optional.empty() : decode(current);
            Warp stored = previous.flatMap(Warp::createdBy).map(warp::withCreatedBy).orElse(warp);
            outcome[0] = new SetOutcome(previous.isPresent() ? WarpSetResult.REPLACED : WarpSetResult.CREATED,
                    previous, Optional.of(stored));
            return encode(stored);
        });
        return outcome[0];
    }

    public boolean insert(Warp warp) {
        boolean[] inserted = {false};
        documents.update(COLLECTION, warp.name(), current -> {
            inserted[0] = current == null;
            return inserted[0] ? encode(warp) : null;
        });
        return inserted[0];
    }

    public SetOutcome place(String name, NetworkLocation location, UUID actor) {
        String id = Warp.normalize(name).orElseThrow(() -> new IllegalArgumentException("no warp name: " + name));
        SetOutcome[] outcome = {new SetOutcome(WarpSetResult.CREATED, Optional.empty(), Optional.empty())};
        documents.update(COLLECTION, id, current -> {
            Optional<Warp> previous = current == null ? Optional.empty() : decode(current);
            Warp stored = placed(previous, id, location, actor);
            outcome[0] = new SetOutcome(previous.isPresent() ? WarpSetResult.REPLACED : WarpSetResult.CREATED,
                    previous, Optional.of(stored));
            return encode(stored);
        });
        return outcome[0];
    }

    public static Warp placed(Optional<Warp> previous, String name, NetworkLocation location, UUID actor) {
        return previous.map(warp -> warp.withLocation(location).withUpdatedBy(actor))
                .orElseGet(() -> Warp.of(name, location, actor));
    }

    public ChangeOutcome change(String name, UnaryOperator<Warp> change) {
        ChangeOutcome[] outcome = {new ChangeOutcome(Optional.empty(), Optional.empty())};
        Optional<String> id = Warp.normalize(name);
        if (id.isEmpty()) {
            return outcome[0];
        }
        documents.update(COLLECTION, id.get(), current -> {
            outcome[0] = new ChangeOutcome(Optional.empty(), Optional.empty());
            Optional<Warp> before = current == null ? Optional.empty() : decode(current);
            if (before.isEmpty()) {
                return null;
            }
            Warp after = change.apply(before.get());
            outcome[0] = new ChangeOutcome(before, Optional.of(after));
            return after.equals(before.get()) ? null : encode(after);
        });
        return outcome[0];
    }

    public RenameOutcome rename(String name, String to, UUID actor) {
        return snapshot(name).map(found -> rename(found, to, actor))
                .orElseGet(() -> RenameOutcome.of(RenameResult.NOT_FOUND, Optional.empty()));
    }

    public RenameOutcome rename(Snapshot expected, String to, UUID actor) {
        Optional<Warp> before = Optional.of(expected.warp());
        Optional<String> id = Warp.normalize(to);
        if (id.isEmpty()) {
            return RenameOutcome.of(RenameResult.NOT_FOUND, before);
        }
        if (id.get().equals(expected.id())) {
            return RenameOutcome.of(RenameResult.NAME_TAKEN, before);
        }
        Warp after = renamed(expected.warp(), id.get(), actor);
        String written = encode(after);
        if (!insert(after)) {
            return RenameOutcome.of(RenameResult.NAME_TAKEN, before);
        }
        boolean moved;
        try {
            moved = documents.deleteIf(COLLECTION, expected.id(), expected.json()::equals);
        } catch (RuntimeException e) {
            try {
                documents.deleteIf(COLLECTION, id.get(), written::equals);
            } catch (RuntimeException rollback) {
                e.addSuppressed(rollback);
            }
            throw e;
        }
        if (!moved) {
            documents.deleteIf(COLLECTION, id.get(), written::equals);
            return RenameOutcome.of(RenameResult.CHANGED, before);
        }
        return new RenameOutcome(RenameResult.RENAMED, before, Optional.of(after));
    }

    public static Warp renamed(Warp warp, String to, UUID actor) {
        return warp.withName(to).withUpdatedBy(actor);
    }

    public Optional<Warp> delete(String name) {
        Optional<Warp> found = find(name);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        return documents.delete(COLLECTION, found.get().name()) ? found : Optional.empty();
    }

    static String encode(Warp warp) {
        JsonObject object = new JsonObject();
        object.addProperty("name", warp.name());
        object.addProperty("displayName", warp.displayName());
        object.addProperty("description", warp.description());
        JsonObject location = new JsonObject();
        LocationJson.write(location, warp.location());
        object.add("location", location);
        object.addProperty("icon", warp.icon());
        object.addProperty("category", warp.category());
        if (warp.restricted()) {
            object.addProperty("permission", warp.permission());
        }
        warp.cost().ifPresent(cost -> {
            JsonObject at = new JsonObject();
            at.addProperty("amount", cost.amount());
            at.addProperty("currency", cost.currency());
            object.add("cost", at);
        });
        warp.rules().ifPresent(rules -> {
            JsonObject at = new JsonObject();
            at.addProperty("mode", rules.mode().id());
            JsonArray list = new JsonArray();
            rules.places().forEach(list::add);
            at.add("list", list);
            object.add("rules", at);
        });
        warp.createdBy().ifPresent(uuid -> object.addProperty("createdBy", uuid.toString()));
        warp.updatedBy().ifPresent(uuid -> object.addProperty("updatedBy", uuid.toString()));
        return object.toString();
    }

    static Optional<Warp> decode(String json) {
        JsonObject object;
        try {
            JsonElement root = JsonParser.parseString(json);
            if (!root.isJsonObject()) {
                return Optional.empty();
            }
            object = root.getAsJsonObject();
        } catch (JsonParseException | IllegalStateException e) {
            return Optional.empty();
        }
        Optional<String> name = LocationJson.string(object, "name").flatMap(Warp::normalize);
        Optional<NetworkLocation> location = object.get("location") instanceof JsonObject at
                ? LocationJson.read(at) : Optional.empty();
        if (name.isEmpty() || location.isEmpty()) {
            return Optional.empty();
        }
        Warp warp = new Warp(name.get(), "", "", location.get(), "", "", "", Optional.empty(), Optional.empty(),
                uuid(object, "createdBy"), uuid(object, "updatedBy"));
        warp = lenient(warp, current -> current.withDisplayName(text(object, "displayName")));
        warp = lenient(warp, current -> current.withDescription(text(object, "description")));
        warp = lenient(warp, current -> current.withIcon(text(object, "icon")));
        warp = lenient(warp, current -> current.withCategory(text(object, "category")));
        warp = lenient(warp, current -> current.withPermission(text(object, "permission")));
        warp = lenient(warp, current -> current.withCost(cost(object).orElse(null)));
        warp = lenient(warp, current -> current.withRules(rules(object).orElse(null)));
        return Optional.of(warp);
    }

    private static Warp lenient(Warp warp, UnaryOperator<Warp> change) {
        try {
            return change.apply(warp);
        } catch (IllegalArgumentException e) {
            return warp;
        }
    }

    private static String text(JsonObject object, String key) {
        return LocationJson.string(object, key).orElse("");
    }

    private static Optional<UUID> uuid(JsonObject object, String key) {
        try {
            return LocationJson.string(object, key).map(UUID::fromString);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static Optional<WarpCost> cost(JsonObject object) {
        if (!(object.get("cost") instanceof JsonObject cost)) {
            return Optional.empty();
        }
        Optional<Double> amount = LocationJson.number(cost, "amount");
        Optional<String> currency = LocationJson.string(cost, "currency");
        if (amount.isEmpty() || currency.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new WarpCost(amount.get().longValue(), currency.get()));
    }

    private static Optional<WarpRules> rules(JsonObject object) {
        if (!(object.get("rules") instanceof JsonObject rules)) {
            return Optional.empty();
        }
        Optional<WarpRules.Mode> mode = LocationJson.string(rules, "mode").flatMap(WarpRules.Mode::byId);
        if (mode.isEmpty()) {
            return Optional.empty();
        }
        List<String> places = new ArrayList<>();
        if (rules.get("list") instanceof JsonArray list) {
            for (JsonElement element : list) {
                if (element instanceof JsonPrimitive primitive && primitive.isString()) {
                    WarpRules.normalize(primitive.getAsString()).ifPresent(places::add);
                }
            }
        }
        return Optional.of(new WarpRules(mode.get(), places.subList(0, Math.min(places.size(),
                WarpRules.MAX_PLACES))));
    }
}

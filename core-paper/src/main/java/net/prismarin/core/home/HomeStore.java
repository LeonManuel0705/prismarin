// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.home;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import net.prismarin.api.home.Home;
import net.prismarin.api.home.HomeSetResult;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.core.travel.LocationJson;
import net.prismarin.shared.storage.DocumentStore;

public final class HomeStore {

    public static final String COLLECTION = "homes";

    public record SetOutcome(HomeSetResult result, Optional<Home> previous) {
    }

    public enum RenameResult {
        RENAMED,
        NOT_FOUND,
        NAME_TAKEN,
        CANCELLED
    }

    public record RenameOutcome(RenameResult result, Optional<Home> before, Optional<Home> after) {
    }

    public enum MoveResult {
        MOVED,
        NOT_FOUND,
        CANCELLED
    }

    private final DocumentStore documents;

    public HomeStore(DocumentStore documents) {
        this.documents = documents;
    }

    public List<Home> all(UUID owner) {
        return documents.find(COLLECTION, owner.toString()).map(HomeStore::decode).orElse(List.of());
    }

    public List<Home> visible(UUID owner, Predicate<Home> scope) {
        return all(owner).stream().filter(scope).toList();
    }

    public Optional<Home> find(UUID owner, String name, Predicate<Home> scope) {
        return all(owner).stream().filter(scope).filter(home -> home.named(name)).findFirst();
    }

    public SetOutcome set(UUID owner, Home home, Predicate<Home> scope, int limit) {
        SetOutcome[] outcome = new SetOutcome[1];
        documents.update(COLLECTION, owner.toString(), current -> {
            List<Home> homes = new ArrayList<>(current == null ? List.of() : decode(current));
            int index = indexOf(homes, home.name(), scope);
            if (index >= 0) {
                Home previous = homes.get(index);
                homes.set(index, home.icon().isEmpty() ? home.withIcon(previous.icon()) : home);
                outcome[0] = new SetOutcome(HomeSetResult.REPLACED, Optional.of(previous));
                return encode(homes);
            }
            if (HomeLimits.reached((int) homes.stream().filter(scope).count(), limit)) {
                outcome[0] = new SetOutcome(HomeSetResult.LIMIT_REACHED, Optional.empty());
                return null;
            }
            homes.add(home);
            outcome[0] = new SetOutcome(HomeSetResult.CREATED, Optional.empty());
            return encode(homes);
        });
        return outcome[0];
    }

    public Optional<List<Home>> complete(UUID owner) {
        Optional<String> stored = documents.find(COLLECTION, owner.toString());
        return stored.isEmpty() ? Optional.of(List.of()) : complete(stored.get());
    }

    public boolean insert(UUID owner, Function<List<Home>, List<Home>> choice) {
        boolean[] readable = new boolean[1];
        documents.update(COLLECTION, owner.toString(), current -> {
            Optional<List<Home>> stored = current == null ? Optional.of(List.of()) : complete(current);
            readable[0] = stored.isPresent();
            List<Home> added = stored.map(choice).orElse(List.of());
            if (added.isEmpty()) {
                return null;
            }
            return current == null ? encode(added) : append(current, added);
        });
        return readable[0];
    }

    public Optional<Home> delete(UUID owner, String name, Predicate<Home> scope) {
        List<Optional<Home>> removed = new ArrayList<>(List.of(Optional.empty()));
        documents.update(COLLECTION, owner.toString(), current -> {
            removed.set(0, Optional.empty());
            if (current == null) {
                return null;
            }
            List<Home> homes = new ArrayList<>(decode(current));
            int index = indexOf(homes, name, scope);
            if (index < 0) {
                return null;
            }
            removed.set(0, Optional.of(homes.remove(index)));
            return encode(homes);
        });
        return removed.getFirst();
    }

    public RenameOutcome rename(UUID owner, String from, String to, Predicate<Home> scope) {
        RenameOutcome[] outcome = new RenameOutcome[1];
        documents.update(COLLECTION, owner.toString(), current -> {
            List<Home> homes = new ArrayList<>(current == null ? List.of() : decode(current));
            int index = indexOf(homes, from, scope);
            if (index < 0) {
                outcome[0] = new RenameOutcome(RenameResult.NOT_FOUND, Optional.empty(), Optional.empty());
                return null;
            }
            Home before = homes.get(index);
            if (!before.named(to) && indexOf(homes, to, scope) >= 0) {
                outcome[0] = new RenameOutcome(RenameResult.NAME_TAKEN, Optional.of(before), Optional.empty());
                return null;
            }
            Home after = before.withName(to);
            homes.set(index, after);
            outcome[0] = new RenameOutcome(RenameResult.RENAMED, Optional.of(before), Optional.of(after));
            return encode(homes);
        });
        return outcome[0];
    }

    public Optional<Home> icon(UUID owner, String name, String icon, Predicate<Home> scope) {
        return change(owner, name, scope, home -> home.withIcon(icon));
    }

    public MoveResult move(UUID owner, String name, NetworkLocation location, Predicate<Home> scope) {
        return change(owner, name, scope, home -> home.withLocation(location)).isPresent() ? MoveResult.MOVED
                : MoveResult.NOT_FOUND;
    }

    private Optional<Home> change(UUID owner, String name, Predicate<Home> scope, UnaryOperator<Home> step) {
        List<Optional<Home>> changed = new ArrayList<>(List.of(Optional.empty()));
        documents.update(COLLECTION, owner.toString(), current -> {
            changed.set(0, Optional.empty());
            if (current == null) {
                return null;
            }
            List<Home> homes = new ArrayList<>(decode(current));
            int index = indexOf(homes, name, scope);
            if (index < 0) {
                return null;
            }
            Home updated = step.apply(homes.get(index));
            homes.set(index, updated);
            changed.set(0, Optional.of(updated));
            return encode(homes);
        });
        return changed.getFirst();
    }

    static String encode(List<Home> homes) {
        JsonArray array = new JsonArray();
        homes.forEach(home -> array.add(object(home)));
        JsonObject root = new JsonObject();
        root.add("homes", array);
        return root.toString();
    }

    private static String append(String json, List<Home> homes) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        JsonArray array = root.getAsJsonArray("homes");
        homes.forEach(home -> array.add(object(home)));
        return root.toString();
    }

    private static JsonObject object(Home home) {
        JsonObject object = new JsonObject();
        object.addProperty("name", home.name());
        LocationJson.write(object, home.location());
        object.addProperty("icon", home.icon());
        return object;
    }

    private static Optional<List<Home>> complete(String json) {
        List<Home> homes = decode(json);
        return entries(json).filter(array -> array.size() == homes.size()).map(array -> homes);
    }

    private static Optional<JsonArray> entries(String json) {
        try {
            return JsonParser.parseString(json) instanceof JsonObject root
                    && root.get("homes") instanceof JsonArray array ? Optional.of(array) : Optional.empty();
        } catch (JsonParseException e) {
            return Optional.empty();
        }
    }

    static List<Home> decode(String json) {
        List<Home> homes = new ArrayList<>();
        for (JsonElement element : entries(json).orElseGet(JsonArray::new)) {
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject object = element.getAsJsonObject();
            Optional<String> name = LocationJson.string(object, "name").flatMap(Home::normalize);
            Optional<NetworkLocation> location = LocationJson.read(object);
            if (name.isEmpty() || location.isEmpty()) {
                continue;
            }
            String icon = LocationJson.string(object, "icon").orElse("");
            try {
                homes.add(new Home(name.get(), location.get(), icon));
            } catch (IllegalArgumentException e) {
                homes.add(new Home(name.get(), location.get(), ""));
            }
        }
        return List.copyOf(homes);
    }

    private static int indexOf(List<Home> homes, String name, Predicate<Home> scope) {
        for (int index = 0; index < homes.size(); index++) {
            Home home = homes.get(index);
            if (scope.test(home) && home.named(name)) {
                return index;
            }
        }
        return -1;
    }
}

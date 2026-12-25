// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.travel;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.Optional;
import net.prismarin.api.teleport.NetworkLocation;

public final class LocationJson {

    private LocationJson() {
        throw new AssertionError();
    }

    public static void write(JsonObject object, NetworkLocation location) {
        object.addProperty("server", location.server());
        object.addProperty("world", location.world());
        object.addProperty("x", location.x());
        object.addProperty("y", location.y());
        object.addProperty("z", location.z());
        object.addProperty("yaw", location.yaw());
        object.addProperty("pitch", location.pitch());
    }

    public static Optional<NetworkLocation> read(JsonObject object) {
        Optional<String> server = string(object, "server");
        Optional<String> world = string(object, "world");
        Optional<Double> x = number(object, "x");
        Optional<Double> y = number(object, "y");
        Optional<Double> z = number(object, "z");
        if (server.isEmpty() || world.isEmpty() || x.isEmpty() || y.isEmpty() || z.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(new NetworkLocation(server.get(), world.get(), x.get(), y.get(), z.get(),
                    number(object, "yaw").orElse(0d).floatValue(), number(object, "pitch").orElse(0d).floatValue()));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public static Optional<String> string(JsonObject object, String key) {
        JsonElement element = object.get(key);
        if (element instanceof JsonPrimitive primitive && primitive.isString()) {
            return Optional.of(primitive.getAsString());
        }
        return Optional.empty();
    }

    public static Optional<Double> number(JsonObject object, String key) {
        JsonElement element = object.get(key);
        if (element instanceof JsonPrimitive primitive && primitive.isNumber()) {
            return Optional.of(primitive.getAsDouble());
        }
        return Optional.empty();
    }
}

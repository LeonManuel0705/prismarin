// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.maintenance;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.prismarin.shared.network.ApiJson;

public record StopJob(String maintenance, String server, List<String> commands, String actor, long expires,
                      State state, String note) {

    public enum State {
        PENDING,
        TAKEN,
        DONE,
        REFUSED,
        OVER;

        String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        static Optional<State> byId(String id) {
            for (State state : values()) {
                if (state.id().equals(id)) {
                    return Optional.of(state);
                }
            }
            return Optional.empty();
        }
    }

    public StopJob {
        server = server(server);
        commands = List.copyOf(commands);
        note = note == null ? "" : note;
    }

    public static StopJob pending(String maintenance, String server, List<String> commands, String actor,
                                  long expires) {
        return new StopJob(maintenance, server, commands, actor, expires, State.PENDING, "");
    }

    public static String server(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    public StopJob with(State state, String note) {
        return new StopJob(maintenance, server, commands, actor, expires, state, note);
    }

    public boolean answered() {
        return state != State.PENDING && state != State.TAKEN;
    }

    JsonObject json() {
        JsonObject json = new JsonObject();
        json.addProperty("maintenance", maintenance);
        json.addProperty("server", server);
        JsonArray lines = new JsonArray();
        commands.forEach(lines::add);
        json.add("commands", lines);
        json.addProperty("actor", actor);
        json.addProperty("expires", expires);
        json.addProperty("state", state.id());
        json.addProperty("note", note);
        return json;
    }

    static Optional<StopJob> read(String json) {
        if (json == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(read(JsonParser.parseString(json).getAsJsonObject()));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    static StopJob read(JsonObject json) {
        List<String> commands = new ArrayList<>();
        if (json.get("commands") instanceof JsonArray lines) {
            lines.forEach(line -> commands.add(line.getAsString()));
        }
        State state = State.byId(ApiJson.string(json, "state"))
                .orElseThrow(() -> new IllegalArgumentException("unknown state"));
        return new StopJob(ApiJson.string(json, "maintenance"), ApiJson.string(json, "server"), commands,
                ApiJson.stringOr(json, "actor", ""), ApiJson.longNumber(json, "expires", 0L), state,
                ApiJson.stringOr(json, "note", ""));
    }
}

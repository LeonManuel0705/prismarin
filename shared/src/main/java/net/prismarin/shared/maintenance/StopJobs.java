// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.maintenance;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import net.prismarin.shared.maintenance.StopJob.State;
import net.prismarin.shared.network.NetworkCalls;
import net.prismarin.shared.storage.DocumentStore;

public final class StopJobs {

    public static final String STATE_COLLECTION = "maintenance";
    public static final String STATE_DOCUMENT = "state";
    static final String COLLECTION = "maintenance-jobs";
    private static final String CLAIM = "stop:";

    private final DocumentStore documents;

    public StopJobs(DocumentStore documents) {
        this.documents = documents;
    }

    public static String claim(String server) {
        return CLAIM + StopJob.server(server);
    }

    public void offer(StopJob job) {
        documents.save(COLLECTION, job.server(), job.json().toString());
    }

    public Optional<StopJob> find(String server) {
        return documents.find(COLLECTION, StopJob.server(server)).flatMap(StopJob::read);
    }

    public Optional<StopJob> take(String server, long now) {
        if (find(server).filter(job -> takeable(job, now)).isEmpty()) {
            return Optional.empty();
        }
        AtomicReference<StopJob> taken = new AtomicReference<>();
        documents.update(COLLECTION, StopJob.server(server), json -> {
            taken.set(null);
            Optional<StopJob> job = StopJob.read(json).filter(found -> takeable(found, now));
            if (job.isEmpty()) {
                return json;
            }
            taken.set(job.get().with(State.TAKEN, ""));
            return taken.get().json().toString();
        });
        return Optional.ofNullable(taken.get());
    }

    public boolean stands(StopJob job) {
        String json = documents.find(STATE_COLLECTION, STATE_DOCUMENT).orElse(null);
        if (json == null || !(JsonParser.parseString(json).getAsJsonObject().get("entries") instanceof JsonArray all)) {
            return false;
        }
        for (JsonElement item : all) {
            if (item instanceof JsonObject entry && NetworkCalls.text(entry.get("id")).equals(job.maintenance())) {
                return entry.has("active") && entry.get("active").getAsBoolean()
                        && entry.get("claims") instanceof JsonArray claims
                        && claims.asList().stream().map(NetworkCalls::text).anyMatch(claim(job.server())::equals);
            }
        }
        return false;
    }

    public void finish(StopJob job, State state, String note) {
        documents.update(COLLECTION, job.server(), json -> StopJob.read(json)
                .filter(found -> found.maintenance().equals(job.maintenance()) && found.state() == State.TAKEN)
                .map(found -> found.with(state, note).json().toString()).orElse(json));
    }

    public boolean withdraw(String maintenance, String server) {
        return removeIf(maintenance, server, State.PENDING);
    }

    public void remove(StopJob job) {
        removeIf(job.maintenance(), job.server(), job.state());
    }

    private boolean removeIf(String maintenance, String server, State state) {
        return documents.deleteIf(COLLECTION, StopJob.server(server), json -> StopJob.read(json)
                .filter(found -> found.maintenance().equals(maintenance) && found.state() == state).isPresent());
    }

    private static boolean takeable(StopJob job, long now) {
        return job.state() == State.PENDING && job.expires() > now;
    }
}

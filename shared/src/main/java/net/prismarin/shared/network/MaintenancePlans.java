// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.network;

import com.google.gson.JsonObject;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.prismarin.api.admin.MaintenanceSchedule;
import net.prismarin.api.admin.MaintenanceService;
import net.prismarin.api.admin.MaintenanceTarget;

final class MaintenancePlans {

    static final String OUT_OF_RANGE = "the time is out of range";
    private static final String SCHEDULE = "schedule";
    private static final String EXTEND = "extend";
    private static final String CANCEL = "cancel";
    private static final String END = "end";

    private MaintenancePlans() {
        throw new AssertionError();
    }

    static JsonObject schedule(MaintenanceSchedule schedule) {
        JsonObject body = body(SCHEDULE, schedule.target());
        body.addProperty("operation", schedule.id().toString());
        body.addProperty("maintenance-kind", schedule.kind());
        body.addProperty("reason", schedule.reason());
        schedule.start().ifPresent(start -> body.addProperty("start", start.toEpochMilli()));
        schedule.end().ifPresent(end -> body.addProperty("end", end.toEpochMilli()));
        return body;
    }

    static JsonObject extend(MaintenanceTarget target, Instant end) {
        JsonObject body = body(EXTEND, target);
        body.addProperty("end", end.toEpochMilli());
        return body;
    }

    static JsonObject cancel(MaintenanceTarget target) {
        return body(CANCEL, target);
    }

    static JsonObject end(MaintenanceTarget target) {
        return body(END, target);
    }

    static CompletableFuture<Boolean> run(MaintenanceService maintenance, JsonObject body) {
        String actor = ApiJson.stringOr(body, "actor", "");
        MaintenanceTarget target = target(body);
        return switch (ApiJson.string(body, "change")) {
            case SCHEDULE -> maintenance.schedule(new MaintenanceSchedule(ApiJson.uuid(body, "operation"), target,
                    ApiJson.stringOr(body, "maintenance-kind", ""), ApiJson.stringOr(body, "reason", ""),
                    moment(body, "start"), moment(body, "end")), actor);
            case EXTEND -> maintenance.extend(target, moment(body, "end")
                    .orElseThrow(() -> new IllegalArgumentException("missing end")), actor);
            case CANCEL -> maintenance.cancel(target, actor);
            case END -> maintenance.end(target, actor);
            default -> throw new IllegalArgumentException("unknown maintenance change");
        };
    }

    private static JsonObject body(String change, MaintenanceTarget target) {
        JsonObject body = new JsonObject();
        body.addProperty("change", change);
        body.addProperty("kind", target.kind().name().toLowerCase(Locale.ROOT));
        if (!target.isNetwork()) {
            body.addProperty("name", target.name());
        }
        return body;
    }

    private static MaintenanceTarget target(JsonObject body) {
        return switch (ApiJson.string(body, "kind")) {
            case "network" -> MaintenanceTarget.NETWORK;
            case "server" -> MaintenanceTarget.server(ApiJson.string(body, "name"));
            case "group" -> MaintenanceTarget.group(ApiJson.string(body, "name"));
            default -> throw new IllegalArgumentException("unknown maintenance kind");
        };
    }

    private static Optional<Instant> moment(JsonObject body, String key) {
        return body.has(key) ? Optional.of(Instant.ofEpochMilli(ApiJson.longNumber(body, key, 0L)))
                : Optional.empty();
    }
}

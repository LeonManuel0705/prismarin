// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.network;

import com.google.gson.JsonObject;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import net.prismarin.api.admin.MaintenanceOverview;
import net.prismarin.api.admin.MaintenanceSchedule;
import net.prismarin.api.admin.MaintenanceService;
import net.prismarin.api.admin.MaintenanceState;
import net.prismarin.api.admin.MaintenanceTarget;

public final class RemoteMaintenance implements MaintenanceService {

    private final ProxyLink link;

    public RemoteMaintenance(ProxyLink link) {
        this.link = link;
    }

    @Override
    public CompletableFuture<MaintenanceState> state() {
        return link.call(NetworkCalls.Action.MAINTENANCE_STATE, new JsonObject())
                .thenApply(answer -> ApiJson.read(answer.get("state"), MaintenanceState.class));
    }

    @Override
    public CompletableFuture<Boolean> setNetwork(boolean active, String actor) {
        return set("network", null, active, actor);
    }

    @Override
    public CompletableFuture<Boolean> setServer(String server, boolean active, String actor) {
        return set("server", MaintenanceState.name(server), active, actor);
    }

    @Override
    public CompletableFuture<Boolean> setGroup(String group, boolean active, String actor) {
        return set("group", MaintenanceState.name(group), active, actor);
    }

    @Override
    public CompletableFuture<MaintenanceOverview> overview() {
        return link.call(NetworkCalls.Action.MAINTENANCE_LIST, new JsonObject())
                .thenApply(answer -> MaintenanceWire.overview(answer, System.currentTimeMillis()));
    }

    @Override
    public CompletableFuture<Boolean> schedule(MaintenanceSchedule schedule, String actor) {
        return plan(() -> MaintenancePlans.schedule(schedule), actor);
    }

    @Override
    public CompletableFuture<Boolean> extend(MaintenanceTarget target, Instant end, String actor) {
        return plan(() -> MaintenancePlans.extend(target, end), actor);
    }

    @Override
    public CompletableFuture<Boolean> cancel(MaintenanceTarget target, String actor) {
        return plan(() -> MaintenancePlans.cancel(target), actor);
    }

    @Override
    public CompletableFuture<Boolean> end(MaintenanceTarget target, String actor) {
        return plan(() -> MaintenancePlans.end(target), actor);
    }

    private CompletableFuture<Boolean> plan(Supplier<JsonObject> change, String actor) {
        JsonObject body;
        try {
            body = change.get();
        } catch (ArithmeticException e) {
            return CompletableFuture.failedFuture(new IllegalArgumentException(MaintenancePlans.OUT_OF_RANGE));
        }
        body.addProperty("actor", actor == null ? "" : actor);
        return link.call(NetworkCalls.Action.MAINTENANCE_PLAN, body)
                .thenApply(answer -> ApiJson.flag(answer, "changed"));
    }

    private CompletableFuture<Boolean> set(String kind, String name, boolean active, String actor) {
        JsonObject body = new JsonObject();
        body.addProperty("kind", kind);
        if (name != null) {
            body.addProperty("name", name);
        }
        body.addProperty("active", active);
        body.addProperty("actor", actor == null ? "" : actor);
        return link.call(NetworkCalls.Action.MAINTENANCE_SET, body)
                .thenApply(answer -> ApiJson.flag(answer, "changed"));
    }
}

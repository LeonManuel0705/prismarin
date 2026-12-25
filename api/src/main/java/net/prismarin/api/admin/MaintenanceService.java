// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.admin;

import java.time.Instant;
import java.util.concurrent.CompletableFuture;

public interface MaintenanceService {

    CompletableFuture<MaintenanceState> state();

    CompletableFuture<Boolean> setNetwork(boolean active, String actor);

    CompletableFuture<Boolean> setServer(String server, boolean active, String actor);

    CompletableFuture<Boolean> setGroup(String group, boolean active, String actor);

    default CompletableFuture<MaintenanceOverview> overview() {
        return unsupported("overview");
    }

    default CompletableFuture<Boolean> schedule(MaintenanceSchedule schedule, String actor) {
        return unsupported("schedule");
    }

    default CompletableFuture<Boolean> extend(MaintenanceTarget target, Instant end, String actor) {
        return unsupported("extend");
    }

    default CompletableFuture<Boolean> cancel(MaintenanceTarget target, String actor) {
        return unsupported("cancel");
    }

    default CompletableFuture<Boolean> end(MaintenanceTarget target, String actor) {
        return unsupported("end");
    }

    private static <T> CompletableFuture<T> unsupported(String method) {
        return CompletableFuture.failedFuture(new UnsupportedOperationException(
                "this maintenance service has no " + method));
    }
}

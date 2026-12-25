// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import net.prismarin.api.admin.MaintenanceOverview;
import net.prismarin.api.admin.MaintenanceSchedule;
import net.prismarin.api.admin.MaintenanceService;
import net.prismarin.api.admin.MaintenanceState;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.shared.maintenance.MaintenanceEndpoint;

final class BackendMaintenance implements MaintenanceEndpoint {

    private final ProxyMaintenance maintenance;
    private final String server;

    BackendMaintenance(ProxyMaintenance maintenance, String server) {
        this.maintenance = maintenance;
        this.server = server;
    }

    @Override
    public MaintenanceService from(String origin) {
        return new BackendMaintenance(maintenance, origin);
    }

    private MaintenanceActor by(String actor) {
        return MaintenanceActor.remote(actor, server);
    }

    @Override
    public CompletableFuture<MaintenanceState> state() {
        return maintenance.state();
    }

    @Override
    public CompletableFuture<Boolean> setNetwork(boolean active, String actor) {
        return maintenance.api(MaintenanceTarget.NETWORK,
                () -> maintenance.switched(MaintenanceTarget.NETWORK, active, by(actor)));
    }

    @Override
    public CompletableFuture<Boolean> setServer(String name, boolean active, String actor) {
        return maintenance.setTarget(() -> MaintenanceTarget.server(name), active, by(actor));
    }

    @Override
    public CompletableFuture<Boolean> setGroup(String group, boolean active, String actor) {
        return maintenance.setTarget(() -> MaintenanceTarget.group(group), active, by(actor));
    }

    @Override
    public CompletableFuture<MaintenanceOverview> overview() {
        return CompletableFuture.completedFuture(maintenance.overviewForBackends());
    }

    @Override
    public CompletableFuture<Boolean> schedule(MaintenanceSchedule schedule, String actor) {
        return maintenance.schedule(schedule, by(actor));
    }

    @Override
    public CompletableFuture<Boolean> extend(MaintenanceTarget target, Instant end, String actor) {
        return maintenance.extend(target, end, by(actor));
    }

    @Override
    public CompletableFuture<Boolean> cancel(MaintenanceTarget target, String actor) {
        return maintenance.api(target, () -> maintenance.cancel(target, by(actor)));
    }

    @Override
    public CompletableFuture<Boolean> end(MaintenanceTarget target, String actor) {
        return maintenance.api(target, () -> maintenance.switched(target, false, by(actor)));
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import net.prismarin.api.admin.MaintenanceTarget;

public record MaintenanceOrder(String id, MaintenanceTarget target, String kind, String reason, long startAt,
                               long endAt, boolean remote) {

    public MaintenanceOrder(MaintenanceTarget target, String kind, String reason, long startAt, long endAt) {
        this("", target, kind, reason, startAt, endAt, false);
    }
}

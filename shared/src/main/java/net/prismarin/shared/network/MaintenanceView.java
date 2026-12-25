// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.network;

import java.util.Objects;
import net.prismarin.api.admin.MaintenanceOverview;

public record MaintenanceView(String proxy, boolean shared, long revision, MaintenanceOverview overview) {

    public MaintenanceView {
        Objects.requireNonNull(proxy, "proxy");
        Objects.requireNonNull(overview, "overview");
    }
}

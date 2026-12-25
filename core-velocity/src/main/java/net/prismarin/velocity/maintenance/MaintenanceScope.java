// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.velocity.ProxyModules;

public record MaintenanceScope(boolean network, boolean servers) {

    static MaintenanceScope of(CoreConfig config) {
        return new MaintenanceScope(config.moduleEnabled(ProxyModules.MAINTENANCE),
                config.moduleEnabled(ProxyModules.SERVER_MAINTENANCE));
    }

    public boolean any() {
        return network || servers;
    }

    public boolean covers(MaintenanceTarget target) {
        return target.isNetwork() ? network : servers;
    }
}

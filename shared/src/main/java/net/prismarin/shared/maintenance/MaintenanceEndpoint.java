// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.maintenance;

import net.prismarin.api.admin.MaintenanceService;

public interface MaintenanceEndpoint extends MaintenanceService {

    MaintenanceService from(String server);
}

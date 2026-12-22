package net.prismarin.shared.maintenance;

import net.prismarin.api.admin.MaintenanceService;

public interface MaintenanceEndpoint extends MaintenanceService {

    MaintenanceService from(String server);
}

package net.prismarin.velocity.maintenance;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import net.prismarin.api.admin.MaintenanceTarget;

sealed interface MaintenanceRequest {

    record Open(MaintenanceOrder order, boolean timed, boolean confirmed) implements MaintenanceRequest {
    }

    record Extend(MaintenanceTarget target, Duration by) implements MaintenanceRequest {
    }

    record Off(MaintenanceTarget target) implements MaintenanceRequest {
    }

    record Cancel(MaintenanceTarget target) implements MaintenanceRequest {
    }

    record Grant(String player, Optional<MaintenanceTarget> target) implements MaintenanceRequest {
    }

    record Revoke(String player, Optional<MaintenanceTarget> target) implements MaintenanceRequest {
    }

    record Confirm(String token) implements MaintenanceRequest {
    }

    record Status() implements MaintenanceRequest {
    }

    record Listing() implements MaintenanceRequest {
    }

    record Help() implements MaintenanceRequest {
    }

    record Problem(String key, Map<String, String> values) implements MaintenanceRequest {
    }
}

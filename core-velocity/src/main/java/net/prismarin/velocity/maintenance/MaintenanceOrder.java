package net.prismarin.velocity.maintenance;

public record MaintenanceOrder(MaintenanceTarget target, String kind, String reason, long startAt, long endAt) {
}

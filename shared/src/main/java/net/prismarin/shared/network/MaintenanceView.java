package net.prismarin.shared.network;

import java.util.Objects;
import net.prismarin.api.admin.MaintenanceOverview;

public record MaintenanceView(String proxy, boolean shared, long revision, MaintenanceOverview overview) {

    public MaintenanceView {
        Objects.requireNonNull(proxy, "proxy");
        Objects.requireNonNull(overview, "overview");
    }
}

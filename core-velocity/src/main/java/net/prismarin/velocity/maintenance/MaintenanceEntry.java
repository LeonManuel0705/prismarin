package net.prismarin.velocity.maintenance;

import java.util.LinkedHashSet;
import java.util.Set;

public record MaintenanceEntry(String id, MaintenanceTarget target, boolean active, boolean blockOnly, String kind,
                               String reason, String actor, long startAt, long endAt, Set<String> claims) {

    public static final long OPEN_END = 0L;

    public MaintenanceEntry {
        claims = Set.copyOf(claims);
    }

    static MaintenanceEntry block(String id, MaintenanceTarget target, String actor, long now) {
        return new MaintenanceEntry(id, target, true, true, "", "", actor, now, OPEN_END, Set.of());
    }

    public boolean planned() {
        return !active;
    }

    public boolean ends() {
        return endAt != OPEN_END;
    }

    public boolean removesPlayers() {
        return active && !blockOnly;
    }

    MaintenanceEntry started() {
        return new MaintenanceEntry(id, target, true, blockOnly, kind, reason, actor, startAt, endAt, claims);
    }

    MaintenanceEntry endingAt(long end) {
        return new MaintenanceEntry(id, target, active, blockOnly, kind, reason, actor, startAt, end, claims);
    }

    MaintenanceEntry claimed(String action) {
        Set<String> more = new LinkedHashSet<>(claims);
        more.add(action);
        return new MaintenanceEntry(id, target, active, blockOnly, kind, reason, actor, startAt, endAt, more);
    }
}

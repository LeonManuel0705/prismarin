// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.api.admin.MaintenanceWindow;

public record MaintenanceEntry(String id, MaintenanceTarget target, boolean active, boolean blockOnly, String kind,
                               String reason, String actor, long startAt, long endAt, Set<String> claims,
                               boolean remote) {

    public static final long OPEN_END = 0L;

    static final Comparator<MaintenanceEntry> BY_END =
            Comparator.comparingLong(entry -> entry.ends() ? entry.endAt() : Long.MAX_VALUE);
    static final Comparator<MaintenanceEntry> BY_WEIGHT =
            Comparator.comparing(MaintenanceEntry::blockOnly).reversed().thenComparing(MaintenanceEntry::active)
                    .thenComparing(BY_END);

    public MaintenanceEntry {
        claims = Set.copyOf(claims);
    }

    static MaintenanceEntry block(String id, MaintenanceTarget target, String actor, long now) {
        return new MaintenanceEntry(id, target, true, true, "", "", actor, now, OPEN_END, Set.of(), false);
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

    MaintenanceWindow window() {
        return new MaintenanceWindow(id, target, kind, reason, Instant.ofEpochMilli(startAt),
                ends() ? Optional.of(Instant.ofEpochMilli(endAt)) : Optional.empty(), actor, active, blockOnly);
    }

    MaintenanceEntry started() {
        return new MaintenanceEntry(id, target, true, blockOnly, kind, reason, actor, startAt, endAt, claims,
                remote);
    }

    MaintenanceEntry endingAt(long end) {
        return new MaintenanceEntry(id, target, active, blockOnly, kind, reason, actor, startAt, end, claims,
                remote);
    }

    MaintenanceEntry claimed(String action) {
        Set<String> more = new LinkedHashSet<>(claims);
        more.add(action);
        return new MaintenanceEntry(id, target, active, blockOnly, kind, reason, actor, startAt, endAt, more,
                remote);
    }
}

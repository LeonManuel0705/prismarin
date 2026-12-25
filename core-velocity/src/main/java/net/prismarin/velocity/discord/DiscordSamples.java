// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import net.prismarin.shared.admin.Report;

final class DiscordSamples {

    private static final UUID NOBODY = new UUID(0L, 0L);
    private static final String SERVER = "lobby-1";

    private DiscordSamples() {
        throw new AssertionError();
    }

    static DiscordValues values(DiscordEvent event, String staff, String network, Instant now) {
        return switch (event) {
            case MAINTENANCE_SCHEDULED -> maintenance(MaintenanceNotice.Phase.SCHEDULED, staff, network, now);
            case MAINTENANCE_STARTED -> maintenance(MaintenanceNotice.Phase.STARTED, staff, network, now);
            case MAINTENANCE_EXTENDED -> maintenance(MaintenanceNotice.Phase.EXTENDED, staff, network, now);
            case MAINTENANCE_ENDED -> maintenance(MaintenanceNotice.Phase.ENDED, staff, network, now);
            case MAINTENANCE_CANCELLED -> maintenance(MaintenanceNotice.Phase.CANCELLED, staff, network, now);
            case SERVER_DOWN -> server(false, false, now);
            case SERVER_UP -> server(true, false, now);
            case SERVER_LAG -> server(true, true, now);
            case REPORT_CREATED -> DiscordValues.report(new Report("test", NOBODY, staff, NOBODY, "Player", "Test",
                    SERVER, now.toEpochMilli(), true, "", 0L, List.of("> [12:00] Player: Test"), List.of(), "",
                    "1.21.11 · vanilla · 20 ms", "", "Player", 0L), staff, "Test", false, now);
        };
    }

    private static DiscordValues maintenance(MaintenanceNotice.Phase phase, String staff, String network,
                                             Instant now) {
        boolean planned = phase == MaintenanceNotice.Phase.SCHEDULED || phase == MaintenanceNotice.Phase.CANCELLED;
        Instant start = planned ? now.plus(Duration.ofMinutes(30)) : now;
        return DiscordValues.maintenance(new MaintenanceNotice("test", phase, MaintenanceNotice.Scope.NETWORK, network,
                "test", "Test", start, start.plus(Duration.ofHours(1)), now, staff), network);
    }

    private static DiscordValues server(boolean online, boolean lagging, Instant now) {
        return DiscordValues.server(new ServerObservation(SERVER, online, true, lagging, lagging, lagging ? 12.5D : 20D,
                now, null, Duration.ZERO));
    }
}

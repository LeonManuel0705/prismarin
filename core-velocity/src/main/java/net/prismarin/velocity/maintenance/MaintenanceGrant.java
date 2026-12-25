// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import java.util.Optional;
import java.util.UUID;
import net.prismarin.api.admin.MaintenanceTarget;

public record MaintenanceGrant(String name, Optional<UUID> player, Optional<MaintenanceTarget> target) {

    boolean belongsTo(UUID uuid, String username) {
        return isFor(username, Optional.of(uuid));
    }

    boolean isFor(String username, Optional<UUID> uuid) {
        return player.isPresent() && uuid.isPresent() ? player.equals(uuid) : name.equalsIgnoreCase(username);
    }

    boolean opens(MaintenanceEntry entry, String server, String group) {
        if (target.isEmpty()) {
            return true;
        }
        MaintenanceTarget granted = target.get();
        if (entry.target().isNetwork() || granted.isNetwork()) {
            return entry.target().equals(granted);
        }
        return granted.includes(server, group);
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.proxy.Player;
import java.util.Optional;
import java.util.UUID;
import net.prismarin.velocity.admin.AdminContext;

public record MaintenanceActor(String name, Optional<UUID> player, Optional<String> origin) {

    private static final int LONGEST = 64;

    static MaintenanceActor of(CommandSource source) {
        return new MaintenanceActor(AdminContext.actor(source),
                source instanceof Player player ? Optional.of(player.getUniqueId()) : Optional.empty(),
                Optional.empty());
    }

    static MaintenanceActor named(String name) {
        return new MaintenanceActor(name, Optional.empty(), Optional.empty());
    }

    static MaintenanceActor api(String name) {
        return named(cut(name, ProxyMaintenance.API_ACTOR));
    }

    static MaintenanceActor remote(String name, String server) {
        return new MaintenanceActor(cut(name, ProxyMaintenance.API_ACTOR), Optional.empty(),
                Optional.of(cut(server, "a game server")));
    }

    private static String cut(String text, String otherwise) {
        if (text == null || text.isBlank()) {
            return otherwise;
        }
        String trimmed = text.trim();
        return trimmed.length() > LONGEST ? trimmed.substring(0, LONGEST) : trimmed;
    }
}

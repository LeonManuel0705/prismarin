// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.player;

import com.google.inject.Singleton;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.entity.Player;

@Singleton
public final class BuildModeService {

    public static final String PERMISSION = "prismarin.lobby.build";
    public static final String OTHERS_PERMISSION = "prismarin.lobby.build.others";

    private final Set<UUID> enabled = ConcurrentHashMap.newKeySet();

    public boolean toggle(Player player) {
        UUID id = player.getUniqueId();
        if (enabled.remove(id)) {
            return false;
        }
        enabled.add(id);
        return true;
    }

    public boolean active(Player player) {
        return enabled.contains(player.getUniqueId()) && player.hasPermission(PERMISSION);
    }

    public boolean disable(Player player) {
        return enabled.remove(player.getUniqueId());
    }

    public List<UUID> players() {
        return List.copyOf(enabled);
    }

    public void clear(UUID id) {
        enabled.remove(id);
    }
}

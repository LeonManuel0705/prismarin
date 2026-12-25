// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.api;

import java.util.Optional;
import net.prismarin.api.event.Subscription;
import org.bukkit.entity.Player;

public interface SidebarService {

    int LOBBY_PRIORITY = 0;

    Subscription register(SidebarProvider provider, int priority);

    default Subscription register(SidebarProvider provider) {
        return register(provider, LOBBY_PRIORITY);
    }

    Optional<SidebarProvider> active(Player player);

    void refresh(Player player);
}

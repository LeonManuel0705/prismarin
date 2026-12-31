// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.bridge;

import java.util.List;
import net.milkbowl.vault2.economy.Economy;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.ServicesManager;

final class VaultModernBridge {

    private VaultModernBridge() {
        throw new AssertionError();
    }

    static void register(Plugin plugin, VaultSupport support, ServicePriority priority) {
        plugin.getServer().getServicesManager()
                .register(Economy.class, new VaultModernEconomy(support), plugin, priority);
    }

    static List<RegisteredServiceProvider<Economy>> registrations(Plugin plugin) {
        return List.copyOf(plugin.getServer().getServicesManager().getRegistrations(Economy.class));
    }

    static void unregister(Plugin plugin) {
        ServicesManager services = plugin.getServer().getServicesManager();
        for (RegisteredServiceProvider<Economy> registration : services.getRegistrations(Economy.class)) {
            if (registration.getPlugin() == plugin) {
                services.unregister(Economy.class, registration.getProvider());
            }
        }
    }
}

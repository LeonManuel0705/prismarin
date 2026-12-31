// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.bridge;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.ServicesManager;

public final class VaultBridge {

    private static final String LEGACY_ECONOMY = "net.milkbowl.vault.economy.Economy";
    private static final String MODERN_ECONOMY = "net.milkbowl.vault2.economy.Economy";

    public enum Api {
        LEGACY("Vault"),
        MODERN("VaultUnlocked");

        private final String label;

        Api(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    private VaultBridge() {
        throw new AssertionError();
    }

    public static boolean available(Plugin plugin) {
        return present(plugin, LEGACY_ECONOMY);
    }

    public static List<Api> apis(Plugin plugin) {
        if (!available(plugin)) {
            return List.of();
        }
        return present(plugin, MODERN_ECONOMY) ? List.of(Api.LEGACY, Api.MODERN) : List.of(Api.LEGACY);
    }

    public static boolean register(Plugin plugin, ServicePriority priority) {
        VaultSupport support = new VaultSupport(plugin.getLogger());
        plugin.getServer().getServicesManager().register(Economy.class, new VaultEconomy(support), plugin, priority);
        if (!present(plugin, MODERN_ECONOMY)) {
            return false;
        }
        VaultModernBridge.register(plugin, support, priority);
        return true;
    }

    public static boolean provided(Plugin plugin, Api api) {
        return !registrations(plugin, api).isEmpty();
    }

    public static boolean registered(Plugin plugin, Api api) {
        return registrations(plugin, api).stream().anyMatch(registration -> registration.getPlugin() == plugin);
    }

    public static boolean economy(Class<?> service) {
        return service != null
                && (LEGACY_ECONOMY.equals(service.getName()) || MODERN_ECONOMY.equals(service.getName()));
    }

    public static List<String> otherProviders(Plugin plugin) {
        List<RegisteredServiceProvider<?>> registrations = new ArrayList<>();
        for (Api api : apis(plugin)) {
            registrations.addAll(registrations(plugin, api));
        }
        return VaultProviders.others(registrations, plugin);
    }

    public static List<String> outranking(Plugin plugin) {
        List<String> names = new ArrayList<>();
        for (Api api : apis(plugin)) {
            Optional<String> top = VaultProviders.outranking(registrations(plugin, api), plugin);
            if (top.isPresent() && !names.contains(top.get())) {
                names.add(top.get());
            }
        }
        return names;
    }

    public static void unregister(Plugin plugin, Api api) {
        if (api == Api.MODERN) {
            VaultModernBridge.unregister(plugin);
            return;
        }
        ServicesManager services = plugin.getServer().getServicesManager();
        for (RegisteredServiceProvider<Economy> registration : services.getRegistrations(Economy.class)) {
            if (registration.getPlugin() == plugin) {
                services.unregister(Economy.class, registration.getProvider());
            }
        }
    }

    private static List<? extends RegisteredServiceProvider<?>> registrations(Plugin plugin, Api api) {
        if (api == Api.MODERN) {
            return VaultModernBridge.registrations(plugin);
        }
        return List.copyOf(plugin.getServer().getServicesManager().getRegistrations(Economy.class));
    }

    private static boolean present(Plugin plugin, String className) {
        try {
            Class.forName(className, false, plugin.getClass().getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }
}

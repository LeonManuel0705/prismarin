package net.prismarin.core.bridge;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.ServicesManager;

public final class VaultBridge {

    private static final String LEGACY_ECONOMY = "net.milkbowl.vault.economy.Economy";
    private static final String MODERN_ECONOMY = "net.milkbowl.vault2.economy.Economy";

    private VaultBridge() {
        throw new AssertionError();
    }

    public static boolean available(Plugin plugin) {
        return present(plugin, LEGACY_ECONOMY);
    }

    public static boolean register(Plugin plugin, ServicePriority priority) {
        plugin.getServer().getServicesManager().register(Economy.class, new VaultEconomy(plugin), plugin, priority);
        if (!present(plugin, MODERN_ECONOMY)) {
            return false;
        }
        VaultModernBridge.register(plugin, priority);
        return true;
    }

    public static boolean registered(Plugin plugin) {
        return plugin.getServer().getServicesManager().getRegistrations(Economy.class).stream()
                .anyMatch(registration -> registration.getPlugin() == plugin);
    }

    public static List<String> otherProviders(Plugin plugin) {
        Set<String> names = new LinkedHashSet<>(others(plugin.getServer().getServicesManager()
                .getRegistrations(Economy.class), plugin));
        if (present(plugin, MODERN_ECONOMY)) {
            names.addAll(VaultModernBridge.otherProviders(plugin));
        }
        return List.copyOf(names);
    }

    public static void unregister(Plugin plugin) {
        ServicesManager services = plugin.getServer().getServicesManager();
        for (RegisteredServiceProvider<Economy> registration : services.getRegistrations(Economy.class)) {
            if (registration.getPlugin() == plugin) {
                services.unregister(Economy.class, registration.getProvider());
            }
        }
        if (present(plugin, MODERN_ECONOMY)) {
            VaultModernBridge.unregister(plugin);
        }
    }

    static List<String> others(Iterable<? extends RegisteredServiceProvider<?>> registrations, Plugin plugin) {
        List<String> names = new ArrayList<>();
        for (RegisteredServiceProvider<?> registration : registrations) {
            if (registration.getPlugin() != plugin && !names.contains(registration.getPlugin().getName())) {
                names.add(registration.getPlugin().getName());
            }
        }
        return names;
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

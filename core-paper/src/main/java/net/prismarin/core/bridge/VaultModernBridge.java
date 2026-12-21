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

    static void register(Plugin plugin, ServicePriority priority) {
        plugin.getServer().getServicesManager()
                .register(Economy.class, new VaultModernEconomy(plugin), plugin, priority);
    }

    static List<String> otherProviders(Plugin plugin) {
        return VaultBridge.others(plugin.getServer().getServicesManager().getRegistrations(Economy.class), plugin);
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

package net.prismarin.core.api.settings;

import java.util.Map;
import java.util.Objects;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

@FunctionalInterface
public interface SettingIcon {

    ItemStack icon(Player viewer, String option);

    static SettingIcon of(Material material) {
        return of(material, Map.of());
    }

    static SettingIcon of(Material material, Map<String, Material> options) {
        Objects.requireNonNull(material, "material");
        Map<String, Material> byOption = Map.copyOf(options);
        return (viewer, option) -> new ItemStack(byOption.getOrDefault(option, material));
    }
}

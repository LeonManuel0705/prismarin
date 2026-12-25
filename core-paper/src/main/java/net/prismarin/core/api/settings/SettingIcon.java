// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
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

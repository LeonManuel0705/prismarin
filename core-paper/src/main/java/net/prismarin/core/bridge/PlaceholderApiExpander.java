// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.bridge;

import java.util.UUID;
import me.clip.placeholderapi.PlaceholderAPI;
import net.prismarin.shared.text.PlaceholderExpander;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

public final class PlaceholderApiExpander implements PlaceholderExpander {

    @Override
    public String expand(UUID viewer, String text) {
        if (viewer == null) {
            return PlaceholderAPI.setPlaceholders((OfflinePlayer) null, text);
        }
        Player online = Bukkit.getPlayer(viewer);
        OfflinePlayer player = online != null ? online : Bukkit.getOfflinePlayer(viewer);
        return PlaceholderAPI.setPlaceholders(player, text);
    }
}

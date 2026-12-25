// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.gui;

import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;

public record ClickContext(Player player, int slot, ClickType clickType, Menu menu, MenuService menus) {
}

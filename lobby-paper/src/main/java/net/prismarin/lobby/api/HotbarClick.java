// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.api;

import java.util.Objects;
import org.bukkit.entity.Player;

public record HotbarClick(Player player, boolean left, boolean sneaking) {

    public HotbarClick {
        Objects.requireNonNull(player, "player");
    }

    public boolean right() {
        return !left;
    }
}

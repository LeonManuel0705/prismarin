// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.util;

import java.util.Optional;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

public final class PressurePlates {

    public static final int REACH = 5;

    private PressurePlates() {
        throw new AssertionError();
    }

    public static boolean is(Block block) {
        return block != null && Tag.PRESSURE_PLATES.isTagged(block.getType());
    }

    public static Optional<Block> find(Player player) {
        Block feet = player.getLocation().getBlock();
        if (is(feet)) {
            return Optional.of(feet);
        }
        Block target = player.getTargetBlockExact(REACH);
        return is(target) ? Optional.of(target) : Optional.empty();
    }
}

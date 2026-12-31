// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.display;

import java.util.Collection;
import java.util.List;
import org.bukkit.entity.Player;

public final class Turns {

    private final int slots;
    private int slot;

    public Turns(int slots) {
        if (slots < 1) {
            throw new IllegalArgumentException("slots must be at least 1");
        }
        this.slots = slots;
    }

    public List<? extends Player> next(Collection<? extends Player> online) {
        int now = slot;
        slot = (slot + 1) % slots;
        return online.stream()
                .filter(player -> Math.floorMod(player.getUniqueId().hashCode(), slots) == now)
                .toList();
    }
}

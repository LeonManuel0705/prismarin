// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.vanish;

import java.util.List;
import java.util.Objects;
import org.bukkit.entity.Player;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.metadata.MetadataValue;
import org.bukkit.plugin.Plugin;

public final class VanishMarks {

    public static final String KEY = "vanished";

    private VanishMarks() {
        throw new AssertionError();
    }

    public static void mark(Player player, Plugin plugin) {
        player.setMetadata(KEY, new FixedMetadataValue(plugin, true));
    }

    public static void clear(Player player, Plugin plugin) {
        player.removeMetadata(KEY, plugin);
    }

    public static boolean markedElsewhere(Player player, Plugin plugin) {
        return markedElsewhere(player.getMetadata(KEY), plugin);
    }

    static boolean markedElsewhere(List<MetadataValue> values, Plugin plugin) {
        for (MetadataValue value : values) {
            if (!own(value.getOwningPlugin(), plugin) && value.asBoolean()) {
                return true;
            }
        }
        return false;
    }

    private static boolean own(Plugin owner, Plugin plugin) {
        return owner == plugin || owner != null && Objects.equals(owner.getName(), plugin.getName());
    }
}

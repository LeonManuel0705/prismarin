// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.vanish;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;

class VanishMarksTest {

    private final Plugin core = plugin("PrismarinCore");
    private final Plugin reloadedCore = plugin("PrismarinCore");
    private final Plugin other = plugin("SuperVanish");
    private final Plugin essentials = plugin("Essentials");

    @Test
    void anotherPluginsMarkCounts() {
        assertTrue(VanishMarks.markedElsewhere(List.of(new FixedMetadataValue(other, true)), core));
    }

    @Test
    void ourOwnMarkDoesNotCount() {
        assertFalse(VanishMarks.markedElsewhere(List.of(new FixedMetadataValue(core, true)), core));
        assertFalse(VanishMarks.markedElsewhere(List.of(new FixedMetadataValue(reloadedCore, true)), core));
    }

    @Test
    void aMarkSetToFalseDoesNotCount() {
        assertFalse(VanishMarks.markedElsewhere(List.of(new FixedMetadataValue(other, false)), core));
        assertFalse(VanishMarks.markedElsewhere(List.of(), core));
    }

    @Test
    void oneTrueMarkAmongSeveralIsEnough() {
        assertTrue(VanishMarks.markedElsewhere(List.of(new FixedMetadataValue(core, true),
                new FixedMetadataValue(essentials, false), new FixedMetadataValue(other, true)), core));
    }

    private static Plugin plugin(String name) {
        Plugin plugin = mock(Plugin.class);
        when(plugin.getName()).thenReturn(name);
        return plugin;
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.profile;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.junit.jupiter.api.Test;

class JoinLinesTest {

    private static final Component NAME = Component.text("Leon");
    private static final Component JOINED = Component.translatable("multiplayer.player.joined", NamedTextColor.YELLOW,
            NAME);
    private static final Component RENAMED = Component.translatable("multiplayer.player.joined.renamed",
            NamedTextColor.YELLOW, NAME, Component.text("Leo"));
    private static final Component LEFT = Component.translatable("multiplayer.player.left", NamedTextColor.YELLOW,
            NAME);

    @Test
    void theVanillaLinesAreReplaced() {
        assertTrue(JoinLines.announce(false, JOINED));
        assertTrue(JoinLines.announce(false, RENAMED));
        assertTrue(JoinLines.announce(false, LEFT));
    }

    @Test
    void hiddenPlayersGetNoLine() {
        assertFalse(JoinLines.announce(true, JOINED));
        assertFalse(JoinLines.announce(true, LEFT));
    }

    @Test
    void noLineWhenAnotherPluginRemovedTheMessage() {
        assertFalse(JoinLines.announce(false, null));
        assertFalse(JoinLines.announce(true, null));
    }

    @Test
    void noLineWhenAnotherPluginWroteItsOwnMessage() {
        assertFalse(JoinLines.announce(false, Component.text("Leon joined the game", NamedTextColor.YELLOW)));
        assertFalse(JoinLines.announce(false, Component.text("").append(JOINED)));
        assertFalse(JoinLines.announce(false, Component.translatable("custom.join.message", NAME)));
    }
}

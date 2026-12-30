// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.gui;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.destroystokyo.paper.profile.PlayerProfile;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.profile.PlayerTextures;
import org.junit.jupiter.api.Test;

class ItemBuilderTest {

    private static final UUID OFFLINE = UUID.nameUUIDFromBytes("OfflinePlayer:Kid".getBytes(StandardCharsets.UTF_8));

    @Test
    void mojangAccountsGetTheirHead() {
        OfflinePlayer away = mock(OfflinePlayer.class);
        when(away.getUniqueId()).thenReturn(UUID.randomUUID());

        assertTrue(ItemBuilder.skinnable(away));
    }

    @Test
    void offlineAccountsWithoutSkinAreNotLookedUp() {
        OfflinePlayer away = mock(OfflinePlayer.class);
        when(away.getUniqueId()).thenReturn(OFFLINE);

        assertFalse(ItemBuilder.skinnable(away));
        assertFalse(ItemBuilder.skinnable(player(true)));
    }

    @Test
    void offlineAccountsWithSkinFromAnotherPluginGetTheirHead() {
        assertTrue(ItemBuilder.skinnable(player(false)));
    }

    private static Player player(boolean withoutSkin) {
        PlayerTextures textures = mock(PlayerTextures.class);
        when(textures.isEmpty()).thenReturn(withoutSkin);
        PlayerProfile profile = mock(PlayerProfile.class);
        when(profile.getTextures()).thenReturn(textures);
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(OFFLINE);
        when(player.getPlayerProfile()).thenReturn(profile);
        return player;
    }
}

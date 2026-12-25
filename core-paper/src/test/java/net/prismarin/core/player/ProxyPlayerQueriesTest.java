// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.player;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.prismarin.core.moderation.ModerationChannel;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

class ProxyPlayerQueriesTest {

    @Test
    void aQueryGoesThroughThePlayerWhoCanCarryIt() {
        Player joining = player(true, Set.of("minecraft:brand"));
        Player quitting = player(false, Set.of(ModerationChannel.ID));
        Player ready = player(true, Set.of(ModerationChannel.ID));

        assertEquals(Optional.of(ready), ProxyPlayerQueries.carrier(List.of(joining, quitting, ready)));
    }

    @Test
    void withoutAPlayerWhoCanCarryItNobodyCarriesTheQuery() {
        Player joining = player(true, Set.of());
        Player quitting = player(false, Set.of(ModerationChannel.ID));

        assertEquals(Optional.empty(), ProxyPlayerQueries.carrier(List.of(joining, quitting)));
        assertEquals(Optional.empty(), ProxyPlayerQueries.carrier(List.of()));
    }

    private static Player player(boolean connected, Set<String> channels) {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.isConnected()).thenReturn(connected);
        when(player.getListeningPluginChannels()).thenReturn(channels);
        return player;
    }
}

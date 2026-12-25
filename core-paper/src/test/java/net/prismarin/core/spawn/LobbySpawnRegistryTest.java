// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.spawn;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.util.List;
import java.util.Optional;
import net.prismarin.api.event.Subscription;
import net.prismarin.core.api.LobbySpawnProvider;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

class LobbySpawnRegistryTest {

    @Test
    void theLastRegisteredLobbyCountsUntilItLeaves() {
        LobbySpawnRegistry registry = new LobbySpawnRegistry();
        LobbySpawnProvider first = mock(LobbySpawnProvider.class);
        LobbySpawnProvider second = mock(LobbySpawnProvider.class);

        assertTrue(registry.provider().isEmpty());
        Subscription firstSubscription = registry.register(first);
        assertSame(first, registry.provider().orElseThrow());

        Subscription secondSubscription = registry.register(second);
        firstSubscription.unsubscribe();
        assertSame(second, registry.provider().orElseThrow());

        secondSubscription.unsubscribe();
        assertTrue(registry.provider().isEmpty());
        assertThrows(NullPointerException.class, () -> registry.register(null));
    }

    @Test
    void providersSuggestNothingUnlessTheySaySo() {
        LobbySpawnProvider provider = new LobbySpawnProvider() {
            @Override
            public boolean handles(World world) {
                return true;
            }

            @Override
            public Optional<Location> spawn(Player player, World world) {
                return Optional.empty();
            }

            @Override
            public void setSpawn(Player player, String[] args) {
            }
        };

        assertEquals(List.of(), provider.setSpawnSuggestions(mock(Player.class), new String[] {"c"}));
    }

    @Test
    void aProviderTakesJoinAndRespawnOnlyWhereItSaysSo() {
        World lobby = mock(World.class);
        World arena = mock(World.class);
        LobbySpawnProvider everything = provider(lobby, false, false);
        LobbySpawnProvider withoutProtection = provider(lobby, true, false);

        assertTrue(everything.handlesJoin(lobby));
        assertTrue(everything.handlesRespawn(lobby));
        assertFalse(everything.handlesRespawn(arena));
        assertTrue(withoutProtection.handlesJoin(lobby));
        assertFalse(withoutProtection.handlesRespawn(lobby));
    }

    private static LobbySpawnProvider provider(World handled, boolean ownRules, boolean respawns) {
        return new LobbySpawnProvider() {
            @Override
            public boolean handles(World world) {
                return world == handled;
            }

            @Override
            public boolean handlesRespawn(World world) {
                return ownRules ? respawns && handles(world) : LobbySpawnProvider.super.handlesRespawn(world);
            }

            @Override
            public Optional<Location> spawn(Player player, World world) {
                return Optional.empty();
            }

            @Override
            public void setSpawn(Player player, String[] args) {
            }
        };
    }
}

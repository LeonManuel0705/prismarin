package net.prismarin.core.spawn;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.spawn;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.prismarin.api.teleport.NetworkLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class SpawnModelTest {

    private static final NetworkLocation SPAWN = new NetworkLocation("survival-1", "world", 0.5, 70, 0.5, 180f, 10f);

    @AfterEach
    void tearDown() {
        SpawnApi.unregister();
    }

    @Test
    void spawnEventsNameTheWorld() {
        assertEquals(SPAWN, new SpawnSetEvent(SPAWN).spawn());
        SpawnClearedEvent cleared = new SpawnClearedEvent("survival-1", "world_nether");
        assertEquals("survival-1", cleared.server());
        assertEquals("world_nether", cleared.world());
        assertThrows(NullPointerException.class, () -> new SpawnSetEvent(null));
        assertThrows(NullPointerException.class, () -> new SpawnClearedEvent(null, "world"));
        assertThrows(NullPointerException.class, () -> new SpawnClearedEvent("lobby", null));
    }

    @Test
    void theHolderKeepsTheService() {
        assertEquals(Optional.empty(), SpawnApi.service());
        SpawnService service = new SpawnService() {
            @Override
            public CompletableFuture<Optional<NetworkLocation>> spawn(String server, String world) {
                return CompletableFuture.completedFuture(Optional.of(SPAWN));
            }

            @Override
            public CompletableFuture<Void> set(NetworkLocation spawn) {
                return CompletableFuture.completedFuture(null);
            }

            @Override
            public CompletableFuture<Boolean> clear(String server, String world) {
                return CompletableFuture.completedFuture(false);
            }

            @Override
            public CompletableFuture<Boolean> teleport(UUID player) {
                return CompletableFuture.completedFuture(false);
            }
        };
        SpawnApi.register(service);
        assertSame(service, SpawnApi.service().orElseThrow());
        assertEquals("prismarin.spawn.use", SpawnService.PERMISSION_USE);
        assertEquals("prismarin.spawn.set", SpawnService.PERMISSION_SET);
        assertEquals("prismarin.spawn.bypass-rules", SpawnService.PERMISSION_BYPASS_RULES);
        SpawnApi.unregister();
        assertTrue(SpawnApi.service().isEmpty());
    }
}

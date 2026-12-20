package net.prismarin.lobby.world;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class SpawnFallbackTest {

    @Test
    void theSpawnOfTheWorldWinsOverTheDefaultSpawn() {
        AtomicInteger asked = new AtomicInteger();

        assertEquals(Optional.of("lobby-2"), SpawnFallback.choose(Optional.of("lobby-2"), () -> {
            asked.incrementAndGet();
            return Optional.of("lobby");
        }));
        assertEquals(0, asked.get());
    }

    @Test
    void aWorldWithoutSpawnGetsTheDefaultSpawn() {
        assertEquals(Optional.of("lobby"), SpawnFallback.choose(Optional.empty(), () -> Optional.of("lobby")));
        assertEquals(Optional.empty(), SpawnFallback.choose(Optional.<String>empty(), Optional::empty));
    }
}

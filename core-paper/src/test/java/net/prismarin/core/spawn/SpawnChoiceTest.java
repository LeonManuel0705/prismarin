package net.prismarin.core.spawn;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import net.prismarin.api.queue.QueueTarget;
import org.junit.jupiter.api.Test;

class SpawnChoiceTest {

    private static final Function<String, Optional<String>> NO_LOBBY = world -> Optional.empty();
    private static final Function<String, String> VANILLA = world -> "vanilla " + world;

    private static Function<String, Optional<String>> stored(Map<String, String> spawns) {
        return world -> Optional.ofNullable(spawns.get(world));
    }

    @Test
    void theSpawnOfTheCurrentWorldComesFirst() {
        Function<String, Optional<String>> stored = stored(Map.of("world", "spawn world",
                "world_nether", "spawn nether"));

        assertEquals("spawn nether", SpawnChoice.forWorld("world_nether", "world", NO_LOBBY, stored, VANILLA));
        assertEquals("spawn world", SpawnChoice.forWorld("world", "world", NO_LOBBY, stored, VANILLA));
    }

    @Test
    void withoutOwnSpawnTheMainWorldDecides() {
        Function<String, Optional<String>> stored = stored(Map.of("world", "spawn world"));

        assertEquals("spawn world", SpawnChoice.forWorld("world_the_end", "world", NO_LOBBY, stored, VANILLA));
    }

    @Test
    void withoutAnySpawnMinecraftsWorldSpawnOfTheMainWorldIsUsed() {
        assertEquals("vanilla world", SpawnChoice.forWorld("world_nether", "world", NO_LOBBY, stored(Map.of()),
                VANILLA));
        assertEquals("vanilla world", SpawnChoice.forWorld("world", "world", NO_LOBBY,
                stored(Map.of("world_nether", "spawn nether")), VANILLA));
    }

    @Test
    void theLobbySpawnWinsInLobbyWorlds() {
        Function<String, Optional<String>> lobby = world -> world.equals("lobby") ? Optional.of("lobby spawn")
                : Optional.empty();
        Function<String, Optional<String>> stored = stored(Map.of("lobby", "own lobby", "arena", "spawn arena"));

        assertEquals("lobby spawn", SpawnChoice.forWorld("lobby", "lobby", lobby, stored, VANILLA));
        assertEquals("spawn arena", SpawnChoice.forWorld("arena", "lobby", lobby, stored, VANILLA));
        assertEquals("lobby spawn", SpawnChoice.forWorld("pvp", "lobby", lobby, stored, VANILLA));
    }

    @Test
    void aLobbyWorldWithoutLobbySpawnFallsBackLikeAnyOtherWorld() {
        Function<String, Optional<String>> stored = stored(Map.of("arena", "spawn arena"));

        assertEquals("vanilla lobby", SpawnChoice.forWorld("lobby", "lobby", NO_LOBBY, stored, VANILLA));
        assertEquals("spawn arena", SpawnChoice.forWorld("arena", "lobby", NO_LOBBY, stored, VANILLA));
    }

    @Test
    void onArrivalTheMainWorldCountsUnlessTheLobbyHoldsThePlayer() {
        Function<String, Optional<String>> stored = stored(Map.of("world", "spawn world",
                "world_nether", "spawn nether"));
        Function<String, Optional<String>> lobby = world -> world.startsWith("lobby")
                ? Optional.of("lobby spawn of " + world) : Optional.empty();

        assertEquals("spawn world", SpawnChoice.onArrival("world_nether", "world", NO_LOBBY, stored, VANILLA));
        assertEquals("vanilla world", SpawnChoice.onArrival("world_nether", "world", NO_LOBBY, stored(Map.of()),
                VANILLA));
        assertEquals("lobby spawn of lobby-2", SpawnChoice.onArrival("lobby-2", "lobby", lobby, stored, VANILLA));
        assertEquals("lobby spawn of lobby", SpawnChoice.onArrival("world_nether", "lobby", lobby, stored,
                VANILLA));
    }

    @Test
    void aTargetOnThisServerOrItsGroupStaysHere() {
        assertFalse(SpawnChoice.remote(Optional.empty(), "survival-1", "survival"));
        assertFalse(SpawnChoice.remote(Optional.of(QueueTarget.server("Survival-1")), "survival-1", "survival"));
        assertFalse(SpawnChoice.remote(Optional.of(QueueTarget.group("survival")), "survival-2", "Survival"));
        assertTrue(SpawnChoice.remote(Optional.of(QueueTarget.group("lobby")), "survival-1", "survival"));
        assertTrue(SpawnChoice.remote(Optional.of(QueueTarget.server("lobby-1")), "survival-1", "survival"));
        assertTrue(SpawnChoice.remote(Optional.of(QueueTarget.server("survival")), "survival-1", "survival"));
        assertTrue(SpawnChoice.remote(Optional.of(QueueTarget.group("survival")), "survival-1", null));
    }
}

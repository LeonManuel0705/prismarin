package net.prismarin.lobby.world;

import java.util.Optional;
import java.util.function.Supplier;

public final class SpawnFallback {

    private SpawnFallback() {
        throw new AssertionError();
    }

    public static <L> Optional<L> choose(Optional<L> own, Supplier<Optional<L>> fallback) {
        return own.isPresent() ? own : fallback.get();
    }
}

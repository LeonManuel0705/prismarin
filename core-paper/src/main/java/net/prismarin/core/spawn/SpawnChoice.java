package net.prismarin.core.spawn;

import java.util.Optional;
import java.util.function.Function;
import net.prismarin.api.queue.QueueTarget;

public final class SpawnChoice {

    private SpawnChoice() {
        throw new AssertionError();
    }

    public static <L> L forWorld(String current, String main, Function<String, Optional<L>> lobby,
                                 Function<String, Optional<L>> stored, Function<String, L> vanilla) {
        return lobby.apply(current)
                .or(() -> stored.apply(current))
                .or(() -> lobby.apply(main))
                .or(() -> stored.apply(main))
                .orElseGet(() -> vanilla.apply(main));
    }

    public static <L> L onArrival(String current, String main, Function<String, Optional<L>> lobby,
                                  Function<String, Optional<L>> stored, Function<String, L> vanilla) {
        return lobby.apply(current).orElseGet(() -> forWorld(main, main, lobby, stored, vanilla));
    }

    public static boolean remote(Optional<QueueTarget> target, String server, String group) {
        return target.filter(destination -> {
            String own = destination.isServer() ? server : group;
            return own == null || !destination.name().equalsIgnoreCase(own.strip());
        }).isPresent();
    }
}

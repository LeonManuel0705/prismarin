// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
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
        return set(current, main, lobby, stored).orElseGet(() -> vanilla.apply(main));
    }

    public static <L> Optional<L> set(String current, String main, Function<String, Optional<L>> lobby,
                                      Function<String, Optional<L>> stored) {
        return lobby.apply(current)
                .or(() -> stored.apply(current))
                .or(() -> lobby.apply(main))
                .or(() -> stored.apply(main));
    }

    public static boolean lobbyWorld(boolean provider, boolean handled, boolean listed) {
        return provider && (handled || listed);
    }

    public static boolean leftToLobby(boolean provider, boolean handled) {
        return provider && handled;
    }

    public static boolean takesJoin(boolean everyJoin, boolean firstJoinOption, boolean first, boolean lobbyWorld) {
        return (everyJoin || first && firstJoinOption) && !lobbyWorld;
    }

    public static boolean takesRespawn(boolean respawnAtSpawn, boolean bedOrAnchor, boolean respawnPoint,
                                       boolean lobbyWorld) {
        return respawnAtSpawn && !bedOrAnchor && !respawnPoint && !lobbyWorld;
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

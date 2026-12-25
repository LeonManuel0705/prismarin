// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.npc;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;
import net.prismarin.api.server.GameState;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerStatus;
import net.prismarin.shared.status.ServerSelector;

public record NpcGroupStats(int online, int joinable, int servers, String stateKey) {

    public static final String OPEN = "lobby.npc.state.open";
    public static final String OFFLINE = "lobby.npc.state.offline";
    public static final String FULL = "game-state.full";
    public static final NpcGroupStats NONE = new NpcGroupStats(0, 0, 0, OFFLINE);

    public static NpcGroupStats of(List<NetworkServer> members, Function<String, Optional<ServerStatus>> statuses) {
        int online = 0;
        int joinable = 0;
        int up = 0;
        ServerStatus first = null;
        for (NetworkServer server : members) {
            Optional<ServerStatus> status = statuses.apply(server.name()).filter(ServerStatus::online);
            if (status.isEmpty()) {
                continue;
            }
            up++;
            online += Math.max(0, status.get().players());
            joinable += status.get().joinable() ? 1 : 0;
            if (first == null) {
                first = status.get();
            }
        }
        if (first == null) {
            return NONE;
        }
        ServerStatus shown = ServerSelector.pick(members, statuses)
                .flatMap(server -> statuses.apply(server.name()))
                .orElse(first);
        return new NpcGroupStats(online, joinable, up, stateKey(shown));
    }

    static String stateKey(ServerStatus status) {
        if (!status.online()) {
            return OFFLINE;
        }
        if (status.joinable() && status.state() == GameState.UNKNOWN) {
            return OPEN;
        }
        if (status.full() && status.state().joinable()) {
            return FULL;
        }
        return "game-state." + status.state().name().toLowerCase(Locale.ROOT);
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import java.time.Clock;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class MaintenanceArrivals {

    // A line sent while the client still loads the world is easy to miss.
    static final long LOADING_MILLIS = 2_000L;

    enum Stage { NONE, LOADING, SWITCHED, LOGGED_IN }

    private record Arrival(long at, boolean login) {
    }

    private final Map<UUID, Arrival> arrivals = new ConcurrentHashMap<>();
    private final Clock clock;

    MaintenanceArrivals(Clock clock) {
        this.clock = clock;
    }

    @Subscribe
    public void onServerPostConnect(ServerPostConnectEvent event) {
        boolean login = event.getPreviousServer() == null;
        arrivals.merge(event.getPlayer().getUniqueId(), new Arrival(clock.millis(), login),
                (before, now) -> new Arrival(now.at(), before.login() || now.login()));
    }

    Stage stage(UUID player) {
        Arrival arrival = arrivals.get(player);
        if (arrival == null) {
            return Stage.NONE;
        }
        if (Math.abs(clock.millis() - arrival.at()) < LOADING_MILLIS) {
            return Stage.LOADING;
        }
        arrivals.remove(player, arrival);
        return arrival.login() ? Stage.LOGGED_IN : Stage.SWITCHED;
    }

    void keep(Set<UUID> online) {
        arrivals.keySet().retainAll(online);
    }

    void clear() {
        arrivals.clear();
    }
}

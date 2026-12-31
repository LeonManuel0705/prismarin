// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class RecentActions {

    private final Map<UUID, Long> last = new ConcurrentHashMap<>();

    public long left(UUID player, long now, long millis) {
        Long at = last.get(player);
        return at == null ? 0L : Math.max(0L, millis - (now - at));
    }

    public void add(UUID player, long now, long millis) {
        last.values().removeIf(at -> now - at >= millis);
        last.put(player, now);
    }

    public void remove(UUID player) {
        last.remove(player);
    }

    int size() {
        return last.size();
    }
}

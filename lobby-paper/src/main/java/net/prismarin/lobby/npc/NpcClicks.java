// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.npc;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Singleton
public final class NpcClicks {

    public static final long MIN_COOLDOWN_MILLIS = 200L;
    public static final long MAX_COOLDOWN_MILLIS = 10_000L;
    static final long GUARD_MILLIS = 200L;

    private final Map<UUID, Long> lastRun = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastClick = new ConcurrentHashMap<>();
    private volatile long cooldownMillis = NpcsFile.DEFAULT_CLICK_COOLDOWN_MILLIS;

    @Inject
    public NpcClicks() {
    }

    public void cooldown(long millis) {
        cooldownMillis = Math.clamp(millis, MIN_COOLDOWN_MILLIS, MAX_COOLDOWN_MILLIS);
    }

    public long cooldownMillis() {
        return cooldownMillis;
    }

    public boolean tryClick(UUID player, long nowMillis) {
        lastClick.put(player, nowMillis);
        Long last = lastRun.get(player);
        if (last != null && nowMillis - last >= 0L && nowMillis - last < cooldownMillis) {
            return false;
        }
        lastRun.put(player, nowMillis);
        return true;
    }

    public boolean justClicked(UUID player, long nowMillis) {
        Long last = lastClick.get(player);
        return last != null && nowMillis - last >= 0L && nowMillis - last < GUARD_MILLIS;
    }

    public void forget(UUID player) {
        lastRun.remove(player);
        lastClick.remove(player);
    }

    public void clear() {
        lastRun.clear();
        lastClick.clear();
    }
}

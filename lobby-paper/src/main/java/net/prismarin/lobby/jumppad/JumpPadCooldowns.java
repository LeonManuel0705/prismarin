// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.jumppad;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.prismarin.lobby.util.CooldownTracker;

public final class JumpPadCooldowns {

    private final CooldownTracker cooldown;
    private final long protectionMillis;
    private final Map<UUID, Long> launched = new ConcurrentHashMap<>();

    public JumpPadCooldowns(Duration cooldown, Duration protection) {
        this.cooldown = new CooldownTracker(cooldown);
        this.protectionMillis = protection.toMillis();
    }

    public boolean ready(UUID player, long now) {
        return cooldown.remainingMillis(player, now) == 0L;
    }

    public void hold(UUID player, long now) {
        cooldown.tryUse(player, now);
    }

    public void launched(UUID player, long now) {
        cooldown.tryUse(player, now);
        launched.put(player, now);
    }

    public boolean absorbFall(UUID player, long now) {
        Long at = launched.remove(player);
        return at != null && now - at <= protectionMillis;
    }

    public void forget(UUID player) {
        cooldown.clear(player);
        launched.remove(player);
    }
}

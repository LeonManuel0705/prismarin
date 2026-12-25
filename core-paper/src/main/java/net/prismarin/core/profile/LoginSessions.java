// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.profile;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

// Two connections of one account can overlap: a second login starts while the first player is still online, and is
// either refused or replaces them. The profile may only go once neither of them needs it. It is unloaded under the
// lock, so a login that starts at that moment loads it again afterwards.
final class LoginSessions {

    private final Map<UUID, Integer> arriving = new HashMap<>();
    private final Map<UUID, Integer> closing = new HashMap<>();
    private final Set<UUID> online = new HashSet<>();
    private final Consumer<UUID> unload;

    LoginSessions(Consumer<UUID> unload) {
        this.unload = unload;
    }

    synchronized void started(UUID player) {
        arriving.merge(player, 1, Integer::sum);
    }

    synchronized void refused(UUID player) {
        countDown(arriving, player);
        release(player);
    }

    synchronized void joined(UUID player) {
        countDown(arriving, player);
        online.add(player);
    }

    synchronized boolean quit(UUID player) {
        online.remove(player);
        closing.merge(player, 1, Integer::sum);
        return release(player);
    }

    synchronized void closed(UUID player) {
        if (!countDown(closing, player)) {
            refused(player);
        }
    }

    private boolean release(UUID player) {
        if (arriving.containsKey(player) || online.contains(player)) {
            return false;
        }
        unload.accept(player);
        return true;
    }

    private static boolean countDown(Map<UUID, Integer> counts, UUID player) {
        if (!counts.containsKey(player)) {
            return false;
        }
        counts.computeIfPresent(player, (key, count) -> count > 1 ? count - 1 : null);
        return true;
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.listener;

import com.google.inject.Singleton;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Singleton
public final class JumpFlight {

    private final Set<UUID> granted = ConcurrentHashMap.newKeySet();

    public static boolean free(boolean flyGranted, boolean vanished, boolean hidden, boolean vanishFlight) {
        return flyGranted || hidden && (!vanished || vanishFlight);
    }

    public static boolean prismarinFlight(boolean flyGranted, boolean vanished, boolean vanishFlight) {
        return flyGranted || vanished && vanishFlight;
    }

    public static boolean otherVanish(boolean flyGranted, boolean vanished, boolean hidden, boolean vanishFlight) {
        return free(flyGranted, vanished, hidden, vanishFlight) && !prismarinFlight(flyGranted, vanished, vanishFlight);
    }

    public boolean grant(UUID player, boolean allowFlight) {
        if (allowFlight) {
            return false;
        }
        granted.add(player);
        return true;
    }

    public boolean owns(UUID player, boolean allowFlight) {
        return allowFlight && granted.contains(player);
    }

    public boolean jump(UUID player, boolean allowFlight, boolean prismarinFlight) {
        if (!owns(player, allowFlight) || prismarinFlight) {
            return false;
        }
        granted.remove(player);
        return true;
    }

    public void lost(UUID player, boolean allowFlight) {
        if (!allowFlight) {
            granted.remove(player);
        }
    }

    public boolean release(UUID player, boolean allowFlight, boolean prismarinFlight) {
        return granted.remove(player) && allowFlight && !prismarinFlight;
    }

    public void forget(UUID player) {
        granted.remove(player);
    }
}

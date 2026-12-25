// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.cosmetics;

public final class ViewRules {

    private ViewRules() {
        throw new AssertionError();
    }

    public static boolean wearerShows(boolean vanished, boolean spectator, boolean invisible, boolean dead) {
        return !vanished && !spectator && !invisible && !dead;
    }

    public static boolean viewerSees(boolean self, boolean canSeeWearer, boolean viewerHidesOthers,
                                     double distanceSquared, double range, boolean filtersAllow) {
        if (self) {
            return true;
        }
        if (!canSeeWearer || viewerHidesOthers || !filtersAllow) {
            return false;
        }
        return distanceSquared <= range * range;
    }
}

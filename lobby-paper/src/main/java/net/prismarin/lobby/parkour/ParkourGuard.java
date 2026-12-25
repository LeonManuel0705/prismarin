// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.parkour;

import java.util.Set;

public final class ParkourGuard {

    public enum Verdict {
        ALLOW,
        BLOCK,
        CANCEL
    }

    public static final double CORRECTION_RANGE = 8.0;

    private static final Set<String> BLOCKED = Set.of("ENDER_PEARL", "CONSUMABLE_EFFECT", "CHORUS_FRUIT");
    private static final String CORRECTION = "UNKNOWN";

    private ParkourGuard() {
        throw new AssertionError();
    }

    public static Verdict teleport(String cause, boolean sameWorld, double distance) {
        if (cause != null && BLOCKED.contains(cause)) {
            return Verdict.BLOCK;
        }
        if (CORRECTION.equals(cause) && sameWorld && distance <= CORRECTION_RANGE) {
            return Verdict.ALLOW;
        }
        return Verdict.CANCEL;
    }

    public static double fallLimit(double worldBottom, double voidHeight, double fallY, double lowestPlate) {
        double limit = Math.max(worldBottom, Math.max(voidHeight, fallY));
        return Math.min(limit, lowestPlate);
    }
}

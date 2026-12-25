// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.player;

public final class VisibilityRule {

    private VisibilityRule() {
        throw new AssertionError();
    }

    public static boolean visible(boolean viewerHidesOthers, boolean viewerSilent, boolean targetSilent) {
        return !viewerHidesOthers && !viewerSilent && !targetSilent;
    }
}

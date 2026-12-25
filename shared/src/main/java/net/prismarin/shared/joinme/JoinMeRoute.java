// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.joinme;

public enum JoinMeRoute {
    CONNECT,
    ARRIVE,
    ALREADY_THERE,
    OTHER_SERVER;

    public static JoinMeRoute plan(boolean handled, boolean sameServer, boolean worldFallback, boolean onServer,
                                   boolean inWorld) {
        if (!onServer) {
            return handled || sameServer ? CONNECT : OTHER_SERVER;
        }
        if (handled) {
            return ARRIVE;
        }
        if (worldFallback && !inWorld) {
            return ARRIVE;
        }
        return ALREADY_THERE;
    }

    public static boolean joinable(boolean handled, boolean sameServer, boolean worldFallback) {
        return handled || sameServer || worldFallback;
    }

    public boolean moves() {
        return this == CONNECT || this == ARRIVE;
    }
}

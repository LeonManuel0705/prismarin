// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.network;

public final class NoRouteException extends RuntimeException {

    public NoRouteException() {
        super("no player online on this server to carry the request and no Redis message bus");
    }
}

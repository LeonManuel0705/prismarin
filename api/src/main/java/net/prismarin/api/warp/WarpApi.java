// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.warp;

import java.util.Optional;

public final class WarpApi {

    private static volatile WarpService service;

    private WarpApi() {
        throw new AssertionError();
    }

    public static Optional<WarpService> service() {
        return Optional.ofNullable(service);
    }

    public static void register(WarpService warps) {
        service = warps;
    }

    public static void unregister() {
        service = null;
    }
}

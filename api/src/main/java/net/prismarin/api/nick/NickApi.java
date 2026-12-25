// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.nick;

import java.util.Optional;

public final class NickApi {

    private static volatile NickService service;

    private NickApi() {
        throw new AssertionError();
    }

    public static Optional<NickService> service() {
        return Optional.ofNullable(service);
    }

    public static void register(NickService nicks) {
        service = nicks;
    }

    public static void unregister() {
        service = null;
    }
}

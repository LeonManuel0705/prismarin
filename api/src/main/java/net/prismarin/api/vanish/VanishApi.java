// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.vanish;

import java.util.Optional;

public final class VanishApi {

    private static volatile VanishService service;

    private VanishApi() {
        throw new AssertionError();
    }

    public static Optional<VanishService> service() {
        return Optional.ofNullable(service);
    }

    public static void register(VanishService vanish) {
        service = vanish;
    }

    public static void unregister() {
        service = null;
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.spawn;

import java.util.Optional;

public final class SpawnApi {

    private static volatile SpawnService service;

    private SpawnApi() {
        throw new AssertionError();
    }

    public static Optional<SpawnService> service() {
        return Optional.ofNullable(service);
    }

    public static void register(SpawnService spawns) {
        service = spawns;
    }

    public static void unregister() {
        service = null;
    }
}

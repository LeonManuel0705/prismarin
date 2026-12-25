// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.home;

import java.util.Optional;

public final class HomeApi {

    private static volatile HomeService service;

    private HomeApi() {
        throw new AssertionError();
    }

    public static Optional<HomeService> service() {
        return Optional.ofNullable(service);
    }

    public static void register(HomeService homes) {
        service = homes;
    }

    public static void unregister() {
        service = null;
    }
}

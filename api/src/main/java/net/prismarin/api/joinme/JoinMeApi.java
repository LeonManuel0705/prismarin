// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.joinme;

import java.util.Optional;

public final class JoinMeApi {

    private static volatile JoinMeService service;

    private JoinMeApi() {
        throw new AssertionError();
    }

    public static Optional<JoinMeService> service() {
        return Optional.ofNullable(service);
    }

    public static void register(JoinMeService joinMe) {
        service = joinMe;
    }

    public static void unregister() {
        service = null;
    }
}

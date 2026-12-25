// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.playtime;

import java.util.Optional;

public final class PlaytimeApi {

    private static volatile PlaytimeService service;

    private PlaytimeApi() {
        throw new AssertionError();
    }

    public static Optional<PlaytimeService> service() {
        return Optional.ofNullable(service);
    }

    public static void register(PlaytimeService playtime) {
        service = playtime;
    }

    public static void unregister() {
        service = null;
    }
}

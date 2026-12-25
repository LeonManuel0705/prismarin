// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.announcement;

import java.util.Optional;

public final class AnnouncementApi {

    private static volatile AnnouncementService service;

    private AnnouncementApi() {
        throw new AssertionError();
    }

    public static Optional<AnnouncementService> service() {
        return Optional.ofNullable(service);
    }

    public static void register(AnnouncementService announcements) {
        service = announcements;
    }

    public static void unregister() {
        service = null;
    }
}

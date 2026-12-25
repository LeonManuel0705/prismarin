// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.mention;

import java.util.Optional;

public final class MentionApi {

    private static volatile MentionService service;

    private MentionApi() {
        throw new AssertionError();
    }

    public static Optional<MentionService> service() {
        return Optional.ofNullable(service);
    }

    public static void register(MentionService mentions) {
        service = mentions;
    }

    public static void unregister() {
        service = null;
    }
}

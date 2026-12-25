// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.announcement;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface AnnouncementEndpoint {

    record Choice(boolean allowed, boolean hidden) {

        public static final Choice UNAVAILABLE = new Choice(false, false);
    }

    CompletableFuture<Choice> choice(UUID player);

    CompletableFuture<Choice> choose(UUID player, boolean hidden);
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.announcement;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.prismarin.api.event.Subscription;

public interface AnnouncementService {

    String SETTING_HIDDEN = "announcements.hidden";

    List<Announcement> announcements();

    Optional<Announcement> announcement(String id);

    Subscription register(Announcement announcement);

    CompletableFuture<AnnouncementResult> send(String id);

    CompletableFuture<AnnouncementResult> send(Announcement announcement);

    CompletableFuture<Boolean> hidden(UUID player);

    CompletableFuture<Boolean> setHidden(UUID player, boolean hidden);

    default CompletableFuture<Boolean> toggle(UUID player) {
        return hidden(player).thenCompose(hidden -> setHidden(player, !hidden).thenApply(changed -> !hidden));
    }
}

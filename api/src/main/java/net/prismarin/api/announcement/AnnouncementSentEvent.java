// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.announcement;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.prismarin.api.event.PrismarinEvent;

public record AnnouncementSentEvent(Announcement announcement, AnnouncementTrigger trigger, List<UUID> recipients)
        implements PrismarinEvent {

    public AnnouncementSentEvent {
        Objects.requireNonNull(announcement, "announcement");
        Objects.requireNonNull(trigger, "trigger");
        recipients = List.copyOf(recipients);
    }
}

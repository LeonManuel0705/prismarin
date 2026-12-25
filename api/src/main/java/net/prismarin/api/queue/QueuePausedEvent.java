// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.queue;

import java.util.Objects;
import net.prismarin.api.event.PrismarinEvent;

public record QueuePausedEvent(QueueTarget target, boolean paused, String actor) implements PrismarinEvent {

    public QueuePausedEvent {
        Objects.requireNonNull(target, "target");
        actor = actor == null ? "" : actor;
    }
}

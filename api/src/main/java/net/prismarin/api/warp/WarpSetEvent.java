// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.warp;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.prismarin.api.event.Cancellable;
import net.prismarin.api.event.PrismarinEvent;

public final class WarpSetEvent implements PrismarinEvent, Cancellable {

    private final Warp warp;
    private final Warp previous;
    private final UUID actor;
    private volatile boolean cancelled;

    public WarpSetEvent(Warp warp, Warp previous, UUID actor) {
        this.warp = Objects.requireNonNull(warp, "warp");
        this.previous = previous;
        this.actor = actor;
    }

    public Warp warp() {
        return warp;
    }

    public Optional<Warp> previous() {
        return Optional.ofNullable(previous);
    }

    public Optional<UUID> actor() {
        return Optional.ofNullable(actor);
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancelled) {
        this.cancelled = cancelled;
    }
}

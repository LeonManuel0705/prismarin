// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.home;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.prismarin.api.event.Cancellable;
import net.prismarin.api.event.PrismarinEvent;

public final class HomeSetEvent implements PrismarinEvent, Cancellable {

    private final UUID player;
    private final Home home;
    private final Home previous;
    private volatile boolean cancelled;

    public HomeSetEvent(UUID player, Home home, Home previous) {
        this.player = Objects.requireNonNull(player, "player");
        this.home = Objects.requireNonNull(home, "home");
        this.previous = previous;
    }

    public UUID player() {
        return player;
    }

    public Home home() {
        return home;
    }

    public Optional<Home> previous() {
        return Optional.ofNullable(previous);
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

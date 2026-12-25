// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.teleport;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.prismarin.api.event.Cancellable;
import net.prismarin.api.event.PrismarinEvent;

public final class TeleportStartEvent implements PrismarinEvent, Cancellable {

    private final UUID player;
    private final TeleportKind kind;
    private final String name;
    private final NetworkLocation destination;
    private volatile boolean cancelled;

    public TeleportStartEvent(UUID player, TeleportKind kind, String name, NetworkLocation destination) {
        this.player = Objects.requireNonNull(player, "player");
        this.kind = Objects.requireNonNull(kind, "kind");
        this.name = Objects.requireNonNull(name, "name");
        this.destination = destination;
    }

    public UUID player() {
        return player;
    }

    public TeleportKind kind() {
        return kind;
    }

    public String name() {
        return name;
    }

    public Optional<NetworkLocation> destination() {
        return Optional.ofNullable(destination);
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

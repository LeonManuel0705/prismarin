// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.api;

import java.util.Objects;
import java.util.UUID;
import net.prismarin.api.event.Cancellable;
import net.prismarin.api.event.PrismarinEvent;
import org.bukkit.util.Vector;

public final class JumpPadLaunchEvent implements PrismarinEvent, Cancellable {

    public enum Kind {
        PLACED,
        BLOCKS
    }

    private final UUID player;
    private final String pad;
    private final Kind kind;
    private volatile Vector velocity;
    private volatile boolean cancelled;

    public JumpPadLaunchEvent(UUID player, String pad, Kind kind, Vector velocity) {
        this.player = Objects.requireNonNull(player, "player");
        this.pad = Objects.requireNonNull(pad, "pad");
        this.kind = Objects.requireNonNull(kind, "kind");
        this.velocity = Objects.requireNonNull(velocity, "velocity").clone();
    }

    public UUID player() {
        return player;
    }

    public String pad() {
        return pad;
    }

    public Kind kind() {
        return kind;
    }

    public Vector velocity() {
        return velocity.clone();
    }

    public void velocity(Vector value) {
        velocity = Objects.requireNonNull(value, "velocity").clone();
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

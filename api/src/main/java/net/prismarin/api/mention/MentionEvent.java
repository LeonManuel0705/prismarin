// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.mention;

import java.util.Objects;
import java.util.UUID;
import net.prismarin.api.event.Cancellable;
import net.prismarin.api.event.PrismarinEvent;

public final class MentionEvent implements PrismarinEvent, Cancellable {

    private final UUID sender;
    private final UUID target;
    private final String message;
    private final boolean everyone;
    private final boolean hidden;
    private volatile boolean ping;
    private volatile boolean cancelled;

    public MentionEvent(UUID sender, UUID target, String message, boolean everyone, boolean hidden, boolean ping) {
        this.sender = Objects.requireNonNull(sender, "sender");
        this.target = Objects.requireNonNull(target, "target");
        this.message = Objects.requireNonNull(message, "message");
        this.everyone = everyone;
        this.hidden = hidden;
        this.ping = ping;
    }

    public UUID sender() {
        return sender;
    }

    public UUID target() {
        return target;
    }

    public String message() {
        return message;
    }

    public boolean everyone() {
        return everyone;
    }

    public boolean hidden() {
        return hidden;
    }

    public boolean ping() {
        return ping;
    }

    public void ping(boolean value) {
        ping = value;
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

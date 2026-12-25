// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.api;

import java.util.Objects;
import java.util.UUID;
import net.prismarin.api.event.Cancellable;
import net.prismarin.api.event.PrismarinEvent;

public final class LobbyNpcClickEvent implements PrismarinEvent, Cancellable {

    private final UUID player;
    private final String npc;
    private final LobbyNpcClick click;
    private volatile boolean cancelled;

    public LobbyNpcClickEvent(UUID player, String npc, LobbyNpcClick click) {
        this.player = Objects.requireNonNull(player, "player");
        this.npc = Objects.requireNonNull(npc, "npc");
        this.click = Objects.requireNonNull(click, "click");
    }

    public UUID player() {
        return player;
    }

    public String npc() {
        return npc;
    }

    public LobbyNpcClick click() {
        return click;
    }

    public boolean left() {
        return click.left();
    }

    public boolean sneaking() {
        return click.sneaking();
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

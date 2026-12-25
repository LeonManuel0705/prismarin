// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.server;

import com.velocitypowered.api.proxy.Player;
import java.util.Optional;
import java.util.UUID;
import net.prismarin.api.queue.QueueResult;
import net.prismarin.api.queue.QueueTarget;

public interface TravelGate {

    TravelGate OPEN = new TravelGate() {
    };

    default boolean closed(String server) {
        return false;
    }

    default boolean closed(QueueTarget target) {
        return false;
    }

    default boolean maintained(String server) {
        return false;
    }

    default boolean maintained(QueueTarget target) {
        return false;
    }

    default boolean mayJoin(Player player, String server) {
        return true;
    }

    default boolean mayJoin(UUID player, String server) {
        return true;
    }

    default boolean lockedOut(Player player) {
        return false;
    }

    default boolean turnedAway(Player player, QueueTarget target) {
        return false;
    }

    default Optional<QueueResult> turnedAway(UUID player, QueueTarget target) {
        return Optional.empty();
    }

    default void leftQueue(Player player, QueueTarget target) {
    }
}

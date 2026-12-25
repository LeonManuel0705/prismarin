// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.travel;

import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.prismarin.api.queue.QueueTarget;

public final class PendingWrites {

    private record Written(QueueTarget target, long expiresAt, boolean queued, long writtenAt) {
    }

    private final Map<UUID, Written> written = new ConcurrentHashMap<>();

    public void remember(UUID player, QueueTarget target, long expiresAt, long now) {
        purge(now);
        written.put(player, new Written(target, expiresAt, false, now));
    }

    public void extend(UUID player, long expiresAt) {
        written.computeIfPresent(player, (uuid, entry) -> new Written(entry.target(), expiresAt, true,
                entry.writtenAt()));
    }

    public void forget(UUID player) {
        written.remove(player);
    }

    public OptionalLong through(UUID player, QueueTarget target, long now) {
        purge(now);
        Written entry = written.get(player);
        return entry != null && entry.target().id().equalsIgnoreCase(target.id())
                ? OptionalLong.of(entry.writtenAt()) : OptionalLong.empty();
    }

    public Optional<QueueTarget> queued(UUID player, long now) {
        purge(now);
        Written entry = written.get(player);
        return entry != null && entry.queued() ? Optional.of(entry.target()) : Optional.empty();
    }

    public void clear() {
        written.clear();
    }

    private void purge(long now) {
        written.values().removeIf(entry -> now >= entry.expiresAt());
    }
}

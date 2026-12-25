// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.queue;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.ToLongFunction;
import net.prismarin.api.event.EventBus;
import net.prismarin.api.event.Subscription;
import net.prismarin.api.queue.QueueLeftEvent;
import net.prismarin.api.queue.QueueResult;
import net.prismarin.api.queue.QueueTarget;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.queue.QueuedTeleports;
import net.prismarin.shared.storage.DocumentStore;
import org.slf4j.Logger;

public final class QueuedTeleportSync {

    private final DocumentStore documents;
    private final Executor executor;
    private final Logger logger;
    private final Clock clock;
    private volatile ToLongFunction<UUID> seen = player -> Long.MAX_VALUE;

    public QueuedTeleportSync(DocumentStore documents, Executor executor, Logger logger, Clock clock) {
        this.documents = documents;
        this.executor = executor;
        this.logger = logger;
        this.clock = clock;
    }

    public static boolean wanted(CoreConfig.StorageMode mode) {
        return mode == CoreConfig.StorageMode.MYSQL || mode == CoreConfig.StorageMode.MONGO;
    }

    public void attach(EventBus events, QueueManager queue) {
        seen = queue::seenUntil;
        subscribe(events);
        queue.onRequeue(this::requeued);
        queue.onJoinAnswer(this::answered);
    }

    public Subscription subscribe(EventBus events) {
        return events.subscribe(QueueLeftEvent.class, this::left);
    }

    void left(QueueLeftEvent event) {
        Map<UUID, Long> players = new LinkedHashMap<>();
        ToLongFunction<UUID> current = seen;
        for (UUID player : event.party()) {
            players.put(player, current.applyAsLong(player));
        }
        players.put(event.player(), current.applyAsLong(event.player()));
        executor.execute(() -> {
            for (Map.Entry<UUID, Long> entry : players.entrySet()) {
                UUID player = entry.getKey();
                try {
                    QueuedTeleports.cancel(documents, player, event.target(), entry.getValue());
                } catch (RuntimeException e) {
                    logger.warn("Could not remove the pending teleport of {} through {}", player,
                            event.target().id(), e);
                }
            }
        });
    }

    void answered(UUID player, QueueTarget target, QueueResult result) {
        if (result.sent()) {
            return;
        }
        boolean waiting = result.waiting();
        executor.execute(() -> {
            try {
                if (waiting) {
                    QueuedTeleports.extend(documents, player, target, clock.millis());
                } else {
                    QueuedTeleports.cancel(documents, player, target);
                }
            } catch (RuntimeException e) {
                logger.warn("Could not update the pending teleport of {} through {}", player, target.id(), e);
            }
        });
    }

    void requeued(QueueTarget target, List<UUID> players) {
        List<UUID> unit = List.copyOf(players);
        executor.execute(() -> {
            for (UUID player : unit) {
                try {
                    QueuedTeleports.extend(documents, player, target, clock.millis());
                } catch (RuntimeException e) {
                    logger.warn("Could not keep the pending teleport of {} through {}", player, target.id(), e);
                }
            }
        });
    }
}

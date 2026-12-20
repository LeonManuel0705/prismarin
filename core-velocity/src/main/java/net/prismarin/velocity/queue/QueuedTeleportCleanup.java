package net.prismarin.velocity.queue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;
import net.prismarin.api.event.EventBus;
import net.prismarin.api.event.Subscription;
import net.prismarin.api.queue.QueueLeftEvent;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.queue.QueuedTeleports;
import net.prismarin.shared.storage.DocumentStore;
import org.slf4j.Logger;

public final class QueuedTeleportCleanup {

    private final DocumentStore documents;
    private final Executor executor;
    private final Logger logger;

    public QueuedTeleportCleanup(DocumentStore documents, Executor executor, Logger logger) {
        this.documents = documents;
        this.executor = executor;
        this.logger = logger;
    }

    public static boolean wanted(CoreConfig.StorageMode mode) {
        return mode == CoreConfig.StorageMode.MYSQL || mode == CoreConfig.StorageMode.MONGO;
    }

    public Subscription subscribe(EventBus events) {
        return events.subscribe(QueueLeftEvent.class, this::left);
    }

    void left(QueueLeftEvent event) {
        List<UUID> players = new ArrayList<>(event.party());
        players.add(event.player());
        executor.execute(() -> {
            for (UUID player : players) {
                try {
                    QueuedTeleports.cancel(documents, player, event.target());
                } catch (RuntimeException e) {
                    logger.warn("Could not remove the pending teleport of {} through {}", player,
                            event.target().id(), e);
                }
            }
        });
    }
}

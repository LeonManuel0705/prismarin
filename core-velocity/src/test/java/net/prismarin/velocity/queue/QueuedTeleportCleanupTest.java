package net.prismarin.velocity.queue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import net.prismarin.api.event.Subscription;
import net.prismarin.api.queue.QueueLeftEvent;
import net.prismarin.api.queue.QueueTarget;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.event.SimpleEventBus;
import net.prismarin.shared.queue.QueuedTeleports;
import net.prismarin.shared.storage.DocumentStore;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.helpers.NOPLogger;

class QueuedTeleportCleanupTest {

    private static final QueueTarget SURVIVAL = QueueTarget.server("survival-2");

    @TempDir
    Path directory;

    private JsonFileDocumentStore documents;
    private SimpleEventBus events;
    private final UUID player = UUID.randomUUID();
    private final UUID member = UUID.randomUUID();
    private final UUID stranger = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        documents = new JsonFileDocumentStore(directory);
        events = new SimpleEventBus();
    }

    @Test
    void theProxyRemovesTheTeleportThroughTheQueueThatWasLeft() {
        pending(player, "server:survival-2");
        pending(member, "group:survival");
        pending(stranger, "server:survival-2");
        Subscription subscription = new QueuedTeleportCleanup(documents, Runnable::run, NOPLogger.NOP_LOGGER)
                .subscribe(events);

        events.publish(new QueueLeftEvent(SURVIVAL, player, List.of(member), QueueLeftEvent.Reason.DISCONNECTED,
                0));

        assertEquals(Optional.empty(), documents.find(QueuedTeleports.COLLECTION, player.toString()));
        assertTrue(documents.find(QueuedTeleports.COLLECTION, member.toString()).isPresent());
        assertTrue(documents.find(QueuedTeleports.COLLECTION, stranger.toString()).isPresent());

        events.publish(new QueueLeftEvent(QueueTarget.group("Survival"), stranger, List.of(member),
                QueueLeftEvent.Reason.LEFT, 0));

        assertEquals(Optional.empty(), documents.find(QueuedTeleports.COLLECTION, member.toString()));
        assertTrue(documents.find(QueuedTeleports.COLLECTION, stranger.toString()).isPresent());
        subscription.unsubscribe();
    }

    @Test
    void aStorageErrorDoesNotStopTheOthers() {
        pending(member, "server:survival-2");
        pending(player, "server:survival-2");
        new QueuedTeleportCleanup(new FailingFor(documents, member.toString()), Runnable::run, NOPLogger.NOP_LOGGER)
                .subscribe(events);

        events.publish(new QueueLeftEvent(SURVIVAL, player, List.of(member), QueueLeftEvent.Reason.FAILED, 0));

        assertTrue(documents.find(QueuedTeleports.COLLECTION, member.toString()).isPresent());
        assertEquals(Optional.empty(), documents.find(QueuedTeleports.COLLECTION, player.toString()));
    }

    @Test
    void onlySharedStorageReachesTheBackends() {
        assertTrue(QueuedTeleportCleanup.wanted(CoreConfig.StorageMode.MYSQL));
        assertTrue(QueuedTeleportCleanup.wanted(CoreConfig.StorageMode.MONGO));
        assertFalse(QueuedTeleportCleanup.wanted(CoreConfig.StorageMode.LOCAL));
        assertFalse(QueuedTeleportCleanup.wanted(CoreConfig.StorageMode.SQLITE));
    }

    private static final class FailingFor implements DocumentStore {

        private final DocumentStore delegate;
        private final String failing;

        private FailingFor(DocumentStore delegate, String failing) {
            this.delegate = delegate;
            this.failing = failing;
        }

        @Override
        public void save(String collection, String id, String json) {
            delegate.save(collection, id, json);
        }

        @Override
        public Optional<String> find(String collection, String id) {
            return delegate.find(collection, id);
        }

        @Override
        public List<String> findAll(String collection) {
            return delegate.findAll(collection);
        }

        @Override
        public Map<String, String> entries(String collection) {
            return delegate.entries(collection);
        }

        @Override
        public List<String> findBy(String collection, String field, String value) {
            return delegate.findBy(collection, field, value);
        }

        @Override
        public boolean delete(String collection, String id) {
            return delegate.delete(collection, id);
        }

        @Override
        public boolean deleteIf(String collection, String id, Predicate<String> condition) {
            if (id.equals(failing)) {
                throw new IllegalStateException("the database is gone");
            }
            return delegate.deleteIf(collection, id, condition);
        }

        @Override
        public Optional<String> update(String collection, String id, UnaryOperator<String> change) {
            return delegate.update(collection, id, change);
        }

        @Override
        public List<String> collections() {
            return delegate.collections();
        }

        @Override
        public void close() {
            delegate.close();
        }
    }

    private void pending(UUID uuid, String target) {
        documents.save(QueuedTeleports.COLLECTION, uuid.toString(), "{\"kind\":\"home\",\"name\":\"base\","
                + "\"target\":\"" + target + "\",\"expires\":1000}");
    }
}

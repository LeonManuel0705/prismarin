// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.queue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import net.prismarin.api.event.Subscription;
import net.prismarin.api.queue.QueueLeftEvent;
import net.prismarin.api.queue.QueuePosition;
import net.prismarin.api.queue.QueueResult;
import net.prismarin.api.queue.QueueStatus;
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

class QueuedTeleportSyncTest {

    private static final QueueTarget SURVIVAL = QueueTarget.server("survival-2");
    private static final long NOW = 5_000_000L;
    private static final long SENT_EXPIRY = NOW + 60_000L;
    private static final Clock CLOCK = Clock.fixed(Instant.ofEpochMilli(NOW), ZoneOffset.UTC);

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
        Subscription subscription = sync(documents).subscribe(events);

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
        sync(new FailingFor(documents, member.toString())).subscribe(events);

        events.publish(new QueueLeftEvent(SURVIVAL, player, List.of(member), QueueLeftEvent.Reason.FAILED, 0));

        assertTrue(documents.find(QueuedTeleports.COLLECTION, member.toString()).isPresent());
        assertEquals(Optional.empty(), documents.find(QueuedTeleports.COLLECTION, player.toString()));
    }

    @Test
    void aRetryOfTheSameQueueKeepsTheTeleportsOfTheUnitValid() {
        pending(player, "server:survival-2");
        pending(member, "server:survival-2");
        pending(stranger, "group:survival");

        sync(documents).requeued(SURVIVAL, List.of(player, member, stranger, UUID.randomUUID()));

        assertEquals(NOW + QueuedTeleports.QUEUED_MILLIS, expires(player));
        assertEquals(NOW + QueuedTeleports.QUEUED_MILLIS, expires(member));
        assertEquals(SENT_EXPIRY, expires(stranger));
    }

    @Test
    void aTeleportThatRanOutWhileTheUnitWaitedIsNotRevived() {
        pending(player, "server:survival-2");
        pending(member, "server:survival-2", NOW);
        pending(stranger, "server:survival-2", NOW - 30_000L);

        sync(documents).requeued(SURVIVAL, List.of(player, member, stranger));

        assertEquals(NOW + QueuedTeleports.QUEUED_MILLIS, expires(player));
        assertEquals(NOW, expires(member));
        assertEquals(NOW - 30_000L, expires(stranger));
    }

    @Test
    void aStorageErrorDoesNotStopTheRetryOfTheOthers() {
        pending(member, "server:survival-2");
        pending(player, "server:survival-2");

        sync(new FailingFor(documents, member.toString())).requeued(SURVIVAL, List.of(member, player));

        assertEquals(SENT_EXPIRY, expires(member));
        assertEquals(NOW + QueuedTeleports.QUEUED_MILLIS, expires(player));
    }

    @Test
    void aQueuedAnswerKeepsTheTeleportThroughThatQueueValid() {
        pending(player, "server:survival-2");
        pending(member, "server:survival-2", NOW - 1_000L);
        pending(stranger, "group:survival");
        QueuedTeleportSync sync = sync(documents);

        sync.answered(player, SURVIVAL, waiting(player, QueueStatus.QUEUED));
        sync.answered(member, SURVIVAL, waiting(member, QueueStatus.ALREADY_QUEUED));
        sync.answered(stranger, SURVIVAL, waiting(stranger, QueueStatus.QUEUED));

        assertEquals(NOW + QueuedTeleports.QUEUED_MILLIS, expires(player));
        assertEquals(NOW - 1_000L, expires(member));
        assertEquals(SENT_EXPIRY, expires(stranger));
    }

    @Test
    void aRefusedAnswerRemovesOnlyTheTeleportThroughThatTarget() {
        pending(player, "server:survival-2");
        pending(member, "group:survival");
        pending(stranger, "server:survival-2");
        QueuedTeleportSync sync = sync(documents);

        sync.answered(player, SURVIVAL, QueueResult.of(QueueStatus.NO_SERVER));
        sync.answered(member, SURVIVAL, QueueResult.of(QueueStatus.FAILED));
        sync.answered(stranger, SURVIVAL, QueueResult.sent("survival-2"));

        assertEquals(Optional.empty(), documents.find(QueuedTeleports.COLLECTION, player.toString()));
        assertEquals(SENT_EXPIRY, expires(member));
        assertEquals(SENT_EXPIRY, expires(stranger));
    }

    @Test
    void aStorageErrorOnAnAnswerIsOnlyLogged() {
        pending(member, "server:survival-2");

        sync(new FailingFor(documents, member.toString())).answered(member, SURVIVAL,
                QueueResult.of(QueueStatus.NO_SERVER));

        assertEquals(SENT_EXPIRY, expires(member));
    }

    @Test
    void onlySharedStorageReachesTheBackends() {
        assertTrue(QueuedTeleportSync.wanted(CoreConfig.StorageMode.MYSQL));
        assertTrue(QueuedTeleportSync.wanted(CoreConfig.StorageMode.MONGO));
        assertFalse(QueuedTeleportSync.wanted(CoreConfig.StorageMode.LOCAL));
        assertFalse(QueuedTeleportSync.wanted(CoreConfig.StorageMode.SQLITE));
    }

    private static QueueResult waiting(UUID player, QueueStatus status) {
        return QueueResult.waiting(status, new QueuePosition(SURVIVAL, player, List.of(), 1, 1, 1, 0, false, NOW,
                true));
    }

    private QueuedTeleportSync sync(DocumentStore store) {
        return new QueuedTeleportSync(store, Runnable::run, NOPLogger.NOP_LOGGER, CLOCK);
    }

    private long expires(UUID uuid) {
        String json = documents.find(QueuedTeleports.COLLECTION, uuid.toString()).orElseThrow();
        return JsonParser.parseString(json).getAsJsonObject().get(QueuedTeleports.EXPIRES).getAsLong();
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
            if (id.equals(failing)) {
                throw new IllegalStateException("the database is gone");
            }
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
        pending(uuid, target, SENT_EXPIRY);
    }

    private void pending(UUID uuid, String target, long expires) {
        documents.save(QueuedTeleports.COLLECTION, uuid.toString(), "{\"kind\":\"home\",\"name\":\"base\","
                + "\"target\":\"" + target + "\",\"expires\":" + expires + "}");
    }
}

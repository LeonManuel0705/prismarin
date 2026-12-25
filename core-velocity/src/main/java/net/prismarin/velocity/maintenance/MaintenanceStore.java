// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;
import net.prismarin.api.messaging.MessageBus;
import net.prismarin.api.messaging.NetworkMessage;
import net.prismarin.shared.maintenance.StopJobs;
import net.prismarin.shared.storage.DocumentStore;
import net.prismarin.velocity.maintenance.MaintenanceCodec.Document;
import net.prismarin.velocity.maintenance.MaintenancePlan.Result;
import org.slf4j.Logger;

public final class MaintenanceStore {

    static final String COLLECTION = StopJobs.STATE_COLLECTION;
    static final String DOCUMENT = StopJobs.STATE_DOCUMENT;
    static final String LEGACY_DOCUMENT = "targets";
    static final String CHANNEL = "prismarin:maintenance";

    interface Listener {

        void learned(MaintenanceBook book);

        void adopted(MaintenanceBook before, MaintenanceBook after, List<MaintenanceTransition> transitions);
    }

    private record Adoption(MaintenanceBook before, MaintenanceBook after, List<MaintenanceTransition> transitions) {
    }

    private record Attempt(Result result, String json, boolean restored) {

        private boolean landedIn(String stored) {
            return json != null && (json.equals(stored) || !result.transitions().isEmpty()
                    && MaintenanceCodec.read(stored).book().log().stream().map(MaintenanceBook.Change::transition)
                    .toList().containsAll(result.transitions()));
        }
    }

    private final DocumentStore documents;
    private final MessageBus bus;
    private final MaintenanceMigration migration;
    private final MaintenanceBackup backup;
    private final MaintenanceScope scope;
    private final Executor executor;
    private final Clock clock;
    private final Logger logger;
    private final String origin = UUID.randomUUID().toString();
    private final ReentrantLock io = new ReentrantLock();
    private final AtomicBoolean delivering = new AtomicBoolean();
    private final Queue<Adoption> adoptions = new ConcurrentLinkedQueue<>();
    private volatile Listener listener;
    private volatile boolean ready;
    private volatile Document known = Document.NONE;
    private volatile MaintenanceBook current = MaintenanceBook.EMPTY;
    private volatile boolean loaded;
    private volatile boolean failing;

    MaintenanceStore(DocumentStore documents, MessageBus bus, MaintenanceMigration migration, MaintenanceBackup backup,
                     MaintenanceScope scope, Executor executor, Clock clock, Logger logger) {
        this.documents = documents;
        this.bus = bus;
        this.migration = migration;
        this.backup = backup;
        this.scope = scope;
        this.executor = executor;
        this.clock = clock;
        this.logger = logger;
    }

    void start(Listener adopted) {
        io.lock();
        try {
            listener = adopted;
        } finally {
            io.unlock();
        }
        if (bus == null) {
            return;
        }
        try {
            bus.subscribe(CHANNEL, this::announced);
        } catch (RuntimeException e) {
            logger.warn("Maintenance changes of other proxies cannot be received, they are read every 30 s instead",
                    e);
        }
    }

    void ready() {
        ready = true;
        deliver();
    }

    public MaintenanceBook current() {
        return loaded ? current : current.withoutExpired(clock.millis());
    }

    MaintenanceBook forBackends() {
        return bus != null && loaded ? known.book() : current();
    }

    boolean loaded() {
        return loaded;
    }

    boolean writable() {
        return loaded && !known.newer();
    }

    boolean refresh() {
        boolean read;
        long announce = 0L;
        io.lock();
        try {
            if (!loaded) {
                adopt(MaintenanceCodec.read(migration.run()));
                announce = known.book().revision();
            } else {
                Document stored = MaintenanceCodec.read(documents.find(COLLECTION, DOCUMENT).orElse(null));
                if (behind(stored.book())) {
                    announce = update(MaintenancePlan::unchanged).json() == null ? 0L : known.book().revision();
                } else {
                    adopt(stored);
                }
            }
            read = true;
            if (failing) {
                failing = false;
                logger.info("The maintenance state can be read again");
            }
        } catch (RuntimeException e) {
            read = false;
            if (!failing) {
                failing = true;
                failed(e);
            }
        } finally {
            io.unlock();
        }
        publish(announce);
        deliver();
        return read;
    }

    Result change(Function<MaintenanceBook, Result> step) {
        Attempt attempt;
        io.lock();
        try {
            if (!loaded && !refresh()) {
                throw new IllegalStateException("the maintenance state is not loaded yet");
            }
            attempt = update(step);
        } finally {
            io.unlock();
        }
        publish(attempt.json() == null ? 0L : attempt.result().book().revision());
        deliver();
        return attempt.result();
    }

    private Attempt update(Function<MaintenanceBook, Result> step) {
        Attempt[] last = new Attempt[1];
        String stored;
        try {
            stored = documents.update(COLLECTION, DOCUMENT, json -> {
                last[0] = null;
                last[0] = attempt(json, step);
                return last[0].json() == null ? json : last[0].json();
            }).orElse(null);
        } catch (RuntimeException e) {
            stored = landed(last[0], e).orElseThrow(() -> e);
        }
        if (last[0].restored()) {
            logger.warn("The maintenance state in the storage was missing, older or another one than this proxy knew."
                    + " The last known state was written back, closed are: {}", closed(known.book()));
        }
        adopt(MaintenanceCodec.read(stored));
        return last[0];
    }

    private Attempt attempt(String json, Function<MaintenanceBook, Result> step) {
        Document stored = MaintenanceCodec.read(json);
        boolean restored = behind(stored.book());
        MaintenanceBook book = restored
                ? known.book().at(Math.max(stored.book().revision(), known.book().revision()) + 1L) : stored.book();
        Result result = step.apply(book);
        if (!restored && result.book() == book) {
            return new Attempt(result, null, false);
        }
        Document previous = restored && !stored.newer() ? known : stored;
        return new Attempt(result, MaintenanceCodec.encode(result.book(), previous), restored);
    }

    private Optional<String> landed(Attempt attempt, RuntimeException failure) {
        if (attempt == null) {
            return Optional.empty();
        }
        try {
            return documents.find(COLLECTION, DOCUMENT).filter(attempt::landedIn);
        } catch (RuntimeException e) {
            failure.addSuppressed(e);
            return Optional.empty();
        }
    }

    private boolean behind(MaintenanceBook stored) {
        long revision = known.book().revision();
        return loaded && (stored.revision() < revision
                || stored.revision() == revision && !stored.equals(known.book()));
    }

    private void adopt(Document document) {
        MaintenanceBook book = document.book();
        if (loaded && book.revision() == known.book().revision()) {
            return;
        }
        document.problems().forEach(problem -> logger.warn("Skipped a broken item in the maintenance state, {}",
                problem));
        if (document.newer() && !known.newer()) {
            logger.warn("The maintenance state was written by a newer PRISMARIN. This proxy follows it but cannot"
                    + " change it, update it as well");
        }
        MaintenanceBook before = current;
        MaintenanceBook after = book.within(scope);
        List<MaintenanceTransition> transitions = List.of();
        if (loaded) {
            transitions = after.since(known.book().revision());
            if (book.misses(known.book().revision())) {
                logger.info("More maintenance changes happened than the log of the state keeps, not all of them were"
                        + " announced on this proxy");
            }
        } else {
            backup.read().filter(last -> last.book().revision() > book.revision()).ifPresent(last ->
                    logger.warn("The maintenance state in the storage is older than the last one this proxy knew,"
                            + " using the one in the storage. Closed were: {}", closed(last.book())));
        }
        current = after;
        known = document;
        loaded = true;
        backup.write(document.json(), scope);
        Listener receiver = listener;
        if (receiver != null) {
            receiver.learned(after);
            adoptions.add(new Adoption(before, after, transitions));
        }
    }

    private void failed(RuntimeException error) {
        if (loaded) {
            logger.warn("The maintenance state could not be read, keeping the last known one", error);
            return;
        }
        Optional<Document> last = backup.read();
        MaintenanceBook saved = last.map(Document::book).orElse(MaintenanceBook.EMPTY);
        MaintenanceBook book = migration.provisional(saved);
        current = book.within(scope);
        MaintenanceBook running = current();
        if (!running.closing().isEmpty()) {
            logger.warn("The maintenance state could not be read, trying again every 5 s. Until then this proxy uses"
                    + " the last one it knew, closed are: {}. {}", closed(running),
                    MaintenanceBackup.wayOut(book != saved), error);
        } else if (last.isPresent()) {
            logger.warn("The maintenance state could not be read, trying again every 5 s. Until then this proxy uses"
                    + " the last one it knew, nothing was closed", error);
        } else {
            logger.warn("The maintenance state could not be read, trying again every 5 s. This proxy knows no earlier"
                    + " one, so it is unknown whether the network is closed and everybody can join", error);
        }
    }

    static String closed(MaintenanceBook book) {
        List<String> targets = book.closing().stream().map(entry -> entry.target().id()).distinct().toList();
        return targets.isEmpty() ? "nothing" : String.join(", ", targets);
    }

    private void deliver() {
        if (!ready || adoptions.isEmpty()) {
            return;
        }
        try {
            executor.execute(this::drain);
        } catch (RuntimeException e) {
            logger.debug("A maintenance change was not announced, the proxy is stopping", e);
        }
    }

    private void drain() {
        while (!adoptions.isEmpty() && delivering.compareAndSet(false, true)) {
            try {
                for (Adoption next = adoptions.poll(); next != null; next = adoptions.poll()) {
                    handle(next);
                }
            } finally {
                delivering.set(false);
            }
        }
    }

    private void handle(Adoption adoption) {
        try {
            listener.adopted(adoption.before(), adoption.after(), adoption.transitions());
        } catch (Throwable e) {
            logger.warn("A maintenance change could not be handled", e);
        }
    }

    private void publish(long revision) {
        if (bus == null || revision == 0L) {
            return;
        }
        JsonObject payload = new JsonObject();
        payload.addProperty("origin", origin);
        payload.addProperty("revision", revision);
        try {
            bus.publish(CHANNEL, payload.toString());
        } catch (RuntimeException e) {
            logger.warn("A maintenance change could not be announced, the other proxies read it within 30 s: {}",
                    e.getMessage());
        }
    }

    private void announced(NetworkMessage message) {
        try {
            JsonObject payload = JsonParser.parseString(message.payloadJson()).getAsJsonObject();
            if (origin.equals(payload.get("origin").getAsString())
                    || loaded && payload.get("revision").getAsLong() <= known.book().revision()) {
                return;
            }
            executor.execute(this::refresh);
        } catch (RuntimeException e) {
            logger.warn("Ignoring a malformed maintenance message from {}: {}", message.sourceServer(),
                    e.getMessage());
        }
    }
}

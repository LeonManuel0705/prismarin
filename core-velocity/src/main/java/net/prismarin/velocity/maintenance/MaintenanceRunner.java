// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import java.time.Clock;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import org.slf4j.Logger;

final class MaintenanceRunner {

    static final long READ_MILLIS = 30_000L;
    static final long RETRY_MILLIS = 5_000L;

    private final MaintenanceStore store;
    private final MaintenanceNotices notices;
    private final MaintenanceEvictor evictor;
    private final Consumer<MaintenanceTransition> committed;
    private final Executor executor;
    private final Clock clock;
    private final Logger logger;
    private final AtomicBoolean working = new AtomicBoolean();
    private volatile boolean stopped;
    private volatile long lastRead;
    private volatile long retryAt;

    MaintenanceRunner(MaintenanceStore store, MaintenanceNotices notices, MaintenanceEvictor evictor,
                      Consumer<MaintenanceTransition> committed, Executor executor, Clock clock, Logger logger) {
        this.store = store;
        this.notices = notices;
        this.evictor = evictor;
        this.committed = committed;
        this.executor = executor;
        this.clock = clock;
        this.logger = logger;
        this.lastRead = clock.millis();
    }

    void stop() {
        stopped = true;
    }

    void tick() {
        if (stopped) {
            return;
        }
        try {
            notices.tick();
        } catch (RuntimeException e) {
            logger.warn("The maintenance countdown could not be shown", e);
        }
        boolean read = Math.abs(clock.millis() - lastRead) >= (store.loaded() ? READ_MILLIS : RETRY_MILLIS);
        if (!read && due().isEmpty() && !evictor.pending() || !working.compareAndSet(false, true)) {
            return;
        }
        try {
            executor.execute(() -> work(read));
        } catch (RuntimeException e) {
            working.set(false);
            throw e;
        }
    }

    private void work(boolean read) {
        try {
            if (read) {
                lastRead = clock.millis();
                store.refresh();
            }
            advance();
            if (!stopped) {
                evictor.sweep();
            }
        } catch (RuntimeException e) {
            if (!stopped) {
                logger.warn("The maintenance check failed, trying again", e);
            }
        } finally {
            working.set(false);
        }
    }

    private List<MaintenanceEntry> due() {
        long now = clock.millis();
        return now < retryAt || stopped || !store.writable() ? List.of() : store.current().entries().values().stream()
                .filter(entry -> MaintenancePlan.due(entry, now)).toList();
    }

    private void advance() {
        for (MaintenanceEntry entry : due()) {
            try {
                store.change(book -> MaintenancePlan.advance(book, entry.id(), clock.millis())).transitions()
                        .forEach(committed);
            } catch (RuntimeException e) {
                retryAt = clock.millis() + RETRY_MILLIS;
                logger.warn("The maintenance of {} could not be started or ended, trying again in 5 s: {}",
                        entry.target().id(), e.getMessage());
                return;
            }
        }
    }
}

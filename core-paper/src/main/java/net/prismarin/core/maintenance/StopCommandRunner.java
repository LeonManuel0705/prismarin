// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.maintenance;

import java.time.Clock;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.prismarin.core.CoreModules;
import net.prismarin.shared.maintenance.StopJob;
import net.prismarin.shared.maintenance.StopJob.State;
import net.prismarin.shared.maintenance.StopJobs;

public final class StopCommandRunner {

    static final int POLL_TICKS = 10;
    private static final int REMEMBERED = 200;
    private static final String OFF = "the module " + CoreModules.NETEXEC + " is off there";
    private static final String LATE = "they came too late, or the clock there is wrong";

    public interface Console {

        CompletableFuture<List<String>> run(StopJob job);
    }

    private final String server;
    private final StopJobs jobs;
    private final boolean allowed;
    private final Console console;
    private final Executor executor;
    private final Clock clock;
    private final Logger logger;
    private final AtomicBoolean wanted = new AtomicBoolean();
    private final AtomicBoolean working = new AtomicBoolean();
    private final Set<String> seen = new LinkedHashSet<>();
    private int ticks;
    private volatile boolean failing;

    public StopCommandRunner(String server, StopJobs jobs, boolean allowed, Console console, Executor executor,
                             Clock clock, Logger logger) {
        this.server = StopJob.server(server);
        this.jobs = jobs;
        this.allowed = allowed;
        this.console = console;
        this.executor = executor;
        this.clock = clock;
        this.logger = logger;
    }

    public void look() {
        wanted.set(true);
    }

    public void tick() {
        ticks = (ticks + 1) % POLL_TICKS;
        boolean asked = wanted.getAndSet(false);
        if (!asked && ticks != 0) {
            return;
        }
        if (!working.compareAndSet(false, true)) {
            wanted.compareAndSet(false, asked);
            return;
        }
        try {
            jobs.take(server, clock.millis()).ifPresent(this::taken);
            failing = false;
        } catch (RuntimeException e) {
            if (!failing) {
                failing = true;
                logger.log(Level.WARNING, "The stop commands of a maintenance could not be read, trying again", e);
            }
        } finally {
            working.set(false);
        }
    }

    private void taken(StopJob job) {
        if (!allowed) {
            jobs.finish(job, State.REFUSED, OFF);
        } else if (!jobs.stands(job)) {
            jobs.finish(job, State.OVER, "");
        } else {
            run(job, note -> jobs.finish(job, State.DONE, note));
        }
    }

    public void received(StopJob job, Consumer<StopJob> answer) {
        if (!job.server().equals(server) || job.state() != State.PENDING || !unseen(job.maintenance())) {
            return;
        }
        if (!allowed) {
            answer.accept(job.with(State.REFUSED, OFF));
        } else if (job.expires() <= clock.millis()) {
            logger.warning("The stop commands of a maintenance were not run, they came too late or the clock of this"
                    + " server or of the proxy is wrong");
            answer.accept(job.with(State.REFUSED, LATE));
        } else {
            run(job, note -> answer.accept(job.with(State.DONE, note)));
        }
    }

    private void run(StopJob job, Consumer<String> done) {
        console.run(job).thenAcceptAsync(failed -> done.accept(failed.isEmpty() ? ""
                : "these are unknown there or failed: " + String.join(", ", failed)), executor).exceptionally(error -> {
                    logger.log(Level.WARNING, "The stop commands of a maintenance could not be confirmed", error);
                    return null;
                });
    }

    private synchronized boolean unseen(String maintenance) {
        if (!seen.add(maintenance)) {
            return false;
        }
        if (seen.size() > REMEMBERED) {
            seen.remove(seen.iterator().next());
        }
        return true;
    }
}

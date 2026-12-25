// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import net.prismarin.api.messaging.MessageBus;
import net.prismarin.api.messaging.NetworkMessage;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.shared.admin.AuditLog;
import net.prismarin.shared.maintenance.StopJob;
import net.prismarin.shared.maintenance.StopJob.State;
import net.prismarin.shared.maintenance.StopJobs;
import net.prismarin.shared.maintenance.StopWire;
import net.prismarin.velocity.maintenance.MaintenancePlan.Result;
import net.prismarin.velocity.maintenance.MaintenanceTransition.Type;
import org.slf4j.Logger;

final class StopCommands {

    static final long ANSWER_MILLIS = 30_000L;
    static final long EXPIRY_MILLIS = 120_000L;
    static final long WATCH_MILLIS = 600_000L;
    static final long WATCH_STEP_MILLIS = 10_000L;
    private static final String UNANSWERED =
            "were not acknowledged, it is offline, older than 1.2.0 or uses another Redis or storage";
    private static final String UNCONFIRMED = "were taken but not confirmed";

    private enum Step {
        OFFERED,
        TAKEN,
        REPORTED
    }

    private record Waiting(StopJob job, String target, long until, Step step) {

        private Waiting next(Step reached, long end) {
            return new Waiting(job, target, end, reached);
        }
    }

    private final ProxyServer proxy;
    private final MaintenanceStore store;
    private final MaintenanceAccess access;
    private final Supplier<MaintenanceSettings> settings;
    private final ServerDirectory directory;
    private final StopJobs jobs;
    private final MessageBus bus;
    private final Runnable look;
    private final AuditLog audit;
    private final Executor executor;
    private final Clock clock;
    private final Logger logger;
    private final Map<String, Waiting> waiting = new ConcurrentHashMap<>();
    private final AtomicBoolean checking = new AtomicBoolean();
    private long watchedAt;
    private boolean unread;

    StopCommands(MaintenanceModule.Setup setup, MaintenanceStore store, MaintenanceAccess access,
                 Supplier<MaintenanceSettings> settings, Runnable look) {
        this.proxy = setup.proxy();
        this.store = store;
        this.access = access;
        this.settings = settings;
        this.directory = setup.directory();
        this.jobs = setup.bus() == null ? null : new StopJobs(setup.documents());
        this.bus = setup.backends();
        this.look = look;
        this.audit = setup.audit();
        this.executor = setup.executor();
        this.clock = setup.clock();
        this.logger = setup.logger();
    }

    void start() {
        if (jobs != null || bus == null) {
            return;
        }
        try {
            bus.subscribe(StopWire.CHANNEL, this::answered);
        } catch (RuntimeException e) {
            logger.warn("The answers of the game servers to stop commands cannot be received, every one of them will"
                    + " be reported as not acknowledged", e);
        }
    }

    void started(List<MaintenanceTransition> transitions) {
        if (settings.get().stopCommands().isEmpty()) {
            return;
        }
        for (MaintenanceTransition transition : transitions) {
            if (transition.type() == Type.STARTED && !transition.blockOnly()) {
                store.current().entry(transition.target()).filter(MaintenanceEntry::removesPlayers)
                        .filter(entry -> !entry.remote()).ifPresent(this::started);
            }
        }
    }

    private void started(MaintenanceEntry entry) {
        Map<String, List<String>> commands = commands(entry);
        if (commands.isEmpty()) {
            return;
        }
        if (jobs == null && bus == null) {
            logger.warn("The stop commands for the maintenance of {} do not run, they need Redis or a storage shared"
                    + " with the game servers (MYSQL or MONGO)", entry.target().id());
            return;
        }
        List<String> won = claim(entry, List.copyOf(commands.keySet()));
        if (won.isEmpty() || !running(entry)) {
            return;
        }
        won.forEach(server -> offer(entry, server, commands.get(server)));
        if (jobs != null) {
            look.run();
        }
    }

    private boolean running(MaintenanceEntry entry) {
        return store.current().entry(entry.target())
                .filter(found -> found.id().equals(entry.id()) && found.active()).isPresent();
    }

    private Map<String, List<String>> commands(MaintenanceEntry entry) {
        Map<String, List<String>> commands = new LinkedHashMap<>();
        for (RegisteredServer registered : proxy.getAllServers()) {
            String server = registered.getServerInfo().getName();
            if (access.covers(entry.target(), server)) {
                List<String> lines = settings.get().stopCommands(server,
                        directory.byName(server).map(NetworkServer::group).orElse(null));
                if (!lines.isEmpty()) {
                    commands.put(server, lines);
                }
            }
        }
        return commands;
    }

    private List<String> claim(MaintenanceEntry entry, List<String> servers) {
        List<String> won = new ArrayList<>();
        try {
            store.change(book -> {
                won.clear();
                Result result = MaintenancePlan.unchanged(book);
                for (String server : servers) {
                    result = MaintenancePlan.claim(result.book(), entry.id(), StopJobs.claim(server));
                    if (result.changed()) {
                        won.add(server);
                    }
                }
                return result;
            });
        } catch (RuntimeException e) {
            logger.warn("The stop commands for the maintenance of {} do not run, they could not be claimed: {}",
                    entry.target().id(), e.getMessage());
            return List.of();
        }
        return won;
    }

    private void offer(MaintenanceEntry entry, String server, List<String> commands) {
        long now = clock.millis();
        StopJob job = StopJob.pending(entry.id(), server, commands, entry.actor(),
                now + (jobs == null ? ANSWER_MILLIS : EXPIRY_MILLIS));
        Waiting open = new Waiting(job, entry.target().id(), now + ANSWER_MILLIS, Step.OFFERED);
        waiting.put(key(job), open);
        try {
            if (jobs != null) {
                jobs.offer(job);
            } else {
                bus.publish(StopWire.CHANNEL, StopWire.encode(job));
            }
        } catch (RuntimeException e) {
            logger.warn("The stop commands of {} could not be sent", server, e);
            report(open, "could not be sent");
        }
    }

    void tick() {
        if (waiting.isEmpty() || !checking.compareAndSet(false, true)) {
            return;
        }
        try {
            executor.execute(this::check);
        } catch (RuntimeException e) {
            checking.set(false);
            throw e;
        }
    }

    private void check() {
        try {
            long now = clock.millis();
            boolean watch = Math.abs(now - watchedAt) >= WATCH_STEP_MILLIS;
            if (watch) {
                watchedAt = now;
            }
            check(List.copyOf(waiting.values()).stream()
                    .filter(open -> watch || open.step() != Step.REPORTED || open.until() <= now).toList());
        } finally {
            checking.set(false);
        }
    }

    private void check(List<Waiting> due) {
        RuntimeException problem = null;
        for (Waiting open : due) {
            try {
                check(open);
            } catch (RuntimeException e) {
                problem = e;
            }
        }
        if (problem != null && !unread) {
            logger.warn("The answers to the stop commands could not be read, trying again: {}", problem.getMessage());
        }
        unread = !waiting.isEmpty() && (problem != null || unread && due.isEmpty());
    }

    private void check(Waiting open) {
        StopJob job = open.job();
        long now = clock.millis();
        boolean late = open.until() <= now;
        if (late && open.step() == Step.REPORTED) {
            waiting.remove(key(job), open);
            stored(job).ifPresent(answered -> jobs.remove(answered));
            return;
        }
        Optional<StopJob> stored = stored(job);
        if (stored.filter(StopJob::answered).isPresent()) {
            settle(stored.get());
            jobs.remove(stored.get());
        } else if (open.step() == Step.REPORTED) {
            if (jobs != null && stored.isEmpty()) {
                waiting.remove(key(job), open);
            }
        } else if (open.step() == Step.OFFERED && stored.filter(found -> found.state() == State.TAKEN).isPresent()) {
            waiting.replace(key(job), open, open.next(Step.TAKEN, now + ANSWER_MILLIS));
        } else if (late && open.step() == Step.TAKEN) {
            report(open, UNCONFIRMED);
        } else if (late && (stored.isEmpty() || jobs.withdraw(job.maintenance(), job.server()))) {
            report(open, UNANSWERED);
        }
    }

    private Optional<StopJob> stored(StopJob job) {
        return jobs == null ? Optional.empty() : jobs.find(job.server())
                .filter(found -> found.maintenance().equals(job.maintenance()));
    }

    private void report(Waiting open, String outcome) {
        if (waiting.replace(key(open.job()), open, open.next(Step.REPORTED, clock.millis() + WATCH_MILLIS))) {
            tell(open, outcome, true);
        }
    }

    private void answered(NetworkMessage message) {
        StopJob answer = StopWire.decode(message.payloadJson());
        if (answer.answered()) {
            settle(answer);
        }
    }

    private void settle(StopJob answer) {
        Waiting open = waiting.remove(key(answer));
        if (open == null) {
            return;
        }
        boolean reported = open.step() == Step.REPORTED;
        if (answer.state() == State.DONE) {
            String ran = reported ? "ran after all" : "ran";
            tell(open, answer.note().isEmpty() ? ran : ran + ", but " + answer.note(), !answer.note().isEmpty());
        } else if (!reported) {
            boolean refused = answer.state() == State.REFUSED;
            tell(open, refused ? "were refused: " + answer.note() : "did not run, the maintenance was over", refused);
        }
    }

    private void tell(Waiting open, String outcome, boolean problem) {
        StopJob job = open.job();
        String commands = String.join(", ", job.commands());
        if (problem) {
            logger.warn("Maintenance of {}: the stop commands of {} {} ({})", open.target(), job.server(), outcome,
                    commands);
        } else {
            logger.info("Maintenance of {}: the stop commands of {} {} ({})", open.target(), job.server(), outcome,
                    commands);
        }
        audit.record(job.actor(), ProxyMaintenance.AUDIT, open.target(),
                "stop commands of " + job.server() + " " + outcome + ": " + commands);
    }

    private static String key(StopJob job) {
        return job.maintenance() + " " + job.server();
    }
}

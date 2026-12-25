// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.admin;

import com.google.gson.Gson;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;
import net.prismarin.shared.storage.DocumentStore;

public final class ReportService {

    static final String COLLECTION = "reports";
    static final String FEEDBACK = "report-feedback";

    public enum Outcome {
        NEW,
        MERGED,
        DUPLICATE
    }

    public record Draft(UUID reporter, String reporterName, UUID target, String targetName, String reason,
                        String server, List<String> chat, String context, String shownName) {

        public Draft {
            chat = chat == null ? List.of() : List.copyOf(chat);
            context = context == null ? "" : context;
            shownName = shownName == null || shownName.isBlank() ? targetName : shownName;
        }

        public Draft(UUID reporter, String reporterName, UUID target, String targetName, String reason,
                     String server, List<String> chat, String context) {
            this(reporter, reporterName, target, targetName, reason, server, chat, context, targetName);
        }
    }

    public record Submission(Report report, Outcome outcome) {
    }

    public enum ClaimOutcome {
        CLAIMED,
        KEPT,
        HELD
    }

    public record Claim(Report report, ClaimOutcome outcome, String previous) {
    }

    public record Release(Report report, String staff) {
    }

    private final DocumentStore documents;
    private final Executor executor;
    private final Clock clock;
    private final Gson gson = new Gson();
    private final ReentrantLock lock = new ReentrantLock();

    public ReportService(DocumentStore documents, Executor executor, Clock clock) {
        this.documents = documents;
        this.executor = executor;
        this.clock = clock;
    }

    public CompletableFuture<Report> file(UUID reporter, String reporterName, UUID target, String targetName,
                                          String reason, String server) {
        return file(reporter, reporterName, target, targetName, reason, server, List.of());
    }

    public CompletableFuture<Report> file(UUID reporter, String reporterName, UUID target, String targetName,
                                          String reason, String server, List<String> chat) {
        return submit(new Draft(reporter, reporterName, target, targetName, reason, server, chat, ""), 0L)
                .thenApply(Submission::report);
    }

    public CompletableFuture<Submission> submit(Draft draft, long mergeWindowMillis) {
        return CompletableFuture.supplyAsync(() -> {
            lock.lock();
            try {
                long now = clock.millis();
                Optional<Report> existing = mergeWindowMillis <= 0 ? Optional.empty() : openAgainstNow(draft.target())
                        .stream()
                        .filter(report -> now - report.createdAt() <= mergeWindowMillis)
                        .max(Comparator.comparingLong(Report::createdAt));
                if (existing.isPresent()) {
                    Optional<Submission> joined = change(existing.get().id(), report -> {
                        if (report.reportedBy(draft.reporter())) {
                            return Change.keep(new Submission(report, Outcome.DUPLICATE));
                        }
                        Report merged = report.support(new Report.Supporter(draft.reporter(), draft.reporterName(),
                                draft.reason(), now), draft.chat());
                        return Change.store(merged, new Submission(merged, Outcome.MERGED));
                    });
                    if (joined.isPresent()) {
                        return joined.get();
                    }
                }
                return new Submission(create(id -> new Report(id, draft.reporter(), draft.reporterName(),
                        draft.target(), draft.targetName(), draft.reason(), draft.server(), now, true, "", 0L,
                        draft.chat(), List.of(), "", draft.context(), "", draft.shownName(), 0L)), Outcome.NEW);
            } finally {
                lock.unlock();
            }
        }, executor);
    }

    public CompletableFuture<List<Report>> open() {
        return CompletableFuture.supplyAsync(() -> openNow().stream()
                .sorted(Comparator.comparingInt(Report::reporters).reversed()
                        .thenComparingLong(Report::createdAt))
                .toList(), executor);
    }

    public CompletableFuture<List<Report>> openAgainst(UUID target) {
        return CompletableFuture.supplyAsync(() -> openAgainstNow(target), executor);
    }

    public CompletableFuture<Optional<Report>> find(String id) {
        return CompletableFuture.supplyAsync(() -> documents.find(COLLECTION, id)
                .map(json -> gson.fromJson(json, Report.class)), executor);
    }

    public CompletableFuture<Long> countAgainst(UUID target) {
        return CompletableFuture.supplyAsync(() -> (long) documents.findBy(COLLECTION, "target", target.toString())
                .size(), executor);
    }

    public CompletableFuture<Optional<Report>> claim(String id, String by) {
        return claim(id, by, 0L, true).thenApply(claim -> claim.map(Claim::report));
    }

    public CompletableFuture<Optional<Claim>> claim(String id, String by, long timeoutMillis, boolean force) {
        return CompletableFuture.supplyAsync(() -> {
            lock.lock();
            try {
                long now = clock.millis();
                return change(id, report -> {
                    ClaimOutcome outcome = decide(report, by, now, timeoutMillis, force);
                    String previous = report.holder(now, timeoutMillis).orElse("");
                    if (outcome == ClaimOutcome.HELD) {
                        return Change.keep(new Claim(report, outcome, previous));
                    }
                    Report claimed = report.claim(outcome == ClaimOutcome.KEPT ? report.claimedBy() : by, now);
                    return Change.store(claimed, new Claim(claimed, outcome, previous));
                });
            } finally {
                lock.unlock();
            }
        }, executor);
    }

    public CompletableFuture<Optional<Release>> release(String id) {
        return CompletableFuture.supplyAsync(() -> {
            lock.lock();
            try {
                return change(id, ReportService::free);
            } finally {
                lock.unlock();
            }
        }, executor);
    }

    public CompletableFuture<List<Release>> releaseIdle(long timeoutMillis) {
        if (timeoutMillis <= 0L) {
            return CompletableFuture.completedFuture(List.of());
        }
        return CompletableFuture.supplyAsync(() -> {
            lock.lock();
            try {
                long now = clock.millis();
                return openNow().stream()
                        .filter(report -> idle(report, now, timeoutMillis))
                        .map(report -> change(report.id(), current -> idle(current, now, timeoutMillis)
                                ? free(current) : Change.<Release>none()))
                        .flatMap(Optional::stream)
                        .toList();
            } finally {
                lock.unlock();
            }
        }, executor);
    }

    private static boolean idle(Report report, long now, long timeoutMillis) {
        return !report.claimedBy().isEmpty() && report.holder(now, timeoutMillis).isEmpty();
    }

    private static Change<Release> free(Report report) {
        if (report.claimedBy().isEmpty()) {
            return Change.keep(new Release(report, ""));
        }
        Report released = report.claim("", 0L);
        return Change.store(released, new Release(released, report.claimedBy()));
    }

    public static ClaimOutcome decide(Report report, String by, long now, long timeoutMillis, boolean force) {
        Optional<String> holder = report.holder(now, timeoutMillis);
        if (holder.isPresent() && holder.get().equalsIgnoreCase(by)) {
            return ClaimOutcome.KEPT;
        }
        if (holder.isPresent() && !force) {
            return ClaimOutcome.HELD;
        }
        return ClaimOutcome.CLAIMED;
    }

    public CompletableFuture<Optional<Report>> close(String id, String by) {
        return close(id, by, Report.VALID);
    }

    public CompletableFuture<Optional<Report>> close(String id, String by, String verdict) {
        return CompletableFuture.supplyAsync(() -> {
            lock.lock();
            try {
                return closeNow(id, by, verdict);
            } finally {
                lock.unlock();
            }
        }, executor);
    }

    public CompletableFuture<List<Report>> closeAllAgainst(UUID target, String by, String verdict) {
        return CompletableFuture.supplyAsync(() -> {
            lock.lock();
            try {
                List<Report> closed = new ArrayList<>();
                for (Report report : openAgainstNow(target)) {
                    closeNow(report.id(), by, verdict).ifPresent(closed::add);
                }
                return List.copyOf(closed);
            } finally {
                lock.unlock();
            }
        }, executor);
    }

    public CompletableFuture<Void> queueFeedback(List<UUID> reporters) {
        return CompletableFuture.runAsync(() -> {
            for (UUID reporter : reporters) {
                documents.update(FEEDBACK, reporter.toString(), current -> gson.toJson(new Feedback(
                        current == null ? 1 : gson.fromJson(current, Feedback.class).count() + 1)));
            }
        }, executor);
    }

    public CompletableFuture<Integer> takeFeedback(UUID reporter) {
        return CompletableFuture.supplyAsync(() -> {
            AtomicReference<String> taken = new AtomicReference<>();
            boolean removed = documents.deleteIf(FEEDBACK, reporter.toString(), current -> {
                taken.set(current);
                return true;
            });
            return removed ? gson.fromJson(taken.get(), Feedback.class).count() : 0;
        }, executor);
    }

    private List<Report> openAgainstNow(UUID target) {
        return documents.findBy(COLLECTION, "target", target.toString()).stream()
                .map(json -> gson.fromJson(json, Report.class))
                .filter(Report::open)
                .sorted(Comparator.comparingLong(Report::createdAt))
                .toList();
    }

    private List<Report> openNow() {
        return documents.findBy(COLLECTION, "open", "true").stream()
                .map(json -> gson.fromJson(json, Report.class))
                .filter(Report::open)
                .toList();
    }

    private Optional<Report> closeNow(String id, String by, String verdict) {
        return change(id, report -> {
            Report closed = report.close(by, clock.millis(), verdict);
            return Change.store(closed, closed);
        });
    }

    // The lock only covers this proxy. Another one on the same storage may close or claim the report meanwhile, so
    // every step decides on the text that is stored at that moment.
    private <T> Optional<T> change(String id, Function<Report, Change<T>> step) {
        AtomicReference<T> result = new AtomicReference<>();
        documents.update(COLLECTION, id, current -> {
            result.set(null);
            Report report = current == null ? null : gson.fromJson(current, Report.class);
            if (report == null || !report.open()) {
                return null;
            }
            Change<T> change = step.apply(report);
            result.set(change.result());
            return change.report() == null ? null : gson.toJson(change.report());
        });
        return Optional.ofNullable(result.get());
    }

    private Report create(Function<String, Report> draft) {
        int bound = 100_000;
        for (int attempt = 1; ; attempt++) {
            Report report = draft.apply(Integer.toString(ThreadLocalRandom.current().nextInt(10_000, bound)));
            AtomicBoolean free = new AtomicBoolean();
            documents.update(COLLECTION, report.id(), current -> {
                free.set(current == null);
                return current == null ? gson.toJson(report) : null;
            });
            if (free.get()) {
                return report;
            }
            if (attempt % 20 == 0 && bound < 1_000_000_000) {
                bound *= 10;
            }
        }
    }

    private record Change<T>(Report report, T result) {

        static <T> Change<T> none() {
            return new Change<>(null, null);
        }

        static <T> Change<T> keep(T result) {
            return new Change<>(null, result);
        }

        static <T> Change<T> store(Report report, T result) {
            return new Change<>(report, result);
        }
    }

    private record Feedback(int count) {
    }
}

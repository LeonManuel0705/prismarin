// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import com.velocitypowered.api.proxy.Player;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.function.Supplier;
import net.prismarin.api.admin.MaintenanceOverview;
import net.prismarin.api.admin.MaintenanceSchedule;
import net.prismarin.api.admin.MaintenanceService;
import net.prismarin.api.admin.MaintenanceState;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.shared.admin.AuditLog;
import net.prismarin.shared.maintenance.MaintenanceEndpoint;
import net.prismarin.velocity.maintenance.MaintenancePlan.Answer;
import net.prismarin.velocity.maintenance.MaintenancePlan.Result;
import org.slf4j.Logger;

public final class ProxyMaintenance implements MaintenanceService {

    public static final String API_ACTOR = "API";
    static final String AUDIT = "maintenance";
    private static final String NETWORK_OFF = "network maintenance is off on this proxy (modules.maintenance)";
    private static final String OUT_OF_RANGE = "the time is out of range";
    private static final String SERVERS_OFF =
            "server maintenance is off on this proxy (modules.server-maintenance)";

    private final MaintenanceStore store;
    private final MaintenanceScope scope;
    private final AuditLog audit;
    private final Executor executor;
    private final Supplier<MaintenanceSettings> settings;
    private final MaintenanceAuthors authors;
    private final Clock clock;
    private final Logger logger;
    private CompletableFuture<Result> last = CompletableFuture.completedFuture(null);

    ProxyMaintenance(MaintenanceStore store, MaintenanceScope scope, AuditLog audit, Executor executor,
                     Supplier<MaintenanceSettings> settings, MaintenanceAuthors authors, Clock clock,
                     Logger logger) {
        this.store = store;
        this.scope = scope;
        this.audit = audit;
        this.executor = executor;
        this.settings = settings;
        this.authors = authors;
        this.clock = clock;
        this.logger = logger;
    }

    public MaintenanceScope scope() {
        return scope;
    }

    public MaintenanceBook book() {
        return store.current();
    }

    public MaintenanceState current() {
        return store.current().state();
    }

    @Override
    public CompletableFuture<MaintenanceState> state() {
        return CompletableFuture.completedFuture(current());
    }

    @Override
    public CompletableFuture<MaintenanceOverview> overview() {
        return CompletableFuture.completedFuture(store.current().overview());
    }

    MaintenanceOverview overviewForBackends() {
        return store.forBackends().overview();
    }

    public MaintenanceEndpoint forBackends() {
        return new BackendMaintenance(this, "");
    }

    @Override
    public CompletableFuture<Boolean> schedule(MaintenanceSchedule schedule, String actor) {
        return schedule(schedule, MaintenanceActor.api(actor));
    }

    CompletableFuture<Boolean> schedule(MaintenanceSchedule schedule, MaintenanceActor actor) {
        long now = clock.millis();
        long start;
        long end;
        try {
            start = schedule.start().map(Instant::toEpochMilli).orElse(now);
            end = schedule.end().map(Instant::toEpochMilli).orElse(MaintenanceEntry.OPEN_END);
        } catch (ArithmeticException e) {
            return refused(OUT_OF_RANGE);
        }
        if (start - now > MaintenanceSchedule.MAX_DELAY.toMillis()) {
            return refused("a maintenance can be planned at most " + MaintenanceSchedule.MAX_DELAY.toDays()
                    + " days ahead");
        }
        if (schedule.end().isPresent() && end <= now) {
            return refused("the maintenance ends in the past");
        }
        if (!schedule.kind().isEmpty() && !settings.get().kinds().contains(schedule.kind())) {
            return refused("'" + schedule.kind() + "' is no kind of maintenance in " + MaintenanceSettings.FILE_NAME);
        }
        MaintenanceOrder order = new MaintenanceOrder(schedule.id().toString(), schedule.target(), schedule.kind(),
                schedule.reason(), start, end, actor.origin().isPresent());
        return api(schedule.target(), () -> open(order, actor));
    }

    @Override
    public CompletableFuture<Boolean> extend(MaintenanceTarget target, Instant end, String actor) {
        return extend(target, end, MaintenanceActor.api(actor));
    }

    CompletableFuture<Boolean> extend(MaintenanceTarget target, Instant end, MaintenanceActor actor) {
        long until;
        try {
            until = end.toEpochMilli();
        } catch (ArithmeticException e) {
            return refused(OUT_OF_RANGE);
        }
        return api(target, () -> change(actor, book ->
                MaintenancePlan.extendTo(book, target, until, actor.name(), clock.millis())));
    }

    @Override
    public CompletableFuture<Boolean> cancel(MaintenanceTarget target, String actor) {
        return api(target, () -> cancel(target, MaintenanceActor.api(actor)));
    }

    @Override
    public CompletableFuture<Boolean> end(MaintenanceTarget target, String actor) {
        return api(target, () -> switched(target, false, MaintenanceActor.api(actor)));
    }

    @Override
    public CompletableFuture<Boolean> setNetwork(boolean active, String actor) {
        return api(MaintenanceTarget.NETWORK, () -> switched(MaintenanceTarget.NETWORK, active,
                MaintenanceActor.api(actor)));
    }

    @Override
    public CompletableFuture<Boolean> setServer(String server, boolean active, String actor) {
        return setTarget(() -> MaintenanceTarget.server(server), active, MaintenanceActor.api(actor));
    }

    @Override
    public CompletableFuture<Boolean> setGroup(String group, boolean active, String actor) {
        return setTarget(() -> MaintenanceTarget.group(group), active, MaintenanceActor.api(actor));
    }

    CompletableFuture<Boolean> setTarget(Supplier<MaintenanceTarget> target, boolean active,
                                         MaintenanceActor actor) {
        if (!scope.servers()) {
            return CompletableFuture.failedFuture(new IllegalStateException(SERVERS_OFF));
        }
        return switched(target.get(), active, actor).thenApply(Result::changed);
    }

    CompletableFuture<Result> switched(MaintenanceTarget target, boolean active, MaintenanceActor actor) {
        return change(actor, book -> active ? MaintenancePlan.block(book, target, actor.name(), clock.millis())
                : MaintenancePlan.unblock(book, target, actor.name(), clock.millis()));
    }

    CompletableFuture<Boolean> api(MaintenanceTarget target, Supplier<CompletableFuture<Result>> change) {
        if (!scope.covers(target)) {
            return CompletableFuture.failedFuture(new IllegalStateException(target.isNetwork() ? NETWORK_OFF
                    : SERVERS_OFF));
        }
        return change.get().thenApply(Result::changed);
    }

    private static CompletableFuture<Boolean> refused(String problem) {
        return CompletableFuture.failedFuture(new IllegalArgumentException(problem));
    }

    CompletableFuture<Result> open(MaintenanceOrder order, MaintenanceActor actor) {
        return change(actor, book -> MaintenancePlan.open(book, order, actor.name(), clock.millis()));
    }

    CompletableFuture<Result> extend(MaintenanceTarget target, Duration by, MaintenanceActor actor) {
        return change(actor, book -> MaintenancePlan.extend(book, target, by, actor.name(), clock.millis()));
    }

    CompletableFuture<Result> off(MaintenanceTarget target, MaintenanceActor actor) {
        return change(actor, book -> MaintenancePlan.off(book, target, actor.name(), clock.millis()));
    }

    CompletableFuture<Result> cancel(MaintenanceTarget target, MaintenanceActor actor) {
        return change(actor, book -> MaintenancePlan.cancel(book, target, actor.name(), clock.millis()));
    }

    CompletableFuture<Result> grant(String name, Optional<UUID> player, Optional<MaintenanceTarget> target,
                                    String actor) {
        return change(MaintenanceActor.named(actor),
                book -> MaintenancePlan.grant(book, new MaintenanceGrant(name, player, target)))
                .thenApply(result -> access(result, actor, name, "access added for ", target));
    }

    CompletableFuture<Result> revoke(String name, Optional<UUID> player, Optional<MaintenanceTarget> target,
                                     String actor) {
        return change(MaintenanceActor.named(actor), book -> MaintenancePlan.revoke(book, name, player, target))
                .thenApply(result -> access(result, actor, name, "access removed for ", target));
    }

    void joined(Player player) {
        String name = player.getUsername();
        UUID id = player.getUniqueId();
        if (!MaintenancePlan.seen(store.current(), name, id).changed()) {
            return;
        }
        CompletableFuture.runAsync(() -> store.change(book -> MaintenancePlan.seen(book, name, id)), executor)
                .exceptionally(error -> {
                    logger.warn("The access list could not take over the account of {}: {}", name,
                            error.getMessage());
                    return null;
                });
    }

    private synchronized CompletableFuture<Result> change(MaintenanceActor actor,
                                                          Function<MaintenanceBook, Result> step) {
        CompletableFuture<Result> next = last.handle((done, error) -> done).thenApplyAsync(before -> {
            Result result = store.change(book -> {
                Result changed = step.apply(book);
                authors.remember(actor, changed.transitions());
                return changed;
            });
            result.transitions().forEach(transition -> audit(transition, actor.origin()));
            return result;
        }, executor);
        last = next;
        return next.copy();
    }

    private Result access(Result result, String actor, String name, String what,
                          Optional<MaintenanceTarget> target) {
        if (result.answer() == Answer.DONE) {
            audit.record(actor, AUDIT, name, what + target.map(MaintenanceTarget::id).orElse("everything"));
        }
        return result;
    }

    void audit(MaintenanceTransition transition) {
        audit(transition, Optional.empty());
    }

    private void audit(MaintenanceTransition transition, Optional<String> origin) {
        StringBuilder details = new StringBuilder(switch (transition.type()) {
            case SCHEDULED -> "planned for " + Instant.ofEpochMilli(transition.start());
            case STARTED -> "on";
            case EXTENDED -> "extended to " + Instant.ofEpochMilli(transition.end());
            case ENDED -> "off";
            case CANCELLED -> "cancelled";
        });
        if (transition.automatic()) {
            details.append(" (on schedule)");
        }
        origin.ifPresent(server -> details.append(" (from ").append(server).append(')'));
        if (!transition.kind().isEmpty()) {
            details.append(", ").append(transition.kind());
        }
        if (!transition.reason().isEmpty()) {
            details.append(": ").append(transition.reason());
        }
        audit.record(transition.actor(), AUDIT, transition.target().id(), details.toString());
    }
}

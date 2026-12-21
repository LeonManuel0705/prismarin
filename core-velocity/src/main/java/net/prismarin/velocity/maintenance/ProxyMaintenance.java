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
import net.prismarin.api.admin.MaintenanceService;
import net.prismarin.api.admin.MaintenanceState;
import net.prismarin.shared.admin.AuditLog;
import net.prismarin.velocity.maintenance.MaintenancePlan.Answer;
import net.prismarin.velocity.maintenance.MaintenancePlan.Result;
import org.slf4j.Logger;

public final class ProxyMaintenance implements MaintenanceService {

    public static final String API_ACTOR = "API";
    static final String AUDIT = "maintenance";
    private static final int MAX_ACTOR = 64;

    private final MaintenanceStore store;
    private final MaintenanceScope scope;
    private final AuditLog audit;
    private final Executor executor;
    private final Clock clock;
    private final Logger logger;
    private CompletableFuture<Result> last = CompletableFuture.completedFuture(null);

    ProxyMaintenance(MaintenanceStore store, MaintenanceScope scope, AuditLog audit, Executor executor, Clock clock,
                     Logger logger) {
        this.store = store;
        this.scope = scope;
        this.audit = audit;
        this.executor = executor;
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
    public CompletableFuture<Boolean> setNetwork(boolean active, String actor) {
        if (!scope.network()) {
            return CompletableFuture.failedFuture(new IllegalStateException(
                    "network maintenance is off on this proxy (modules.maintenance)"));
        }
        return set(MaintenanceTarget.NETWORK, active, actor);
    }

    @Override
    public CompletableFuture<Boolean> setServer(String server, boolean active, String actor) {
        return setTarget(() -> MaintenanceTarget.server(server), active, actor);
    }

    @Override
    public CompletableFuture<Boolean> setGroup(String group, boolean active, String actor) {
        return setTarget(() -> MaintenanceTarget.group(group), active, actor);
    }

    private CompletableFuture<Boolean> setTarget(Supplier<MaintenanceTarget> target, boolean active, String actor) {
        if (!scope.servers()) {
            return CompletableFuture.failedFuture(new IllegalStateException(
                    "server maintenance is off on this proxy (modules.server-maintenance)"));
        }
        return set(target.get(), active, actor);
    }

    private CompletableFuture<Boolean> set(MaintenanceTarget target, boolean active, String actor) {
        String who = actor(actor);
        return change(book -> active ? MaintenancePlan.block(book, target, who, clock.millis())
                : MaintenancePlan.unblock(book, target, who, clock.millis())).thenApply(Result::changed);
    }

    public CompletableFuture<Result> open(MaintenanceOrder order, String actor) {
        return change(book -> MaintenancePlan.open(book, order, actor, clock.millis()));
    }

    public CompletableFuture<Result> extend(MaintenanceTarget target, Duration by, String actor) {
        return change(book -> MaintenancePlan.extend(book, target, by, actor, clock.millis()));
    }

    public CompletableFuture<Result> off(MaintenanceTarget target, String actor) {
        return change(book -> MaintenancePlan.off(book, target, actor, clock.millis()));
    }

    public CompletableFuture<Result> cancel(MaintenanceTarget target, String actor) {
        return change(book -> MaintenancePlan.cancel(book, target, actor, clock.millis()));
    }

    CompletableFuture<Result> grant(String name, Optional<UUID> player, Optional<MaintenanceTarget> target,
                                    String actor) {
        return change(book -> MaintenancePlan.grant(book, new MaintenanceGrant(name, player, target)))
                .thenApply(result -> access(result, actor, name, "access added for ", target));
    }

    CompletableFuture<Result> revoke(String name, Optional<UUID> player, Optional<MaintenanceTarget> target,
                                     String actor) {
        return change(book -> MaintenancePlan.revoke(book, name, player, target))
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

    private synchronized CompletableFuture<Result> change(Function<MaintenanceBook, Result> step) {
        CompletableFuture<Result> next = last.handle((done, error) -> done).thenApplyAsync(before -> {
            Result result = store.change(step);
            result.transitions().forEach(this::audit);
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
        if (!transition.kind().isEmpty()) {
            details.append(", ").append(transition.kind());
        }
        if (!transition.reason().isEmpty()) {
            details.append(": ").append(transition.reason());
        }
        audit.record(transition.actor(), AUDIT, transition.target().id(), details.toString());
    }

    private static String actor(String actor) {
        if (actor == null || actor.isBlank()) {
            return API_ACTOR;
        }
        String trimmed = actor.trim();
        return trimmed.length() > MAX_ACTOR ? trimmed.substring(0, MAX_ACTOR) : trimmed;
    }
}

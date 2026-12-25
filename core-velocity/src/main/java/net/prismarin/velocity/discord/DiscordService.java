// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import com.google.gson.JsonObject;
import java.net.URI;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.prismarin.shared.admin.Report;
import org.slf4j.Logger;

public final class DiscordService implements AutoCloseable {

    private static final Set<DiscordEvent> ONLINE = Set.of(DiscordEvent.SERVER_DOWN, DiscordEvent.SERVER_UP);
    private static final Set<DiscordEvent> LAG = Set.of(DiscordEvent.SERVER_LAG);

    public enum TestOutcome {
        SENT,
        UNSET,
        GONE,
        REFUSED,
        FAILED
    }

    public record TestResult(String entry, TestOutcome outcome, String detail) {
    }

    private final Path file;
    private final Predicate<URI> endpoint;
    private final DiscordSender sender;
    private final OnceGuard guard;
    private final Function<String, Optional<String>> groups;
    private final Supplier<String> network;
    private final Clock clock;
    private final Logger logger;
    private final Map<String, ServerObservation> observed = new ConcurrentHashMap<>();
    private final Set<String> followed = ConcurrentHashMap.newKeySet();
    private volatile DiscordSettings settings = DiscordSettings.OFF;

    DiscordService(Path file, Predicate<URI> endpoint, DiscordSender sender, OnceGuard guard,
                   Function<String, Optional<String>> groups, Supplier<String> network, Clock clock, Logger logger) {
        this.file = file;
        this.endpoint = endpoint;
        this.sender = sender;
        this.guard = guard;
        this.groups = groups;
        this.network = network;
        this.clock = clock;
        this.logger = logger;
    }

    void start() {
        try {
            use(DiscordSettings.load(file, endpoint));
        } catch (RuntimeException e) {
            logger.warn("{}, Discord messages stay off until it is fixed and /prismarinproxy reload ran", reason(e));
        }
    }

    public synchronized void reload() {
        DiscordSettings loaded;
        try {
            loaded = DiscordSettings.load(file, endpoint);
        } catch (RuntimeException e) {
            throw new IllegalStateException(reason(e) + ", the old settings stay in use");
        }
        sender.reset();
        use(loaded);
        followed.clear();
        observed.values().forEach(this::remember);
    }

    private void remember(ServerObservation observation) {
        quietly(() -> {
            look(ONLINE, observation, false, null);
            look(LAG, observation, false, null);
        });
    }

    private void use(DiscordSettings loaded) {
        settings = loaded;
        loaded.problems().forEach(problem -> logger.warn("{}: {}", DiscordSettings.FILE_NAME, problem));
        List<String> active = loaded.active().stream().map(DiscordEntry::id).toList();
        if (!active.isEmpty()) {
            logger.info("Discord messages on: {}", String.join(", ", active));
        }
    }

    private static String reason(RuntimeException error) {
        return error instanceof IllegalStateException && error.getMessage() != null ? error.getMessage()
                : DiscordSettings.FILE_NAME + " could not be read (" + error.getClass().getSimpleName() + ")";
    }

    public void maintenance(MaintenanceNotice notice) {
        quietly(() -> {
            DiscordTargets.Place place = switch (notice.scope()) {
                case NETWORK -> DiscordTargets.Place.WHOLE_NETWORK;
                case GROUP -> DiscordTargets.Place.group(notice.target());
                case SERVER -> server(notice.target());
            };
            String target = notice.scope() == MaintenanceNotice.Scope.NETWORK ? network.get() : notice.target();
            publish(notice.phase().event(), place, DiscordValues.maintenance(notice, target),
                    (entry, webhook) -> guard.once(notice.key() + ":" + suffix(entry, webhook)));
        });
    }

    public void report(Report report, String reporter, String reason, boolean urgent) {
        quietly(() -> publish(DiscordEvent.REPORT_CREATED, server(report.server()),
                DiscordValues.report(report, reporter, reason, urgent, clock.instant()),
                (entry, webhook) -> CompletableFuture.completedFuture(true)));
    }

    public void observe(ServerObservation observation) {
        quietly(() -> {
            observed.put(observation.server(), observation);
            look(ONLINE, observation, observation.onlineChanged(),
                    observation.online() ? DiscordEvent.SERVER_UP : DiscordEvent.SERVER_DOWN);
            look(LAG, observation, observation.lagChanged(), observation.lagging() ? DiscordEvent.SERVER_LAG : null);
        });
    }

    private void look(Set<DiscordEvent> kind, ServerObservation observation, boolean changed, DiscordEvent event) {
        DiscordSettings current = settings;
        DiscordTargets.Place place = server(observation.server());
        DiscordValues values = DiscordValues.server(observation);
        String state = kind == ONLINE ? observation.online() ? "up" : "down" : observation.lagging() ? "lag" : "ok";
        for (DiscordEntry entry : current.entries()) {
            Optional<DiscordWebhook> webhook = current.webhook(entry);
            if (webhook.isEmpty() || !entry.watches(kind, place)) {
                continue;
            }
            String key = (kind == ONLINE ? "online:" : "lag:") + observation.server().toLowerCase(Locale.ROOT) + ":"
                    + suffix(entry, webhook.get());
            boolean firstLook = followed.add(key);
            boolean sends = changed && event != null && entry.wants(event, place) && sender.accepts(webhook.get());
            Optional<JsonObject> body = sends ? DiscordTemplate.message(entry, event, values) : Optional.empty();
            if (body.isPresent()) {
                sender.send(webhook.get(), entry.id(), body.get(), guard.change(key, state, observation.at(),
                        observation.previous(), observation.window()));
            } else if (changed || firstLook) {
                guard.baseline(key, state, observation.at());
            }
        }
    }

    @FunctionalInterface
    private interface Claim {

        CompletableFuture<Boolean> of(DiscordEntry entry, DiscordWebhook webhook);
    }

    private void publish(DiscordEvent event, DiscordTargets.Place place, DiscordValues values, Claim claim) {
        DiscordSettings current = settings;
        for (DiscordEntry entry : current.entries()) {
            Optional<DiscordWebhook> webhook = current.webhook(entry).filter(sender::accepts);
            if (webhook.isEmpty() || !entry.wants(event, place)) {
                continue;
            }
            DiscordTemplate.message(entry, event, values).ifPresent(body -> sender.send(webhook.get(), entry.id(),
                    body, claim.of(entry, webhook.get())));
        }
    }

    private DiscordTargets.Place server(String name) {
        return DiscordTargets.Place.server(name, groups.apply(name).orElse(null));
    }

    private static String suffix(DiscordEntry entry, DiscordWebhook webhook) {
        return entry.id() + ":" + webhook.fingerprint();
    }

    private void quietly(Runnable work) {
        try {
            work.run();
        } catch (RuntimeException e) {
            logger.warn("A Discord message could not be prepared ({})", e.getClass().getSimpleName());
        }
    }

    public List<String> entries() {
        return settings.entries().stream().map(DiscordEntry::id).toList();
    }

    public boolean knows(String entry) {
        return settings.entry(entry).isPresent();
    }

    public Map<String, CompletableFuture<TestResult>> test(String wanted, String staff) {
        DiscordSettings current = settings;
        List<DiscordEntry> entries = wanted == null ? current.active() : current.entry(wanted).stream().toList();
        Map<String, CompletableFuture<TestResult>> results = new LinkedHashMap<>();
        for (DiscordEntry entry : entries) {
            results.put(entry.id(), test(current, entry, staff, wanted != null));
        }
        return results;
    }

    private CompletableFuture<TestResult> test(DiscordSettings current, DiscordEntry entry, String staff,
                                               boolean everyEvent) {
        Optional<DiscordWebhook> webhook = current.webhook(entry);
        if (webhook.isEmpty()) {
            return CompletableFuture.completedFuture(new TestResult(entry.id(), TestOutcome.UNSET, ""));
        }
        List<CompletableFuture<DiscordSender.Result>> sent = new ArrayList<>();
        Arrays.stream(DiscordEvent.values()).filter(entry.events()::contains)
                .map(event -> DiscordTemplate.test(entry, event, DiscordSamples.values(event, staff, network.get(),
                        clock.instant())))
                .flatMap(Optional::stream)
                .limit(everyEvent ? Long.MAX_VALUE : 1L)
                .forEach(body -> sent.add(send(webhook.get(), entry, body)));
        return CompletableFuture.allOf(sent.toArray(CompletableFuture[]::new)).thenApply(done -> sent.stream()
                .map(CompletableFuture::join)
                .filter(result -> result.outcome() != DiscordSender.Outcome.SENT)
                .findFirst()
                .map(result -> new TestResult(entry.id(), outcome(result.outcome()), result.detail()))
                .orElseGet(() -> new TestResult(entry.id(), sent.isEmpty() ? TestOutcome.FAILED : TestOutcome.SENT,
                        "")));
    }

    private CompletableFuture<DiscordSender.Result> send(DiscordWebhook webhook, DiscordEntry entry,
                                                         JsonObject body) {
        return sender.send(webhook, entry.id(), body, CompletableFuture.completedFuture(true));
    }

    private static TestOutcome outcome(DiscordSender.Outcome outcome) {
        return switch (outcome) {
            case SENT, SKIPPED -> TestOutcome.SENT;
            case GONE -> TestOutcome.GONE;
            case REFUSED -> TestOutcome.REFUSED;
            case FAILED -> TestOutcome.FAILED;
        };
    }

    void prune() {
        guard.prune();
    }

    @Override
    public void close() {
        sender.close();
    }
}

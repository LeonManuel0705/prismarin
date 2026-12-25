// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import net.prismarin.api.messaging.MessageBus;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.storage.DocumentStore;
import org.slf4j.Logger;

final class OnceGuard {

    static final String CLAIMS = "discord-claims";
    static final String STATES = "discord-states";
    static final Duration RETENTION = Duration.ofDays(7);
    static final Duration OVERTAKEN = Duration.ofSeconds(10);
    static final Duration STALE = Duration.ofMinutes(10);

    private static final String REDIS_PREFIX = "prismarin:discord:";
    private static final Pattern PLAIN_ID = Pattern.compile("[\\x21-\\x7E]{1,128}");
    private static final int REMEMBERED = 1_000;
    private static final String TOKEN = "token";
    private static final String AT = "at";
    private static final String STATE = "state";
    private static final String ANNOUNCED = "announced";

    enum Mode {
        SHARED,
        REDIS,
        LOCAL;

        static Mode of(CoreConfig config) {
            return switch (config.storageMode()) {
                case MYSQL, MONGO -> SHARED;
                case LOCAL, SQLITE -> config.redisEnabled() ? REDIS : LOCAL;
            };
        }
    }

    record Timeouts(Duration storage, Duration redis) {

        static final Timeouts DEFAULT = new Timeouts(Duration.ofSeconds(10), Duration.ofSeconds(3));
    }

    private final Mode mode;
    private final DocumentStore documents;
    private final MessageBus bus;
    private final Executor executor;
    private final Clock clock;
    private final Timeouts timeouts;
    private final Logger logger;
    private final Map<String, Boolean> claimed = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
            return size() > REMEMBERED;
        }
    };
    private final Map<String, Instant> late = new ConcurrentHashMap<>();
    private final Map<String, CompletableFuture<Boolean>> lanes = new ConcurrentHashMap<>();
    private final Set<String> unwritten = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean degraded = new AtomicBoolean();

    OnceGuard(Mode mode, DocumentStore documents, MessageBus bus, Executor executor, Clock clock, Timeouts timeouts,
              Logger logger) {
        this.mode = mode;
        this.documents = documents;
        this.bus = bus;
        this.executor = executor;
        this.clock = clock;
        this.timeouts = timeouts;
        this.logger = logger;
    }

    CompletableFuture<Boolean> once(String key) {
        synchronized (claimed) {
            if (claimed.putIfAbsent(key, true) != null) {
                return CompletableFuture.completedFuture(false);
            }
        }
        return switch (mode) {
            case SHARED -> orSend(CompletableFuture.supplyAsync(() -> claim(key), executor), timeouts.storage());
            case REDIS -> orSend(redis(key, RETENTION), timeouts.redis());
            case LOCAL -> CompletableFuture.completedFuture(true);
        };
    }

    CompletableFuture<Boolean> change(String key, String state, Instant seen, Instant since, Duration window) {
        return switch (mode) {
            case SHARED -> orSend(inOrder(key, () -> announce(key, state, seen, since)), timeouts.storage());
            case REDIS -> window(key + ":" + state, seen, window);
            case LOCAL -> CompletableFuture.completedFuture(true);
        };
    }

    void baseline(String key, String state, Instant seen) {
        if (mode == Mode.SHARED) {
            orSend(inOrder(key, () -> note(key, state, seen)), timeouts.storage());
        }
    }

    void prune() {
        if (mode != Mode.SHARED) {
            return;
        }
        executor.execute(() -> {
            long limit = clock.instant().minus(RETENTION).toEpochMilli();
            try {
                for (String collection : new String[] {CLAIMS, STATES}) {
                    documents.entries(collection).forEach((id, body) -> {
                        if (at(body) < limit) {
                            documents.deleteIf(collection, id, current -> at(current) < limit);
                        }
                    });
                }
            } catch (RuntimeException e) {
                logger.warn("Could not remove old Discord entries from the shared storage ({})",
                        e.getClass().getSimpleName());
            }
        });
    }

    private boolean claim(String key) {
        String token = UUID.randomUUID().toString();
        JsonObject mine = new JsonObject();
        mine.addProperty(TOKEN, token);
        mine.addProperty(AT, clock.millis());
        return won(documents.update(CLAIMS, id(key), current -> parse(current).isPresent() ? null : mine.toString()),
                token);
    }

    // A proxy that saw the opposite after the stored look has a new change, the stored message was an earlier one. The
    // tolerance is for clocks that differ. It ends when the storage missed the opposite, which explains the old state.
    private boolean announce(String key, String state, Instant seen, Instant since) {
        String token = UUID.randomUUID().toString();
        String mine = state(state, true, seen, token);
        Duration tolerance = unwritten.contains(key) ? Duration.ZERO : OVERTAKEN;
        Instant limit = since == null ? seen.minus(STALE) : since.minus(tolerance);
        return won(documents.update(STATES, id(key), current -> {
            Optional<JsonObject> known = parse(current);
            if (known.isEmpty()) {
                return mine;
            }
            if (same(known.get(), state)) {
                return flag(known.get()) && known.get().get(AT).getAsLong() >= limit.toEpochMilli() ? null : mine;
            }
            return overtaken(known.get(), seen) ? null : mine;
        }), token);
    }

    private boolean note(String key, String state, Instant seen) {
        String mine = state(state, false, seen, "");
        documents.update(STATES, id(key), current -> {
            Optional<JsonObject> known = parse(current);
            boolean newer = known.isEmpty()
                    || !same(known.get(), state) && known.get().get(AT).getAsLong() < seen.toEpochMilli();
            return newer ? mine : null;
        });
        return false;
    }

    // Another proxy just wrote the opposite from a later look at the server, so it will see any further change itself.
    private static boolean overtaken(JsonObject known, Instant seen) {
        long ahead = known.get(AT).getAsLong() - seen.toEpochMilli();
        return ahead > 0L && ahead <= OVERTAKEN.toMillis();
    }

    private CompletableFuture<Boolean> inOrder(String key, Supplier<Boolean> write) {
        Supplier<Boolean> work = () -> {
            try {
                boolean won = write.get();
                unwritten.remove(key);
                return won;
            } catch (RuntimeException e) {
                unwritten.add(key);
                throw e;
            }
        };
        return lanes.compute(key, (name, last) -> last == null ? CompletableFuture.supplyAsync(work, executor)
                : last.handleAsync((result, error) -> work.get(), executor));
    }

    private CompletableFuture<Boolean> window(String key, Instant seen, Duration window) {
        Instant held = late.remove(key);
        if (held != null && clock.instant().isBefore(held)) {
            return CompletableFuture.completedFuture(true);
        }
        Instant now = clock.instant();
        Duration hold = window.minus(Duration.between(seen, now));
        CompletableFuture<Boolean> claim = redis(key, hold);
        // After an outage Redis may carry out a claim whose message went out long ago, the next one may use its key.
        claim.thenAccept(won -> {
            if (won && !clock.instant().isBefore(now.plus(timeouts.redis()))) {
                late.put(key, clock.instant().plus(hold));
            }
        });
        return orSend(claim, timeouts.redis());
    }

    private CompletableFuture<Boolean> redis(String key, Duration hold) {
        return CompletableFuture.supplyAsync(() -> bus.claim(REDIS_PREFIX + id(key), hold), executor)
                .thenCompose(Function.identity());
    }

    private CompletableFuture<Boolean> orSend(CompletableFuture<Boolean> answer, Duration timeout) {
        return answer.copy().orTimeout(timeout.toMillis(), TimeUnit.MILLISECONDS).handle((won, error) -> {
            if (error != null) {
                return unanswered(error);
            }
            degraded.set(false);
            return Boolean.TRUE.equals(won);
        });
    }

    private boolean unanswered(Throwable error) {
        if (degraded.compareAndSet(false, true)) {
            Throwable cause = error.getCause() == null ? error : error.getCause();
            logger.warn("{} did not answer ({}), Discord messages go out without asking the other proxies and may"
                    + " arrive more than once", mode == Mode.SHARED ? "The shared storage" : "Redis",
                    cause.getClass().getSimpleName());
        }
        return true;
    }

    private static String state(String state, boolean announced, Instant seen, String token) {
        JsonObject body = new JsonObject();
        body.addProperty(STATE, state);
        body.addProperty(ANNOUNCED, announced);
        body.addProperty(AT, seen.toEpochMilli());
        body.addProperty(TOKEN, token);
        return body.toString();
    }

    private static boolean same(JsonObject known, String state) {
        return known.has(STATE) && known.get(STATE).getAsString().equals(state);
    }

    private static boolean flag(JsonObject known) {
        return known.has(ANNOUNCED) && known.get(ANNOUNCED).getAsBoolean();
    }

    private static boolean won(Optional<String> stored, String token) {
        return stored.flatMap(OnceGuard::parse)
                .map(body -> body.has(TOKEN) && body.get(TOKEN).getAsString().equals(token))
                .orElse(false);
    }

    private static long at(String body) {
        return parse(body).map(found -> found.get(AT).getAsLong()).orElse(0L);
    }

    private static Optional<JsonObject> parse(String body) {
        if (body == null) {
            return Optional.empty();
        }
        try {
            JsonObject found = JsonParser.parseString(body).getAsJsonObject();
            found.get(AT).getAsLong();
            return Optional.of(found);
        } catch (JsonParseException | IllegalStateException | NullPointerException | NumberFormatException e) {
            return Optional.empty();
        }
    }

    private static String id(String key) {
        return PLAIN_ID.matcher(key).matches() ? key : DiscordWebhook.sha256(key);
    }
}

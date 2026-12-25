// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.ConnectException;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.net.ssl.SSLHandshakeException;
import org.slf4j.Logger;

final class DiscordSender implements AutoCloseable {

    static final int MAX_WAITING = 500;
    static final int TRIES = 3;
    static final Duration RETRY = Duration.ofSeconds(5);
    static final Duration LONGEST_WAIT = Duration.ofHours(1);

    private static final int MAX_ERROR = 300;
    private static final String ERRORS = "_errors";

    enum Outcome {
        SENT,
        SKIPPED,
        GONE,
        REFUSED,
        FAILED
    }

    record Result(Outcome outcome, String detail) {

        private static Result of(Outcome outcome) {
            return new Result(outcome, "");
        }
    }

    record Timeouts(Duration connect, Duration answer, Duration flush) {

        static final Timeouts DEFAULT = new Timeouts(Duration.ofSeconds(5), Duration.ofSeconds(10),
                Duration.ofSeconds(2));
    }

    @FunctionalInterface
    interface Pause {

        void sleep(Duration duration) throws InterruptedException;
    }

    private record Job(DiscordWebhook webhook, String entry, JsonObject body, CompletableFuture<Boolean> wanted,
                       CompletableFuture<Result> result) {
    }

    private final Clock clock;
    private final Pause pause;
    private final Timeouts timeouts;
    private final Logger logger;
    private final HttpClient client;
    private final Map<String, Lane> lanes = new ConcurrentHashMap<>();
    private volatile boolean closed;

    DiscordSender(Clock clock, Pause pause, Timeouts timeouts, Logger logger) {
        this.clock = clock;
        this.pause = pause;
        this.timeouts = timeouts;
        this.logger = logger;
        this.client = HttpClient.newBuilder().connectTimeout(timeouts.connect()).build();
    }

    CompletableFuture<Result> send(DiscordWebhook webhook, String entry, JsonObject body,
                                   CompletableFuture<Boolean> wanted) {
        Job job = new Job(webhook, entry, body, wanted, new CompletableFuture<>());
        if (closed) {
            return CompletableFuture.completedFuture(Result.of(Outcome.FAILED));
        }
        lanes.computeIfAbsent(webhook.fingerprint(), key -> new Lane()).add(job);
        return job.result();
    }

    boolean accepts(DiscordWebhook webhook) {
        Lane lane = lanes.get(webhook.fingerprint());
        return !closed && (lane == null || !lane.gone);
    }

    void reset() {
        lanes.values().forEach(Lane::reset);
    }

    @Override
    public void close() {
        closed = true;
        long end = System.nanoTime() + timeouts.flush().toNanos();
        int lost = 0;
        for (Lane lane : lanes.values()) {
            lost += lane.finish(end);
        }
        client.shutdownNow();
        if (lost > 0) {
            logger.warn("{} Discord messages were not sent before the shutdown", lost);
        }
    }

    private final class Lane {

        private final Deque<Job> waiting = new ArrayDeque<>();
        private final Set<String> refusals = new HashSet<>();
        private Thread worker;
        private boolean busy;
        private boolean overflowing;
        private volatile boolean gone;
        private volatile Instant next = Instant.MIN;

        private synchronized void add(Job job) {
            if (waiting.size() >= MAX_WAITING) {
                if (!overflowing) {
                    overflowing = true;
                    logger.warn("More than {} Discord messages wait for the webhook {}, new ones are dropped",
                            MAX_WAITING, job.webhook().name());
                }
                job.result().complete(Result.of(Outcome.FAILED));
                return;
            }
            waiting.add(job);
            if (worker == null) {
                worker = Thread.ofVirtual().name("prismarin-discord-" + job.webhook().name()).start(this::work);
            }
        }

        private synchronized void reset() {
            gone = false;
            refusals.clear();
        }

        private synchronized Job take() {
            Job job = waiting.poll();
            busy = job != null;
            if (job == null) {
                worker = null;
                overflowing = false;
                notifyAll();
            }
            return job;
        }

        private synchronized int finish(long end) {
            boolean interrupted = false;
            while (worker != null && !interrupted) {
                long left = TimeUnit.NANOSECONDS.toMillis(end - System.nanoTime());
                if (left <= 0L) {
                    break;
                }
                try {
                    wait(left);
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
            int lost = waiting.size() + (worker != null && busy ? 1 : 0);
            waiting.forEach(job -> job.result().complete(Result.of(Outcome.FAILED)));
            waiting.clear();
            if (worker != null) {
                worker.interrupt();
            }
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
            return lost;
        }

        private void work() {
            for (Job job = take(); job != null; job = take()) {
                Result result;
                try {
                    result = deliver(job);
                } catch (InterruptedException e) {
                    result = Result.of(Outcome.FAILED);
                } catch (RuntimeException e) {
                    logger.warn("The Discord message {} could not be sent ({})", job.entry(),
                            e.getClass().getSimpleName());
                    result = Result.of(Outcome.FAILED);
                }
                job.result().complete(result);
            }
        }

        private Result deliver(Job job) throws InterruptedException {
            if (!wanted(job)) {
                return Result.of(Outcome.SKIPPED);
            }
            String problem = "";
            for (int attempt = 1; attempt <= TRIES; attempt++) {
                if (gone) {
                    return Result.of(Outcome.GONE);
                }
                awaitTurn();
                HttpResponse<String> response;
                try {
                    response = post(job);
                } catch (IOException e) {
                    problem = e.getClass().getSimpleName();
                    if (delivered(e)) {
                        break;
                    }
                    next = clock.instant().plus(RETRY);
                    continue;
                }
                int status = response.statusCode();
                if (status / 100 == 2) {
                    limits(response.headers());
                    return Result.of(Outcome.SENT);
                }
                if (status == 401 || status == 404) {
                    return gone(job, status);
                }
                if (status != 429 && status < 500) {
                    return refused(job, response);
                }
                problem = "HTTP " + status;
                next = clock.instant().plus(status == 429 ? retryAfter(response) : RETRY);
            }
            logger.warn("Discord did not confirm the message {} for the webhook {} ({})", job.entry(),
                    job.webhook().name(), problem);
            return Result.of(Outcome.FAILED);
        }

        private Result gone(Job job, int status) {
            gone = true;
            logger.warn("Discord does not know the webhook {} any more (HTTP {}). Nothing is sent to it until"
                    + " {} has a new address and /prismarinproxy reload ran", job.webhook().name(), status,
                    DiscordSettings.FILE_NAME);
            return Result.of(Outcome.GONE);
        }

        private Result refused(Job job, HttpResponse<String> response) {
            String detail = DiscordText.cut(job.webhook().redact(error(response)), MAX_ERROR);
            boolean first;
            synchronized (this) {
                first = refusals.add(job.entry() + " " + detail);
            }
            if (first) {
                logger.warn("Discord refused the message {} for the webhook {}: {}", job.entry(),
                        job.webhook().name(), detail);
            }
            return new Result(Outcome.REFUSED, detail);
        }

        private void awaitTurn() throws InterruptedException {
            Instant now = clock.instant();
            if (next.isAfter(now)) {
                pause.sleep(Duration.between(now, next));
            }
        }

        private void limits(HttpHeaders headers) {
            if (headers.firstValue("X-RateLimit-Remaining").filter("0"::equals).isPresent()) {
                headers.firstValue("X-RateLimit-Reset-After").flatMap(DiscordSender::seconds)
                        .ifPresent(wait -> next = clock.instant().plus(wait));
            }
        }
    }

    private static boolean wanted(Job job) throws InterruptedException {
        try {
            return Boolean.TRUE.equals(job.wanted().get());
        } catch (ExecutionException e) {
            return true;
        }
    }

    private HttpResponse<String> post(Job job) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(job.webhook().confirmed())
                .timeout(timeouts.answer())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(job.body().toString()))
                .build();
        CompletableFuture<HttpResponse<String>> answer = client.sendAsync(request,
                HttpResponse.BodyHandlers.ofString());
        try {
            return answer.get(timeouts.connect().plus(timeouts.answer()).toMillis(), TimeUnit.MILLISECONDS);
        } catch (ExecutionException e) {
            throw e.getCause() instanceof IOException cause ? cause : new IOException(
                    e.getCause().getClass().getSimpleName());
        } catch (TimeoutException e) {
            answer.cancel(true);
            throw new HttpTimeoutException("no complete answer");
        } catch (InterruptedException e) {
            answer.cancel(true);
            throw e;
        }
    }

    // After a timeout or a broken connection Discord may already show the message, a second try could double it.
    private static boolean delivered(IOException error) {
        return !(error instanceof ConnectException || error instanceof HttpConnectTimeoutException
                || error instanceof SSLHandshakeException);
    }

    private static Duration retryAfter(HttpResponse<String> response) {
        return json(response.body()).filter(body -> body.has("retry_after"))
                .flatMap(body -> seconds(body.get("retry_after").toString()))
                .or(() -> response.headers().firstValue("Retry-After").flatMap(DiscordSender::seconds))
                .orElse(RETRY);
    }

    private static Optional<Duration> seconds(String text) {
        try {
            double seconds = Double.parseDouble(text.strip());
            if (!Double.isFinite(seconds) || seconds < 0D) {
                return Optional.empty();
            }
            Duration wait = Duration.ofMillis((long) Math.ceil(Math.min(seconds, LONGEST_WAIT.toSeconds()) * 1000D));
            return Optional.of(wait);
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    private static String error(HttpResponse<String> response) {
        List<String> parts = new ArrayList<>();
        parts.add("HTTP " + response.statusCode());
        json(response.body()).ifPresent(body -> {
            if (body.has("message") && body.get("message").isJsonPrimitive()) {
                parts.add(body.get("message").getAsString());
            }
            if (body.has("errors")) {
                details(body.get("errors"), "", parts);
            }
        });
        return DiscordText.withoutControls(String.join(", ", parts)).replace('\n', ' ').replace('\t', ' ');
    }

    private static void details(JsonElement errors, String path, List<String> parts) {
        if (!errors.isJsonObject()) {
            return;
        }
        errors.getAsJsonObject().entrySet().forEach(entry -> {
            if (!entry.getKey().equals(ERRORS)) {
                details(entry.getValue(), path.isEmpty() ? entry.getKey() : path + "." + entry.getKey(), parts);
            } else if (entry.getValue().isJsonArray()) {
                entry.getValue().getAsJsonArray().forEach(problem -> {
                    if (problem.isJsonObject() && problem.getAsJsonObject().has("message")) {
                        parts.add(path + ": " + problem.getAsJsonObject().get("message").getAsString());
                    }
                });
            }
        });
    }

    private static Optional<JsonObject> json(String body) {
        try {
            JsonElement found = JsonParser.parseString(body == null ? "" : body);
            return found.isJsonObject() ? Optional.of(found.getAsJsonObject()) : Optional.empty();
        } catch (JsonParseException e) {
            return Optional.empty();
        }
    }
}

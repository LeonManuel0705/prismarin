// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;

final class FakeDiscord implements AutoCloseable {

    static final String TOKEN = "sEcReT-tOkEn_0123456789abcdefghijklmnopqrstuvwxyz";

    record Request(String path, String query, JsonObject body) {

        String content() {
            return body.has("content") ? body.get("content").getAsString() : null;
        }
    }

    record Reply(int status, String body, Map<String, String> headers) {

        static Reply of(int status) {
            return new Reply(status, "", Map.of());
        }

        static Reply of(int status, String body) {
            return new Reply(status, body, Map.of());
        }
    }

    private final HttpServer server;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final Queue<Reply> replies = new ConcurrentLinkedQueue<>();
    private final List<Request> requests = new CopyOnWriteArrayList<>();
    private volatile Reply always = Reply.of(200, "{}");
    private volatile boolean hanging;

    FakeDiscord() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        server.setExecutor(executor);
        server.createContext("/", this::answer);
        server.start();
    }

    private void answer(HttpExchange exchange) throws IOException {
        URI uri = exchange.getRequestURI();
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        requests.add(new Request(uri.getPath(), uri.getQuery(), JsonParser.parseString(body).getAsJsonObject()));
        if (hanging) {
            return;
        }
        Reply next = replies.poll();
        Reply reply = next == null ? always : next;
        reply.headers().forEach((name, value) -> exchange.getResponseHeaders().add(name, value));
        byte[] bytes = reply.body().getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(reply.status(), bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) {
            exchange.getResponseBody().write(bytes);
        }
        exchange.close();
    }

    String url(String id) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/api/webhooks/" + id + "/" + TOKEN;
    }

    DiscordWebhook webhook(String name) {
        return DiscordWebhook.parse(name, url(name), FakeDiscord::accepts).orElseThrow();
    }

    static boolean accepts(URI uri) {
        return "http".equals(uri.getScheme()) && "127.0.0.1".equals(uri.getHost());
    }

    void next(Reply... scripted) {
        replies.addAll(List.of(scripted));
    }

    void always(Reply reply) {
        always = reply;
    }

    void hang() {
        hanging = true;
    }

    List<Request> requests() {
        return List.copyOf(requests);
    }

    List<String> contents() {
        return requests.stream().map(Request::content).toList();
    }

    void awaitRequests(int count) {
        await(() -> requests.size() >= count);
    }

    static void await(BooleanSupplier condition) {
        long end = System.nanoTime() + 10_000_000_000L;
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > end) {
                throw new AssertionError("nothing happened within ten seconds");
            }
            Thread.onSpinWait();
            try {
                Thread.sleep(5L);
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
        }
    }

    @Override
    public void close() {
        server.stop(0);
        executor.shutdownNow();
    }
}

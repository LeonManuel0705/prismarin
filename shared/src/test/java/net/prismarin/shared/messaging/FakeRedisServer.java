// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.messaging;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

final class FakeRedisServer implements AutoCloseable {

    static final String HOST = "127.0.0.1";

    final List<String> published = new CopyOnWriteArrayList<>();
    volatile boolean silent;
    volatile boolean refusing;

    final Set<Socket> subscribed = ConcurrentHashMap.newKeySet();

    private final Set<Socket> clients = ConcurrentHashMap.newKeySet();
    private final Set<Socket> forgotten = ConcurrentHashMap.newKeySet();
    private final int port;
    private volatile ServerSocket server;

    FakeRedisServer() {
        this.server = listen(0);
        this.port = server.getLocalPort();
        accept(server);
    }

    int port() {
        return port;
    }

    void stop() {
        try {
            server.close();
            for (Socket client : clients) {
                client.close();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // Like a host that lost power: its connections stay open for the other side, but nothing answers on them again.
    void forgetConnections() {
        forgotten.addAll(clients);
    }

    void push(String channel, String message) throws IOException {
        for (Socket client : subscribed) {
            if (!forgotten.contains(client)) {
                write(client, "*3\r\n" + bulk("message") + bulk(channel) + bulk(message));
            }
        }
    }

    void start() {
        server = listenAgain();
        accept(server);
    }

    @Override
    public void close() {
        stop();
    }

    // Another program may have been given the port in the meantime, usually for a moment.
    private ServerSocket listenAgain() {
        for (int attempt = 1; ; attempt++) {
            try {
                return listen(port);
            } catch (UncheckedIOException e) {
                if (attempt == 50) {
                    throw e;
                }
                try {
                    Thread.sleep(100L);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
    }

    private static ServerSocket listen(int port) {
        try {
            ServerSocket socket = new ServerSocket();
            socket.setReuseAddress(true);
            socket.bind(new InetSocketAddress(InetAddress.getByName(HOST), port));
            return socket;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void accept(ServerSocket socket) {
        Thread.ofVirtual().start(() -> {
            while (!socket.isClosed()) {
                try {
                    Socket client = socket.accept();
                    clients.add(client);
                    if (socket.isClosed()) {
                        client.close();
                    }
                    Thread.ofVirtual().start(() -> serve(client));
                } catch (IOException e) {
                    return;
                }
            }
        });
    }

    private void serve(Socket client) {
        try (client) {
            InputStream in = new BufferedInputStream(client.getInputStream());
            for (List<String> command = read(in); command != null; command = read(in)) {
                if (!silent && !forgotten.contains(client)) {
                    answer(client, command);
                }
            }
        } catch (IOException e) {
            return;
        } finally {
            clients.remove(client);
            subscribed.remove(client);
        }
    }

    private void answer(Socket client, List<String> command) throws IOException {
        if (refusing) {
            write(client, "-ERR refused\r\n");
            return;
        }
        switch (command.getFirst().toUpperCase(Locale.ROOT)) {
            case "PING" -> write(client, subscribed.contains(client)
                    ? "*2\r\n" + bulk("pong") + bulk("") : "+PONG\r\n");
            case "SUBSCRIBE" -> {
                write(client, "*3\r\n" + bulk("subscribe") + bulk(command.get(1)) + ":1\r\n");
                subscribed.add(client);
            }
            case "PUBLISH" -> {
                published.add(command.get(2));
                write(client, ":1\r\n");
            }
            default -> write(client, "-ERR unknown command\r\n");
        }
    }

    private static String bulk(String text) {
        return "$" + text.getBytes(StandardCharsets.UTF_8).length + "\r\n" + text + "\r\n";
    }

    private static void write(Socket client, String answer) throws IOException {
        client.getOutputStream().write(answer.getBytes(StandardCharsets.UTF_8));
    }

    private static List<String> read(InputStream in) throws IOException {
        String head = line(in);
        if (head == null) {
            return null;
        }
        List<String> command = new ArrayList<>();
        for (int left = Integer.parseInt(head.substring(1)); left > 0; left--) {
            int length = Integer.parseInt(line(in).substring(1));
            command.add(new String(in.readNBytes(length), StandardCharsets.UTF_8));
            in.skipNBytes(2);
        }
        return command;
    }

    private static String line(InputStream in) throws IOException {
        StringBuilder line = new StringBuilder();
        for (int next = in.read(); next != '\r'; next = in.read()) {
            if (next < 0) {
                return null;
            }
            line.append((char) next);
        }
        in.skipNBytes(1);
        return line.toString();
    }
}

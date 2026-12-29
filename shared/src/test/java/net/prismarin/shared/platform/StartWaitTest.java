// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import javax.net.ssl.SSLHandshakeException;
import net.prismarin.api.brand.Branding;
import net.prismarin.api.economy.Currency;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.config.SqlSettings;
import net.prismarin.shared.messaging.MessageBusFactory;
import net.prismarin.shared.storage.ProfileStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StartWaitTest {

    private static final String HOST = "127.0.0.1";
    private static final StartWait WAIT = new StartWait(Duration.ofSeconds(20), Duration.ofMillis(20));

    @TempDir
    Path directory;

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName(HOST))) {
            return socket.getLocalPort();
        }
    }

    private static RuntimeException refused() {
        return new IllegalStateException("no pool", new ConnectException("Connection refused"));
    }

    private static CoreConfig config(boolean redis, int port) {
        SqlSettings sql = new SqlSettings(HOST, port, "prismarin", "prismarin", "", 2, Map.of(), "prismarin.db");
        return new CoreConfig("test", redis ? CoreConfig.StorageMode.LOCAL : CoreConfig.StorageMode.MYSQL, "", "",
                redis, HOST, port, "", "en", Branding.DEFAULT, List.of(Currency.COINS), Currency.COINS, Map.of(),
                Map.of(), true, sql);
    }

    private static Thread serve(int port, long delayMillis, int emptyConnections, String answer) {
        return Thread.ofVirtual().start(() -> {
            try {
                Thread.sleep(delayMillis);
                try (ServerSocket server = new ServerSocket(port, 50, InetAddress.getByName(HOST))) {
                    for (int i = 0; ; i++) {
                        try (Socket client = server.accept()) {
                            if (i >= emptyConnections) {
                                client.getOutputStream().write(answer.getBytes());
                                client.getOutputStream().flush();
                            }
                        }
                    }
                }
            } catch (IOException | InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        });
    }

    @Test
    void aWorkingStartOpensOnceAndAsksNothing() {
        AtomicInteger opened = new AtomicInteger();

        assertEquals(1, WAIT.database("host.invalid", 1, opened::incrementAndGet));
        assertEquals(1, opened.get());
    }

    @Test
    void theStartGoesOnOnceTheServerAnswers() throws Exception {
        int port = freePort();
        AtomicInteger attempts = new AtomicInteger();
        Supplier<String> opener = () -> {
            if (attempts.incrementAndGet() == 1) {
                throw refused();
            }
            return "open";
        };
        Thread server = serve(port, 300L, 0, "J");
        try {
            assertEquals("open", assertTimeoutPreemptively(Duration.ofSeconds(15),
                    () -> WAIT.database(HOST, port, opener)));
        } finally {
            server.interrupt();
        }
        assertEquals(2, attempts.get());
    }

    @Test
    void anOpenPortWithoutAServerBehindItIsNoAnswer() throws Exception {
        int port = freePort();
        AtomicInteger attempts = new AtomicInteger();
        Thread server = serve(port, 0L, 6, "+PONG\r\n");
        try {
            assertEquals("open", assertTimeoutPreemptively(Duration.ofSeconds(15), () -> WAIT.redis(HOST, port, () -> {
                if (attempts.incrementAndGet() == 1) {
                    throw refused();
                }
                return "open";
            })));
        } finally {
            server.interrupt();
        }
        assertEquals(2, attempts.get());
    }

    @Test
    void afterTheLimitTheFirstReasonIsThrown() throws Exception {
        int port = freePort();
        RuntimeException reason = refused();
        StartWait brief = new StartWait(Duration.ofMillis(200), Duration.ofMillis(20));

        RuntimeException thrown = assertTimeoutPreemptively(Duration.ofSeconds(15),
                () -> assertThrows(RuntimeException.class, () -> brief.database(HOST, port, () -> {
                    throw reason;
                })));

        assertSame(reason, thrown.getCause());
        assertTrue(thrown instanceof StartFailure);
        assertTrue(thrown.getMessage().startsWith("The database at " + HOST + ":" + port + " cannot be reached ("),
                thrown.getMessage());
    }

    @Test
    void aServerThatAnswersButRefusesIsTriedOnlyAFewTimes() throws Exception {
        int port = freePort();
        AtomicInteger attempts = new AtomicInteger();
        Thread server = serve(port, 0L, 0, "J");
        try {
            assertTimeoutPreemptively(Duration.ofSeconds(15),
                    () -> assertThrows(RuntimeException.class, () -> WAIT.database(HOST, port, () -> {
                        attempts.incrementAndGet();
                        throw refused();
                    })));
        } finally {
            server.interrupt();
        }
        assertEquals(5, attempts.get());
    }

    @Test
    void wrongSettingsFailAtOnce() {
        AtomicInteger attempts = new AtomicInteger();

        assertThrows(IllegalStateException.class, () -> WAIT.database(HOST, 1, () -> {
            attempts.incrementAndGet();
            throw new IllegalStateException("Access denied for user 'prismarin'");
        }));
        assertEquals(1, attempts.get());
    }

    @Test
    void anInterruptEndsTheWait() throws Exception {
        int port = freePort();
        Thread.currentThread().interrupt();

        assertThrows(IllegalStateException.class, () -> WAIT.database(HOST, port, () -> {
            throw refused();
        }));
        assertTrue(Thread.interrupted());
    }

    @Test
    void onlyFailedConnectionsCount() {
        assertNotNull(StartWait.connectionFailure(refused()));
        assertNull(StartWait.connectionFailure(new IllegalStateException("Unknown database 'prismarin'")));
        assertNull(StartWait.connectionFailure(new IllegalStateException(new IOException("handshake",
                new SSLHandshakeException("self signed certificate")))));
    }

    @Test
    void nobodyListeningIsNoAnswer() throws Exception {
        assertFalse(StartWait.answers(HOST, freePort(), new byte[0]));
    }

    @Test
    void theDriversReportAClosedPortAsAFailedConnection() throws Exception {
        int port = freePort();

        RuntimeException database = assertThrows(RuntimeException.class,
                () -> ProfileStorage.create(config(false, port), directory));
        RuntimeException redis = assertThrows(RuntimeException.class,
                () -> MessageBusFactory.create(config(true, port)));

        assertNotNull(StartWait.connectionFailure(database), () -> "database: " + database);
        assertNotNull(StartWait.connectionFailure(redis), () -> "redis: " + redis);
    }

    @Test
    void aRefusedLoginIsNamed() {
        RuntimeException refused = new IllegalStateException(new SQLException(
                "Access denied for user 'prismarin'@'localhost' (using password: YES)", "28000", 1045));

        StartFailure failure = assertThrows(StartFailure.class, () -> WAIT.database(HOST, 3306, () -> {
            throw refused;
        }));

        assertEquals("The database at " + HOST + ":3306 refuses the login: Access denied for user"
                + " 'prismarin'@'localhost' (using password: YES).", failure.getMessage());
        assertSame(failure, StartFailure.in(new RuntimeException(failure)).orElseThrow());
        assertEquals(Optional.empty(), StartFailure.in(refused));
    }
}

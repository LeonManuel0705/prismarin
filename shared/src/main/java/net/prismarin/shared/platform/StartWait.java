// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.platform;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.net.ssl.SSLException;

final class StartWait {

    // The tests set the property, a real minute for every failed start would add up to a quarter of an hour.
    static final Duration LIMIT = Duration.ofSeconds(Long.getLong("prismarin.start-wait", 60L));
    static final Duration PAUSE = Duration.ofSeconds(1);

    private static final Logger LOGGER = Logger.getLogger(StartWait.class.getName());
    private static final int PROBE_TIMEOUT_MILLIS = 2000;
    private static final int MAX_CAUSES = 16;
    private static final int MAX_ATTEMPTS = 5;
    private static final Set<Integer> REFUSALS = Set.of(1044, 1045, 1049);
    private static final byte[] NOTHING = new byte[0];
    private static final byte[] PING = "PING\r\n".getBytes(StandardCharsets.US_ASCII);

    private final Duration limit;
    private final Duration pause;

    StartWait(Duration limit, Duration pause) {
        this.limit = limit;
        this.pause = pause;
    }

    <T> T database(String host, int port, Supplier<T> opener) {
        return open("The database", host, port, NOTHING, opener);
    }

    <T> T redis(String host, int port, Supplier<T> opener) {
        return open("Redis", host, port, PING, opener);
    }

    private <T> T open(String name, String host, int port, byte[] greeting, Supplier<T> opener) {
        long begin = System.nanoTime();
        for (int attempt = 1; ; attempt++) {
            try {
                T opened = opener.get();
                if (attempt > 1) {
                    LOGGER.log(Level.INFO, "{0} at {1} answers after {2} s, the start goes on.",
                            new Object[] {name, address(host, port), String.valueOf(elapsed(begin).toSeconds())});
                }
                return opened;
            } catch (RuntimeException e) {
                IOException cause = connectionFailure(e);
                if (cause == null) {
                    throw refusal(e).<RuntimeException>map(reason -> new StartFailure(name + " at "
                            + address(host, port) + " refuses the login: " + reason + ".", e)).orElse(e);
                }
                if (attempt == MAX_ATTEMPTS || elapsed(begin).compareTo(limit) >= 0) {
                    throw silence(name, host, port, cause, e);
                }
                if (attempt == 1) {
                    LOGGER.log(Level.WARNING, "{0} at {1} cannot be reached yet ({2}). PRISMARIN waits up to {3} s for it.",
                            new Object[] {name, address(host, port), describe(cause), String.valueOf(limit.toSeconds())});
                }
                do {
                    if (elapsed(begin).compareTo(limit) >= 0 || !sleep()) {
                        throw silence(name, host, port, cause, e);
                    }
                } while (!answers(host, port, greeting));
            }
        }
    }

    private static StartFailure silence(String name, String host, int port, IOException cause, RuntimeException e) {
        return new StartFailure(name + " at " + address(host, port) + " cannot be reached (" + describe(cause)
                + "). Check that it runs and that host and port in config.yml are right.", e);
    }

    // A wrong user, password or database name. The driver names the user, never the password.
    static Optional<String> refusal(Throwable failure) {
        Throwable cause = failure;
        for (int depth = 0; cause != null && depth < MAX_CAUSES; depth++) {
            if (cause instanceof SQLException e && e.getMessage() != null && REFUSALS.contains(e.getErrorCode())) {
                return Optional.of(e.getMessage().strip());
            }
            cause = cause.getCause();
        }
        return Optional.empty();
    }

    // MySQL and MariaDB speak first, Redis answers a ping. A forwarded port, of Docker for example, takes the
    // connection before the server behind it is up, so an open port alone says nothing.
    static boolean answers(String host, int port, byte[] greeting) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), PROBE_TIMEOUT_MILLIS);
            socket.setSoTimeout(PROBE_TIMEOUT_MILLIS);
            socket.getOutputStream().write(greeting);
            socket.getOutputStream().flush();
            return socket.getInputStream().read() >= 0;
        } catch (IOException e) {
            return false;
        }
    }

    static IOException connectionFailure(Throwable failure) {
        IOException found = null;
        Throwable cause = failure;
        for (int depth = 0; cause != null && depth < MAX_CAUSES; depth++) {
            if (cause instanceof SSLException) {
                return null;
            }
            if (cause instanceof IOException e) {
                found = e;
            }
            cause = cause.getCause();
        }
        return found;
    }

    private boolean sleep() {
        try {
            Thread.sleep(pause);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static Duration elapsed(long begin) {
        return Duration.ofNanos(System.nanoTime() - begin);
    }

    private static String address(String host, int port) {
        return host + ":" + port;
    }

    private static String describe(IOException cause) {
        String message = cause.getMessage();
        return message == null || message.isBlank() ? cause.getClass().getSimpleName()
                : cause.getClass().getSimpleName() + ": " + message.strip();
    }
}

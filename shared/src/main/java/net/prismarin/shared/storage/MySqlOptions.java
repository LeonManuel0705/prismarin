// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.storage;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import net.prismarin.shared.config.SqlSettings;

final class MySqlOptions {

    private static final String SSL_MODE = "sslMode";
    private static final String PUBLIC_KEY = "allowPublicKeyRetrieval";
    private static final Set<String> TLS_OPTIONS = Set.of("sslmode", "usessl", "trustservercertificate",
            "disablesslhostnameverification", "serversslcert", "truststore", "keystore");
    // The driver waits forever for an answer by default. A database that vanishes without a word would hold every
    // connection of the pool, and nothing could be saved until the next restart.
    private static final Map<String, String> TIMEOUTS = Map.of("connectTimeout", "10000", "socketTimeout", "60000");
    private static final Pattern LOOPBACK = Pattern.compile("localhost|127(\\.\\d{1,3}){3}|\\[?::1]?",
            Pattern.CASE_INSENSITIVE);
    private static final int MAX_CAUSES = 16;

    private MySqlOptions() {
        throw new AssertionError();
    }

    // Connector/J checks TLS certificates by default. MySQL 8 comes with a self signed one and MariaDB before 11.4
    // with none, so a database on the same machine would refuse the default config. Its traffic never leaves the host.
    static Map<String, String> of(SqlSettings settings) {
        Map<String, String> options = new LinkedHashMap<>(settings.properties());
        TIMEOUTS.forEach((option, millis) -> {
            if (options.keySet().stream().noneMatch(option::equalsIgnoreCase)) {
                options.put(option, millis);
            }
        });
        if (loopback(settings.host()) && options.keySet().stream()
                .noneMatch(option -> TLS_OPTIONS.contains(option.toLowerCase(Locale.ROOT)))) {
            options.put(SSL_MODE, "disable");
            if (options.keySet().stream().noneMatch(PUBLIC_KEY::equalsIgnoreCase)) {
                options.put(PUBLIC_KEY, "true");
            }
        }
        return options;
    }

    static boolean loopback(String host) {
        return LOOPBACK.matcher(host.strip()).matches();
    }

    static RuntimeException explain(SqlSettings settings, RuntimeException failure) {
        String advice = advice(failure);
        return advice.isEmpty() ? failure : new StorageException("The database at " + settings.host() + ":"
                + settings.port() + " refused the connection. " + advice, failure);
    }

    private static String advice(Throwable failure) {
        Throwable cause = failure;
        for (int depth = 0; cause != null && depth < MAX_CAUSES; depth++) {
            String message = cause.getMessage() == null ? "" : cause.getMessage().toLowerCase(Locale.ROOT);
            if (message.contains("ssl not enabled in the server")) {
                return "It has no TLS: set storage.mysql.properties.sslMode to disable in config.yml, for MySQL 8 also"
                        + " allowPublicKeyRetrieval to true.";
            }
            if (message.contains("rsa public key is not available")) {
                return "Set storage.mysql.properties.allowPublicKeyRetrieval to true in config.yml.";
            }
            if (message.contains("self signed") || message.contains("self-signed")
                    || message.contains("certification path") || message.contains("certificate")) {
                return "Its TLS certificate cannot be checked: set storage.mysql.properties.sslMode to trust in"
                        + " config.yml.";
            }
            if (message.contains("insecure transport")) {
                return "It only takes TLS: set storage.mysql.properties.sslMode to trust in config.yml.";
            }
            cause = cause.getCause();
        }
        return "";
    }
}

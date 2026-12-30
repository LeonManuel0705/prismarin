// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import net.prismarin.shared.config.SqlSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class MySqlOptionsTest {

    private static SqlSettings settings(String host, Map<String, String> properties) {
        return new SqlSettings(host, 3306, "prismarin", "prismarin", "secret", 8, properties, "prismarin.db");
    }

    @ParameterizedTest
    @ValueSource(strings = {"localhost", "LocalHost", "127.0.0.1", "127.1.2.3", "::1", "[::1]"})
    void aDatabaseOnThisMachineNeedsNoTls(String host) {
        assertEquals(Map.of("sslMode", "disable", "allowPublicKeyRetrieval", "true"),
                withoutTimeouts(settings(host, Map.of())));
    }

    @ParameterizedTest
    @ValueSource(strings = {"db.example.com", "10.0.0.5", "localhost.example.com", "1270.0.0.1", "mysql"})
    void aDatabaseElsewhereKeepsTheCertificateCheck(String host) {
        assertEquals(Map.of(), withoutTimeouts(settings(host, Map.of())));
    }

    @Test
    void optionsFromTheConfigWin() {
        assertEquals(Map.of("sslmode", "verify-full"),
                withoutTimeouts(settings("localhost", Map.of("sslmode", "verify-full"))));
        assertEquals(Map.of("useSsl", "true"), withoutTimeouts(settings("localhost", Map.of("useSsl", "true"))));
        assertEquals(Map.of("sslMode", "disable", "AllowPublicKeyRetrieval", "false"),
                withoutTimeouts(settings("localhost", Map.of("AllowPublicKeyRetrieval", "false"))));
        assertEquals("100", MySqlOptions.of(settings("localhost", Map.of("connectTimeout", "100")))
                .get("connectTimeout"));
        assertFalse(MySqlOptions.of(settings("localhost", Map.of("sockettimeout", "0"))).containsKey("socketTimeout"));
    }

    @Test
    void aDatabaseThatStopsAnsweringIsGivenUp() {
        Map<String, String> options = MySqlOptions.of(settings("db.example.com", Map.of()));

        assertEquals("10000", options.get("connectTimeout"));
        assertEquals("60000", options.get("socketTimeout"));
    }

    private static Map<String, String> withoutTimeouts(SqlSettings settings) {
        Map<String, String> options = new HashMap<>(MySqlOptions.of(settings));
        assertNotNull(options.remove("connectTimeout"));
        assertNotNull(options.remove("socketTimeout"));
        return options;
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ssl not enabled in the server|sslMode to disable",
            "RSA public key is not available client side|allowPublicKeyRetrieval to true",
            "Cannot use authentication plugin caching_sha2_password with a Self signed certificates|sslMode to trust",
            "unable to find valid certification path to requested target|sslMode to trust",
            "Connections using insecure transport are prohibited|sslMode to trust"})
    void aRefusedConnectionNamesTheOption(String message, String advice) {
        RuntimeException failure = new IllegalStateException("pool", new RuntimeException(message));

        RuntimeException explained = MySqlOptions.explain(settings("db.example.com", Map.of()), failure);

        assertTrue(explained.getMessage().contains("db.example.com:3306"));
        assertTrue(explained.getMessage().contains(advice), explained.getMessage());
        assertSame(failure, explained.getCause());
    }

    @Test
    void otherFailuresStayAsTheyAre() {
        RuntimeException failure = new IllegalStateException("Access denied for user 'prismarin'");

        assertSame(failure, MySqlOptions.explain(settings("localhost", Map.of()), failure));
        assertFalse(MySqlOptions.loopback("128.0.0.1"));
    }
}

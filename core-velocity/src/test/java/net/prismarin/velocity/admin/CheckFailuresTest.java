// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;

class CheckFailuresTest {

    private static final String CAUSE = "java.lang.IllegalStateException: Connection refused";

    private final RuntimeException refused = new IllegalStateException("Connection refused");
    private final Deque<Runnable> minutes = new ArrayDeque<>();
    private final List<List<Object>> warnings = new ArrayList<>();
    private final Logger logger = mock(Logger.class);
    private final CheckFailures failures = new CheckFailures(logger, minutes::add);

    @BeforeEach
    void setUp() {
        doAnswer(call -> warnings.add(Arrays.asList(call.getArguments()).subList(1, 5)))
                .when(logger).warn(anyString(), any(Object[].class));
    }

    @Test
    void theFirstFailureIsLoggedAtOnceWithNameAndCause() {
        failures.login("Steve", new CompletionException(refused));

        assertEquals(List.of(List.of("Steve", CAUSE, 1, 0)), warnings);
    }

    @Test
    void theCauseIsOneLineAndTheInnermostOne() {
        assertEquals("java.io.IOException: Communications link failure", CheckFailures.cause(new CompletionException(
                new IllegalStateException("Query failed", new IOException("Communications link failure\n\nThe last "
                        + "packet was sent 5 ms ago")))));
        assertEquals("the storage did not answer in time", CheckFailures.cause(new TimeoutException()));
        assertEquals("java.util.concurrent.TimeoutException: pool empty",
                CheckFailures.cause(new TimeoutException("pool empty")));
    }

    @Test
    void theRestOfTheMinuteBecomesOneWarningWithItsNumbers() {
        failures.login("Steve", refused);
        failures.serverSwitch("Steve", refused);
        failures.login("Alex", refused);
        failures.login("Kai", refused);
        assertEquals(1, warnings.size());

        minutes.remove().run();

        assertEquals(List.of(List.of("Steve", CAUSE, 1, 0), List.of("Kai", CAUSE, 2, 1)), warnings);
        failures.login("Mia", refused);
        assertEquals(2, warnings.size());
    }

    @Test
    void aQuietMinuteLogsNothingAndTheNextFailureCountsAgain() {
        failures.login("Steve", refused);
        minutes.remove().run();
        assertEquals(1, warnings.size());
        assertEquals(0, minutes.size());

        failures.serverSwitch("Alex", refused);

        assertEquals(List.of("Alex", CAUSE, 0, 1), warnings.getLast());
    }
}

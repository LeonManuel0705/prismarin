// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.proxy.Player;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import net.prismarin.api.moderation.Punishment;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LoginCheckTest {

    private static final Duration PAUSE = Duration.ofMillis(50);
    private static final Duration DENIED = Duration.ofMillis(100);

    private final CheckFailures failures = mock(CheckFailures.class);
    private final Player steve = mock(Player.class);
    private final Optional<Punishment> ban = Optional.of(mock(Punishment.class));
    private final Deque<CompletableFuture<Optional<Punishment>>> answers = new ArrayDeque<>();

    @BeforeEach
    void setUp() {
        when(steve.getUsername()).thenReturn("Steve");
    }

    private LoginCheck limited(Duration login) {
        return new LoginCheck(player -> answers.remove(), failures, Runnable::run,
                new PunishmentLimits(PAUSE, login, DENIED, login, login, login, login));
    }

    private Optional<Punishment> check(Duration limit) {
        return limited(limit).ban(steve).orTimeout(10, TimeUnit.SECONDS).join();
    }

    private void assertUncheckedWithoutATrace(LoginCheck check) {
        assertEquals(Optional.empty(), check.banOfDenied(steve).orTimeout(10, TimeUnit.SECONDS).join());
        assertFalse(check.missed(steve));
        verifyNoInteractions(failures);
    }

    private static CompletableFuture<Optional<Punishment>> down() {
        return CompletableFuture.failedFuture(new IllegalStateException("down"));
    }

    @Test
    void anAnswerNeedsNoSecondTry() {
        answers.addAll(List.of(CompletableFuture.completedFuture(ban), down()));

        assertEquals(ban, check(Duration.ofSeconds(5)));

        assertEquals(1, answers.size());
        verifyNoInteractions(failures);
    }

    @Test
    void theSecondTryAfterThePauseCounts() {
        answers.addAll(List.of(down(), CompletableFuture.completedFuture(ban)));
        long start = System.nanoTime();

        assertEquals(ban, check(Duration.ofSeconds(5)));

        assertTrue(System.nanoTime() - start >= PAUSE.toNanos());
        verifyNoInteractions(failures);
    }

    @Test
    void afterTwoFailuresThePlayerGetsInAndIsRemembered() {
        answers.addAll(List.of(down(), down(), down()));
        LoginCheck check = limited(Duration.ofSeconds(5));

        assertEquals(Optional.empty(), check.ban(steve).orTimeout(10, TimeUnit.SECONDS).join());

        assertEquals(1, answers.size());
        verify(failures).login(eq("Steve"), any());
        assertTrue(check.missed(steve));
        check.madeUpFor(steve);
        assertFalse(check.missed(steve));
    }

    @Test
    void aStorageThatNeverAnswersHoldsTheLoginOnlyUntilTheLimit() {
        answers.add(new CompletableFuture<>());

        assertEquals(Optional.empty(), check(Duration.ofMillis(100)));

        verify(failures).login(eq("Steve"), any(TimeoutException.class));
    }

    @Test
    void aDeniedLoginStillFindsTheBan() {
        answers.add(CompletableFuture.completedFuture(ban));

        assertEquals(ban, limited(Duration.ofSeconds(5)).banOfDenied(steve).join());
    }

    @Test
    void aDeniedLoginHasNoSecondTryAndLeavesNoTrace() {
        answers.addAll(List.of(down(), CompletableFuture.completedFuture(ban)));

        assertUncheckedWithoutATrace(limited(Duration.ofSeconds(5)));

        assertEquals(1, answers.size());
    }

    @Test
    void aStorageThatNeverAnswersHoldsADeniedLoginOnlyShortly() {
        answers.add(new CompletableFuture<>());

        assertUncheckedWithoutATrace(limited(Duration.ofHours(1)));
    }
}

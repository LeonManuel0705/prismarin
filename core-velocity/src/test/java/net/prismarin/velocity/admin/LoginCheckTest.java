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

    private final CheckFailures failures = mock(CheckFailures.class);
    private final Player steve = mock(Player.class);
    private final Optional<Punishment> ban = Optional.of(mock(Punishment.class));
    private final Deque<CompletableFuture<Optional<Punishment>>> answers = new ArrayDeque<>();

    @BeforeEach
    void setUp() {
        when(steve.getUsername()).thenReturn("Steve");
    }

    private Optional<Punishment> check(Duration limit) {
        return new LoginCheck(player -> answers.remove(), failures, Runnable::run, PAUSE, limit).ban(steve)
                .orTimeout(10, TimeUnit.SECONDS).join();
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
        LoginCheck check = new LoginCheck(player -> answers.remove(), failures, Runnable::run, PAUSE,
                Duration.ofSeconds(5));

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
}

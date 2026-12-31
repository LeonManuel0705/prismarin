// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.economy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.prismarin.api.economy.BalanceChangedEvent;
import net.prismarin.api.economy.Currency;
import net.prismarin.api.economy.EconomyResult;
import net.prismarin.api.profile.PlayerProfile;
import net.prismarin.shared.event.SimpleEventBus;
import net.prismarin.shared.storage.ProfileRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class EconomyServiceImplTest {

    @Mock
    private ProfileRepository repository;

    private ExecutorService executor;
    private final SimpleEventBus events = new SimpleEventBus();
    private EconomyServiceImpl service;
    private final UUID uuid = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        executor = Executors.newVirtualThreadPerTaskExecutor();
        service = new EconomyServiceImpl(repository, executor, List.of(Currency.COINS, Currency.GEMS), Currency.COINS,
                events);
    }

    @AfterEach
    void tearDown() {
        executor.shutdown();
    }

    @Test
    void depositDelegatesToAtomicIncrementAllowingNegative() {
        when(repository.incrementCurrency(uuid, Currency.COINS, 100L, true))
                .thenReturn(EconomyResult.success(100L));

        EconomyResult result = service.deposit(uuid, Currency.COINS, 100L).join();

        assertTrue(result.success());
        assertEquals(100L, result.newBalance());
        assertEquals(EconomyResult.FailureReason.NONE, result.failureReason());
        verify(repository).incrementCurrency(uuid, Currency.COINS, 100L, true);
    }

    @Test
    void withdrawMapsInsufficientFunds() {
        when(repository.incrementCurrency(uuid, Currency.GEMS, -50L, false))
                .thenReturn(EconomyResult.failure(EconomyResult.FailureReason.INSUFFICIENT_FUNDS, 10L));

        EconomyResult result = service.withdraw(uuid, Currency.GEMS, 50L).join();

        assertFalse(result.success());
        assertEquals(10L, result.newBalance());
        assertEquals(EconomyResult.FailureReason.INSUFFICIENT_FUNDS, result.failureReason());
    }

    @Test
    void withdrawMapsProfileNotLoaded() {
        when(repository.incrementCurrency(uuid, Currency.COINS, -5L, false))
                .thenReturn(EconomyResult.failure(EconomyResult.FailureReason.PROFILE_NOT_LOADED, 0L));

        EconomyResult result = service.withdraw(uuid, Currency.COINS, 5L).join();

        assertFalse(result.success());
        assertEquals(EconomyResult.FailureReason.PROFILE_NOT_LOADED, result.failureReason());
    }

    @Test
    void setDelegatesToAtomicSet() {
        when(repository.setCurrency(uuid, Currency.COINS, 250L))
                .thenReturn(EconomyResult.success(250L));

        EconomyResult result = service.set(uuid, Currency.COINS, 250L).join();

        assertTrue(result.success());
        assertEquals(250L, result.newBalance());
        verify(repository).setCurrency(uuid, Currency.COINS, 250L);
    }

    @Test
    void setMapsProfileNotLoaded() {
        when(repository.setCurrency(uuid, Currency.GEMS, 5L))
                .thenReturn(EconomyResult.failure(EconomyResult.FailureReason.PROFILE_NOT_LOADED, 0L));

        EconomyResult result = service.set(uuid, Currency.GEMS, 5L).join();

        assertFalse(result.success());
        assertEquals(EconomyResult.FailureReason.PROFILE_NOT_LOADED, result.failureReason());
    }

    @Test
    void negativeAndZeroAmountsAreRejectedBeforeTouchingStorage() {
        assertThrows(IllegalArgumentException.class, () -> service.deposit(uuid, Currency.COINS, -1L));
        assertThrows(IllegalArgumentException.class, () -> service.deposit(uuid, Currency.COINS, 0L));
        assertThrows(IllegalArgumentException.class, () -> service.withdraw(uuid, Currency.GEMS, -20L));
        assertThrows(IllegalArgumentException.class, () -> service.set(uuid, Currency.COINS, -1L));
        verifyNoInteractions(repository);
    }

    @Test
    void balanceReadsFromRepository() {
        PlayerProfile profile = PlayerProfile.create(uuid, "Leon", "de");
        profile.balance(Currency.COINS, 42L);
        when(repository.find(uuid)).thenReturn(Optional.of(profile));

        assertEquals(42L, service.balance(uuid, Currency.COINS).join());
    }

    @Test
    void balanceOfUnknownProfileIsZero() {
        when(repository.find(uuid)).thenReturn(Optional.empty());

        assertEquals(0L, service.balance(uuid, Currency.GEMS).join());
    }

    @Test
    void unknownCurrencyFailsWithoutTouchingStorage() {
        EconomyResult result = service.deposit(uuid, Currency.of("tokens"), 5L).join();

        assertFalse(result.success());
        assertEquals(EconomyResult.FailureReason.UNKNOWN_CURRENCY, result.failureReason());
        verifyNoInteractions(repository);
    }

    @Test
    void successfulTransactionPublishesEvent() {
        List<BalanceChangedEvent> received = new ArrayList<>();
        events.subscribe(BalanceChangedEvent.class, received::add);
        when(repository.incrementCurrency(uuid, Currency.GEMS, -3L, false))
                .thenReturn(EconomyResult.success(9L));

        service.withdraw(uuid, Currency.GEMS, 3L).join();

        assertEquals(List.of(new BalanceChangedEvent(uuid, Currency.GEMS, BalanceChangedEvent.Type.WITHDRAW, 3L, 9L)),
                received);
    }

    @Test
    void onlyABookingWithoutAnAnswerIsUnclear() {
        List<UnclearBookingEvent> unclear = new ArrayList<>();
        events.subscribe(UnclearBookingEvent.class, unclear::add);
        when(repository.incrementCurrency(uuid, Currency.COINS, 5L, true))
                .thenReturn(EconomyResult.success(5L))
                .thenThrow(new IllegalStateException("connection reset"));
        when(repository.incrementCurrency(uuid, Currency.COINS, -5L, false))
                .thenReturn(EconomyResult.failure(EconomyResult.FailureReason.INSUFFICIENT_FUNDS, 0L))
                .thenThrow(new IllegalStateException("connection reset"));
        when(repository.setCurrency(uuid, Currency.COINS, 5L))
                .thenThrow(new IllegalStateException("connection reset"));

        service.deposit(uuid, Currency.COINS, 5L).join();
        service.withdraw(uuid, Currency.COINS, 5L).join();
        assertEquals(List.of(), unclear);

        assertThrows(CompletionException.class, () -> service.deposit(uuid, Currency.COINS, 5L).join());
        assertThrows(CompletionException.class, () -> service.withdraw(uuid, Currency.COINS, 5L).join());
        assertThrows(CompletionException.class, () -> service.set(uuid, Currency.COINS, 5L).join());
        assertEquals(Collections.nCopies(3, new UnclearBookingEvent(uuid)), unclear);
    }

    @Test
    void failedTransactionPublishesNothing() {
        List<BalanceChangedEvent> received = new ArrayList<>();
        events.subscribe(BalanceChangedEvent.class, received::add);
        when(repository.incrementCurrency(uuid, Currency.COINS, -50L, false))
                .thenReturn(EconomyResult.failure(EconomyResult.FailureReason.INSUFFICIENT_FUNDS, 10L));

        service.withdraw(uuid, Currency.COINS, 50L).join();

        assertTrue(received.isEmpty());
    }
}

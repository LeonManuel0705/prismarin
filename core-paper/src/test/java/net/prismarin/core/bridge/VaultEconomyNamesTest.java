// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import net.prismarin.api.Prismarin;
import net.prismarin.api.PrismarinProvider;
import net.prismarin.api.economy.Currency;
import net.prismarin.api.economy.EconomyResult;
import net.prismarin.api.economy.EconomyService;
import net.prismarin.api.profile.PlayerProfile;
import net.prismarin.api.profile.ProfileService;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

class VaultEconomyNamesTest {

    private static final UUID ANNA = UUID.randomUUID();
    private static final UUID BEN = UUID.randomUUID();

    private final ProfileService profiles = mock(ProfileService.class);
    private final EconomyService economy = mock(EconomyService.class);
    private final VaultEconomy vault = new VaultEconomy(new VaultSupport(Logger.getAnonymousLogger()));
    private MockedStatic<Bukkit> bukkit;

    @BeforeEach
    void setUp() {
        Prismarin prismarin = mock(Prismarin.class);
        when(prismarin.profiles()).thenReturn(profiles);
        when(prismarin.economy()).thenReturn(economy);
        when(economy.enabled()).thenReturn(true);
        when(economy.primaryCurrency()).thenReturn(Currency.COINS);
        when(economy.deposit(any(), any(), anyLong()))
                .thenReturn(CompletableFuture.completedFuture(EconomyResult.success(5L)));
        when(profiles.lookup(anyString())).thenReturn(CompletableFuture.completedFuture(Optional.empty()));
        when(profiles.find(any())).thenReturn(CompletableFuture.completedFuture(Optional.empty()));
        PrismarinProvider.register(prismarin);
        bukkit = mockStatic(Bukkit.class);
        bukkit.when(() -> Bukkit.getOfflinePlayer(any(UUID.class))).thenAnswer(call -> player(call.getArgument(0)));
        OfflinePlayer anna = player(ANNA);
        bukkit.when(() -> Bukkit.getOfflinePlayerIfCached("Wolfgang")).thenReturn(anna);
    }

    @AfterEach
    void tearDown() {
        bukkit.close();
        PrismarinProvider.unregister();
    }

    private static OfflinePlayer player(UUID uuid) {
        OfflinePlayer player = mock(OfflinePlayer.class);
        when(player.getUniqueId()).thenReturn(uuid);
        when(player.getName()).thenReturn("Wolfgang");
        return player;
    }

    private void annaHasAProfile() {
        when(profiles.find(ANNA)).thenReturn(CompletableFuture.completedFuture(
                Optional.of(PlayerProfile.create(ANNA, "Anna", "en"))));
    }

    @Test
    void whoWoreTheNameAsANickOnceGetsNoCoins() {
        annaHasAProfile();

        assertFalse(vault.depositPlayer("Wolfgang", 5D).transactionSuccess());
        assertFalse(vault.hasAccount("Wolfgang"));
        verify(economy, never()).deposit(any(), any(), anyLong());
    }

    @Test
    void whoReallyHasTheNameGetsThem() {
        annaHasAProfile();
        when(profiles.lookup("Wolfgang")).thenReturn(CompletableFuture.completedFuture(Optional.of(BEN)));

        assertTrue(vault.depositPlayer("Wolfgang", 5D).transactionSuccess());
        verify(economy).deposit(BEN, Currency.COINS, 5L);
    }

    @Test
    void whoPlayedBeforePrismarinIsStillFound() {
        assertTrue(vault.depositPlayer("Wolfgang", 5D).transactionSuccess());
        verify(economy).deposit(ANNA, Currency.COINS, 5L);
        assertEquals("unknown player", vault.depositPlayer("Nobody", 5D).errorMessage);
        assertEquals("unknown player", vault.depositPlayer((String) null, 5D).errorMessage);
    }

    @Test
    void anAccountDoesNotRenameWhoHasOne() {
        annaHasAProfile();

        assertTrue(vault.createPlayerAccount(player(ANNA)));
        verify(profiles, never()).load(any(), anyString());
    }
}

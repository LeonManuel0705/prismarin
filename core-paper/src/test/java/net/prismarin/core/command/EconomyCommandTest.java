// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.command;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import net.prismarin.api.economy.Currency;
import net.prismarin.api.economy.EconomyService;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.profile.PlayerProfile;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.shared.config.CoreConfig;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

class EconomyCommandTest {

    private static final UUID ANNA = UUID.randomUUID();
    private static final UUID BEN = UUID.randomUUID();

    private final EconomyService economy = mock(EconomyService.class);
    private final ProfileService profiles = mock(ProfileService.class);
    private final LocaleService locale = mock(LocaleService.class);
    private final ConsoleCommandSender console = mock(ConsoleCommandSender.class);
    private MockedStatic<Bukkit> bukkit;
    private EconomyCommand command;

    @BeforeEach
    void setUp() {
        ExecutorService direct = mock(ExecutorService.class);
        doAnswer(call -> {
            call.getArgument(0, Runnable.class).run();
            return null;
        }).when(direct).execute(any());
        CoreConfig config = mock(CoreConfig.class);
        when(config.defaultLocale()).thenReturn("en");
        when(console.hasPermission(anyString())).thenReturn(true);
        when(economy.currencies()).thenReturn(List.of(Currency.COINS));
        when(economy.deposit(any(), any(), anyLong())).thenReturn(new CompletableFuture<>());
        when(profiles.lookup(anyString())).thenReturn(CompletableFuture.completedFuture(Optional.empty()));
        when(profiles.find(any())).thenReturn(CompletableFuture.completedFuture(Optional.empty()));
        OfflinePlayer anna = mock(OfflinePlayer.class);
        when(anna.getUniqueId()).thenReturn(ANNA);
        when(anna.hasPlayedBefore()).thenReturn(true);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(scheduler.runTask(any(), any(Runnable.class))).thenAnswer(call -> {
            call.getArgument(1, Runnable.class).run();
            return null;
        });
        bukkit = mockStatic(Bukkit.class);
        bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
        bukkit.when(() -> Bukkit.getOfflinePlayer("Wolfgang")).thenReturn(anna);
        command = new EconomyCommand(mock(PrismarinCorePlugin.class), economy, locale, config, direct, profiles);
    }

    @AfterEach
    void tearDown() {
        bukkit.close();
    }

    private void give() {
        assertTrue(command.onCommand(console, mock(Command.class), "eco",
                new String[]{"give", "Wolfgang", Currency.COINS.id(), "5"}));
    }

    private void annaHasAProfile() {
        when(profiles.find(ANNA)).thenReturn(CompletableFuture.completedFuture(
                Optional.of(PlayerProfile.create(ANNA, "Anna", "en"))));
    }

    @Test
    void whoWoreTheNameAsANickOnceGetsNoCoins() {
        annaHasAProfile();

        give();

        verify(economy, never()).deposit(any(), any(), anyLong());
        verify(locale).render(eq("general.player-not-found"), any(), any());
    }

    @Test
    void whoReallyHasTheNameGetsThem() {
        annaHasAProfile();
        when(profiles.lookup("Wolfgang")).thenReturn(CompletableFuture.completedFuture(Optional.of(BEN)));

        give();

        verify(economy).deposit(BEN, Currency.COINS, 5L);
    }

    @Test
    void whoPlayedBeforePrismarinIsStillFound() {
        give();

        verify(economy).deposit(ANNA, Currency.COINS, 5L);
    }

    @Test
    void aStorageThatIsAwayBooksNothing() {
        when(profiles.lookup(anyString())).thenReturn(CompletableFuture.failedFuture(new IllegalStateException()));

        give();

        verify(economy, never()).deposit(any(), any(), anyLong());
    }
}

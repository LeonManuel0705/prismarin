// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.bridge;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.prismarin.api.Prismarin;
import net.prismarin.api.PrismarinProvider;
import net.prismarin.api.economy.Currency;
import net.prismarin.api.economy.EconomyResult;
import net.prismarin.api.economy.EconomyService;
import net.prismarin.api.profile.PlayerProfile;
import net.prismarin.core.command.CurrencyNames;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.Plugin;

final class VaultSupport {

    private static final long TIMEOUT_SECONDS = 3L;

    private final Plugin plugin;

    VaultSupport(Plugin plugin) {
        this.plugin = plugin;
    }

    Optional<EconomyService> economy() {
        if (!PrismarinProvider.isAvailable()) {
            return Optional.empty();
        }
        EconomyService economy = PrismarinProvider.get().economy();
        return economy.enabled() ? Optional.of(economy) : Optional.empty();
    }

    Optional<Currency> currency(String id) {
        return economy().flatMap(economy -> id == null ? Optional.of(economy.primaryCurrency()) : economy.currency(id));
    }

    List<String> currencyIds() {
        return economy().map(economy -> economy.currencies().stream().map(Currency::id).toList()).orElse(List.of());
    }

    String currencyName(Currency currency) {
        return PlainTextComponentSerializer.plainText().serialize(
                CurrencyNames.render(PrismarinProvider.get().locale(), currency, Locale.ROOT));
    }

    boolean hasAccount(UUID uuid) {
        if (economy().isEmpty()) {
            return false;
        }
        if (PrismarinProvider.get().profiles().getCached(uuid).isPresent()) {
            return true;
        }
        OfflinePlayer player = Bukkit.getOfflinePlayer(uuid);
        return player.isOnline() || player.hasPlayedBefore() || stored(uuid).isPresent();
    }

    Optional<String> accountName(UUID uuid) {
        if (!PrismarinProvider.isAvailable()) {
            return Optional.empty();
        }
        return PrismarinProvider.get().profiles().getCached(uuid)
                .map(profile -> profile.getName())
                .or(() -> Optional.ofNullable(Bukkit.getOfflinePlayer(uuid).getName()))
                .or(() -> stored(uuid).map(profile -> profile.getName()));
    }

    private Optional<PlayerProfile> stored(UUID uuid) {
        return await(PrismarinProvider.get().profiles().find(uuid)).flatMap(profile -> profile);
    }

    long balance(UUID uuid, Currency currency) {
        if (economy().isEmpty()) {
            return 0L;
        }
        return PrismarinProvider.get().profiles().getCached(uuid)
                .map(profile -> profile.balance(currency))
                .orElseGet(() -> await(economy().get().balance(uuid, currency)).orElse(0L));
    }

    Optional<EconomyResult> deposit(UUID uuid, Currency currency, long units) {
        return economy().flatMap(economy -> book(economy.deposit(uuid, currency, units), TIMEOUT_SECONDS,
                () -> economy.withdraw(uuid, currency, units), plugin.getLogger()));
    }

    Optional<EconomyResult> withdraw(UUID uuid, Currency currency, long units) {
        return economy().flatMap(economy -> book(economy.withdraw(uuid, currency, units), TIMEOUT_SECONDS,
                () -> economy.deposit(uuid, currency, units), plugin.getLogger()));
    }

    Optional<EconomyResult> set(UUID uuid, Currency currency, long units) {
        return economy().flatMap(economy -> book(economy.set(uuid, currency, units), TIMEOUT_SECONDS, null,
                plugin.getLogger()));
    }

    boolean createAccount(UUID uuid, String name) {
        if (economy().isEmpty() || name == null) {
            return false;
        }
        Prismarin prismarin = PrismarinProvider.get();
        if (prismarin.profiles().getCached(uuid).isPresent()) {
            return true;
        }
        boolean online = Bukkit.getPlayer(uuid) != null;
        CompletableFuture<Boolean> created = prismarin.profiles().load(uuid, name)
                .thenCompose(profile -> online
                        ? CompletableFuture.completedFuture(null)
                        : prismarin.profiles().unload(uuid))
                .thenApply(unused -> Boolean.TRUE);
        return await(created).orElse(false);
    }

    static String failureMessage(EconomyResult result) {
        return result.success() ? "" : result.failureReason().name().toLowerCase(Locale.ROOT);
    }

    // Vault wants an answer at once, and without one the other plugin hears that nothing was booked. A booking that
    // goes through after that has to be taken back, or a player pays for nothing or is paid twice.
    static Optional<EconomyResult> book(CompletableFuture<EconomyResult> booking, long timeoutSeconds,
                                        Supplier<CompletableFuture<EconomyResult>> undo, Logger logger) {
        try {
            return Optional.ofNullable(booking.get(timeoutSeconds, TimeUnit.SECONDS));
        } catch (ExecutionException e) {
            logger.log(Level.WARNING, "Vault economy call failed", e.getCause());
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (TimeoutException e) {
            logger.warning("The storage did not answer a Vault economy call within " + timeoutSeconds + " seconds");
        }
        booking.thenCompose(late -> {
            if (!late.success()) {
                return CompletableFuture.completedFuture(true);
            }
            return undo == null ? CompletableFuture.completedFuture(false)
                    : undo.get().thenApply(EconomyResult::success);
        }).whenComplete((settled, error) -> {
            if (error != null) {
                logger.log(Level.WARNING, "A late Vault economy call failed", error);
            } else if (!settled) {
                logger.warning("A Vault economy call went through after it was reported as failed and could not be"
                        + " taken back");
            }
        });
        return Optional.empty();
    }

    private <T> Optional<T> await(CompletableFuture<T> future) {
        try {
            return Optional.ofNullable(future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "Vault economy call failed", e);
            return Optional.empty();
        }
    }
}

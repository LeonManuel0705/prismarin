// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.bridge;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.prismarin.api.Prismarin;
import net.prismarin.api.PrismarinProvider;
import net.prismarin.api.economy.Currency;
import net.prismarin.api.economy.EconomyResult;
import net.prismarin.api.economy.EconomyService;
import net.prismarin.api.profile.PlayerProfile;
import net.prismarin.core.command.CurrencyNames;
import net.prismarin.core.player.PlayerNames;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

final class VaultSupport {

    private final VaultCalls calls;

    VaultSupport(Logger logger) {
        this.calls = new VaultCalls(logger);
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

    <T> T byName(String name, Function<OfflinePlayer, T> action, Supplier<T> unknown) {
        return name == null ? unknown.get() : calls.together(() -> player(name).map(action).orElseGet(unknown));
    }

    private Optional<OfflinePlayer> player(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null || !PrismarinProvider.isAvailable()) {
            return Optional.ofNullable(online);
        }
        return calls.ask(() -> PlayerNames.find(PrismarinProvider.get().profiles(), name,
                () -> Bukkit.getOfflinePlayerIfCached(name))).flatMap(found -> found.map(Bukkit::getOfflinePlayer));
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
        return calls.ask(() -> PrismarinProvider.get().profiles().find(uuid)).flatMap(profile -> profile);
    }

    long balance(UUID uuid, Currency currency) {
        if (economy().isEmpty()) {
            return 0L;
        }
        return PrismarinProvider.get().profiles().getCached(uuid)
                .map(profile -> profile.balance(currency))
                .orElseGet(() -> calls.ask(() -> economy().get().balance(uuid, currency)).orElse(0L));
    }

    Optional<EconomyResult> deposit(UUID uuid, Currency currency, long units) {
        return economy().flatMap(economy -> calls.book(() -> economy.deposit(uuid, currency, units),
                () -> economy.withdraw(uuid, currency, units)));
    }

    Optional<EconomyResult> withdraw(UUID uuid, Currency currency, long units) {
        return economy().flatMap(economy -> calls.book(() -> economy.withdraw(uuid, currency, units),
                () -> economy.deposit(uuid, currency, units)));
    }

    Optional<EconomyResult> set(UUID uuid, Currency currency, long units) {
        return economy().flatMap(economy -> calls.book(() -> economy.set(uuid, currency, units), null));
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
        return calls.ask(() -> prismarin.profiles().find(uuid).thenCompose(known -> known.isPresent()
                ? CompletableFuture.completedFuture(Boolean.TRUE) : created(prismarin, uuid, name, online)))
                .orElse(false);
    }

    private static CompletableFuture<Boolean> created(Prismarin prismarin, UUID uuid, String name, boolean online) {
        return prismarin.profiles().load(uuid, name)
                .thenCompose(profile -> online
                        ? CompletableFuture.completedFuture(null)
                        : prismarin.profiles().unload(uuid))
                .thenApply(unused -> Boolean.TRUE);
    }

    static String failureMessage(EconomyResult result) {
        return result.success() ? "" : result.failureReason().name().toLowerCase(Locale.ROOT);
    }
}

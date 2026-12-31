// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.command;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.economy.Currency;
import net.prismarin.api.economy.EconomyResult;
import net.prismarin.api.economy.EconomyService;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.locale.PlayerLocales;
import net.prismarin.core.permission.CorePermissions;
import net.prismarin.core.player.PlayerNames;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.text.Numbers;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

@Singleton
public final class EconomyCommand implements TabExecutor {

    private final PrismarinCorePlugin plugin;
    private final EconomyService economy;
    private final LocaleService locale;
    private final CoreConfig config;
    private final ExecutorService executor;
    private final ProfileService profiles;

    @Inject
    public EconomyCommand(PrismarinCorePlugin plugin, EconomyService economy,
                          LocaleService locale, CoreConfig config, ExecutorService executor,
                          ProfileService profiles) {
        this.plugin = plugin;
        this.economy = economy;
        this.locale = locale;
        this.config = config;
        this.executor = executor;
        this.profiles = profiles;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(CorePermissions.ADMIN_ECONOMY)) {
            send(sender, "general.no-permission");
            return true;
        }
        EconomyCommandParser.Result result = EconomyCommandParser.parse(args, economy.currencies());
        if (result instanceof EconomyCommandParser.Invalid invalid) {
            send(sender, invalid.messageKey(), Placeholder.unparsed("currencies", currencyList()));
            return true;
        }
        EconomyCommandParser.Parsed parsed = (EconomyCommandParser.Parsed) result;
        Player online = Bukkit.getPlayerExact(parsed.targetName());
        if (online != null) {
            apply(sender, parsed, online.getUniqueId(), online.getName());
            return true;
        }
        executor.execute(() -> resolveOffline(sender, parsed));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(CorePermissions.ADMIN_ECONOMY)) {
            return List.of();
        }
        return switch (args.length) {
            case 1 -> filter(List.of("give", "take", "set"), args[0]);
            case 2 -> filter(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), args[1]);
            case 3 -> filter(economy.currencies().stream().map(Currency::id).toList(), args[2]);
            case 4 -> filter(List.of("1", "10", "100", "1000"), args[3]);
            default -> List.of();
        };
    }

    private void resolveOffline(CommandSender sender, EconomyCommandParser.Parsed parsed) {
        Optional<UUID> target;
        try {
            target = PlayerNames.find(profiles, parsed.targetName(), () -> playedHere(parsed.targetName())).join();
        } catch (CompletionException e) {
            send(sender, "economy.transaction-failed");
            return;
        }
        if (target.isEmpty()) {
            send(sender, "general.player-not-found", Placeholder.unparsed("player", parsed.targetName()));
            return;
        }
        apply(sender, parsed, target.get(), parsed.targetName());
    }

    private static OfflinePlayer playedHere(String name) {
        OfflinePlayer player = Bukkit.getOfflinePlayer(name);
        return player.hasPlayedBefore() || player.isOnline() ? player : null;
    }

    private void apply(CommandSender sender, EconomyCommandParser.Parsed parsed, UUID targetId, String targetName) {
        switch (parsed.action()) {
            case GIVE -> economy.deposit(targetId, parsed.currency(), parsed.amount())
                    .whenComplete((result, error) -> handleTransfer(sender, parsed, targetId, targetName,
                            "economy.give-success", "economy.deposit-success", result, error));
            case TAKE -> economy.withdraw(targetId, parsed.currency(), parsed.amount())
                    .whenComplete((result, error) -> handleTransfer(sender, parsed, targetId, targetName,
                            "economy.take-success", "economy.withdraw-success", result, error));
            case SET -> economy.set(targetId, parsed.currency(), parsed.amount())
                    .whenComplete((result, error) -> handleSet(sender, parsed, targetName, result, error));
        }
    }

    private void handleTransfer(CommandSender sender, EconomyCommandParser.Parsed parsed, UUID targetId,
                                String targetName, String senderKey, String targetKey,
                                EconomyResult result, Throwable error) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            Locale senderLocale = localeOf(sender);
            if (error != null || result == null) {
                sender.sendMessage(locale.render("economy.transaction-failed", senderLocale));
                return;
            }
            if (!result.success()) {
                if (result.failureReason() == EconomyResult.FailureReason.INSUFFICIENT_FUNDS) {
                    sender.sendMessage(locale.render("economy.take-insufficient", senderLocale,
                            Placeholder.unparsed("player", targetName),
                            currencyResolver(parsed.currency(), senderLocale),
                            Placeholder.unparsed("balance", Numbers.format(result.newBalance(), senderLocale))));
                } else {
                    sender.sendMessage(locale.render("general.player-not-found", senderLocale,
                            Placeholder.unparsed("player", targetName)));
                }
                return;
            }
            sender.sendMessage(locale.render(senderKey, senderLocale,
                    Placeholder.unparsed("player", targetName),
                    Placeholder.unparsed("amount", Numbers.format(parsed.amount(), senderLocale)),
                    currencyResolver(parsed.currency(), senderLocale),
                    Placeholder.unparsed("balance", Numbers.format(result.newBalance(), senderLocale))));
            Player target = Bukkit.getPlayer(targetId);
            if (target != null) {
                Locale targetLocale = PlayerLocales.of(target, profiles);
                target.sendMessage(locale.render(targetKey, targetLocale,
                        Placeholder.unparsed("amount", Numbers.format(parsed.amount(), targetLocale)),
                        currencyResolver(parsed.currency(), targetLocale),
                        Placeholder.unparsed("balance", Numbers.format(result.newBalance(), targetLocale))));
            }
        });
    }

    private void handleSet(CommandSender sender, EconomyCommandParser.Parsed parsed, String targetName,
                           EconomyResult result, Throwable error) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            Locale senderLocale = localeOf(sender);
            if (error != null || result == null) {
                sender.sendMessage(locale.render("economy.transaction-failed", senderLocale));
                return;
            }
            if (!result.success()) {
                sender.sendMessage(locale.render("general.player-not-found", senderLocale,
                        Placeholder.unparsed("player", targetName)));
                return;
            }
            sender.sendMessage(locale.render("economy.set-success", senderLocale,
                    Placeholder.unparsed("player", targetName),
                    Placeholder.unparsed("amount", Numbers.format(parsed.amount(), senderLocale)),
                    currencyResolver(parsed.currency(), senderLocale)));
        });
    }

    private void send(CommandSender sender, String key, TagResolver... resolvers) {
        Component message = locale.render(key, localeOf(sender), resolvers);
        if (Bukkit.isPrimaryThread()) {
            sender.sendMessage(message);
        } else {
            Bukkit.getScheduler().runTask(plugin, () -> sender.sendMessage(message));
        }
    }

    private TagResolver currencyResolver(Currency currency, Locale target) {
        return Placeholder.component("currency", CurrencyNames.render(locale, currency, target));
    }

    private String currencyList() {
        return String.join(", ", economy.currencies().stream().map(Currency::id).toList());
    }

    private Locale localeOf(CommandSender sender) {
        return sender instanceof Player player
                ? PlayerLocales.of(player, profiles)
                : Locale.forLanguageTag(config.defaultLocale());
    }

    private static List<String> filter(List<String> options, String input) {
        String lower = input.toLowerCase(Locale.ROOT);
        return options.stream()
                .filter(option -> option.toLowerCase(Locale.ROOT).startsWith(lower))
                .toList();
    }
}

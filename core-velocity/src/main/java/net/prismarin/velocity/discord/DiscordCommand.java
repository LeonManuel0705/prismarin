// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import com.velocitypowered.api.command.CommandSource;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.prismarin.velocity.admin.AdminContext;
import net.prismarin.velocity.locale.ProxyMessages;

public final class DiscordCommand {

    public static final String NAME = "discord";
    private static final String TEST = "test";

    private final DiscordService discord;
    private final ProxyMessages messages;

    public DiscordCommand(DiscordService discord, ProxyMessages messages) {
        this.discord = discord;
        this.messages = messages;
    }

    public void run(CommandSource source, String[] args) {
        if (args.length < 2 || args.length > 3 || !args[1].equalsIgnoreCase(TEST)) {
            messages.send(source, "admin.discord-usage");
            return;
        }
        String entry = args.length == 3 ? args[2] : null;
        if (entry != null && !discord.knows(entry)) {
            messages.send(source, "admin.discord-unknown", Placeholder.unparsed("entry",
                    DiscordText.shown(entry)));
            return;
        }
        Map<String, CompletableFuture<DiscordService.TestResult>> results = discord.test(entry,
                AdminContext.actor(source));
        if (results.isEmpty()) {
            messages.send(source, "admin.discord-none");
            return;
        }
        messages.send(source, "admin.discord-sending", Placeholder.unparsed("entries",
                String.join(", ", results.keySet())));
        results.values().forEach(result -> result.thenAccept(found -> messages.send(source, key(found.outcome()),
                Placeholder.unparsed("entry", found.entry()), Placeholder.unparsed("reason", found.detail()))));
    }

    public List<String> suggest(String[] args) {
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        List<String> options = switch (args.length) {
            case 2 -> List.of(TEST);
            case 3 -> args[1].equalsIgnoreCase(TEST) ? discord.entries() : List.of();
            default -> List.of();
        };
        return options.stream().filter(option -> option.startsWith(typed)).toList();
    }

    private static String key(DiscordService.TestOutcome outcome) {
        return switch (outcome) {
            case SENT -> "admin.discord-sent";
            case UNSET -> "admin.discord-unset";
            case GONE -> "admin.discord-gone";
            case REFUSED -> "admin.discord-refused";
            case FAILED -> "admin.discord-failed";
        };
    }
}

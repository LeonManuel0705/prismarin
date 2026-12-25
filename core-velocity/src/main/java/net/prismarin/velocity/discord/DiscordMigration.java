// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import org.slf4j.Logger;
import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;

final class DiscordMigration {

    private static final String ALERTS = "alerts";

    private final Path adminFile;
    private final Path discordFile;
    private final Predicate<URI> endpoint;
    private final Logger logger;

    DiscordMigration(Path adminFile, Path discordFile, Predicate<URI> endpoint, Logger logger) {
        this.adminFile = adminFile;
        this.discordFile = discordFile;
        this.endpoint = endpoint;
        this.logger = logger;
    }

    void run() {
        if (Files.notExists(adminFile)) {
            return;
        }
        CommentedConfigurationNode admin;
        try {
            admin = DiscordFile.read(adminFile);
        } catch (IllegalStateException e) {
            return;
        }
        ConfigurationNode old = admin.node(ALERTS, "discord-webhook");
        String url = old.getString("").strip();
        if (url.isEmpty()) {
            return;
        }
        Optional<DiscordWebhook> webhook = DiscordWebhook.parse(ALERTS, url, endpoint);
        if (webhook.isEmpty()) {
            logger.warn("alerts.discord-webhook in admin.yml is no https:// address, put the webhook into {}",
                    DiscordSettings.FILE_NAME);
            return;
        }
        boolean moved;
        try {
            moved = move(webhook.get(), url);
        } catch (IllegalStateException | SerializationException e) {
            logger.warn("The Discord webhook stays in admin.yml until the next start and is not used: {}", reason(e));
            return;
        }
        try {
            old.set("");
            DiscordFile.write(adminFile, admin);
        } catch (IllegalStateException | SerializationException e) {
            logger.warn("{} holds the Discord webhook now and is in use, only the old key could not be emptied. Empty"
                    + " alerts.discord-webhook in admin.yml yourself: {}", DiscordSettings.FILE_NAME, reason(e));
            return;
        }
        logger.info(moved
                ? "The Discord webhook of admin.yml moved to {}, alerts and reports look the same as before"
                : "Emptied alerts.discord-webhook in admin.yml, {} already holds that webhook",
                DiscordSettings.FILE_NAME);
    }

    private boolean move(DiscordWebhook webhook, String url) throws SerializationException {
        CommentedConfigurationNode discord = DiscordFile.read(discordFile);
        if (contains(discord, webhook)) {
            nameMissing(discord);
            return false;
        }
        add(discord, url);
        DiscordFile.write(discordFile, discord);
        if (!contains(DiscordFile.read(discordFile), webhook)) {
            throw new IllegalStateException(DiscordSettings.FILE_NAME + " does not hold the webhook");
        }
        return true;
    }

    private void nameMissing(ConfigurationNode discord) {
        List<DiscordEntry> active = DiscordSettings.read(discord, endpoint).active();
        List<String> missing = DiscordDefaults.LEGACY.values().stream().map(DiscordDefaults.Legacy::event)
                .filter(event -> active.stream().noneMatch(entry -> entry.events().contains(event)))
                .map(DiscordEvent::id).toList();
        if (!missing.isEmpty()) {
            logger.warn("{} already holds the webhook of admin.yml, but no active entry there has {}. Version 1.1 sent"
                    + " these alerts and reports, now they stay away until an entry has them",
                    DiscordSettings.FILE_NAME, String.join(", ", missing));
        }
    }

    private static String reason(Exception error) {
        return error instanceof IllegalStateException ? error.getMessage() : error.getClass().getSimpleName();
    }

    private boolean contains(ConfigurationNode discord, DiscordWebhook webhook) {
        return discord.node("webhooks").childrenMap().values().stream()
                .map(node -> DiscordWebhook.parse(ALERTS, node.getString(""), endpoint))
                .flatMap(Optional::stream)
                .anyMatch(found -> found.fingerprint().equals(webhook.fingerprint()));
    }

    private static void add(CommentedConfigurationNode discord, String url) throws SerializationException {
        if (discord.empty()) {
            DiscordDefaults.migrated(discord, url);
            return;
        }
        for (String section : List.of("webhooks", "messages")) {
            if (!discord.node(section).empty() && !discord.node(section).isMap()) {
                throw new IllegalStateException(section + " in " + DiscordSettings.FILE_NAME + " has no names");
            }
        }
        String webhook = free(discord.node("webhooks"), ALERTS);
        discord.node("webhooks", webhook).set(url);
        for (Map.Entry<String, DiscordDefaults.Legacy> entry : DiscordDefaults.LEGACY.entrySet()) {
            DiscordDefaults.legacy(discord.node("messages", free(discord.node("messages"), entry.getKey())),
                    entry.getValue(), webhook, true);
        }
    }

    private static String free(ConfigurationNode parent, String name) {
        List<String> taken = new ArrayList<>();
        parent.childrenMap().keySet().forEach(key -> taken.add(key.toString().strip()
                .toLowerCase(Locale.ROOT)));
        String candidate = name;
        for (int number = 2; taken.contains(candidate); number++) {
            candidate = name + "-" + number;
        }
        return candidate;
    }
}

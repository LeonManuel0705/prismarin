// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;

final class DiscordDefaults {

    static final String MAIN = "main";
    static final String MAINTENANCE = "maintenance";

    static final Map<String, Legacy> LEGACY = legacy();

    record Legacy(DiscordEvent event, String text) {
    }

    static final List<String> HEADER = List.of(
            "Discord messages of the network. Put a webhook URL (Discord: channel settings, Integrations, Webhooks)",
            "behind a name under webhooks and the messages below that use this name are sent.",
            "Use the same file on every proxy, then each message arrives once per network.",
            "/prismarinproxy reload reads this file again. /prismarinproxy discord test [entry] sends test messages",
            "that notify nobody. Whoever knows the URL can write to the channel, so keep it to yourself.");

    static final Map<String, List<String>> COMMENTS = Map.of(
            "webhooks", List.of(
                    "One name per webhook, only https:// addresses. Empty means not in use."),
            "messages", List.of(
                    "One entry per message, the key is its name (1 to 48 of a-z, 0-9, - and _).",
                    "enabled: false switches the entry off.",
                    "webhook: a name from webhooks above.",
                    "events: maintenance.scheduled, maintenance.started, maintenance.extended, maintenance.ended,",
                    "  maintenance.cancelled, server.down, server.up, server.lag (servers need the module",
                    "  network-alerts, lag also Redis) and report.created (new and urgent reports).",
                    "targets: mode blacklist sends for everything except the list, whitelist only for the list.",
                    "  list: server names, group:<name>, network (maintenance of the whole network) or *.",
                    "style: text sends text, embed sends the embed box and text above it.",
                    "text, title, description, color and footer take one value, or one value per event:",
                    "  title:",
                    "    maintenance.started: \"Maintenance started\"",
                    "    maintenance.ended: \"Maintenance over\"",
                    "color: \"#22D3EE\" in quotes. image, thumbnail and avatar: https:// addresses of pictures.",
                    "username, avatar: name and picture of the sender, empty uses those of the webhook.",
                    "fields: up to 25 with name, value and inline. A field whose placeholders are empty is left out.",
                    "ping: role and user IDs that are notified. Nobody else ever is, whatever a text says.",
                    "ping-everyone: true notifies @everyone, or @here when your own text contains @here.",
                    "",
                    "Placeholders for maintenance: %target%, %reason%, %kind%, %staff%, %start%, %start_relative%,",
                    "  %end%, %end_relative%. For servers: %server% and, for lag, %tps%. For reports: %id%, %count%,",
                    "  %reporter%, %target%, %server%, %reason%, %context%, %chat%, %urgent%. For all: %time%.",
                    "Discord shows times in the time zone of the reader.",
                    "",
                    "Several languages: one entry per language, for example in a second channel:",
                    "  maintenance-de:",
                    "    enabled: true",
                    "    webhook: german",
                    "    events: [maintenance.started, maintenance.ended]",
                    "    style: text",
                    "    text:",
                    "      maintenance.started: \"Wartung auf %target% hat begonnen. %reason%\"",
                    "      maintenance.ended: \"Die Wartung auf %target% ist vorbei.\""));

    private DiscordDefaults() {
        throw new AssertionError();
    }

    private static Map<String, Legacy> legacy() {
        Map<String, Legacy> entries = new LinkedHashMap<>();
        entries.put("server-down", new Legacy(DiscordEvent.SERVER_DOWN, "Offline: %server%"));
        entries.put("server-up", new Legacy(DiscordEvent.SERVER_UP, "Online: %server%"));
        entries.put("server-lag", new Legacy(DiscordEvent.SERVER_LAG, "Low TPS on %server%: %tps%"));
        entries.put("reports", new Legacy(DiscordEvent.REPORT_CREATED, "%urgent%Report %id% (%count%x): %reporter%"
                + " -> %target% (%server%): %reason% | %context%%chat%"));
        return Collections.unmodifiableMap(entries);
    }

    static void fill(ConfigurationNode root) {
        try {
            root.node("webhooks", MAIN).set("");
            messages(root.node("messages"), true);
        } catch (SerializationException e) {
            throw new IllegalStateException(e);
        }
    }

    static void migrated(ConfigurationNode root, String url) throws SerializationException {
        root.node("webhooks", MAIN).set(url);
        messages(root.node("messages"), false);
    }

    static void legacy(ConfigurationNode node, Legacy legacy, String webhook, boolean enabled)
            throws SerializationException {
        node.node("enabled").set(enabled);
        node.node("webhook").set(webhook);
        node.node("events").setList(String.class, List.of(legacy.event().id()));
        node.node("style").set(DiscordSettings.STYLE_TEXT);
        node.node("text").set(legacy.text());
    }

    private static void messages(ConfigurationNode messages, boolean fresh) throws SerializationException {
        maintenance(messages.node(MAINTENANCE), fresh);
        for (Map.Entry<String, Legacy> entry : LEGACY.entrySet()) {
            legacy(messages.node(entry.getKey()), entry.getValue(), MAIN, !fresh);
        }
    }

    private static void maintenance(ConfigurationNode node, boolean enabled) throws SerializationException {
        node.node("enabled").set(enabled);
        node.node("webhook").set(MAIN);
        node.node("events").setList(String.class, List.of(DiscordEvent.MAINTENANCE_SCHEDULED.id(),
                DiscordEvent.MAINTENANCE_STARTED.id(), DiscordEvent.MAINTENANCE_EXTENDED.id(),
                DiscordEvent.MAINTENANCE_ENDED.id(), DiscordEvent.MAINTENANCE_CANCELLED.id()));
        node.node("targets", "mode").set(DiscordTargets.BLACKLIST);
        node.node("targets", "list").setList(String.class, List.of());
        node.node("ping", "roles").setList(String.class, List.of());
        node.node("ping", "users").setList(String.class, List.of());
        node.node("ping-everyone").set(false);
        node.node("username").set("");
        node.node("avatar").set("");
        node.node("style").set(DiscordSettings.STYLE_EMBED);
        node.node("text").set("");
        ConfigurationNode embed = node.node("embed");
        phase(embed, DiscordEvent.MAINTENANCE_SCHEDULED, "Maintenance planned: %target%", "#FBBF24");
        phase(embed, DiscordEvent.MAINTENANCE_STARTED, "Maintenance started: %target%", "#F87171");
        phase(embed, DiscordEvent.MAINTENANCE_EXTENDED, "Maintenance takes longer: %target%", "#FBBF24");
        phase(embed, DiscordEvent.MAINTENANCE_ENDED, "Maintenance over: %target%", "#2DD4BF");
        phase(embed, DiscordEvent.MAINTENANCE_CANCELLED, "Maintenance cancelled: %target%", "#94A3B8");
        embed.node("description").set("%reason%");
        List<Map<String, Object>> fields = new ArrayList<>();
        fields.add(field("Start", "%start% (%start_relative%)"));
        fields.add(field("End", "%end% (%end_relative%)"));
        embed.node("fields").raw(fields);
        embed.node("footer").set("");
        embed.node("image").set("");
        embed.node("thumbnail").set("");
    }

    private static void phase(ConfigurationNode embed, DiscordEvent event, String title, String color)
            throws SerializationException {
        embed.node("title", event.id()).set(title);
        embed.node("color", event.id()).set(color);
    }

    private static Map<String, Object> field(String name, String value) {
        Map<String, Object> field = new LinkedHashMap<>();
        field.put("name", name);
        field.put("value", value);
        field.put("inline", true);
        return field;
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

final class DiscordTemplate {

    static final int MAX_CONTENT = 2_000;
    static final int MAX_TEXT = 1_900;
    static final int MAX_TITLE = 256;
    static final int MAX_DESCRIPTION = 4_096;
    static final int MAX_FIELDS = 25;
    static final int MAX_FIELD_NAME = 256;
    static final int MAX_FIELD_VALUE = 1_024;
    static final int MAX_FOOTER = 2_048;
    static final int MAX_EMBED = 6_000;
    static final int MAX_USERNAME = 80;
    static final int MAX_PINGS = 20;

    private static final String TEST = "[Test]";
    private static final String EVERYONE = "@everyone";
    private static final String HERE = "@here";
    private static final int SILENT = 1 << 12;
    private static final int NEVER_CUT = 1_400;

    private DiscordTemplate() {
        throw new AssertionError();
    }

    static Optional<JsonObject> message(DiscordEntry entry, DiscordEvent event, DiscordValues values) {
        return body(entry, event, values, false);
    }

    static Optional<JsonObject> test(DiscordEntry entry, DiscordEvent event, DiscordValues values) {
        return body(entry, event, values, true);
    }

    private static Optional<JsonObject> body(DiscordEntry entry, DiscordEvent event, DiscordValues values,
                                             boolean test) {
        String text = render(entry.text().of(event), values);
        Optional<JsonObject> embed = entry.embed().flatMap(template -> embed(template, event, values));
        if (text.isBlank() && embed.isEmpty()) {
            return Optional.empty();
        }
        List<String> parts = new ArrayList<>();
        if (test) {
            parts.add(TEST);
        }
        mentions(entry.ping(), text).forEach(parts::add);
        String prefix = String.join(" ", parts);
        int room = prefix.isEmpty() ? MAX_TEXT : Math.min(MAX_TEXT, MAX_CONTENT - prefix.length() - 1);
        String shown = text.isBlank() ? "" : DiscordText.cut(text, room);
        String content = prefix.isEmpty() || shown.isEmpty() ? prefix + shown : prefix + " " + shown;
        JsonObject body = new JsonObject();
        if (!content.isEmpty()) {
            body.addProperty("content", content);
        }
        if (!entry.username().isEmpty()) {
            body.addProperty("username", entry.username());
        }
        if (!entry.avatar().isEmpty()) {
            body.addProperty("avatar_url", entry.avatar());
        }
        embed.ifPresent(found -> {
            JsonArray embeds = new JsonArray();
            embeds.add(found);
            body.add("embeds", embeds);
        });
        if (test) {
            body.addProperty("flags", SILENT);
        }
        body.add("allowed_mentions", allowed(entry.ping(), test));
        return Optional.of(body);
    }

    private static List<String> mentions(DiscordEntry.Ping ping, String text) {
        String shown = DiscordText.cut(text, NEVER_CUT);
        List<String> mentions = new ArrayList<>();
        if (ping.everyone() && !shown.contains(EVERYONE) && !shown.contains(HERE)) {
            mentions.add(EVERYONE);
        }
        ping.roles().stream().map(role -> "<@&" + role + ">").forEach(mentions::add);
        ping.users().stream().map(user -> "<@" + user + ">").forEach(mentions::add);
        mentions.removeIf(shown::contains);
        return mentions;
    }

    private static JsonObject allowed(DiscordEntry.Ping ping, boolean test) {
        JsonObject allowed = new JsonObject();
        JsonArray parse = new JsonArray();
        if (ping.everyone() && !test) {
            parse.add("everyone");
        }
        allowed.add("parse", parse);
        if (!test) {
            ids(allowed, "roles", ping.roles());
            ids(allowed, "users", ping.users());
        }
        return allowed;
    }

    private static void ids(JsonObject allowed, String key, List<String> ids) {
        if (!ids.isEmpty()) {
            JsonArray list = new JsonArray();
            ids.forEach(list::add);
            allowed.add(key, list);
        }
    }

    private static Optional<JsonObject> embed(DiscordEmbed template, DiscordEvent event, DiscordValues values) {
        String title = DiscordText.cut(render(template.title().of(event), values), MAX_TITLE);
        String description = DiscordText.cut(render(template.description().of(event), values), MAX_DESCRIPTION);
        String footer = DiscordText.cut(render(template.footer().of(event), values), MAX_FOOTER);
        List<DiscordEmbed.Field> fields = new ArrayList<>();
        for (DiscordEmbed.Field field : template.fields()) {
            String name = DiscordText.cut(render(field.name(), values), MAX_FIELD_NAME);
            DiscordText.Rendered value = DiscordText.render(field.value(), values);
            if (value.filled() && !value.text().isBlank() && !name.isBlank() && fields.size() < MAX_FIELDS) {
                fields.add(new DiscordEmbed.Field(name, DiscordText.cut(value.text(), MAX_FIELD_VALUE),
                        field.inline()));
            }
        }
        int rest = MAX_EMBED - title.length() - footer.length();
        while (!fields.isEmpty() && length(fields) > rest) {
            fields.removeLast();
        }
        description = DiscordText.cut(description, rest - length(fields));
        if (title.isBlank() && description.isBlank() && footer.isBlank() && fields.isEmpty()
                && template.image().isEmpty() && template.thumbnail().isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(json(template, template.color().of(event), title, description, fields, footer));
    }

    private static int length(List<DiscordEmbed.Field> fields) {
        return fields.stream().mapToInt(field -> field.name().length() + field.value().length()).sum();
    }

    private static JsonObject json(DiscordEmbed template, Integer color, String title, String description,
                                   List<DiscordEmbed.Field> fields, String footer) {
        JsonObject embed = new JsonObject();
        if (!title.isBlank()) {
            embed.addProperty("title", title);
        }
        if (!description.isBlank()) {
            embed.addProperty("description", description);
        }
        if (color != null) {
            embed.addProperty("color", color);
        }
        if (!fields.isEmpty()) {
            JsonArray list = new JsonArray();
            for (DiscordEmbed.Field field : fields) {
                JsonObject entry = new JsonObject();
                entry.addProperty("name", field.name());
                entry.addProperty("value", field.value());
                entry.addProperty("inline", field.inline());
                list.add(entry);
            }
            embed.add("fields", list);
        }
        if (!footer.isBlank()) {
            embed.add("footer", single("text", footer));
        }
        if (!template.image().isEmpty()) {
            embed.add("image", single("url", template.image()));
        }
        if (!template.thumbnail().isEmpty()) {
            embed.add("thumbnail", single("url", template.thumbnail()));
        }
        return embed;
    }

    private static JsonObject single(String key, String value) {
        JsonObject object = new JsonObject();
        object.addProperty(key, value);
        return object;
    }

    private static String render(String template, DiscordValues values) {
        return template == null ? "" : DiscordText.render(template, values).text();
    }
}

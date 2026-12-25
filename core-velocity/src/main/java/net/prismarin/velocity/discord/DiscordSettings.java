// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.ConfigurationNode;

record DiscordSettings(Map<String, DiscordWebhook> webhooks, List<DiscordEntry> entries, List<String> problems) {

    static final String FILE_NAME = "discord.yml";
    static final DiscordSettings OFF = new DiscordSettings(Map.of(), List.of(), List.of());
    static final String STYLE_TEXT = "text";
    static final String STYLE_EMBED = "embed";

    private static final Pattern WEBHOOK_NAME = Pattern.compile("[a-z0-9_-]{1,32}");
    private static final Pattern ENTRY_ID = Pattern.compile("[a-z0-9_-]{1,48}");
    private static final Pattern SNOWFLAKE = Pattern.compile("\\d{15,20}");
    private static final Pattern COLOR = Pattern.compile("#?([0-9a-fA-F]{6})");
    private static final List<String> RESERVED_NAMES = List.of("discord", "clyde");
    private static final Set<String> ENTRY_KEYS = Set.of("enabled", "webhook", "events", "targets", "ping",
            "ping-everyone", "username", "avatar", "style", "text", "embed");
    private static final Set<String> EMBED_KEYS = Set.of("title", "description", "color", "fields", "footer", "image",
            "thumbnail");

    DiscordSettings {
        webhooks = Map.copyOf(webhooks);
        entries = List.copyOf(entries);
        problems = List.copyOf(problems);
    }

    Optional<DiscordWebhook> webhook(DiscordEntry entry) {
        return Optional.ofNullable(webhooks.get(entry.webhook()));
    }

    Optional<DiscordEntry> entry(String id) {
        String wanted = id.strip().toLowerCase(Locale.ROOT);
        return entries.stream().filter(entry -> entry.id().equals(wanted)).findFirst();
    }

    List<DiscordEntry> active() {
        return entries.stream().filter(entry -> entry.enabled() && webhook(entry).isPresent()).toList();
    }

    static DiscordSettings load(Path file, Predicate<URI> endpoint) {
        CommentedConfigurationNode root = DiscordFile.read(file);
        if (DiscordFile.blank(file)) {
            DiscordDefaults.fill(root);
            DiscordFile.write(file, root);
        }
        DiscordSettings settings = read(root, endpoint);
        return DiscordFile.comment(file, DiscordDefaults.HEADER, DiscordDefaults.COMMENTS)
                .map(settings::with).orElse(settings);
    }

    private DiscordSettings with(String problem) {
        return new DiscordSettings(webhooks, entries, Stream.concat(problems.stream(), Stream.of(problem)).toList());
    }

    static DiscordSettings read(ConfigurationNode root, Predicate<URI> endpoint) {
        return new Reader(endpoint).read(root);
    }

    private static final class Reader {

        private final Predicate<URI> endpoint;
        private final List<String> problems = new ArrayList<>();
        private final Set<String> names = new LinkedHashSet<>();

        private Reader(Predicate<URI> endpoint) {
            this.endpoint = endpoint;
        }

        private DiscordSettings read(ConfigurationNode root) {
            Map<String, DiscordWebhook> webhooks = webhooks(root.node("webhooks"));
            ConfigurationNode messages = root.node("messages");
            if (!messages.empty() && !messages.isMap()) {
                problems.add("messages: expected one entry per name such as maintenance");
            }
            Map<String, DiscordEntry> entries = new LinkedHashMap<>();
            messages.childrenMap().forEach((key, node) -> {
                String id = key.toString().strip().toLowerCase(Locale.ROOT);
                if (!ENTRY_ID.matcher(id).matches()) {
                    problems.add("messages: '" + DiscordText.shown(key) + "' is no name, use 1 to 48 of a-z, 0-9,"
                            + " - and _");
                } else if (entries.containsKey(id)) {
                    problems.add("messages." + id + " exists twice, the second entry is left out");
                } else if (!node.isMap()) {
                    problems.add("messages." + id + ": expected keys such as webhook, events and text");
                } else {
                    entry(id, node).ifPresent(entry -> entries.put(id, entry));
                }
            });
            return new DiscordSettings(webhooks, List.copyOf(entries.values()), problems);
        }

        private Map<String, DiscordWebhook> webhooks(ConfigurationNode node) {
            Map<String, DiscordWebhook> webhooks = new LinkedHashMap<>();
            if (!node.empty() && !node.isMap()) {
                problems.add("webhooks: expected a name in front of every address, such as main");
            }
            node.childrenMap().forEach((key, child) -> {
                String name = key.toString().strip().toLowerCase(Locale.ROOT);
                if (!WEBHOOK_NAME.matcher(name).matches()) {
                    problems.add("webhooks: '" + DiscordText.shown(key) + "' is no name, use 1 to 32 of a-z, 0-9,"
                            + " - and _");
                    return;
                }
                if (!names.add(name)) {
                    problems.add("webhooks." + name + " exists twice, the second one is left out");
                    return;
                }
                String url = string(child);
                if (!url.isEmpty()) {
                    DiscordWebhook.parse(name, url, endpoint).ifPresentOrElse(webhook -> webhooks.put(name, webhook),
                            () -> problems.add("webhooks." + name + " is no https:// address, nothing is sent to it"));
                }
            });
            return webhooks;
        }

        private Optional<DiscordEntry> entry(String id, ConfigurationNode node) {
            String path = "messages." + id;
            unknown(node, path, ENTRY_KEYS);
            boolean enabled = bool(node.node("enabled"), path + ".enabled", true, false);
            String webhook = string(node.node("webhook")).toLowerCase(Locale.ROOT);
            if (!names.contains(webhook)) {
                problems.add(path + ".webhook: " + (names.isEmpty() ? "webhooks has no name yet, add one there"
                        : "write one of the names under webhooks here, not an address: " + String.join(", ", names)));
                webhook = "";
            }
            Set<DiscordEvent> events = events(node.node("events"), path + ".events");
            if (events.isEmpty()) {
                problems.add(path + ".events is empty, the entry is left out");
                return Optional.empty();
            }
            Set<String> placeholders = DiscordEvent.placeholders(events);
            String style = string(node.node("style")).toLowerCase(Locale.ROOT);
            if (!style.isEmpty() && !style.equals(STYLE_TEXT) && !style.equals(STYLE_EMBED)) {
                problems.add(path + ".style '" + DiscordText.shown(style) + "' is neither text nor embed, using text");
            }
            PerEvent<String> text = texts(node.node("text"), path + ".text", DiscordTemplate.MAX_TEXT, placeholders);
            Optional<DiscordEmbed> embed = style.equals(STYLE_EMBED)
                    ? Optional.of(embed(node.node("embed"), path + ".embed", placeholders)) : Optional.empty();
            List<String> silent = events.stream().filter(event -> embed.isEmpty() && blank(text.of(event)))
                    .map(DiscordEvent::id).toList();
            if (!silent.isEmpty()) {
                problems.add(path + ".text has no text for " + String.join(", ", silent) + ", nothing is sent then");
            }
            return Optional.of(new DiscordEntry(id, enabled, webhook, events, targets(node.node("targets"),
                    path + ".targets"), ping(node, path), text, embed, username(node.node("username"),
                    path + ".username"), address(node.node("avatar"), path + ".avatar")));
        }

        private Set<DiscordEvent> events(ConfigurationNode node, String path) {
            Set<DiscordEvent> events = EnumSet.noneOf(DiscordEvent.class);
            for (String name : strings(node, path)) {
                DiscordEvent.byId(name).ifPresentOrElse(events::add, () -> problems.add(path + ": '"
                        + DiscordText.shown(name) + "' is no event, use " + String.join(", ", DiscordEvent.ids())));
            }
            return events;
        }

        private DiscordTargets targets(ConfigurationNode node, String path) {
            if (!node.empty() && !node.isMap()) {
                problems.add(path + ": expected mode and list, sending for everything");
                return DiscordTargets.EVERYTHING;
            }
            String mode = string(node.node("mode")).toLowerCase(Locale.ROOT);
            if (!mode.isEmpty() && !mode.equals(DiscordTargets.WHITELIST) && !mode.equals(DiscordTargets.BLACKLIST)) {
                problems.add(path + ".mode '" + DiscordText.shown(mode) + "' is neither whitelist nor blacklist,"
                        + " using blacklist");
            }
            return DiscordTargets.of(mode.equals(DiscordTargets.WHITELIST), strings(node.node("list"),
                    path + ".list"), path + ".list", problems);
        }

        private DiscordEntry.Ping ping(ConfigurationNode node, String path) {
            ConfigurationNode ping = node.node("ping");
            if (!ping.empty() && !ping.isMap()) {
                problems.add(path + ".ping: expected roles and users");
            }
            List<String> roles = snowflakes(ping.node("roles"), path + ".ping.roles", DiscordTemplate.MAX_PINGS);
            List<String> users = snowflakes(ping.node("users"), path + ".ping.users",
                    DiscordTemplate.MAX_PINGS - roles.size());
            return new DiscordEntry.Ping(roles, users, bool(node.node("ping-everyone"), path + ".ping-everyone", false,
                    false));
        }

        private List<String> snowflakes(ConfigurationNode node, String path, int max) {
            Set<String> ids = new LinkedHashSet<>();
            for (String value : strings(node, path)) {
                String id = value.strip();
                if (!SNOWFLAKE.matcher(id).matches()) {
                    problems.add(path + ": '" + DiscordText.shown(value) + "' is no Discord ID, it is left out");
                } else if (ids.size() >= max) {
                    problems.add(path + ": more than " + DiscordTemplate.MAX_PINGS + " IDs in ping, the rest is left"
                            + " out");
                    break;
                } else {
                    ids.add(id);
                }
            }
            return List.copyOf(ids);
        }

        private String username(ConfigurationNode node, String path) {
            String name = string(node);
            String lower = name.toLowerCase(Locale.ROOT);
            if (RESERVED_NAMES.stream().anyMatch(lower::contains)) {
                problems.add(path + ": Discord allows no name with discord or clyde in it, using the name of the"
                        + " webhook");
                return "";
            }
            if (name.length() > DiscordTemplate.MAX_USERNAME) {
                problems.add(path + " has more than " + DiscordTemplate.MAX_USERNAME + " characters, the rest is cut");
            }
            return DiscordText.cut(name, DiscordTemplate.MAX_USERNAME);
        }

        private DiscordEmbed embed(ConfigurationNode node, String path, Set<String> placeholders) {
            if (!node.isMap()) {
                problems.add(path + ": expected keys such as title and description");
            }
            unknown(node, path, EMBED_KEYS);
            return new DiscordEmbed(
                    texts(node.node("title"), path + ".title", DiscordTemplate.MAX_TITLE, placeholders),
                    texts(node.node("description"), path + ".description", DiscordTemplate.MAX_DESCRIPTION,
                            placeholders),
                    perEvent(node.node("color"), path + ".color", this::color),
                    fields(node.node("fields"), path + ".fields", placeholders),
                    texts(node.node("footer"), path + ".footer", DiscordTemplate.MAX_FOOTER, placeholders),
                    address(node.node("image"), path + ".image"), address(node.node("thumbnail"), path + ".thumbnail"));
        }

        private List<DiscordEmbed.Field> fields(ConfigurationNode node, String path, Set<String> placeholders) {
            if (!node.empty() && !node.isList()) {
                problems.add(path + ": expected a list with name and value");
            }
            List<DiscordEmbed.Field> fields = new ArrayList<>();
            for (ConfigurationNode child : node.childrenList()) {
                String at = path + "[" + (fields.size() + 1) + "]";
                String name = raw(child.node("name"));
                String value = raw(child.node("value"));
                if (name.isBlank() || value.isBlank()) {
                    problems.add(path + ": a field needs name and value, it is left out");
                    continue;
                }
                if (fields.size() >= DiscordTemplate.MAX_FIELDS) {
                    problems.add(path + ": more than " + DiscordTemplate.MAX_FIELDS + " fields, the rest is left out");
                    break;
                }
                fields.add(new DiscordEmbed.Field(
                        checked(name, at + ".name", DiscordTemplate.MAX_FIELD_NAME, placeholders),
                        checked(value, at + ".value", DiscordTemplate.MAX_FIELD_VALUE, placeholders),
                        bool(child.node("inline"), at + ".inline", false, false)));
            }
            return fields;
        }

        private PerEvent<String> texts(ConfigurationNode node, String path, int max, Set<String> placeholders) {
            return perEvent(node, path, (value, at) -> checked(raw(value), at, max, placeholders));
        }

        private String checked(String text, String path, int max, Set<String> placeholders) {
            if (text.length() > max) {
                problems.add(path + " has more than " + max + " characters, the rest is cut");
            }
            Matcher matcher = DiscordText.placeholders(text);
            int search = 0;
            while (matcher.find(search)) {
                boolean filled = placeholders.contains(matcher.group(1));
                if (!filled) {
                    problems.add(path + ": %" + DiscordText.shown(matcher.group(1)) + "% has no value for the events"
                            + " of this entry");
                }
                search = filled ? matcher.end() : matcher.end() - 1;
            }
            return text;
        }

        private <T> PerEvent<T> perEvent(ConfigurationNode node, String path,
                                         BiFunction<ConfigurationNode, String, T> reader) {
            if (!node.isMap()) {
                return PerEvent.always(node.empty() ? null : reader.apply(node, path));
            }
            Map<DiscordEvent, T> single = new EnumMap<>(DiscordEvent.class);
            node.childrenMap().forEach((key, child) -> {
                Optional<DiscordEvent> event = DiscordEvent.byId(key.toString());
                if (event.isEmpty()) {
                    problems.add(path + ": '" + DiscordText.shown(key) + "' is no event");
                    return;
                }
                T value = reader.apply(child, path + "." + event.get().id());
                if (value != null) {
                    single.put(event.get(), value);
                }
            });
            return new PerEvent<>(null, single);
        }

        private Integer color(ConfigurationNode node, String path) {
            String text = string(node);
            Matcher matcher = COLOR.matcher(text);
            if (matcher.matches()) {
                return Integer.parseInt(matcher.group(1), 16);
            }
            if (!text.isEmpty()) {
                problems.add(path + " '" + DiscordText.shown(text) + "' is no colour such as \"#22D3EE\"");
            }
            return null;
        }

        private String address(ConfigurationNode node, String path) {
            String url = string(node);
            if (url.isEmpty()) {
                return "";
            }
            if (DiscordWebhook.parse(path, url, DiscordWebhook::secure).isEmpty()) {
                problems.add(path + " is no https:// address, it is left out");
                return "";
            }
            return url;
        }

        private void unknown(ConfigurationNode node, String path, Set<String> known) {
            node.childrenMap().keySet().stream().map(Object::toString).filter(key -> !known.contains(key))
                    .forEach(key -> problems.add(path + ": '" + DiscordText.shown(key) + "' is no option"));
        }

        private boolean bool(ConfigurationNode node, String path, boolean missing, boolean broken) {
            Object raw = node.raw();
            if (raw == null) {
                return missing;
            }
            return switch (raw.toString().strip().toLowerCase(Locale.ROOT)) {
                case "true", "yes", "on" -> true;
                case "false", "no", "off" -> false;
                default -> {
                    problems.add(path + " '" + DiscordText.shown(raw) + "' is neither true nor false, using "
                            + broken);
                    yield broken;
                }
            };
        }

        private List<String> strings(ConfigurationNode node, String path) {
            if (node.isMap()) {
                problems.add(path + ": expected a list");
                return List.of();
            }
            if (!node.isList()) {
                String single = string(node);
                return single.isEmpty() ? List.of() : List.of(single);
            }
            return node.childrenList().stream().map(Reader::string).filter(value -> !value.isEmpty()).toList();
        }

        private static boolean blank(String text) {
            return text == null || text.isBlank();
        }

        private static String string(ConfigurationNode node) {
            return raw(node).strip();
        }

        private static String raw(ConfigurationNode node) {
            Object raw = node.raw();
            return raw == null || raw instanceof Map<?, ?> || raw instanceof List<?> ? "" : raw.toString();
        }
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.announcement;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.kyori.adventure.bossbar.BossBar;
import net.prismarin.api.announcement.Announcement;
import net.prismarin.api.announcement.AnnouncementDisplay;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.shared.config.YamlComments;
import net.prismarin.shared.config.YamlFiles;
import net.prismarin.shared.config.YamlProblem;
import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

public record AnnouncementSettings(int intervalSeconds, Order order, int minPlayers, Toggle toggle,
                                   List<String> commands, List<Announcement> announcements, List<String> problems) {

    public static final String FILE_NAME = "announcements.yml";
    public static final String PERMISSION_PREFIX = "prismarin.announcements.";

    static final int DEFAULT_INTERVAL = 300;
    static final int MIN_INTERVAL = 10;
    static final int MAX_INTERVAL = 86_400;

    private static final String FALLBACK_LANGUAGE = "en";
    private static final Pattern COMMAND = Pattern.compile("[a-z0-9_-]{1,32}");
    private static final List<String> COMMANDS = List.of("announcements");
    private static final List<String> ENTRY_KEYS = List.of("enabled", "display", "servers", "groups", "permission",
            "text", "boss-bar", "title");
    private static final List<String> BOSS_BAR_KEYS = List.of("color", "style", "seconds");
    private static final List<String> TITLE_KEYS = List.of("fade-in-millis", "stay-millis", "fade-out-millis");

    public enum Order {
        SEQUENTIAL,
        RANDOM;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Optional<Order> byId(String id) {
            for (Order order : values()) {
                if (order.id().equalsIgnoreCase(id == null ? "" : id.strip())) {
                    return Optional.of(order);
                }
            }
            return Optional.empty();
        }
    }

    public record Toggle(boolean enabled, String permission) {

        public Toggle {
            permission = permission == null ? "" : permission.strip();
        }

        public boolean allows(Predicate<String> permissions) {
            return enabled && (permission.isEmpty() || permissions.test(permission));
        }
    }

    private static final List<String> HEADER = Stream.concat(Stream.of(
            "Automatic announcements on the proxy. Every interval-seconds the next announcement goes to every",
            "player it is meant for, in the language of that player. Switch the feature off in config.yml under",
            "modules: announcements.",
            "",
            "The bundled announcements below have enabled: false, so installing or updating PRISMARIN never",
            "starts sending messages on its own. Set enabled: true on the ones you want, or add your own.",
            "",
            "Players switch the announcements off and on for themselves with /announcements toggle, the choice",
            "is stored in their profile. Staff: /announcements list (prismarin.announcements.list),",
            "/announcements send <id> (prismarin.announcements.send), /announcements reload",
            "(prismarin.announcements.reload). /prismarinproxy reload reads this file again as well.",
            "",
            "Placeholders: %player% (the receiver), %server% and %server_display% (his server),",
            "%online% (players online on this proxy without vanished staff, written the way his language",
            "groups numbers). Links and commands: <click:open_url:'https://example.com'>text</click>,",
            "<click:run_command:'/vote'>text</click>, <hover:show_text:'text'>text</hover>.",
            ""), YamlComments.TEXT_HELP.stream()).toList();

    private static final Map<String, List<String>> COMMENTS = Map.ofEntries(
            Map.entry("interval-seconds", List.of("Seconds between two announcements, 10 to 86400.")),
            Map.entry("order", List.of(
                    "sequential goes through the announcements from top to bottom. random shuffles them and",
                    "shows each one once before any of them comes again.")),
            Map.entry("min-players", List.of(
                    "A round is skipped while fewer players than this are online on this proxy (vanished staff",
                    "do not count). 0 announces as soon as anybody is online.")),
            Map.entry("toggle", List.of("/announcements toggle, players switch the announcements off for themselves.")),
            Map.entry("toggle.enabled", List.of(
                    "false removes /announcements toggle and shows the announcements to everybody, also to",
                    "players who switched them off before.")),
            Map.entry("toggle.permission", List.of(
                    "Only players with this permission may switch them off, for example prismarin.premium.",
                    "Empty means everybody. A player who loses the permission gets the announcements again.")),
            Map.entry("commands", List.of("Command and aliases. The first name is the main command. Needs a restart.")),
            Map.entry("announcements", List.of(
                    "One entry per announcement, the key is its id (1 to 48 of a-z, 0-9, - and _).",
                    "enabled: false keeps an entry out of the rotation, /announcements send <id> still sends it.",
                    "display: chat, action-bar, boss-bar or title; action bar and boss bar show the text",
                    "as one line.",
                    "servers, groups: server names and server groups of servers.yml. The announcement goes to",
                    "players on one of them, both empty means everywhere.",
                    "permission: only players with this permission, a leading ! means only players without it,",
                    "for example \"!prismarin.premium\". Empty means everybody.",
                    "text: one text per language tag (de, en, fr, pt-br, ...). A player gets the text of his",
                    "language, also a regional one such as pt-br for pt, then the one of locale.default in",
                    "config.yml, then the first one. A list writes one line per item, a single text without",
                    "languages is shown to everybody.",
                    "boss-bar: color (pink, blue, red, green, yellow, purple, white), style (progress,",
                    "notched_6, notched_10, notched_12, notched_20) and the seconds it stays, 1 to 300.",
                    "title: the first line of the text is the title, the second one the subtitle;",
                    "fade-in-millis, stay-millis and fade-out-millis, 0 to 60000.",
                    "Plugins add more announcements through the API, /announcements list shows them too.")));

    public AnnouncementSettings {
        commands = List.copyOf(commands);
        announcements = List.copyOf(announcements);
        problems = List.copyOf(problems);
    }

    public Optional<Announcement> find(String id) {
        String wanted = id == null ? "" : id.strip().toLowerCase(Locale.ROOT);
        return announcements.stream().filter(announcement -> announcement.id().equals(wanted)).findFirst();
    }

    public static AnnouncementSettings load(Path file, String defaultLanguage) {
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            YamlConfigurationLoader loader = loader(file);
            CommentedConfigurationNode root;
            try {
                root = Files.exists(file) ? loader.load() : loader.createNode();
            } catch (ConfigurateException e) {
                return read(filled(), defaultLanguage, List.of(FILE_NAME + " could not be read, using the defaults: "
                        + YamlProblem.describe(e)));
            }
            if (fillDefaults(root)) {
                YamlFiles.save(file, root);
            }
            YamlComments.apply(file, HEADER, COMMENTS);
            return read(root, defaultLanguage, List.of());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static AnnouncementSettings defaults(String defaultLanguage) {
        return read(filled(), defaultLanguage, List.of());
    }

    static AnnouncementSettings read(ConfigurationNode root, String defaultLanguage, List<String> initial) {
        List<String> problems = new ArrayList<>(initial);
        int interval = range(root.node("interval-seconds"), "interval-seconds", DEFAULT_INTERVAL, MIN_INTERVAL,
                MAX_INTERVAL, problems);
        String orderText = root.node("order").getString(Order.SEQUENTIAL.id());
        Order order = Order.byId(orderText).orElseGet(() -> {
            problems.add("order: '" + orderText + "' is neither sequential nor random, using sequential");
            return Order.SEQUENTIAL;
        });
        int minPlayers = range(root.node("min-players"), "min-players", 0, 0, 10_000, problems);
        ConfigurationNode toggleNode = root.node("toggle");
        Toggle toggle = new Toggle(toggleNode.node("enabled").getBoolean(true),
                toggleNode.node("permission").getString(""));
        List<String> commands = commands(root.node("commands"), problems);
        String language = language(defaultLanguage);
        ConfigurationNode entries = root.node("announcements");
        if (!entries.virtual() && !entries.isMap() && entries.raw() != null
                && !(entries.isList() && entries.childrenList().isEmpty())) {
            problems.add("announcements: expected one entry per id such as vote: {text: ...}, not a list or a text");
        }
        List<Announcement> announcements = new ArrayList<>();
        Set<String> ids = new LinkedHashSet<>();
        entries.childrenMap().forEach((key, node) -> entry(key.toString(), node, language, problems)
                .ifPresent(announcement -> {
                    if (ids.add(announcement.id())) {
                        announcements.add(announcement);
                    } else {
                        problems.add("announcements." + key + ": the id " + announcement.id()
                                + " is used twice, the second entry is skipped");
                    }
                }));
        return new AnnouncementSettings(interval, order, minPlayers, toggle, commands, announcements, problems);
    }

    private static Optional<Announcement> entry(String key, ConfigurationNode node, String language,
                                                List<String> problems) {
        String path = "announcements." + key;
        String id = key.strip().toLowerCase(Locale.ROOT);
        if (!Announcement.ID.matcher(id).matches()) {
            problems.add(path + ": use 1 to 48 of a-z, 0-9, - and _ for the id");
            return Optional.empty();
        }
        if (!node.isMap()) {
            problems.add(path + ": expected keys such as enabled, display and text");
            return Optional.empty();
        }
        unknownKeys(node, path, ENTRY_KEYS, problems);
        String displayText = node.node("display").getString(AnnouncementDisplay.CHAT.id());
        AnnouncementDisplay display = AnnouncementDisplay.byId(displayText).orElseGet(() -> {
            problems.add(path + ".display: '" + displayText + "' is no display, use chat, action-bar, boss-bar or"
                    + " title, using chat");
            return AnnouncementDisplay.CHAT;
        });
        Map<String, String> texts = texts(node.node("text"), path + ".text", language, problems);
        if (texts.isEmpty()) {
            problems.add(path + ".text: needs at least one text, the announcement is skipped");
            return Optional.empty();
        }
        String permission = node.node("permission").getString("").strip();
        if (permission.equals(Announcement.NEGATION) || permission.chars().anyMatch(Character::isWhitespace)) {
            problems.add(path + ".permission: '" + permission + "' is no permission, the announcement is skipped");
            return Optional.empty();
        }
        try {
            return Optional.of(new Announcement(id, texts, display, strings(node.node("servers")),
                    strings(node.node("groups")), permission, enabled(node.node("enabled"), path, problems),
                    bossBar(node.node("boss-bar"), path + ".boss-bar", problems),
                    title(node.node("title"), path + ".title", problems)));
        } catch (IllegalArgumentException e) {
            problems.add(path + ": " + e.getMessage());
            return Optional.empty();
        }
    }

    private static boolean enabled(ConfigurationNode node, String path, List<String> problems) {
        Object raw = node.raw();
        if (raw == null) {
            return true;
        }
        if (raw instanceof Boolean value) {
            return value;
        }
        String text = raw.toString().strip().toLowerCase(Locale.ROOT);
        if (List.of("true", "yes", "on").contains(text)) {
            return true;
        }
        if (!List.of("false", "no", "off").contains(text)) {
            problems.add(path + ".enabled: '" + raw + "' is neither true nor false, the announcement stays off");
        }
        return false;
    }

    private static Map<String, String> texts(ConfigurationNode node, String path, String language,
                                             List<String> problems) {
        Map<String, String> texts = new LinkedHashMap<>();
        if (node.isMap()) {
            node.childrenMap().forEach((key, child) -> {
                String tag;
                try {
                    tag = Announcement.language(key.toString());
                } catch (IllegalArgumentException e) {
                    problems.add(path + "." + key + ": is no language tag such as de or en");
                    return;
                }
                String text = joined(child);
                if (text.isBlank()) {
                    problems.add(path + "." + key + ": the text is empty");
                    return;
                }
                texts.put(tag, text);
            });
            return texts;
        }
        String text = joined(node);
        if (!text.isBlank()) {
            texts.put(language, text);
        }
        return texts;
    }

    private static String joined(ConfigurationNode node) {
        String text = node.isList() ? String.join("\n", strings(node)) : Optional.ofNullable(node.getString()).orElse("");
        int end = text.length();
        while (end > 0 && (text.charAt(end - 1) == '\n' || text.charAt(end - 1) == '\r')) {
            end--;
        }
        return text.substring(0, end);
    }

    private static Announcement.BossBarOptions bossBar(ConfigurationNode node, String path, List<String> problems) {
        Announcement.BossBarOptions base = Announcement.BossBarOptions.DEFAULT;
        unknownKeys(node, path, BOSS_BAR_KEYS, problems);
        String colorText = node.node("color").getString(BossBar.Color.NAMES.key(base.color())).strip()
                .toLowerCase(Locale.ROOT);
        BossBar.Color color = BossBar.Color.NAMES.value(colorText);
        if (color == null) {
            problems.add(path + ".color: '" + colorText + "' is no boss bar colour, using blue");
            color = base.color();
        }
        String styleText = node.node("style").getString(BossBar.Overlay.NAMES.key(base.overlay())).strip()
                .toLowerCase(Locale.ROOT);
        BossBar.Overlay overlay = BossBar.Overlay.NAMES.value(styleText);
        if (overlay == null) {
            problems.add(path + ".style: '" + styleText + "' is no boss bar style, using progress");
            overlay = base.overlay();
        }
        return new Announcement.BossBarOptions(color, overlay, range(node.node("seconds"), path + ".seconds",
                base.seconds(), 1, Announcement.BossBarOptions.MAX_SECONDS, problems));
    }

    private static Announcement.TitleOptions title(ConfigurationNode node, String path, List<String> problems) {
        Announcement.TitleOptions base = Announcement.TitleOptions.DEFAULT;
        unknownKeys(node, path, TITLE_KEYS, problems);
        int max = Announcement.TitleOptions.MAX_MILLIS;
        return new Announcement.TitleOptions(
                range(node.node("fade-in-millis"), path + ".fade-in-millis", base.fadeInMillis(), 0, max, problems),
                range(node.node("stay-millis"), path + ".stay-millis", base.stayMillis(), 0, max, problems),
                range(node.node("fade-out-millis"), path + ".fade-out-millis", base.fadeOutMillis(), 0, max,
                        problems));
    }

    private static void unknownKeys(ConfigurationNode node, String path, List<String> known, List<String> problems) {
        node.childrenMap().keySet().stream().map(Object::toString).filter(key -> !known.contains(key))
                .forEach(key -> problems.add(path + "." + key + ": unknown key"));
    }

    private static String language(String defaultLanguage) {
        try {
            return Announcement.language(defaultLanguage);
        } catch (IllegalArgumentException e) {
            return FALLBACK_LANGUAGE;
        }
    }

    private static List<String> commands(ConfigurationNode node, List<String> problems) {
        Set<String> names = new LinkedHashSet<>();
        for (String raw : strings(node)) {
            String name = raw.strip().toLowerCase(Locale.ROOT);
            if (name.startsWith("/")) {
                name = name.substring(1);
            }
            if (COMMAND.matcher(name).matches()) {
                names.add(name);
            } else {
                problems.add("commands: '" + raw + "' is no valid command name");
            }
        }
        if (names.isEmpty()) {
            problems.add("commands: needs at least one command name, using " + COMMANDS);
            return COMMANDS;
        }
        return List.copyOf(names);
    }

    private static List<String> strings(ConfigurationNode node) {
        if (node.virtual()) {
            return List.of();
        }
        if (!node.isList()) {
            return Optional.ofNullable(node.getString()).map(List::of).orElse(List.of());
        }
        List<String> values = new ArrayList<>();
        for (ConfigurationNode child : node.childrenList()) {
            String value = child.getString();
            if (value != null) {
                values.add(value);
            }
        }
        return values;
    }

    private static int range(ConfigurationNode node, String path, int fallback, int min, int max,
                             List<String> problems) {
        int value = node.getInt(fallback);
        if (value < min || value > max) {
            int clamped = Math.max(min, Math.min(max, value));
            problems.add(path + ": " + value + " must be between " + min + " and " + max + ", using " + clamped);
            return clamped;
        }
        return value;
    }

    static boolean fillDefaults(ConfigurationNode root) throws SerializationException {
        boolean changed = fill(root.node("interval-seconds"), DEFAULT_INTERVAL);
        changed |= fill(root.node("order"), Order.SEQUENTIAL.id());
        changed |= fill(root.node("min-players"), 0);
        changed |= fill(root.node("toggle", "enabled"), true);
        changed |= fill(root.node("toggle", "permission"), "");
        if (root.node("commands").virtual()) {
            root.node("commands").setList(String.class, COMMANDS);
            changed = true;
        }
        ConfigurationNode announcements = root.node("announcements");
        if (announcements.virtual()) {
            examples(announcements);
            changed = true;
        }
        return changed;
    }

    private static void examples(ConfigurationNode announcements) throws SerializationException {
        example(announcements.node("vote"), AnnouncementDisplay.CHAT, List.of(),
                "%brand_prefix%Stimm für uns ab, für jede Stimme gibt es eine Belohnung. "
                        + "<click:run_command:\"/vote\"><hover:show_text:\"<gray>Führt</gray> <color:#22D3EE>/vote"
                        + "</color> <gray>aus</gray>\"><color:#22D3EE>[Zu den Links]</color></hover></click></gray>",
                "%brand_prefix%Vote for us, every vote brings you a reward. "
                        + "<click:run_command:\"/vote\"><hover:show_text:\"<gray>Runs</gray> <color:#22D3EE>/vote"
                        + "</color>\"><color:#22D3EE>[Show the links]</color></hover></click></gray>");
        example(announcements.node("discord"), AnnouncementDisplay.CHAT, List.of(),
                "%brand_prefix%Neuigkeiten, Termine für Events und Hilfe findest du auf unserem Discord. "
                        + "<click:open_url:\"https://example.com/discord\"><hover:show_text:\"<gray>Öffnet</gray> "
                        + "<white>example.com/discord</white>\"><color:#22D3EE>[Discord öffnen]</color></hover></click>"
                        + "</gray>",
                "%brand_prefix%News, event dates and help are on our Discord. "
                        + "<click:open_url:\"https://example.com/discord\"><hover:show_text:\"<gray>Opens</gray> "
                        + "<white>example.com/discord</white>\"><color:#22D3EE>[Open Discord]</color></hover></click>"
                        + "</gray>");
        ConfigurationNode lobby = announcements.node("lobby-players");
        example(lobby, AnnouncementDisplay.BOSS_BAR, List.of(NetworkServer.GROUP_LOBBY),
                "<gray>Hallo</gray> <white>%player%</white><gray>, gerade sind</gray> <color:#22D3EE>%online%"
                        + "</color> <gray>Spieler online.</gray>",
                "<gray>Hello</gray> <white>%player%</white><gray>, right now</gray> <color:#22D3EE>%online%"
                        + "</color> <gray>players are online.</gray>");
        Announcement.BossBarOptions bar = Announcement.BossBarOptions.DEFAULT;
        lobby.node("boss-bar", "color").set(BossBar.Color.NAMES.key(bar.color()));
        lobby.node("boss-bar", "style").set(BossBar.Overlay.NAMES.key(bar.overlay()));
        lobby.node("boss-bar", "seconds").set(bar.seconds());
    }

    private static void example(ConfigurationNode node, AnnouncementDisplay display, List<String> groups,
                                String german, String english) throws SerializationException {
        node.node("enabled").set(false);
        node.node("display").set(display.id());
        node.node("servers").setList(String.class, List.of());
        node.node("groups").setList(String.class, groups);
        node.node("permission").set("");
        node.node("text", "de").set(german);
        node.node("text", "en").set(english);
    }

    private static CommentedConfigurationNode filled() {
        CommentedConfigurationNode root = CommentedConfigurationNode.root();
        try {
            fillDefaults(root);
        } catch (SerializationException e) {
            throw new IllegalStateException(e);
        }
        return root;
    }

    private static boolean fill(ConfigurationNode node, Object value) throws SerializationException {
        if (!node.virtual()) {
            return false;
        }
        node.set(value);
        return true;
    }

    private static YamlConfigurationLoader loader(Path file) {
        return YamlConfigurationLoader.builder()
                .path(file)
                .nodeStyle(NodeStyle.BLOCK)
                .indent(2)
                .build();
    }
}

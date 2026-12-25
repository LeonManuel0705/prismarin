// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.announcement;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import net.kyori.adventure.bossbar.BossBar;

public record Announcement(String id, Map<String, String> texts, AnnouncementDisplay display, List<String> servers,
                           List<String> groups, String permission, boolean enabled, BossBarOptions bossBar,
                           TitleOptions title) {

    public static final Pattern ID = Pattern.compile("[a-z0-9][a-z0-9_-]{0,47}");
    public static final Pattern LANGUAGE = Pattern.compile("[a-z]{2,3}(-[a-z0-9]{1,8})*");
    public static final String NEGATION = "!";

    public record BossBarOptions(BossBar.Color color, BossBar.Overlay overlay, int seconds) {

        public static final int MAX_SECONDS = 300;
        public static final BossBarOptions DEFAULT = new BossBarOptions(BossBar.Color.BLUE, BossBar.Overlay.PROGRESS,
                10);

        public BossBarOptions {
            color = color == null ? BossBar.Color.BLUE : color;
            overlay = overlay == null ? BossBar.Overlay.PROGRESS : overlay;
            seconds = Math.clamp(seconds, 1, MAX_SECONDS);
        }
    }

    public record TitleOptions(int fadeInMillis, int stayMillis, int fadeOutMillis) {

        public static final int MAX_MILLIS = 60_000;
        public static final TitleOptions DEFAULT = new TitleOptions(300, 4_000, 600);

        public TitleOptions {
            fadeInMillis = Math.clamp(fadeInMillis, 0, MAX_MILLIS);
            stayMillis = Math.clamp(stayMillis, 0, MAX_MILLIS);
            fadeOutMillis = Math.clamp(fadeOutMillis, 0, MAX_MILLIS);
        }
    }

    public Announcement {
        id = id(id);
        texts = texts(texts);
        display = display == null ? AnnouncementDisplay.CHAT : display;
        servers = names(servers);
        groups = names(groups);
        permission = permission(permission);
        bossBar = bossBar == null ? BossBarOptions.DEFAULT : bossBar;
        title = title == null ? TitleOptions.DEFAULT : title;
    }

    public static Announcement of(String id, Map<String, String> texts) {
        return new Announcement(id, texts, AnnouncementDisplay.CHAT, List.of(), List.of(), "", true, null, null);
    }

    public static Announcement of(String id, String language, String text) {
        Map<String, String> texts = new LinkedHashMap<>();
        texts.put(language, text);
        return of(id, texts);
    }

    public static String language(String tag) {
        String normalized = tag == null ? "" : tag.strip().toLowerCase(Locale.ROOT).replace('_', '-');
        if (!LANGUAGE.matcher(normalized).matches()) {
            throw new IllegalArgumentException("'" + tag + "' is no language tag such as de or en-us");
        }
        return normalized;
    }

    public Announcement withText(String language, String text) {
        Map<String, String> copy = new LinkedHashMap<>(texts);
        copy.put(language(language), text);
        return new Announcement(id, copy, display, servers, groups, permission, enabled, bossBar, title);
    }

    public Announcement withDisplay(AnnouncementDisplay value) {
        return new Announcement(id, texts, value, servers, groups, permission, enabled, bossBar, title);
    }

    public Announcement withServers(String... names) {
        return withServers(Arrays.asList(names));
    }

    public Announcement withServers(Collection<String> names) {
        return new Announcement(id, texts, display, nameList(names), groups, permission, enabled, bossBar, title);
    }

    public Announcement withGroups(String... names) {
        return withGroups(Arrays.asList(names));
    }

    public Announcement withGroups(Collection<String> names) {
        return new Announcement(id, texts, display, servers, nameList(names), permission, enabled, bossBar, title);
    }

    public Announcement withPermission(String value) {
        return new Announcement(id, texts, display, servers, groups, value, enabled, bossBar, title);
    }

    public Announcement withEnabled(boolean value) {
        return new Announcement(id, texts, display, servers, groups, permission, value, bossBar, title);
    }

    public Announcement withBossBar(BossBarOptions value) {
        return new Announcement(id, texts, display, servers, groups, permission, enabled, value, title);
    }

    public Announcement withTitle(TitleOptions value) {
        return new Announcement(id, texts, display, servers, groups, permission, enabled, bossBar, value);
    }

    public Set<String> languages() {
        return texts.keySet();
    }

    public String text(Locale language, Locale fallback) {
        return pick(language).or(() -> pick(fallback)).orElseGet(() -> texts.values().iterator().next());
    }

    public boolean everywhere() {
        return servers.isEmpty() && groups.isEmpty();
    }

    public boolean covers(String server, String group) {
        if (everywhere()) {
            return true;
        }
        return server != null && servers.contains(server.strip().toLowerCase(Locale.ROOT))
                || group != null && groups.contains(group.strip().toLowerCase(Locale.ROOT));
    }

    public boolean negated() {
        return permission.startsWith(NEGATION);
    }

    public boolean permits(Predicate<String> permissions) {
        if (permission.isEmpty()) {
            return true;
        }
        return negated() ? !permissions.test(permission.substring(NEGATION.length())) : permissions.test(permission);
    }

    private Optional<String> pick(Locale locale) {
        if (locale == null || locale.getLanguage().isEmpty()) {
            return Optional.empty();
        }
        String exact = texts.get(locale.toLanguageTag().toLowerCase(Locale.ROOT));
        if (exact != null) {
            return Optional.of(exact);
        }
        String language = locale.getLanguage().toLowerCase(Locale.ROOT);
        String base = texts.get(language);
        if (base != null) {
            return Optional.of(base);
        }
        for (Map.Entry<String, String> text : texts.entrySet()) {
            if (text.getKey().startsWith(language + "-")) {
                return Optional.of(text.getValue());
            }
        }
        return Optional.empty();
    }

    private static String id(String value) {
        String normalized = value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
        if (!ID.matcher(normalized).matches()) {
            throw new IllegalArgumentException("'" + value + "' is no announcement id, use 1 to 48 of a-z, 0-9, - and _");
        }
        return normalized;
    }

    private static Map<String, String> texts(Map<String, String> texts) {
        if (texts == null || texts.isEmpty()) {
            throw new IllegalArgumentException("an announcement needs at least one text");
        }
        Map<String, String> copy = new LinkedHashMap<>();
        texts.forEach((language, text) -> {
            String key = language(language);
            if (text == null || text.isBlank()) {
                throw new IllegalArgumentException("the text for '" + key + "' is empty");
            }
            copy.put(key, text);
        });
        return Collections.unmodifiableMap(copy);
    }

    private static List<String> nameList(Collection<String> names) {
        return names == null ? List.of() : new ArrayList<>(names);
    }

    private static List<String> names(List<String> values) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        Set<String> names = new LinkedHashSet<>();
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                names.add(value.strip().toLowerCase(Locale.ROOT));
            }
        }
        return List.copyOf(names);
    }

    private static String permission(String value) {
        String normalized = value == null ? "" : value.strip();
        if (normalized.equals(NEGATION) || normalized.chars().anyMatch(Character::isWhitespace)) {
            throw new IllegalArgumentException("'" + value + "' is no permission");
        }
        return normalized;
    }
}

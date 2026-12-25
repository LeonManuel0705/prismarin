// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.npc;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.prismarin.lobby.api.LobbyNpc;
import net.prismarin.shared.text.Numbers;

public final class NpcLines {

    public static final String NAME = "name";
    public static final String GROUP = "group";
    public static final String ONLINE = "online";
    public static final String JOINABLE = "joinable";
    public static final String STATE = "state";
    public static final String QUEUE = "queue";

    private static final Set<String> GROUP_ONLY = Set.of(GROUP, ONLINE, JOINABLE, STATE, QUEUE);
    private static final Pattern PLACEHOLDER = Pattern.compile("%([a-z0-9_-]+)%|<([a-z0-9_-]+)>");

    public record Data(boolean named, boolean grouped, int online, int joinable, int queue) {
    }

    private NpcLines() {
        throw new AssertionError();
    }

    public static List<String> chosen(LobbyNpc npc, List<String> defaults, String language, String fallback) {
        return own(npc.lines(), language, fallback).orElse(defaults);
    }

    public static Optional<List<String>> own(Map<String, List<String>> lines, String language, String fallback) {
        if (lines.isEmpty()) {
            return Optional.empty();
        }
        return pick(lines, language)
                .or(() -> Optional.ofNullable(lines.get(LobbyNpc.EVERY_LANGUAGE)))
                .or(() -> pick(lines, fallback))
                .or(() -> Optional.of(lines.values().iterator().next()));
    }

    public static List<String> visible(List<String> templates, Data data) {
        return templates.stream().filter(template -> shown(template, data)).toList();
    }

    public static Map<String, String> numbers(Data data, Locale locale) {
        return Map.of(ONLINE, Numbers.format(data.online(), locale),
                JOINABLE, Numbers.format(data.joinable(), locale),
                QUEUE, Numbers.format(data.queue(), locale));
    }

    static boolean shown(String template, Data data) {
        Set<String> used = placeholders(template);
        if (!data.grouped() && used.stream().anyMatch(GROUP_ONLY::contains)) {
            return false;
        }
        if (used.contains(QUEUE) && data.queue() <= 0) {
            return false;
        }
        return !used.contains(NAME) || data.named() || data.grouped();
    }

    static Set<String> placeholders(String template) {
        Set<String> found = new HashSet<>();
        Matcher matcher = PLACEHOLDER.matcher(template);
        while (matcher.find()) {
            found.add(matcher.group(1) != null ? matcher.group(1) : matcher.group(2));
        }
        return found;
    }

    private static Optional<List<String>> pick(Map<String, List<String>> lines, String language) {
        String tag = language == null ? "" : language.strip().toLowerCase(Locale.ROOT).replace('_', '-');
        if (tag.isEmpty()) {
            return Optional.empty();
        }
        List<String> exact = lines.get(tag);
        if (exact != null) {
            return Optional.of(exact);
        }
        String base = tag.contains("-") ? tag.substring(0, tag.indexOf('-')) : tag;
        List<String> general = lines.get(base);
        if (general != null) {
            return Optional.of(general);
        }
        return lines.entrySet().stream()
                .filter(entry -> entry.getKey().startsWith(base + "-"))
                .map(Map.Entry::getValue)
                .findFirst();
    }
}

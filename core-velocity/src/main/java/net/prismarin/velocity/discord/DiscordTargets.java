// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

public record DiscordTargets(boolean whitelist, List<String> entries) {

    static final DiscordTargets EVERYTHING = new DiscordTargets(false, List.of());
    static final String WHITELIST = "whitelist";
    static final String BLACKLIST = "blacklist";

    private static final String ANY = "*";
    private static final String NETWORK = "network";
    private static final String GROUP = "group:";
    private static final Pattern NAME = Pattern.compile("[a-z0-9_.-]+");

    public record Place(String server, String group) {

        public static final Place WHOLE_NETWORK = new Place(null, null);

        public static Place server(String name, String group) {
            return new Place(name.toLowerCase(Locale.ROOT), group == null ? null : group.toLowerCase(Locale.ROOT));
        }

        public static Place group(String name) {
            return new Place(null, name.toLowerCase(Locale.ROOT));
        }
    }

    public DiscordTargets {
        entries = List.copyOf(entries);
    }

    static DiscordTargets of(boolean whitelist, List<String> lines, String path, List<String> problems) {
        List<String> entries = new ArrayList<>();
        for (String line : lines) {
            String entry = line.strip().toLowerCase(Locale.ROOT);
            String name = entry.startsWith(GROUP) ? entry.substring(GROUP.length()) : entry;
            if (entry.equals(ANY) || NAME.matcher(name).matches()) {
                entries.add(entry);
            } else {
                problems.add(path + " entry '" + DiscordText.shown(line) + "' is no server name, no group"
                        + " (group:<name>), not network and not *, it is left out");
            }
        }
        return new DiscordTargets(whitelist, entries);
    }

    boolean allows(Place place) {
        return whitelist == entries.stream().anyMatch(entry -> matches(entry, place));
    }

    private static boolean matches(String entry, Place place) {
        if (entry.equals(ANY) || entry.equals(place.server())) {
            return true;
        }
        if (entry.startsWith(GROUP)) {
            return entry.substring(GROUP.length()).equals(place.group());
        }
        return entry.equals(NETWORK) && place.equals(Place.WHOLE_NETWORK);
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.travel;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

public record PlaceRules(Mode mode, List<Entry> entries) {

    public static final PlaceRules EVERYWHERE = new PlaceRules(Mode.BLACKLIST, List.of());

    private static final String ANY = "*";
    private static final String GROUP = "group:";
    private static final Pattern NAME = Pattern.compile("[a-z0-9_.-]+");
    private static final Pattern WORLD = Pattern.compile("[^\\s/]+");

    public enum Mode {
        WHITELIST,
        BLACKLIST;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Optional<Mode> byId(String id) {
            if (id == null) {
                return Optional.empty();
            }
            for (Mode mode : values()) {
                if (mode.id().equalsIgnoreCase(id.strip())) {
                    return Optional.of(mode);
                }
            }
            return Optional.empty();
        }
    }

    public enum Target {
        ANY_SERVER,
        SERVER,
        GROUP
    }

    public record Entry(Target target, String name, Optional<String> world) {

        public Entry {
            Objects.requireNonNull(target, "target");
            name = name == null ? "" : name.toLowerCase(Locale.ROOT);
            world = world == null ? Optional.empty() : world.map(value -> value.toLowerCase(Locale.ROOT));
        }

        public boolean matches(String server, String group, String worldName) {
            boolean place = switch (target) {
                case ANY_SERVER -> true;
                case SERVER -> name.equalsIgnoreCase(server == null ? "" : server.strip());
                case GROUP -> name.equalsIgnoreCase(group == null ? "" : group.strip());
            };
            return place && world.map(wanted -> wanted.equalsIgnoreCase(worldName == null ? "" : worldName.strip()))
                    .orElse(true);
        }
    }

    public sealed interface Parsed permits Valid, Invalid {
    }

    public record Valid(Entry entry) implements Parsed {
    }

    public record Invalid(String reason) implements Parsed {
    }

    public PlaceRules {
        Objects.requireNonNull(mode, "mode");
        entries = List.copyOf(entries);
    }

    public static PlaceRules of(Mode mode, List<String> lines, String path, List<String> problems) {
        List<Entry> entries = new ArrayList<>();
        for (String line : lines) {
            switch (parse(line)) {
                case Valid valid -> entries.add(valid.entry());
                case Invalid invalid -> problems.add(path + " entry '" + line + "' " + invalid.reason()
                        + ", it is left out");
            }
        }
        return new PlaceRules(mode, entries);
    }

    public static Parsed parse(String line) {
        if (line == null || line.isBlank()) {
            return new Invalid("is empty");
        }
        String text = line.strip().toLowerCase(Locale.ROOT);
        int slash = text.indexOf('/');
        if (slash >= 0 && text.indexOf('/', slash + 1) >= 0) {
            return new Invalid("has more than one /, write <server>/<world>");
        }
        String place = slash >= 0 ? text.substring(0, slash) : text;
        Optional<String> world = Optional.empty();
        if (slash >= 0) {
            String worldText = text.substring(slash + 1);
            if (!WORLD.matcher(worldText).matches()) {
                return new Invalid("has no world after the /");
            }
            world = worldText.equals(ANY) ? Optional.empty() : Optional.of(worldText);
        }
        if (place.equals(ANY)) {
            return new Valid(new Entry(Target.ANY_SERVER, "", world));
        }
        if (place.startsWith(GROUP)) {
            String group = place.substring(GROUP.length());
            if (!NAME.matcher(group).matches()) {
                return new Invalid("needs a group name after group:");
            }
            return new Valid(new Entry(Target.GROUP, group, world));
        }
        if (!NAME.matcher(place).matches()) {
            return new Invalid(place.isEmpty() ? "has no server before the /, use * for every server"
                    : "is no server name, a group (group:<name>) or *");
        }
        return new Valid(new Entry(Target.SERVER, place, world));
    }

    public boolean allows(String server, String group, String world) {
        boolean listed = entries.stream().anyMatch(entry -> entry.matches(server, group, world));
        return mode == Mode.WHITELIST ? listed : !listed;
    }
}

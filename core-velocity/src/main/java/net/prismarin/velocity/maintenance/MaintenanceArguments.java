// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.MonthDay;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.prismarin.api.admin.MaintenanceSchedule;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.shared.moderation.Durations;

final class MaintenanceArguments {

    static final Duration MAX_DELAY = MaintenanceSchedule.MAX_DELAY;
    static final int MAX_REASON = MaintenanceSchedule.MAX_REASON;
    private static final Duration NEXT_YEAR = Duration.ofDays(180);
    private static final Pattern TIME = Pattern.compile("(\\d{1,2}):(\\d{2})");
    private static final Pattern DATE = Pattern.compile("(\\d{1,2})\\.(\\d{1,2})\\.(\\d{4})?");
    private static final Pattern PLAYER = Pattern.compile("[A-Za-z0-9_.*+-]{1,32}");
    private static final List<String> ACTIONS = List.of("on", "off", "extend", "cancel", "status");
    private static final List<String> LENGTHS = List.of("10m", "30m", "1h", "2h");
    private static final List<String> TIMES = List.of("12:00", "18:00", "22:00");

    private final MaintenanceSettings settings;
    private final MaintenanceNames names;
    private final MaintenanceScope scope;

    MaintenanceArguments(MaintenanceSettings settings, MaintenanceNames names, MaintenanceScope scope) {
        this.settings = settings;
        this.names = names;
        this.scope = scope;
    }

    MaintenanceRequest parse(String[] args, long now) {
        try {
            return read(new Words(args), now);
        } catch (Refused e) {
            return e.problem;
        }
    }

    static String timerCommand(String[] args) {
        List<String> words = new ArrayList<>();
        String reason = "";
        for (int index = 0; index < args.length; index++) {
            if (args[index].equalsIgnoreCase("reason")) {
                reason = " " + String.join(" ", List.of(args).subList(index, args.length));
                break;
            }
            if (!args[index].equalsIgnoreCase("confirm")) {
                words.add(args[index]);
            }
        }
        return "/maintenance " + String.join(" ", words) + (reason.isEmpty() ? " in " : " in 10m" + reason);
    }

    private MaintenanceRequest read(Words words, long now) {
        if (!words.more()) {
            return new MaintenanceRequest.Help();
        }
        String first = words.next();
        switch (first) {
            case "status" -> {
                return new MaintenanceRequest.Status();
            }
            case "list" -> {
                return new MaintenanceRequest.Listing();
            }
            case "confirm" -> {
                return new MaintenanceRequest.Confirm(words.more() ? words.nextRaw() : "");
            }
            case "add", "remove" -> {
                String player = words.value(first);
                if (!PLAYER.matcher(player).matches()) {
                    throw refused("maintenance.error-player", "player", player);
                }
                Optional<MaintenanceTarget> target = words.more()
                        ? Optional.of(grantTarget(words.next(), words)) : Optional.empty();
                words.end();
                return first.equals("add") ? new MaintenanceRequest.Grant(player, target)
                        : new MaintenanceRequest.Revoke(player, target);
            }
            case "network", "server", "group" -> {
                MaintenanceTarget target = target(first, words);
                return words.more() ? action(target, words.next(), words, now) : new MaintenanceRequest.Help();
            }
            default -> {
                return action(MaintenanceTarget.NETWORK, first, words, now);
            }
        }
    }

    private MaintenanceTarget grantTarget(String word, Words words) {
        if (word.equals("server") || word.equals("group") || word.equals("network")) {
            return target(word, words);
        }
        return MaintenanceTarget.parse(word).map(this::known)
                .orElseThrow(() -> refused("maintenance.error-option", "option", word));
    }

    private MaintenanceTarget target(String type, Words words) {
        if (type.equals("network")) {
            return known(MaintenanceTarget.NETWORK);
        }
        String name = words.value(type);
        return known(MaintenanceTarget.parse(type + ":" + name)
                .orElseThrow(() -> refused("maintenance.error-" + type, "name", name)));
    }

    private MaintenanceTarget known(MaintenanceTarget target) {
        if (!scope.covers(target)) {
            throw refused("maintenance.module-off", "module",
                    target.isNetwork() ? "maintenance" : "server-maintenance");
        }
        boolean known = switch (target.kind()) {
            case NETWORK -> true;
            case SERVER -> names.servers().contains(target.name());
            case GROUP -> names.groups().contains(target.name());
        };
        if (!known) {
            throw refused(target.isServer() ? "maintenance.error-server" : "maintenance.error-group", "name",
                    target.name());
        }
        return target;
    }

    private MaintenanceRequest action(MaintenanceTarget target, String action, Words words, long now) {
        if (action.equals("status")) {
            return new MaintenanceRequest.Status();
        }
        if (!ACTIONS.contains(action)) {
            return new MaintenanceRequest.Help();
        }
        known(target);
        return switch (action) {
            case "on" -> open(target, words, now);
            case "extend" -> {
                Duration by = duration("extend", words);
                words.end();
                yield new MaintenanceRequest.Extend(target, by);
            }
            case "off" -> {
                words.end();
                yield new MaintenanceRequest.Off(target);
            }
            default -> {
                words.end();
                yield new MaintenanceRequest.Cancel(target);
            }
        };
    }

    private MaintenanceRequest open(MaintenanceTarget target, Words words, long now) {
        String kind = "";
        String reason = "";
        Duration delay = Duration.ZERO;
        Duration length = null;
        String until = null;
        Set<String> seen = new HashSet<>();
        while (words.more()) {
            String word = words.next();
            if (!seen.add(word)) {
                throw refused("maintenance.error-repeated", "option", word);
            }
            boolean named = settings.kinds().contains(word);
            if (named && !kind.isEmpty() || word.equals("until") && seen.contains("for")
                    || word.equals("for") && seen.contains("until")) {
                throw refused("maintenance.error-twice", "option", word);
            }
            if (named) {
                kind = word;
                continue;
            }
            switch (word) {
                case "in" -> delay = duration("in", words);
                case "for" -> length = duration("for", words);
                case "until" -> until = moment(words);
                case "confirm" -> {
                }
                case "reason" -> reason = words.rest();
                default -> throw refused("maintenance.error-option", "option", word);
            }
        }
        if (delay.compareTo(MAX_DELAY) > 0) {
            throw refused("maintenance.error-delay", "days", String.valueOf(MAX_DELAY.toDays()));
        }
        if (seen.contains("reason") && reason.isEmpty()) {
            throw refused("maintenance.error-value", "option", "reason");
        }
        if (reason.length() > MAX_REASON) {
            throw refused("maintenance.error-reason", "max", String.valueOf(MAX_REASON));
        }
        long start = Durations.after(now, delay);
        long end = until != null ? end(until, start)
                : length != null ? Durations.after(start, length) : MaintenanceEntry.OPEN_END;
        return new MaintenanceRequest.Open(new MaintenanceOrder(target, kind, reason, start, end),
                seen.contains("in"), seen.contains("confirm"));
    }

    private static Duration duration(String option, Words words) {
        String value = words.value(option);
        return Durations.parse(value).orElseThrow(() -> refused("maintenance.error-duration", "value", value));
    }

    private static String moment(Words words) {
        String value = words.value("until");
        return DATE.matcher(value).matches() ? value + " " + words.value("until") : value;
    }

    private long end(String until, long start) {
        String[] parts = until.split(" ");
        ZonedDateTime begin = Instant.ofEpochMilli(start).atZone(settings.zone());
        try {
            LocalTime time = time(parts[parts.length - 1]);
            if (parts.length == 1) {
                ZonedDateTime end = begin.toLocalDate().atTime(time).atZone(settings.zone());
                return millis(end.isAfter(begin) ? end
                        : begin.toLocalDate().plusDays(1).atTime(time).atZone(settings.zone()));
            }
            Matcher date = DATE.matcher(parts[0]);
            if (!date.matches()) {
                throw new DateTimeException(until);
            }
            int month = Integer.parseInt(date.group(2));
            int day = Integer.parseInt(date.group(1));
            if (date.group(3) != null) {
                ZonedDateTime end = LocalDate.of(Integer.parseInt(date.group(3)), month, day).atTime(time)
                        .atZone(settings.zone());
                if (!end.isAfter(begin)) {
                    throw refused("maintenance.error-past", "value", until);
                }
                return millis(end);
            }
            return millis(next(MonthDay.of(month, day), time, begin, until));
        } catch (DateTimeException e) {
            throw refused("maintenance.error-time", "value", until);
        }
    }

    private ZonedDateTime next(MonthDay day, LocalTime time, ZonedDateTime begin, String until) {
        int year = begin.getYear();
        while (!day.isValidYear(year) || !day.atYear(year).atTime(time).atZone(settings.zone()).isAfter(begin)) {
            year++;
        }
        ZonedDateTime end = day.atYear(year).atTime(time).atZone(settings.zone());
        if (year > begin.getYear() && Duration.between(begin, end).compareTo(NEXT_YEAR) > 0) {
            throw refused(day.isValidYear(begin.getYear()) ? "maintenance.error-past" : "maintenance.error-far",
                    "value", until);
        }
        return end;
    }

    private static LocalTime time(String text) {
        Matcher matcher = TIME.matcher(text);
        if (!matcher.matches()) {
            throw new DateTimeException(text);
        }
        return LocalTime.of(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)));
    }

    private static long millis(ZonedDateTime time) {
        return time.toInstant().toEpochMilli();
    }

    List<String> suggest(String[] args) {
        String current = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        List<String> before = args.length == 0 ? List.of()
                : Stream.of(args).limit(args.length - 1L).map(word -> word.toLowerCase(Locale.ROOT)).toList();
        return options(before).stream().filter(option -> option.toLowerCase(Locale.ROOT).startsWith(current))
                .toList();
    }

    private Collection<String> options(List<String> before) {
        if (before.isEmpty()) {
            List<String> options = new ArrayList<>(scope.network() ? ACTIONS : List.of("status"));
            if (scope.servers()) {
                options.addAll(List.of("server", "group"));
            }
            options.addAll(List.of("add", "remove", "list"));
            return options;
        }
        String first = before.getFirst();
        List<String> rest = before.subList(1, before.size());
        return switch (first) {
            case "server", "group" -> !scope.servers() ? List.of()
                    : rest.isEmpty() ? names(first) : actionOptions(rest.subList(1, rest.size()));
            case "network" -> scope.network() ? actionOptions(rest) : List.of();
            case "add", "remove" -> grantOptions(first, rest);
            default -> scope.network() ? actionOptions(before) : List.of();
        };
    }

    private Collection<String> names(String type) {
        return type.equals("server") ? names.servers() : names.groups();
    }

    private Collection<String> grantOptions(String action, List<String> rest) {
        if (rest.isEmpty()) {
            return action.equals("remove") ? names.access() : List.of();
        }
        if (rest.size() == 1) {
            List<String> options = new ArrayList<>(scope.network() ? List.of("network") : List.of());
            options.addAll(scope.servers() ? List.of("server", "group") : List.of());
            return options;
        }
        String type = rest.get(1);
        return rest.size() == 2 && (type.equals("server") || type.equals("group")) ? names(type) : List.of();
    }

    private Collection<String> actionOptions(List<String> before) {
        if (before.isEmpty()) {
            return ACTIONS;
        }
        if (before.getFirst().equals("extend")) {
            return before.size() == 1 ? LENGTHS : List.of();
        }
        if (!before.getFirst().equals("on") || before.contains("reason")) {
            return List.of();
        }
        String last = before.getLast();
        if (last.equals("in") || last.equals("for")) {
            return LENGTHS;
        }
        if (last.equals("until") || DATE.matcher(last).matches()) {
            return TIMES;
        }
        List<String> options = new ArrayList<>();
        if (before.stream().noneMatch(settings.kinds()::contains)) {
            options.addAll(settings.kinds());
        }
        if (!before.contains("in")) {
            options.add("in");
        }
        if (!before.contains("for") && !before.contains("until")) {
            options.addAll(List.of("for", "until"));
        }
        if (!before.contains("confirm")) {
            options.add("confirm");
        }
        options.add("reason");
        return options;
    }

    private static Refused refused(String key, String placeholder, String value) {
        return new Refused(new MaintenanceRequest.Problem(key, Map.of(placeholder, value)));
    }

    private static final class Refused extends RuntimeException {

        private static final long serialVersionUID = 1L;
        private final transient MaintenanceRequest.Problem problem;

        private Refused(MaintenanceRequest.Problem problem) {
            super(problem.key(), null, false, false);
            this.problem = problem;
        }
    }

    private static final class Words {

        private final List<String> words;
        private int index;

        private Words(String[] words) {
            this.words = Stream.of(words).filter(word -> !word.isBlank()).toList();
        }

        private boolean more() {
            return index < words.size();
        }

        private String nextRaw() {
            return words.get(index++);
        }

        private String next() {
            return nextRaw().toLowerCase(Locale.ROOT);
        }

        private String value(String option) {
            if (!more()) {
                throw refused("maintenance.error-value", "option", option);
            }
            return nextRaw();
        }

        private String rest() {
            String rest = String.join(" ", words.subList(index, words.size())).strip();
            index = words.size();
            return rest;
        }

        private void end() {
            if (more()) {
                throw refused("maintenance.error-option", "option", nextRaw());
            }
        }
    }
}

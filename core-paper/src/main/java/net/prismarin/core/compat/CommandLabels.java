// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.compat;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.command.PluginIdentifiableCommand;
import org.bukkit.plugin.Plugin;

public final class CommandLabels {

    public static final String CORE_PLUGIN = "PrismarinCore";
    public static final String LOBBY_PLUGIN = "PrismarinLobby";
    public static final String CORE_NAMESPACE = "prismarincore";
    public static final Set<String> PRISMARIN_PLUGINS = Set.of(CORE_PLUGIN, LOBBY_PLUGIN);

    private static final String MINECRAFT = "minecraft";
    private static final String FREE = "(?<![\\w:/.<])";
    private static final String STYLE = "(?:[&\u00a7][0-9a-fk-or]|&#\\p{XDigit}{6})";
    private static final String BEFORE_LABEL = "(?:" + FREE + "|(?<=(?:" + FREE + "|(?<=" + STYLE + "))" + STYLE + ")"
            + "|(?<=<click:(?:run|suggest)_command:))";

    private CommandLabels() {
        throw new AssertionError();
    }

    public static String core(String commandLine) {
        return "/" + CORE_NAMESPACE + ":" + commandLine;
    }

    public static Optional<String> owner(Command command) {
        if (command instanceof PluginIdentifiableCommand identifiable) {
            Plugin plugin = identifiable.getPlugin();
            return plugin == null ? Optional.empty() : Optional.ofNullable(plugin.getName());
        }
        return Optional.empty();
    }

    private static boolean enabled(Command command) {
        return command instanceof PluginIdentifiableCommand identifiable && identifiable.getPlugin() != null
                && identifiable.getPlugin().isEnabled();
    }

    public static boolean prismarin(Command command) {
        return owner(command).filter(PRISMARIN_PLUGINS::contains).isPresent();
    }

    public static boolean registered(CommandMap map, Command command) {
        return map.getKnownCommands().values().stream().anyMatch(known -> known == command);
    }

    public static Map<String, String> unregister(CommandMap map, Command command) {
        Map<String, Command> known = map.getKnownCommands();
        command.unregister(map);
        return release(known, command, CommandLabels::prismarin);
    }

    static Map<String, String> release(Map<String, Command> known, Command command, Predicate<Command> ours) {
        List<String> labels = known.entrySet().stream()
                .filter(entry -> entry.getValue() == command)
                .map(Map.Entry::getKey)
                .toList();
        labels.forEach(known::remove);
        Map<String, String> restored = new LinkedHashMap<>();
        if (labels.stream().noneMatch(CommandLabels::plain)) {
            return restored;
        }
        Rivals rivals = Rivals.of(List.copyOf(known.entrySet()), ours);
        for (String label : labels) {
            if (!plain(label) || known.containsKey(label)) {
                continue;
            }
            Optional<Rival> other = rivals.best(label);
            if (other.isPresent()) {
                known.put(label, other.get().command());
                restored.put(label, other.get().plugin());
                continue;
            }
            Command vanilla = known.get(MINECRAFT + ":" + label);
            if (vanilla != null) {
                known.put(label, vanilla);
                restored.put(label, MINECRAFT);
            }
        }
        return restored;
    }

    public static List<LabelClaim> settle(Map<String, Command> known, Predicate<Command> ours,
                                          Predicate<Command> keep) {
        List<Map.Entry<String, Command>> snapshot = List.copyOf(known.entrySet());
        Rivals rivals = Rivals.of(snapshot, ours);
        List<LabelClaim> claims = new ArrayList<>();
        for (Map.Entry<String, Command> entry : snapshot) {
            String label = entry.getKey();
            Command own = entry.getValue();
            if (!plain(label) || own == null || !ours.test(own)) {
                continue;
            }
            Optional<Rival> other = rivals.best(label);
            if (other.isEmpty()) {
                continue;
            }
            boolean kept = keep.test(own);
            if (!kept) {
                known.put(label, other.get().command());
            }
            claims.add(new LabelClaim(label, other.get().plugin(), own.getName(), fallback(own, label),
                    kept ? LabelClaim.Outcome.KEPT : LabelClaim.Outcome.LEFT));
        }
        claims.addAll(takeBack(known, snapshot, ours, keep));
        return claims;
    }

    private static List<LabelClaim> takeBack(Map<String, Command> known, List<Map.Entry<String, Command>> snapshot,
                                             Predicate<Command> ours, Predicate<Command> keep) {
        List<Map.Entry<String, Command>> namespaced = snapshot.stream()
                .filter(entry -> !plain(entry.getKey()) && entry.getValue() != null && ours.test(entry.getValue()))
                .sorted(Map.Entry.comparingByKey(Comparator.naturalOrder()))
                .toList();
        Set<String> seen = new HashSet<>();
        List<LabelClaim> claims = new ArrayList<>();
        for (Map.Entry<String, Command> entry : namespaced) {
            Command own = entry.getValue();
            String label = entry.getKey().substring(entry.getKey().indexOf(':') + 1);
            if (!keep.test(own) || !seen.add(label)) {
                continue;
            }
            Command holder = known.get(label);
            Optional<String> other = holder == null || ours.test(holder) ? Optional.empty() : owner(holder);
            if (other.isEmpty()) {
                continue;
            }
            known.put(label, own);
            claims.add(new LabelClaim(label, other.get(), own.getName(), fallback(own, label),
                    LabelClaim.Outcome.TAKEN_BACK));
        }
        return claims;
    }

    public static List<LabelClaim> check(Map<String, Command> known, Collection<LabelClaim> claims,
                                         Predicate<Command> ours) {
        List<LabelClaim> checked = new ArrayList<>();
        for (LabelClaim claim : claims) {
            if (claim.outcome() == LabelClaim.Outcome.LEFT) {
                checked.add(claim);
                continue;
            }
            Command holder = known.get(claim.label());
            if (holder != null && ours.test(holder)) {
                checked.add(claim.outcome() == LabelClaim.Outcome.NOT_KEPT
                        ? claim.with(LabelClaim.Outcome.TAKEN_BACK, claim.plugin()) : claim);
            } else {
                String plugin = holder == null ? claim.plugin() : owner(holder).orElse(claim.plugin());
                checked.add(claim.with(LabelClaim.Outcome.NOT_KEPT, plugin));
            }
        }
        return checked;
    }

    public static UnaryOperator<String> router(Map<String, String> fallbacks) {
        if (fallbacks.isEmpty()) {
            return UnaryOperator.identity();
        }
        Map<String, String> targets = new HashMap<>();
        fallbacks.forEach((label, fallback) -> targets.put(label.toLowerCase(Locale.ROOT), fallback));
        Pattern pattern = Pattern.compile(BEFORE_LABEL + "/(" + new TreeSet<>(targets.keySet()).stream()
                .map(Pattern::quote).collect(Collectors.joining("|")) + ")(?![\\w:-])", Pattern.CASE_INSENSITIVE);
        return text -> text == null ? null : pattern.matcher(text).replaceAll(match -> Matcher.quoteReplacement(
                "/" + targets.get(match.group(1).toLowerCase(Locale.ROOT))));
    }

    private static String fallback(Command own, String label) {
        return owner(own).orElseThrow().toLowerCase(Locale.ROOT) + ":" + label;
    }

    private static boolean plain(String label) {
        return label.indexOf(':') < 0;
    }

    private record Rival(Command command, String plugin, int rank) {
    }

    private static final class Rivals {

        private final Map<String, Rival> best = new HashMap<>();

        static Rivals of(List<Map.Entry<String, Command>> entries, Predicate<Command> ours) {
            Rivals rivals = new Rivals();
            for (Map.Entry<String, Command> entry : entries) {
                Command candidate = entry.getValue();
                if (candidate == null || ours.test(candidate) || !enabled(candidate)) {
                    continue;
                }
                Optional<String> owner = owner(candidate);
                if (owner.isEmpty()) {
                    continue;
                }
                rivals.offer(candidate.getName(), new Rival(candidate, owner.get(), 0));
                for (String alias : candidate.getAliases()) {
                    rivals.offer(alias, new Rival(candidate, owner.get(), 1));
                }
                String key = entry.getKey();
                int separator = key.lastIndexOf(':');
                if (separator >= 0) {
                    rivals.offer(key.substring(separator + 1), new Rival(candidate, owner.get(), 1));
                }
            }
            return rivals;
        }

        Optional<Rival> best(String label) {
            return Optional.ofNullable(best.get(label.toLowerCase(Locale.ROOT)));
        }

        private void offer(String label, Rival rival) {
            best.merge(label.toLowerCase(Locale.ROOT), rival, (current, offered) -> offered.rank() < current.rank()
                    || offered.rank() == current.rank() && offered.plugin().compareToIgnoreCase(current.plugin()) < 0
                    ? offered : current);
        }
    }
}

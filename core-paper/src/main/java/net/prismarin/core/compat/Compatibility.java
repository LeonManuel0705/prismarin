// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.compat;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import net.prismarin.core.CoreModules;
import net.prismarin.core.ModuleState;
import net.prismarin.core.command.BalanceCommand;
import net.prismarin.core.essentials.EssentialsFeature;
import net.prismarin.core.home.HomeSettings;
import net.prismarin.core.spawn.SpawnSettings;
import net.prismarin.core.warp.WarpSettings;
import org.bukkit.command.Command;
import org.bukkit.plugin.ServicePriority;

@Singleton
public final class Compatibility {

    private static final Map<String, String> COMMAND_MODULES = commandModules();

    private final ModuleState modules;
    private final Set<String> keptPlugins = ConcurrentHashMap.newKeySet();
    private final Map<String, String> leftLater = new ConcurrentHashMap<>();
    private final Map<String, String> keptLater = new ConcurrentHashMap<>();
    private final Map<String, LabelClaim> labels = new ConcurrentHashMap<>();
    private final List<Runnable> afterSettling = new ArrayList<>();
    private boolean settled;

    @Inject
    public Compatibility(ModuleState modules) {
        this.modules = modules;
    }

    public static Optional<String> moduleOf(String command) {
        return Optional.ofNullable(COMMAND_MODULES.get(command));
    }

    public static Optional<String> stepBack(CompatibilityMode mode, List<String> rivals) {
        return mode == CompatibilityMode.AUTO && !rivals.isEmpty() ? Optional.of(rivals.getFirst()) : Optional.empty();
    }

    public static ServicePriority vaultPriority(CompatibilityMode mode) {
        return mode == CompatibilityMode.KEEP ? ServicePriority.High : ServicePriority.Lowest;
    }

    public void keepCommandsOf(String plugin, boolean keep) {
        if (keep) {
            keptPlugins.add(plugin);
        } else {
            keptPlugins.remove(plugin);
        }
    }

    public boolean keeps(Command own) {
        String plugin = CommandLabels.owner(own).orElse("");
        if (!plugin.equals(CommandLabels.CORE_PLUGIN)) {
            return keptPlugins.contains(plugin);
        }
        Optional<String> module = own instanceof BalanceCommand ? Optional.of(CoreModules.ECONOMY_COMMANDS)
                : moduleOf(own.getName());
        return module.map(name -> modules.mode(name) == CompatibilityMode.KEEP).orElse(true);
    }

    public void leftLater(String module, String plugin) {
        leftLater.put(module, plugin);
    }

    public void keptLater(String module, String plugin) {
        keptLater.put(module, plugin);
    }

    public void returned(String module) {
        leftLater.remove(module);
        keptLater.remove(module);
    }

    public void labels(List<LabelClaim> claims) {
        claims.forEach(claim -> labels.put(claim.label(), claim));
    }

    public void forget(Predicate<LabelClaim> gone) {
        labels.values().removeIf(gone);
    }

    public List<LabelClaim> claims() {
        return List.copyOf(labels.values());
    }

    public Map<String, String> routes() {
        Map<String, String> routes = new TreeMap<>();
        labels.values().stream()
                .filter(claim -> !claim.kept())
                .forEach(claim -> routes.put(claim.label(), claim.fallback()));
        return routes;
    }

    public String typed(String label) {
        LabelClaim claim = labels.get(label);
        return "/" + (claim == null || claim.kept() ? label : claim.fallback());
    }

    public void whenSettled(Runnable action) {
        if (settled) {
            action.run();
        } else {
            afterSettling.add(action);
        }
    }

    public void settled() {
        settled = true;
        List<Runnable> waiting = List.copyOf(afterSettling);
        afterSettling.clear();
        waiting.forEach(Runnable::run);
    }

    public boolean leftTo(Predicate<String> plugin) {
        return labels.values().stream()
                .anyMatch(claim -> claim.outcome() == LabelClaim.Outcome.LEFT && plugin.test(claim.plugin()));
    }

    public Overview overview() {
        Map<String, List<String>> modulesLeft = grouped();
        Map<String, List<LabelClaim>> commandsLeft = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        Map<String, List<String>> kept = grouped();
        Map<String, List<LabelClaim>> notKept = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        Map<String, String> left = new LinkedHashMap<>(modules.leftTo());
        left.putAll(leftLater);
        left.forEach((module, plugin) -> modulesLeft.computeIfAbsent(plugin, key -> new ArrayList<>()).add(module));
        Map<String, String> keptModules = new LinkedHashMap<>(modules.kept());
        keptModules.putAll(keptLater);
        keptModules.forEach((module, plugin) -> kept.computeIfAbsent(plugin, key -> new ArrayList<>()).add(module));
        labels.values().stream()
                .sorted((first, second) -> first.label().compareTo(second.label()))
                .forEach(claim -> {
                    if (claim.kept()) {
                        kept.computeIfAbsent(claim.plugin(), key -> new ArrayList<>()).add("/" + claim.label());
                    } else if (claim.outcome() == LabelClaim.Outcome.NOT_KEPT) {
                        notKept.computeIfAbsent(claim.plugin(), key -> new ArrayList<>()).add(claim);
                    } else {
                        commandsLeft.computeIfAbsent(claim.plugin(), key -> new ArrayList<>()).add(claim);
                    }
                });
        modulesLeft.values().forEach(names -> names.sort(null));
        kept.values().forEach(names -> names.sort(null));
        return new Overview(modulesLeft, commandsLeft, kept, notKept);
    }

    public List<String> summary(boolean lobby) {
        Overview overview = overview();
        List<String> lines = new ArrayList<>();
        if (overview.empty()) {
            lines.add("Compatibility: no other plugin provides the same as PRISMARIN, nothing was left to"
                    + " another plugin");
            return lines;
        }
        lines.add("Compatibility: PRISMARIN steps back where another plugin already does the same");
        overview.modulesLeft().forEach((plugin, names) -> lines.add("  Modules left to " + plugin + ": "
                + String.join(", ", names)));
        overview.commandsLeft().forEach((plugin, claims) -> lines.add("  Commands left to " + plugin + ": "
                + String.join(", ", claims.stream().map(claim -> "/" + claim.label() + " (PRISMARIN: /"
                + claim.fallback() + ")").toList())));
        overview.kept().forEach((plugin, names) -> lines.add("  Kept although " + plugin + " does the same: "
                + String.join(", ", names)));
        overview.notKept().forEach((plugin, claims) -> lines.add("  Not kept, " + plugin + " holds the name: "
                + String.join(", ", claims.stream().map(claim -> "/" + claim.label() + " (PRISMARIN: /"
                + claim.fallback() + ")").toList())));
        String hint = "  compatibility.<module> in config.yml: auto steps back, keep keeps PRISMARIN, off turns the"
                + " module off.";
        lines.add(lobby ? hint + " The lobby reads compatibility: auto or keep from its own config.yml." : hint);
        return lines;
    }

    private static Map<String, List<String>> grouped() {
        return new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    }

    private static Map<String, String> commandModules() {
        Map<String, String> modules = new HashMap<>();
        modules.put("economy", CoreModules.ECONOMY_COMMANDS);
        modules.put("network", CoreModules.NETWORK_MENU);
        modules.put("play", CoreModules.PLAY_COMMAND);
        modules.put("mod", CoreModules.STAFF_MODE);
        modules.put("level", CoreModules.LEVEL_COMMANDS);
        modules.put("rank", CoreModules.RANK_COMMANDS);
        modules.put("vanish", CoreModules.VANISH);
        modules.put("nick", CoreModules.NICK);
        modules.put("unnick", CoreModules.NICK);
        modules.put("realname", CoreModules.NICK);
        modules.put("mentions", CoreModules.MENTIONS);
        modules.put("settings", CoreModules.SETTINGS);
        modules.put("stats", CoreModules.STATS);
        modules.put("daily", CoreModules.DAILY_REWARDS);
        modules.put("playtime", CoreModules.PLAYTIME);
        modules.put("joinme", CoreModules.JOINME);
        modules.put("cosmetics", CoreModules.COSMETICS);
        for (EssentialsFeature feature : EssentialsFeature.values()) {
            feature.commands().forEach(command -> modules.put(command, CoreModules.ESSENTIALS));
        }
        HomeSettings.COMMANDS.forEach(command -> modules.put(command, CoreModules.HOMES));
        WarpSettings.COMMANDS.forEach(command -> modules.put(command, CoreModules.WARPS));
        SpawnSettings.COMMANDS.forEach(command -> modules.put(command, CoreModules.SPAWN));
        return Map.copyOf(modules);
    }

    public record Overview(Map<String, List<String>> modulesLeft, Map<String, List<LabelClaim>> commandsLeft,
                           Map<String, List<String>> kept, Map<String, List<LabelClaim>> notKept) {

        public boolean empty() {
            return modulesLeft.isEmpty() && commandsLeft.isEmpty() && kept.isEmpty() && notKept.isEmpty();
        }
    }
}

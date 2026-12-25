// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.compat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public record ProxyCompatibility(ModuleConflicts modules, ProxyCommands commands, BackendCommands backends) {

    public List<String> summary() {
        return lines(modules, commands.skipped(), commands.takenBack(), commands.takenBackUndetected());
    }

    public boolean quiet() {
        return quiet(modules, commands.skipped(), commands.takenBack(), commands.takenBackUndetected());
    }

    private static boolean quiet(ModuleConflicts modules, Map<String, String> skippedCommands,
                                 Map<String, String> takenBack, Map<String, String> takenBackUndetected) {
        return modules.steppedBack().isEmpty() && modules.kept().isEmpty() && modules.undetected().isEmpty()
                && modules.off().isEmpty() && modules.keptCommands().isEmpty() && skippedCommands.isEmpty()
                && takenBack.isEmpty() && takenBackUndetected.isEmpty();
    }

    static List<String> lines(ModuleConflicts modules, Map<String, String> skippedCommands) {
        return lines(modules, skippedCommands, Map.of(), Map.of());
    }

    static List<String> lines(ModuleConflicts modules, Map<String, String> skippedCommands,
                              Map<String, String> takenBack, Map<String, String> takenBackUndetected) {
        if (quiet(modules, skippedCommands, takenBack, takenBackUndetected)) {
            return List.of("Compatibility: no other plugin provides a PRISMARIN proxy feature");
        }
        List<String> lines = new ArrayList<>();
        lines.add("Compatibility with other plugins:");
        if (!modules.steppedBack().isEmpty()) {
            lines.add("  Modules left to other plugins: " + byPlugin(modules.steppedBack(), " to "));
        }
        if (!modules.kept().isEmpty()) {
            lines.add("  Modules kept by compatibility keep: " + byPlugin(modules.kept(), " next to "));
        }
        if (!modules.keptCommands().isEmpty()) {
            lines.add("  Modules that keep their commands on every server by compatibility keep: "
                    + String.join(", ", modules.keptCommands()));
        }
        if (!modules.undetected().isEmpty()) {
            lines.add("  Modules kept because compatibility.auto-detect is false: "
                    + byPlugin(modules.undetected(), " next to "));
        }
        if (!modules.off().isEmpty()) {
            lines.add("  Modules switched off by compatibility off: " + String.join(", ", modules.off()));
        }
        if (!skippedCommands.isEmpty()) {
            lines.add("  Commands left to other plugins: " + byPlugin(slashed(skippedCommands), " to "));
        }
        if (!takenBack.isEmpty()) {
            lines.add("  Commands taken back by compatibility keep: " + byPlugin(slashed(takenBack), " from "));
        }
        if (!takenBackUndetected.isEmpty()) {
            lines.add("  Commands taken back because compatibility.auto-detect is false: "
                    + byPlugin(slashed(takenBackUndetected), " from "));
        }
        if (!modules.steppedBack().isEmpty()) {
            lines.add("  Set compatibility.<module>: keep in config.yml to keep a module anyway.");
        }
        return List.copyOf(lines);
    }

    private static Map<String, String> slashed(Map<String, String> commands) {
        Map<String, String> slashed = new LinkedHashMap<>();
        commands.forEach((name, owner) -> slashed.put("/" + name, owner));
        return slashed;
    }

    private static String byPlugin(Map<String, String> owners, String joiner) {
        Map<String, List<String>> grouped = new LinkedHashMap<>();
        owners.forEach((item, plugin) -> grouped.computeIfAbsent(plugin, key -> new ArrayList<>()).add(item));
        return grouped.entrySet().stream()
                .map(entry -> String.join(", ", entry.getValue()) + joiner + entry.getKey())
                .collect(Collectors.joining("; "));
    }
}

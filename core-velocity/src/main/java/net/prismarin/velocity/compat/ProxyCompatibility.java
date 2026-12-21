package net.prismarin.velocity.compat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public record ProxyCompatibility(ModuleConflicts modules, ProxyCommands commands, BackendCommands backends) {

    public List<String> summary() {
        return lines(modules, commands.skipped());
    }

    public boolean quiet() {
        return quiet(modules, commands.skipped());
    }

    private static boolean quiet(ModuleConflicts modules, Map<String, String> skippedCommands) {
        return modules.steppedBack().isEmpty() && modules.kept().isEmpty() && modules.undetected().isEmpty()
                && modules.off().isEmpty() && skippedCommands.isEmpty();
    }

    static List<String> lines(ModuleConflicts modules, Map<String, String> skippedCommands) {
        if (quiet(modules, skippedCommands)) {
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
        if (!modules.undetected().isEmpty()) {
            lines.add("  Modules kept because compatibility.auto-detect is false: "
                    + byPlugin(modules.undetected(), " next to "));
        }
        if (!modules.off().isEmpty()) {
            lines.add("  Modules switched off by compatibility off: " + String.join(", ", modules.off()));
        }
        if (!skippedCommands.isEmpty()) {
            Map<String, String> commands = new LinkedHashMap<>();
            skippedCommands.forEach((name, owner) -> commands.put("/" + name, owner));
            lines.add("  Commands left to other plugins: " + byPlugin(commands, " to "));
        }
        if (!modules.steppedBack().isEmpty()) {
            lines.add("  Set compatibility.<module>: keep in config.yml to keep a module anyway.");
        }
        return List.copyOf(lines);
    }

    private static String byPlugin(Map<String, String> owners, String joiner) {
        Map<String, List<String>> grouped = new LinkedHashMap<>();
        owners.forEach((item, plugin) -> grouped.computeIfAbsent(plugin, key -> new ArrayList<>()).add(item));
        return grouped.entrySet().stream()
                .map(entry -> String.join(", ", entry.getValue()) + joiner + entry.getKey())
                .collect(Collectors.joining("; "));
    }
}

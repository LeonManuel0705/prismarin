// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.compat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import org.spongepowered.configurate.ConfigurationNode;

public record CompatibilityUpgrade(boolean found, Map<String, String> kept) {

    public static final CompatibilityUpgrade NONE = new CompatibilityUpgrade(false, Map.of());

    static final String YIELDS = "with auto, its commands go to a backend plugin that has them too";

    public CompatibilityUpgrade {
        kept = Collections.unmodifiableMap(new LinkedHashMap<>(kept));
    }

    // 1.1 wrote auto-detect and nothing else into this section, 1.2 writes every module switch.
    static CompatibilityUpgrade detect(ConfigurationNode section, Predicate<String> loaded,
                                       Predicate<String> enabled) {
        if (!section.childrenMap().keySet().equals(Set.of(CompatibilitySettings.AUTO_DETECT))) {
            return NONE;
        }
        if (!section.node(CompatibilitySettings.AUTO_DETECT).getBoolean(true)) {
            return new CompatibilityUpgrade(true, Map.of());
        }
        Map<String, String> kept = new LinkedHashMap<>();
        for (String module : CompatibilitySettings.MODULES) {
            if (!enabled.test(module)) {
                continue;
            }
            Optional<Competitors.Competitor> competitor = Competitors.of(module).stream()
                    .filter(candidate -> loaded.test(candidate.id()))
                    .findFirst();
            if (competitor.isPresent()) {
                kept.put(module, competitor.get().name() + " is installed");
            } else if (ProxyCommands.YIELDING_MODULES.contains(module)) {
                kept.put(module, YIELDS);
            }
        }
        return new CompatibilityUpgrade(true, kept);
    }

    public boolean warns() {
        return !kept.isEmpty();
    }

    public List<String> notice() {
        List<String> lines = new ArrayList<>();
        if (kept.isEmpty()) {
            return lines;
        }
        lines.add("PRISMARIN 1.2 steps back where another plugin already does the same. So that this proxy runs as it"
                + " did on 1.1, these modules were set to keep in config.yml:");
        kept.forEach((module, reason) -> lines.add("  " + CompatibilitySettings.SECTION + "." + module + ": keep ("
                + reason + ")"));
        lines.add("To let PRISMARIN step back for a module, set compatibility.<module> to auto in config.yml and"
                + " restart. /prismarinproxy compat shows what is left to which plugin.");
        return lines;
    }
}

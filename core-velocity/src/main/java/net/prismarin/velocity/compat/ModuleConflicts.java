// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.compat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.velocity.ProxyModules;

public final class ModuleConflicts {

    public static final ModuleConflicts NONE = new ModuleConflicts(Map.of(), Map.of(), Map.of(), List.of(),
            List.of());

    private final Map<String, String> steppedBack;
    private final Map<String, String> kept;
    private final Map<String, String> undetected;
    private final List<String> off;
    private final List<String> keptCommands;

    private ModuleConflicts(Map<String, String> steppedBack, Map<String, String> kept, Map<String, String> undetected,
                            List<String> off, List<String> keptCommands) {
        this.steppedBack = Collections.unmodifiableMap(new LinkedHashMap<>(steppedBack));
        this.kept = Collections.unmodifiableMap(new LinkedHashMap<>(kept));
        this.undetected = Collections.unmodifiableMap(new LinkedHashMap<>(undetected));
        this.off = List.copyOf(off);
        this.keptCommands = List.copyOf(keptCommands);
    }

    public static ModuleConflicts decide(CoreConfig config, CompatibilitySettings settings, Predicate<String> loaded) {
        Map<String, String> steppedBack = new LinkedHashMap<>();
        Map<String, String> kept = new LinkedHashMap<>();
        Map<String, String> undetected = new LinkedHashMap<>();
        List<String> off = new ArrayList<>();
        List<String> keptCommands = new ArrayList<>();
        for (String module : ProxyModules.ALL) {
            if (!config.moduleEnabled(module)) {
                continue;
            }
            CompatibilityMode mode = settings.mode(module);
            if (mode == CompatibilityMode.OFF) {
                off.add(module);
                continue;
            }
            Optional<Competitors.Competitor> competitor = Competitors.of(module).stream()
                    .filter(candidate -> loaded.test(candidate.id()))
                    .findFirst();
            if (competitor.isEmpty()) {
                if (mode == CompatibilityMode.KEEP && ProxyCommands.YIELDING_MODULES.contains(module)) {
                    keptCommands.add(module);
                }
                continue;
            }
            if (mode == CompatibilityMode.KEEP) {
                kept.put(module, competitor.get().name());
            } else if (settings.autoDetect()) {
                steppedBack.put(module, competitor.get().name());
            } else {
                undetected.put(module, competitor.get().name());
            }
        }
        return new ModuleConflicts(steppedBack, kept, undetected, off, keptCommands);
    }

    public boolean active(String module) {
        return !steppedBack.containsKey(module) && !off.contains(module);
    }

    public Map<String, String> steppedBack() {
        return steppedBack;
    }

    public Map<String, String> kept() {
        return kept;
    }

    public Map<String, String> undetected() {
        return undetected;
    }

    public List<String> off() {
        return off;
    }

    public List<String> keptCommands() {
        return keptCommands;
    }

    public CoreConfig apply(CoreConfig config) {
        if (steppedBack.isEmpty() && off.isEmpty()) {
            return config;
        }
        Map<String, Boolean> modules = new LinkedHashMap<>(config.modules());
        steppedBack.keySet().forEach(module -> modules.put(module, false));
        off.forEach(module -> modules.put(module, false));
        return new CoreConfig(config.serverId(), config.storageMode(), config.mongoUri(), config.mongoDatabase(),
                config.redisEnabled(), config.redisHost(), config.redisPort(), config.redisPassword(),
                config.defaultLocale(), config.branding(), config.currencies(), config.primaryCurrency(), modules,
                config.systems(), config.autoDetectConflicts(), config.sql());
    }
}

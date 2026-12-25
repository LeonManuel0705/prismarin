// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.importer;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.api.warp.Warp;

final class WarpPlan {

    static final String PERMISSION = "essentials.warps.";
    static final String NAME_TAKEN = "a warp with this name exists already";

    record Step(ImportStatus status, String target, Optional<ImportWorlds.Resolved> place, Optional<Warp> warp) {
    }

    private final String server;
    private final Map<String, ImportLedger.Entry> imported;
    private final Map<String, Optional<Warp>> stored;
    private final Set<String> claimed;
    private final ImportWorlds worlds;
    private final boolean restricted;

    WarpPlan(String server, Map<String, ImportLedger.Entry> imported, Map<String, Optional<Warp>> stored,
             ImportWorlds worlds, boolean restricted) {
        this.server = server;
        this.imported = imported;
        this.stored = new HashMap<>(stored);
        this.claimed = imported.values().stream().map(ImportLedger.Entry::name)
                .collect(Collectors.toCollection(HashSet::new));
        this.worlds = worlds;
        this.restricted = restricted;
    }

    static List<EssentialsFiles.WarpEntry> ordered(List<EssentialsFiles.WarpEntry> sources) {
        return sources.stream()
                .sorted(Comparator.comparing((EssentialsFiles.WarpEntry warp) -> ImportNames.adjusted(warp.name(),
                        ImportNames.warp(warp.name()))).thenComparing(EssentialsFiles.WarpEntry::key))
                .toList();
    }

    Step next(EssentialsFiles.WarpEntry source) {
        Optional<ImportWorlds.Resolved> place = worlds.resolve(server, source.place());
        ImportLedger.Entry earlier = imported.get(source.key());
        if (earlier != null) {
            return earlier.moved(place)
                    ? new Step(ImportStatus.MOVED, earlier.name(), place, Optional.empty())
                    : new Step(ImportStatus.KNOWN, earlier.name(), Optional.empty(), Optional.empty());
        }
        if (place.isEmpty()) {
            return new Step(ImportStatus.SKIPPED, "", place, Optional.empty());
        }
        String base = ImportNames.warp(source.name());
        Optional<String> present = present(base, place.get().at());
        if (present.isPresent()) {
            return new Step(ImportStatus.PRESENT, present.get(), place, Optional.empty());
        }
        if (stored.containsKey(base) && !claimed.contains(base)) {
            return new Step(ImportStatus.SKIPPED, base, place, Optional.empty());
        }
        String target = ImportNames.free(base, stored::containsKey);
        return new Step(ImportStatus.CREATED, target, place, Optional.of(warp(source, target, place.get().at())));
    }

    void take(Step step) {
        step.warp().ifPresent(warp -> stored.put(step.target(), step.warp()));
        if (step.status().stored()) {
            claimed.add(step.target());
        }
    }

    void reserve(EssentialsFiles.WarpEntry source) {
        String target = next(source).target();
        stored.put(target, Optional.empty());
        claimed.add(target);
    }

    void taken(String name, Optional<Warp> warp) {
        stored.put(name, warp);
    }

    private Optional<String> present(String base, NetworkLocation at) {
        return stored.entrySet().stream()
                .filter(entry -> !claimed.contains(entry.getKey()) && ImportNames.related(base, entry.getKey()))
                .filter(entry -> entry.getValue().filter(warp -> ImportWorlds.same(warp.location(), at)).isPresent())
                .map(Map.Entry::getKey)
                .min(Comparator.comparingInt(String::length).thenComparing(Comparator.naturalOrder()));
    }

    private Warp warp(EssentialsFiles.WarpEntry source, String target, NetworkLocation at) {
        return Warp.of(target, at, source.owner().orElse(null))
                .withDisplayName(ImportNames.displayName(source.name(), target))
                .withPermission(restricted ? permission(source, target) : "");
    }

    static String permission(EssentialsFiles.WarpEntry source, String target) {
        String own = PERMISSION + source.key();
        return Warp.validPermission(own) ? own : PERMISSION + target;
    }
}

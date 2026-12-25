// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.importer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import net.prismarin.api.home.Home;
import net.prismarin.api.teleport.NetworkLocation;

final class HomePlan {

    record Step(String source, ImportStatus status, String target, Optional<ImportWorlds.Resolved> place) {

        Optional<Home> created() {
            return status == ImportStatus.CREATED ? place.map(found -> new Home(target, found.at(), ""))
                    : Optional.empty();
        }
    }

    private static final Comparator<String> SHORTEST_FIRST = Comparator.comparingInt(String::length)
            .thenComparing(Comparator.naturalOrder());

    private HomePlan() {
        throw new AssertionError();
    }

    static List<Step> plan(String server, List<EssentialsFiles.HomeEntry> sources,
                           Map<String, ImportLedger.Entry> imported, List<Home> existing, ImportWorlds worlds) {
        List<Home> homes = new ArrayList<>(existing);
        Set<String> claimed = imported.values().stream().map(ImportLedger.Entry::name)
                .collect(Collectors.toCollection(HashSet::new));
        List<Step> steps = new ArrayList<>();
        for (EssentialsFiles.HomeEntry source : ordered(sources)) {
            Optional<ImportWorlds.Resolved> place = worlds.resolve(server, source.place());
            ImportLedger.Entry earlier = imported.get(source.name());
            if (earlier != null) {
                steps.add(earlier.moved(place)
                        ? new Step(source.name(), ImportStatus.MOVED, earlier.name(), place)
                        : new Step(source.name(), ImportStatus.KNOWN, earlier.name(), Optional.empty()));
                continue;
            }
            if (place.isEmpty()) {
                steps.add(new Step(source.name(), ImportStatus.SKIPPED, "", place));
                continue;
            }
            String base = ImportNames.home(source.name());
            Optional<String> present = present(homes, claimed, base, place.get().at());
            String target = present.orElseGet(() -> ImportNames.free(base, name -> homes.stream()
                    .anyMatch(home -> home.named(name))));
            Step step = new Step(source.name(), present.isPresent() ? ImportStatus.PRESENT : ImportStatus.CREATED,
                    target, place);
            step.created().ifPresent(homes::add);
            claimed.add(target);
            steps.add(step);
        }
        return List.copyOf(steps);
    }

    private static Optional<String> present(List<Home> homes, Set<String> claimed, String base, NetworkLocation at) {
        return homes.stream()
                .filter(home -> ImportWorlds.same(home.location(), at))
                .map(Home::name)
                .filter(name -> !claimed.contains(name) && ImportNames.related(base, name))
                .min(SHORTEST_FIRST);
    }

    private static List<EssentialsFiles.HomeEntry> ordered(List<EssentialsFiles.HomeEntry> sources) {
        return sources.stream()
                .sorted(Comparator.comparing((EssentialsFiles.HomeEntry home) -> ImportNames.adjusted(home.name(),
                        ImportNames.home(home.name()))).thenComparing(EssentialsFiles.HomeEntry::name))
                .toList();
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.prismarin.api.admin.MaintenanceOverview;
import net.prismarin.api.admin.MaintenanceState;
import net.prismarin.api.admin.MaintenanceTarget;

public record MaintenanceBook(long revision, boolean networkDecided, boolean targetsImported,
                              Map<MaintenanceTarget, MaintenanceEntry> entries,
                              Map<MaintenanceTarget, MaintenanceEntry> blocks, List<MaintenanceGrant> access,
                              List<Change> log, long trimmed) {

    public record Change(long revision, MaintenanceTransition transition) {
    }

    static final int LOG_LIMIT = 200;
    static final int BLOCK_LOG_LIMIT = 50;
    static final MaintenanceBook EMPTY = new MaintenanceBook(0L, false, false, Map.of(), Map.of(), List.of(),
            List.of(), 0L);

    public MaintenanceBook {
        entries = Collections.unmodifiableMap(new LinkedHashMap<>(entries));
        blocks = Collections.unmodifiableMap(new LinkedHashMap<>(blocks));
        access = List.copyOf(access);
        log = List.copyOf(log);
    }

    public Optional<MaintenanceEntry> entry(MaintenanceTarget target) {
        return Optional.ofNullable(entries.get(target));
    }

    public Optional<MaintenanceEntry> closing(MaintenanceTarget target) {
        return entry(target).filter(MaintenanceEntry::active).or(() -> Optional.ofNullable(blocks.get(target)));
    }

    Optional<MaintenanceEntry> withId(String id) {
        return Stream.concat(entries.values().stream(), blocks.values().stream())
                .filter(entry -> !id.isEmpty() && entry.id().equals(id)).findFirst();
    }

    public List<MaintenanceEntry> closing() {
        return Stream.concat(entries.values().stream().filter(MaintenanceEntry::active), blocks.values().stream())
                .toList();
    }

    public MaintenanceState state() {
        return MaintenanceState.of(closing(MaintenanceTarget.NETWORK).isPresent(),
                closing().stream().map(entry -> entry.target().id()).toList());
    }

    public MaintenanceOverview overview() {
        return new MaintenanceOverview(Stream.concat(entries.values().stream(), blocks.values().stream())
                .map(MaintenanceEntry::window).toList());
    }

    List<MaintenanceTransition> since(long seen) {
        return log.stream().filter(change -> change.revision() > seen).map(Change::transition).toList();
    }

    boolean misses(long seen) {
        return trimmed > seen;
    }

    MaintenanceBook at(long newRevision) {
        return new MaintenanceBook(newRevision, networkDecided, targetsImported, entries, blocks, access, log,
                trimmed);
    }

    MaintenanceBook withoutExpired(long now) {
        Map<MaintenanceTarget, MaintenanceEntry> running = new LinkedHashMap<>(entries);
        running.values().removeIf(entry -> entry.ends() && entry.endAt() <= now);
        return new MaintenanceBook(revision, networkDecided, targetsImported, running, blocks, access, log, trimmed);
    }

    MaintenanceBook within(MaintenanceScope scope) {
        return only(scope::covers);
    }

    MaintenanceBook only(Predicate<MaintenanceTarget> wanted) {
        return new MaintenanceBook(revision, networkDecided, targetsImported, only(entries, wanted),
                only(blocks, wanted), access,
                log.stream().filter(change -> wanted.test(change.transition().target())).toList(), trimmed);
    }

    MaintenanceBook with(Map<MaintenanceTarget, MaintenanceEntry> newEntries,
                         Map<MaintenanceTarget, MaintenanceEntry> newBlocks, List<MaintenanceTransition> transitions) {
        long next = revision + 1L;
        List<Change> changes = new ArrayList<>(log);
        transitions.forEach(transition -> changes.add(new Change(next, transition)));
        long dropped = Math.max(trim(changes, false, LOG_LIMIT), trim(changes, true, BLOCK_LOG_LIMIT));
        return new MaintenanceBook(next, networkDecided, targetsImported, newEntries, newBlocks, access, changes,
                Math.max(trimmed, dropped));
    }

    private static long trim(List<Change> changes, boolean blockOnly, int limit) {
        List<Change> kind = changes.stream().filter(change -> change.transition().blockOnly() == blockOnly).toList();
        if (kind.size() <= limit) {
            return 0L;
        }
        List<Change> oldest = kind.subList(0, kind.size() - limit);
        changes.removeAll(oldest);
        return oldest.getLast().revision();
    }

    MaintenanceBook withAccess(List<MaintenanceGrant> grants) {
        return new MaintenanceBook(revision + 1L, networkDecided, targetsImported, entries, blocks, grants, log,
                trimmed);
    }

    MaintenanceBook decided() {
        return networkDecided ? this
                : new MaintenanceBook(revision + 1L, true, targetsImported, entries, blocks, access, log, trimmed);
    }

    MaintenanceBook imported() {
        return targetsImported ? this
                : new MaintenanceBook(revision + 1L, networkDecided, true, entries, blocks, access, log, trimmed);
    }

    private static Map<MaintenanceTarget, MaintenanceEntry> only(Map<MaintenanceTarget, MaintenanceEntry> all,
                                                                 Predicate<MaintenanceTarget> wanted) {
        Map<MaintenanceTarget, MaintenanceEntry> kept = new LinkedHashMap<>();
        all.forEach((target, entry) -> {
            if (wanted.test(target)) {
                kept.put(target, entry);
            }
        });
        return kept;
    }
}

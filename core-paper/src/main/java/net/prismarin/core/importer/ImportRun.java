// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.importer;

import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.prismarin.api.home.Home;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.api.warp.Warp;
import net.prismarin.core.home.HomeStore;
import net.prismarin.core.spawn.SpawnSettings;
import net.prismarin.core.spawn.SpawnStore;
import net.prismarin.core.warp.WarpStore;

final class ImportRun {

    record Stores(HomeStore homes, WarpStore warps, SpawnStore spawns, ImportLedger ledger) {
    }

    record Target(String server, Predicate<Home> scope, ImportWorlds worlds, Path spawnFile, String currency) {
    }

    private static final int MAX_FAILURES_IN_A_ROW = 5;
    private static final int OFFLINE_UUID_VERSION = 3;
    private static final String DEFAULT_SPAWN = "default";
    private static final String UNKNOWN_WORLD = "its world is unknown on this server";
    private static final String UNLOADED_WORLD = "its world is not loaded";
    private static final String UNREADABLE_LEDGER = "the list of earlier imports cannot be read, --again ignores it";
    private static final String STORAGE_FAILED = "the storage failed: ";
    private static final String UNNOTED = "stored, but not noted as imported, the storage failed: ";
    private static final String NOT_TAKEN_OVER = "not taken over";

    private final EssentialsFiles files;
    private final Stores stores;
    private final Target target;
    private final ImportOptions options;
    private final ImportReport report;
    private final BooleanSupplier stopping;
    private final Runnable progress;
    private int failuresInARow;
    private boolean storageAnswered;

    ImportRun(EssentialsFiles files, Stores stores, Target target, ImportOptions options, ImportReport report,
              BooleanSupplier stopping, Runnable progress) {
        this.files = files;
        this.stores = stores;
        this.target = target;
        this.options = options;
        this.report = report;
        this.stopping = stopping;
        this.progress = progress;
    }

    void run() {
        List<Path> users = files.users();
        report.progress(0, users.size());
        warps();
        if (!stopped()) {
            spawn();
        }
        if (!stopped()) {
            homes(users);
        }
    }

    private boolean stopped() {
        if (stopping.getAsBoolean()) {
            report.stop();
        }
        return report.stopped();
    }

    private <T> T storage(Supplier<T> call) {
        T answer = call.get();
        storageAnswered = true;
        return answer;
    }

    private void settle(Optional<RuntimeException> failure) {
        boolean answered = storageAnswered;
        storageAnswered = false;
        if (failure.isPresent()) {
            failuresInARow++;
            if (failuresInARow >= MAX_FAILURES_IN_A_ROW) {
                throw failure.get();
            }
        } else if (answered) {
            failuresInARow = 0;
        }
    }

    private void warps() {
        EssentialsFiles.WarpFiles source = files.warps();
        source.problems().forEach(problem -> report.skipped(ImportReport.Kind.WARP, "", problem));
        if (source.warps().isEmpty()) {
            return;
        }
        Optional<Map<String, ImportLedger.Entry>> imported;
        Map<String, Optional<Warp>> stored;
        try {
            imported = imported(ImportLedger.WARPS);
            stored = storage(stores.warps()::index);
        } catch (RuntimeException e) {
            source.warps().forEach(warp -> failedEntry(ImportReport.Kind.WARP, "", warp.name(), e));
            settle(Optional.of(e));
            return;
        }
        settle(Optional.empty());
        if (imported.isEmpty()) {
            source.warps().forEach(warp -> report.skipped(ImportReport.Kind.WARP, "",
                    new EssentialsFiles.Problem(warp.name(), UNREADABLE_LEDGER)));
            return;
        }
        EssentialsFiles.WarpPermissions permissions = files.warpPermissions();
        if (permissions == EssentialsFiles.WarpPermissions.UNKNOWN) {
            report.permissionsUnknown();
            report.note("per-warp-permission is unknown, every warp gets its EssentialsX permission");
        }
        WarpPlan plan = new WarpPlan(target.server(), imported.get(), stored, target.worlds(),
                permissions != EssentialsFiles.WarpPermissions.OFF);
        for (EssentialsFiles.WarpEntry warp : WarpPlan.ordered(source.warps())) {
            if (stopped()) {
                return;
            }
            settle(warp(plan, warp));
        }
    }

    private Optional<RuntimeException> warp(WarpPlan plan, EssentialsFiles.WarpEntry source) {
        WarpPlan.Step step;
        try {
            step = store(plan, source);
        } catch (RuntimeException e) {
            plan.reserve(source);
            failedEntry(ImportReport.Kind.WARP, "", source.name(), e);
            return Optional.of(e);
        }
        plan.take(step);
        Optional<RuntimeException> unnoted = note(ImportLedger.WARPS, step.status().stored()
                ? Map.of(source.key(), new ImportLedger.Entry(step.target(), step.place().orElseThrow().at()))
                : Map.of());
        report(source, step, unnoted);
        return unnoted;
    }

    private WarpPlan.Step store(WarpPlan plan, EssentialsFiles.WarpEntry source) {
        WarpPlan.Step step = plan.next(source);
        while (!options.dryRun() && step.warp().isPresent() && !insert(step.warp().get())) {
            String target = step.target();
            plan.taken(target, storage(() -> stores.warps().find(target)));
            step = plan.next(source);
        }
        return step;
    }

    private boolean insert(Warp warp) {
        return storage(() -> stores.warps().insert(warp));
    }

    private void report(EssentialsFiles.WarpEntry source, WarpPlan.Step step, Optional<RuntimeException> unnoted) {
        String note = "";
        if (step.status() == ImportStatus.SKIPPED) {
            note = step.place().isEmpty() ? UNKNOWN_WORLD : WarpPlan.NAME_TAKEN;
            if (step.place().isPresent()) {
                report.taken(source.name());
            }
        } else if (step.warp().isPresent()) {
            Warp warp = step.warp().get();
            if (ImportNames.adjusted(source.name(), step.target())) {
                report.adjusted(source.name(), step.target());
            }
            if (warp.restricted()) {
                note = "permission " + warp.permission();
                if (!warp.permission().equals(WarpPlan.PERMISSION + source.key())) {
                    report.permission(step.target(), warp.permission());
                }
            } else {
                report.openWarp();
            }
        }
        report.entry(ImportReport.Kind.WARP, step.status(), "", source.name(), step.target(),
                step.place().map(ImportWorlds.Resolved::at), notes(step.status(), step.place(), note, unnoted));
    }

    private void spawn() {
        EssentialsFiles.SpawnFile source = files.spawn();
        source.problems().forEach(problem -> report.skipped(ImportReport.Kind.SPAWN, "", problem));
        if (source.spawn().isEmpty()) {
            report.spawn(source.broken() ? ImportReport.SpawnResult.SKIPPED : ImportReport.SpawnResult.NONE, "");
            return;
        }
        Optional<RuntimeException> failure;
        try {
            failure = spawn(source.spawn().get());
        } catch (RuntimeException e) {
            report.spawn(ImportReport.SpawnResult.FAILED, "");
            failedEntry(ImportReport.Kind.SPAWN, "", DEFAULT_SPAWN, e);
            failure = Optional.of(e);
        }
        settle(failure);
    }

    private Optional<RuntimeException> spawn(EssentialsFiles.Place source) {
        Optional<Map<String, ImportLedger.Entry>> imported = imported(ImportLedger.SPAWN);
        Optional<ImportWorlds.Resolved> place = target.worlds().resolve(target.server(), source);
        if (imported.isEmpty()) {
            spawn(ImportReport.SpawnResult.SKIPPED, ImportStatus.SKIPPED, "", Optional.empty(), UNREADABLE_LEDGER);
            return Optional.empty();
        }
        ImportLedger.Entry earlier = imported.get().get(DEFAULT_SPAWN);
        if (earlier != null) {
            if (earlier.moved(place)) {
                spawn(ImportReport.SpawnResult.MOVED, ImportStatus.MOVED, place.orElseThrow().at().world(),
                        place.map(ImportWorlds.Resolved::at), NOT_TAKEN_OVER);
            } else {
                spawn(ImportReport.SpawnResult.KNOWN, ImportStatus.KNOWN, earlier.name(), Optional.empty(), "");
            }
            return Optional.empty();
        }
        if (place.isEmpty()) {
            spawn(ImportReport.SpawnResult.SKIPPED, ImportStatus.SKIPPED, "", Optional.empty(), UNKNOWN_WORLD);
            return Optional.empty();
        }
        NetworkLocation at = place.get().at();
        String world = at.world();
        if (target.worlds().lobby(world)) {
            spawn(ImportReport.SpawnResult.LOBBY, ImportStatus.SKIPPED, world, Optional.of(at),
                    "PrismarinLobby keeps the spawn of this world");
            return Optional.empty();
        }
        Optional<String> ownMainSpawn = target.worlds().main(world) ? Optional.empty() : ownMainSpawn();
        SpawnStore.Insertion insertion = storage(() -> options.dryRun()
                ? stores.spawns().inspect(target.server(), world) : stores.spawns().insert(at));
        if (!insertion.readable()) {
            spawn(ImportReport.SpawnResult.SKIPPED, ImportStatus.SKIPPED, world, Optional.of(at),
                    "the stored spawns of this server cannot be read");
            return Optional.empty();
        }
        boolean kept = insertion.existing().filter(existing -> !ImportWorlds.same(existing, at)).isPresent();
        defaultWorld(world, !kept, ownMainSpawn);
        if (kept) {
            spawn(ImportReport.SpawnResult.KEPT, ImportStatus.SKIPPED, world, Optional.of(at),
                    "this world already has a PRISMARIN spawn");
            return Optional.empty();
        }
        Optional<RuntimeException> unnoted = note(ImportLedger.SPAWN, Map.of(DEFAULT_SPAWN,
                new ImportLedger.Entry(world, at)));
        boolean created = insertion.existing().isEmpty();
        ImportStatus status = created ? ImportStatus.CREATED : ImportStatus.PRESENT;
        spawn(created ? ImportReport.SpawnResult.CREATED : ImportReport.SpawnResult.PRESENT, status, world,
                Optional.of(at), notes(status, place, "", unnoted));
        return unnoted;
    }

    private void spawn(ImportReport.SpawnResult result, ImportStatus status, String world,
                       Optional<NetworkLocation> at, String note) {
        report.spawn(result, world);
        report.entry(ImportReport.Kind.SPAWN, status, "", DEFAULT_SPAWN, "", at, note);
    }

    private void defaultWorld(String world, boolean imported, Optional<String> ownMainSpawn) {
        String current = SpawnSettings.peek(target.spawnFile(), target.currency())
                .map(SpawnSettings::defaultWorld).orElse("");
        if (!current.isEmpty()) {
            if (imported && !current.equalsIgnoreCase(world)) {
                report.defaultWorld(ImportReport.DefaultWorld.OTHER);
                report.note("default-world in spawn.yml stays " + current + ", the imported spawn is in " + world);
            }
            return;
        }
        if (target.worlds().main(world)) {
            return;
        }
        Optional<String> reason = imported ? ownMainSpawn
                : Optional.of("the spawn of " + world + " is not the imported one");
        if (reason.isPresent()) {
            report.defaultWorld(ImportReport.DefaultWorld.EMPTY);
            report.note("default-world in spawn.yml stays empty, " + reason.get());
            return;
        }
        boolean set = options.dryRun() || setDefaultWorld(world);
        report.defaultWorld(set ? ImportReport.DefaultWorld.SET : ImportReport.DefaultWorld.FAILED);
        report.note("default-world in spawn.yml " + (set ? "is " : "could not be set to ") + world);
    }

    private Optional<String> ownMainSpawn() {
        Optional<String> main = target.worlds().main();
        if (main.filter(target.worlds()::lobby).isPresent()) {
            return main.map(name -> "the main world " + name + " is a lobby world");
        }
        return main.filter(name -> storage(() -> stores.spawns().inspect(target.server(), name))
                        .existing().isPresent())
                .map(name -> "the main world " + name + " has a spawn of its own");
    }

    private boolean setDefaultWorld(String world) {
        try {
            return SpawnSettings.setDefaultWorld(target.spawnFile(), target.currency(), world);
        } catch (UncheckedIOException e) {
            return false;
        }
    }

    private void homes(List<Path> users) {
        for (int index = 0; index < users.size(); index++) {
            if (stopped()) {
                return;
            }
            EssentialsFiles.UserFile user = files.user(users.get(index));
            user.problems().forEach(problem -> report.skipped(ImportReport.Kind.HOME, user.label(), problem));
            if (user.owner().isPresent() && !user.homes().isEmpty()) {
                settle(homes(user, user.owner().get()));
            }
            report.progress(index + 1, users.size());
            progress.run();
        }
    }

    private Optional<RuntimeException> homes(EssentialsFiles.UserFile user, UUID owner) {
        Optional<Map<String, ImportLedger.Entry>> imported;
        Optional<List<HomePlan.Step>> planned;
        try {
            imported = imported(owner.toString());
            planned = imported.flatMap(earlier -> store(user, owner, earlier));
        } catch (RuntimeException e) {
            user.homes().forEach(home -> failedEntry(ImportReport.Kind.HOME, user.label(), home.name(), e));
            return Optional.of(e);
        }
        if (planned.isEmpty()) {
            String reason = imported.isEmpty() ? UNREADABLE_LEDGER
                    : "the stored homes of this player cannot be read completely";
            user.homes().forEach(home -> report.skipped(ImportReport.Kind.HOME, user.label(),
                    new EssentialsFiles.Problem(home.name(), reason)));
            return Optional.empty();
        }
        Map<String, ImportLedger.Entry> stored = new LinkedHashMap<>();
        for (HomePlan.Step step : planned.get()) {
            if (step.status().stored()) {
                stored.put(step.source(), new ImportLedger.Entry(step.target(), step.place().orElseThrow().at()));
            }
        }
        Optional<RuntimeException> unnoted = note(owner.toString(), stored);
        planned.get().forEach(step -> report(user, step, unnoted));
        report.player(owner.version() == OFFLINE_UUID_VERSION, planned.get().stream()
                .anyMatch(step -> step.status() == ImportStatus.CREATED));
        return unnoted;
    }

    private Optional<List<HomePlan.Step>> store(EssentialsFiles.UserFile user, UUID owner,
                                                Map<String, ImportLedger.Entry> imported) {
        if (user.homes().stream().allMatch(home -> imported.containsKey(home.name()))) {
            return Optional.of(plan(user, imported, List.of()));
        }
        if (options.dryRun()) {
            return storage(() -> stores.homes().complete(owner)).map(existing -> plan(user, imported, existing));
        }
        AtomicReference<List<HomePlan.Step>> planned = new AtomicReference<>();
        boolean readable = storage(() -> stores.homes().insert(owner, existing -> {
            planned.set(plan(user, imported, existing));
            return planned.get().stream().flatMap(step -> step.created().stream()).toList();
        }));
        return readable ? Optional.of(planned.get()) : Optional.empty();
    }

    private List<HomePlan.Step> plan(EssentialsFiles.UserFile user, Map<String, ImportLedger.Entry> imported,
                                     List<Home> existing) {
        return HomePlan.plan(target.server(), user.homes(), imported, existing.stream().filter(target.scope())
                .toList(), target.worlds());
    }

    private void report(EssentialsFiles.UserFile user, HomePlan.Step step, Optional<RuntimeException> unnoted) {
        if (step.status() == ImportStatus.CREATED
                && ImportNames.adjusted(step.source(), ImportNames.home(step.source()))) {
            report.adjusted(step.source(), step.target());
        }
        String note = step.status() == ImportStatus.SKIPPED ? UNKNOWN_WORLD : "";
        report.entry(ImportReport.Kind.HOME, step.status(), user.label(), step.source(), step.target(),
                step.place().map(ImportWorlds.Resolved::at), notes(step.status(), step.place(), note, unnoted));
    }

    private Optional<RuntimeException> note(String subject, Map<String, ImportLedger.Entry> stored) {
        if (options.dryRun() || stored.isEmpty()) {
            return Optional.empty();
        }
        try {
            stores.ledger().add(target.server(), subject, stored);
            storageAnswered = true;
            return Optional.empty();
        } catch (RuntimeException e) {
            return Optional.of(e);
        }
    }

    private void failedEntry(ImportReport.Kind kind, String owner, String source, RuntimeException error) {
        report.entry(kind, ImportStatus.FAILED, owner, source, "", Optional.empty(),
                STORAGE_FAILED + error.getMessage());
    }

    private String notes(ImportStatus status, Optional<ImportWorlds.Resolved> place, String note,
                         Optional<RuntimeException> unnoted) {
        List<String> notes = new ArrayList<>();
        if (!note.isEmpty()) {
            notes.add(note);
        }
        if (status == ImportStatus.MOVED) {
            notes.add(NOT_TAKEN_OVER);
        }
        if (status.stored()) {
            place.filter(found -> !found.loaded()).ifPresent(found -> {
                report.unloaded(found.at().world());
                notes.add(UNLOADED_WORLD);
            });
            unnoted.ifPresent(error -> {
                report.unnoted();
                notes.add(UNNOTED + error.getMessage());
            });
        }
        return String.join(", ", notes);
    }

    private Optional<Map<String, ImportLedger.Entry>> imported(String subject) {
        return options.again() ? Optional.of(Map.of())
                : storage(() -> stores.ledger().read(target.server(), subject));
    }
}

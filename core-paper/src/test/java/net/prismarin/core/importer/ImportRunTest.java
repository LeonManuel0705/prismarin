// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.importer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import net.prismarin.api.home.Home;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.api.warp.Warp;
import net.prismarin.core.home.HomeLimits;
import net.prismarin.core.home.HomeStore;
import net.prismarin.core.spawn.SpawnSettings;
import net.prismarin.core.spawn.SpawnStore;
import net.prismarin.core.warp.WarpStore;
import net.prismarin.shared.storage.DocumentStore;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ImportRunTest {

    private static final UUID ALEX = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa");
    private static final ImportOptions NORMAL = new ImportOptions(false, false);
    private static final ImportOptions DRY = new ImportOptions(true, false);
    private static final ImportOptions AGAIN = new ImportOptions(false, true);
    private static final Predicate<Home> NETWORK = home -> true;

    @TempDir
    Path directory;

    private final List<String> log = new ArrayList<>();
    private ImportReport latest;
    private DocumentStore documents;
    private EssentialsFolder first;
    private EssentialsFolder second;
    private Path spawnFile;
    private Predicate<Home> scope = NETWORK;
    private BooleanSupplier stopping = () -> false;
    private ImportWorlds worlds = new ImportWorlds(List.of(
            new ImportWorlds.Loaded(EssentialsFolder.WORLD, "world"),
            new ImportWorlds.Loaded(EssentialsFolder.NETHER, "world_nether"),
            new ImportWorlds.Loaded(EssentialsFolder.HUB, "spawn")), false, Set.of());

    @BeforeEach
    void setUp() {
        documents = new JsonFileDocumentStore(directory.resolve("data"));
        first = new EssentialsFolder(directory.resolve("survival-1"));
        second = new EssentialsFolder(directory.resolve("survival-2"));
        spawnFile = directory.resolve("spawn.yml");
    }

    @Test
    void aSecondImportChangesNothing() {
        first.user(ALEX, EssentialsFolder.home("home", 1), EssentialsFolder.home("_mine", 2))
                .warp("shop", EssentialsFolder.WORLD, "world", 3)
                .spawn(EssentialsFolder.HUB, "spawn", 4)
                .warpPermissions(false);
        Map<String, String> source = first.contents();

        ImportReport report = run(NORMAL);

        assertEquals(2, report.count(ImportReport.Kind.HOME, ImportStatus.CREATED));
        assertEquals(1, report.count(ImportReport.Kind.WARP, ImportStatus.CREATED));
        assertEquals(ImportReport.SpawnResult.CREATED, report.spawn());
        assertEquals(1, report.importedPlayers());
        assertEquals("_mine \u00bb mine", report.adjusted().text());
        assertEquals(Map.of("home", "survival-1 1", "mine", "survival-1 2"), homes());
        assertEquals(new NetworkLocation("survival-1", "world", 1, 64, 0.5, 90f, -10f),
                store().find(ALEX, "home", NETWORK).orElseThrow().location());
        Map<String, String> stored = EssentialsFolder.contents(directory);

        ImportReport again = run(NORMAL);

        assertEquals(stored, EssentialsFolder.contents(directory));
        assertEquals(source, first.contents());
        assertEquals(2, again.count(ImportReport.Kind.HOME, ImportStatus.KNOWN));
        assertEquals(1, again.count(ImportReport.Kind.WARP, ImportStatus.KNOWN));
        assertEquals(0, again.count(ImportStatus.PRESENT));
        assertEquals(ImportReport.SpawnResult.KNOWN, again.spawn());
        assertEquals("spawn", again.spawnWorld());
        assertEquals(0, again.count(ImportStatus.SKIPPED));
        assertEquals(0, again.importedPlayers());
        assertTrue(again.adjusted().empty());
    }

    @Test
    void takingTurnsBetweenTwoServersKeepsTwoHomes() {
        first.user(ALEX, EssentialsFolder.home("home", 1));
        second.user(ALEX, EssentialsFolder.home("home", 1));
        Map<String, String> expected = Map.of("home", "survival-1 1", "home-2", "survival-2 1");

        run("survival-1", NORMAL);
        run("survival-2", NORMAL);
        assertEquals(expected, homes());

        run("survival-1", NORMAL);
        run("survival-2", NORMAL);
        run("survival-1", AGAIN);
        run("survival-2", AGAIN);
        assertEquals(expected, homes());
    }

    @Test
    void theScopeDecidesWhichNamesAreTaken() {
        first.user(ALEX, EssentialsFolder.home("home", 1));
        second.user(ALEX, EssentialsFolder.home("home", 2));
        run("survival-1", NORMAL);

        scope = home -> home.location().onServer("survival-2");
        run("survival-2", NORMAL);

        assertEquals(List.of("home", "home"), store().all(ALEX).stream().map(Home::name).toList());
    }

    @Test
    void whatAPlayerDeletedMovedOrRenamedStaysThatWay() {
        first.user(ALEX, EssentialsFolder.home("deleted", 1), EssentialsFolder.home("moved", 2),
                EssentialsFolder.home("renamed", 3));
        run(NORMAL);
        store().delete(ALEX, "deleted", NETWORK);
        store().set(ALEX, new Home("moved", at("survival-1", 50), ""), NETWORK, HomeLimits.UNLIMITED);
        store().rename(ALEX, "renamed", "other", NETWORK);
        Map<String, String> mine = Map.of("moved", "survival-1 50", "other", "survival-1 3");
        assertEquals(mine, homes());

        ImportReport report = run(NORMAL);

        assertEquals(mine, homes());
        assertEquals(3, report.count(ImportReport.Kind.HOME, ImportStatus.KNOWN));

        run(AGAIN);

        assertEquals(Map.of("deleted", "survival-1 1", "moved", "survival-1 50", "moved-2", "survival-1 2",
                "other", "survival-1 3", "renamed", "survival-1 3"), homes());
    }

    @Test
    void whatMovedInEssentialsSinceIsListedAndNothingElse() {
        first.user(ALEX, EssentialsFolder.home("home", 1), EssentialsFolder.home("base", 2))
                .warp("shop", EssentialsFolder.WORLD, "world", 3).warpPermissions(false)
                .spawn(EssentialsFolder.WORLD, "world", 4);
        run(NORMAL);
        first.user(ALEX, EssentialsFolder.home("home", 50), EssentialsFolder.home("base", 2))
                .warp("shop", EssentialsFolder.NETHER, "world_nether", 3).spawn(EssentialsFolder.HUB, "spawn", 4);
        Map<String, String> stored = EssentialsFolder.contents(directory);

        run(NORMAL);
        ImportReport report = run(NORMAL);

        assertEquals(stored, EssentialsFolder.contents(directory));
        assertEquals(1, report.count(ImportReport.Kind.HOME, ImportStatus.MOVED));
        assertEquals(1, report.count(ImportReport.Kind.HOME, ImportStatus.KNOWN));
        assertEquals(1, report.count(ImportReport.Kind.WARP, ImportStatus.MOVED));
        assertEquals(ImportReport.SpawnResult.MOVED, report.spawn());
        assertEquals("spawn", report.spawnWorld());
        assertTrue(log.contains("moved in EssentialsX since: home home of " + ALEX
                + " (Alex) at world 50 64 0, not taken over"), log.toString());
        assertTrue(log.contains("moved in EssentialsX since: warp shop at world_nether 3 64 0, not taken over"),
                log.toString());
        assertTrue(log.contains("moved in EssentialsX since: spawn default at spawn 4 64 0, not taken over"),
                log.toString());
        assertEquals("homes 0 new, 0 already there, 1 imported earlier, 1 moved in EssentialsX since, 0 skipped; "
                + "warps 0 new, 0 already there, 0 imported earlier, 1 moved in EssentialsX since, 0 skipped; "
                + "spawns 0 new, 0 already there, 0 imported earlier, 1 moved in EssentialsX since, 0 skipped",
                report.summary());

        run(AGAIN);

        assertEquals(Map.of("home", "survival-1 1", "home-2", "survival-1 50", "base", "survival-1 2"), homes());
        assertEquals("world", warp("shop").location().world());
    }

    @Test
    void aWorldThatCannotBeNamedAnyMoreIsNoMove() {
        first.user(ALEX, EssentialsFolder.home("home", EssentialsFolder.HUB.toString(), "", 1));
        run(NORMAL);

        worlds = new ImportWorlds(worlds.loaded().subList(0, 2), false, Set.of());

        assertEquals(1, run(NORMAL).count(ImportReport.Kind.HOME, ImportStatus.KNOWN));
    }

    @Test
    void twoHomesOnTheSameSpotBothSurvive() {
        first.user(ALEX, EssentialsFolder.home("base", 1), EssentialsFolder.home("farm", 1),
                EssentialsFolder.home("_base", 1));

        run(NORMAL);
        run(AGAIN);

        assertEquals(Map.of("base", "survival-1 1", "base-2", "survival-1 1", "farm", "survival-1 1"), homes());
    }

    @Test
    void anExistingHomeIsNeverOverwrittenAndLimitsDoNotCount() {
        store().set(ALEX, new Home("home", at("lobby", 9), "BED"), NETWORK, 1);
        first.user(ALEX, EssentialsFolder.home("home", 1), EssentialsFolder.home("a", 2),
                EssentialsFolder.home("b", 3), EssentialsFolder.home("c", 4));

        run(NORMAL);

        assertEquals(Map.of("home", "lobby 9", "home-2", "survival-1 1", "a", "survival-1 2", "b", "survival-1 3",
                "c", "survival-1 4"), homes());
        assertEquals("BED", store().find(ALEX, "home", NETWORK).orElseThrow().icon());
    }

    @Test
    void aCrashBeforeTheLedgerMakesNoSecondCopy() {
        first.user(ALEX, EssentialsFolder.home("home", 1)).warp("shop", EssentialsFolder.WORLD, "world", 2)
                .warpPermissions(false).spawn(EssentialsFolder.HUB, "spawn", 3);
        run(NORMAL);
        for (String id : documents.entries(ImportLedger.COLLECTION).keySet()) {
            documents.delete(ImportLedger.COLLECTION, id);
        }

        ImportReport report = run(NORMAL);

        assertEquals(1, report.count(ImportReport.Kind.HOME, ImportStatus.PRESENT));
        assertEquals(1, report.count(ImportReport.Kind.WARP, ImportStatus.PRESENT));
        assertEquals(1, report.count(ImportReport.Kind.SPAWN, ImportStatus.PRESENT));
        assertEquals(Map.of("home", "survival-1 1"), homes());
        assertEquals(List.of("shop"), warps());

        assertEquals(1, run(NORMAL).count(ImportReport.Kind.HOME, ImportStatus.KNOWN));
    }

    @Test
    void homesThatCannotBeReadCompletelyStayUntouched() {
        first.user(ALEX, EssentialsFolder.home("home", 1));
        for (String broken : List.of("not json", "{\"homes\":{}}", "{\"homes\":[{\"name\":\"old\"}]}")) {
            documents.save(HomeStore.COLLECTION, ALEX.toString(), broken);

            ImportReport report = run(NORMAL);

            assertEquals(Optional.of(broken), documents.find(HomeStore.COLLECTION, ALEX.toString()));
            assertEquals(1, report.count(ImportReport.Kind.HOME, ImportStatus.SKIPPED));
            assertEquals(1, run(DRY).count(ImportReport.Kind.HOME, ImportStatus.SKIPPED));
        }
        assertTrue(log.getLast().contains("cannot be read completely"), log.getLast());
        assertTrue(documents.entries(ImportLedger.COLLECTION).isEmpty());
    }

    @Test
    void anUnreadableLedgerStopsOnlyThatPlayer() {
        UUID other = UUID.fromString("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb");
        first.user(ALEX, EssentialsFolder.home("home", 1)).user(other, EssentialsFolder.home("home", 2));
        documents.save(ImportLedger.COLLECTION, "survival-1/" + ALEX, "not json");

        ImportReport report = run(NORMAL);

        assertEquals(Map.of(), homes());
        assertEquals(1, store().all(other).size());
        assertEquals(1, report.count(ImportReport.Kind.HOME, ImportStatus.SKIPPED));

        run(AGAIN);

        assertEquals(Map.of("home", "survival-1 1"), homes());
    }

    @Test
    void worldsAreFoundByUuidNameOrNotAtAll() {
        String gone = "99999999-9999-4999-8999-999999999999";
        first.user(ALEX, EssentialsFolder.home("uuid", EssentialsFolder.NETHER.toString(), "old_name", 1),
                EssentialsFolder.home("name", "world_nether", "", 2),
                EssentialsFolder.home("unloaded", gone, "farm", 3),
                EssentialsFolder.home("nowhere", gone, "", 4));

        ImportReport report = run(NORMAL);

        assertEquals("world_nether", store().find(ALEX, "uuid", NETWORK).orElseThrow().location().world());
        assertEquals("world_nether", store().find(ALEX, "name", NETWORK).orElseThrow().location().world());
        assertEquals("farm", store().find(ALEX, "unloaded", NETWORK).orElseThrow().location().world());
        assertEquals(Optional.empty(), store().find(ALEX, "nowhere", NETWORK));
        assertEquals(List.of("farm"), report.unloadedWorlds());
        assertEquals(1, report.count(ImportReport.Kind.HOME, ImportStatus.SKIPPED));
        assertTrue(log.contains("skipped: home nowhere of " + ALEX + " (Alex), its world is unknown on this server"),
                log.toString());
        assertTrue(log.contains("new: home unloaded of " + ALEX + " (Alex) at farm 3 64 0, its world is not loaded"),
                log.toString());

        assertEquals(1, run(NORMAL).count(ImportReport.Kind.HOME, ImportStatus.SKIPPED));
    }

    @Test
    void aSkippedHomeComesOnceItsWorldIsKnown() {
        UUID late = UUID.fromString("44444444-4444-4444-8444-444444444444");
        first.user(ALEX, EssentialsFolder.home("home", late.toString(), "", 1));
        run(NORMAL);
        assertEquals(Map.of(), homes());

        worlds = new ImportWorlds(List.of(new ImportWorlds.Loaded(late, "late")), false, Set.of());
        run(NORMAL);

        assertEquals("late", store().find(ALEX, "home", NETWORK).orElseThrow().location().world());
    }

    @Test
    void restrictedWarpsKeepTheirEssentialsPermission() {
        first.warpPermissions(true).warp("Shop", EssentialsFolder.WORLD, "world", 1)
                .warp("PvP Arena", EssentialsFolder.WORLD, "world", 2);

        ImportReport report = run(NORMAL);

        Warp shop = warp("shop");
        assertEquals("essentials.warps.shop", shop.permission());
        assertEquals("Shop", shop.displayName());
        assertEquals(Optional.of(EssentialsFolder.HUB), shop.createdBy());
        assertEquals("essentials.warps.pvp_arena", warp("pvp_arena").permission());
        assertEquals("PvP Arena", warp("pvp_arena").displayName());
        assertEquals("pvp_arena \u00bb essentials.warps.pvp_arena", report.permissions().text());
        assertEquals("PvP Arena \u00bb pvp_arena", report.adjusted().text());
        assertFalse(report.unknownPermissions());
    }

    @Test
    void warpsStayOpenOnlyWhenEssentialsLeftThemOpen() {
        first.warp("shop", EssentialsFolder.WORLD, "world", 1).warpPermissions(false);
        ImportReport open = run(NORMAL);
        assertFalse(open.unknownPermissions());
        assertEquals(1, open.openWarps());
        assertEquals("", warp("shop").permission());

        second.warp("farm", EssentialsFolder.WORLD, "world", 1);
        ImportReport unknown = run("survival-2", NORMAL);
        assertTrue(unknown.unknownPermissions());
        assertEquals(0, unknown.openWarps());
        assertEquals("essentials.warps.farm", warp("farm").permission());
    }

    @Test
    void anExistingWarpIsNeverOverwritten() {
        Warp shop = Warp.of("shop", at("lobby", 9), null).withDescription("mine");
        warpStore().insert(shop);
        documents.save(WarpStore.COLLECTION, "broken", "not json");
        first.warp("shop", EssentialsFolder.WORLD, "world", 1).warp("broken", EssentialsFolder.WORLD, "world", 2)
                .warpPermissions(false);

        ImportReport report = run(NORMAL);

        assertEquals(shop, warp("shop"));
        assertEquals(Optional.of("not json"), documents.find(WarpStore.COLLECTION, "broken"));
        assertEquals("broken, shop", report.taken().text());
        assertEquals(2, report.count(ImportReport.Kind.WARP, ImportStatus.SKIPPED));

        warpStore().delete("shop");
        run(NORMAL);
        assertEquals("survival-1", warp("shop").location().server());
    }

    @Test
    void warpsThatOnlyMeetThroughAdjustingGetANumber() {
        first.write("warps/first.yml", EssentialsFolder.place("", "world", "", 1) + "name: my shop\n")
                .write("warps/other.yml", EssentialsFolder.place("", "world", "", 3) + "name: my.shop\n")
                .warp("my_shop", EssentialsFolder.WORLD, "world", 2)
                .warp("edit", EssentialsFolder.WORLD, "world", 4).warpPermissions(true);

        run(NORMAL);

        assertEquals(List.of("edit_warp", "my_shop", "my_shop-2", "my_shop-3"), warps());
        assertEquals("essentials.warps.my_shop", warp("my_shop").permission());
        assertEquals("essentials.warps.edit", warp("edit_warp").permission());
        assertEquals("essentials.warps.my_shop-2", warp("my_shop-2").permission());
        assertEquals("essentials.warps.my.shop", warp("my_shop-3").permission());

        run(AGAIN);

        assertEquals(List.of("edit_warp", "my_shop", "my_shop-2", "my_shop-3"), warps());
    }

    @Test
    void aDeletedWarpOnlyComesBackOnPurpose() {
        first.warp("shop", EssentialsFolder.WORLD, "world", 1).warpPermissions(false);
        run(NORMAL);
        warpStore().delete("shop");

        assertEquals(1, run(NORMAL).count(ImportReport.Kind.WARP, ImportStatus.KNOWN));
        assertEquals(List.of(), warps());

        run(AGAIN);
        assertEquals(List.of("shop"), warps());
    }

    @Test
    void anExistingSpawnIsNeverOverwritten() {
        spawns().set(at("survival-1", 9));
        first.spawn(EssentialsFolder.WORLD, "world", 1);

        ImportReport report = run(NORMAL);

        assertEquals(ImportReport.SpawnResult.KEPT, report.spawn());
        assertEquals(1, report.count(ImportReport.Kind.SPAWN, ImportStatus.SKIPPED));
        assertEquals(List.of(at("survival-1", 9)), spawns().all("survival-1"));
        assertFalse(Files.exists(spawnFile));
    }

    @Test
    void aSpawnOutsideTheMainWorldBecomesTheDefaultWorld() {
        first.spawn(EssentialsFolder.HUB, "spawn", 1);

        ImportReport report = run(NORMAL);

        assertEquals(ImportReport.DefaultWorld.SET, report.defaultWorld());
        assertEquals("spawn", SpawnSettings.load(spawnFile, "coins").defaultWorld());
        assertEquals("spawn", spawns().all("survival-1").getFirst().world());
    }

    @Test
    void aSpawnInTheMainWorldNeedsNoDefaultWorld() {
        first.spawn(EssentialsFolder.WORLD, "world", 1);

        assertEquals(ImportReport.DefaultWorld.UNCHANGED, run(NORMAL).defaultWorld());

        assertFalse(Files.exists(spawnFile));
    }

    @Test
    void aChosenDefaultWorldStays() throws Exception {
        Files.writeString(spawnFile, "default-world: world_nether\n");
        first.spawn(EssentialsFolder.HUB, "spawn", 1);

        assertEquals(ImportReport.DefaultWorld.OTHER, run(NORMAL).defaultWorld());

        assertEquals("default-world: world_nether\n", Files.readString(spawnFile));
    }

    @Test
    void aMainWorldWithItsOwnSpawnKeepsTheDefault() {
        spawns().set(at("survival-1", 9));
        first.spawn(EssentialsFolder.HUB, "spawn", 1);

        ImportReport dry = run(DRY);
        ImportReport report = run(NORMAL);

        assertEquals(ImportReport.DefaultWorld.EMPTY, dry.defaultWorld());
        assertEquals(ImportReport.DefaultWorld.EMPTY, report.defaultWorld());
        assertEquals(ImportReport.SpawnResult.CREATED, report.spawn());
        assertEquals("spawn", report.spawnWorld());
        assertFalse(Files.exists(spawnFile));
        assertTrue(log.contains("note: default-world in spawn.yml stays empty, the main world world has a spawn of "
                + "its own"), log.toString());
    }

    @Test
    void aLobbyAsMainWorldKeepsTheDefault() {
        worlds = new ImportWorlds(worlds.loaded(), true, Set.of("world"));
        first.spawn(EssentialsFolder.HUB, "spawn", 1);

        ImportReport report = run(NORMAL);

        assertEquals(ImportReport.DefaultWorld.EMPTY, report.defaultWorld());
        assertEquals(ImportReport.SpawnResult.CREATED, report.spawn());
        assertFalse(Files.exists(spawnFile));
    }

    @Test
    void aKeptSpawnOutsideTheMainWorldLeavesTheDefaultToTheAdmin() throws Exception {
        spawns().set(new NetworkLocation("survival-1", "spawn", 9, 64, 9, 0f, 0f));
        first.spawn(EssentialsFolder.HUB, "spawn", 1);

        ImportReport report = run(NORMAL);

        assertEquals(ImportReport.SpawnResult.KEPT, report.spawn());
        assertEquals(ImportReport.DefaultWorld.EMPTY, report.defaultWorld());
        assertFalse(Files.exists(spawnFile));

        Files.writeString(spawnFile, "default-world: spawn\n");
        assertEquals(ImportReport.DefaultWorld.UNCHANGED, run(NORMAL).defaultWorld());
    }

    @Test
    void aSpawnInTheMainWorldStillNamesAnotherDefault() throws Exception {
        Files.writeString(spawnFile, "default-world: world_nether\n");
        first.spawn(EssentialsFolder.WORLD, "world", 1);

        ImportReport report = run(NORMAL);

        assertEquals(ImportReport.DefaultWorld.OTHER, report.defaultWorld());
        assertEquals("world", report.spawnWorld());
        assertEquals("default-world: world_nether\n", Files.readString(spawnFile));
    }

    @Test
    void aLobbyWorldKeepsItsOwnSpawn() {
        worlds = new ImportWorlds(worlds.loaded(), true, Set.of("spawn"));
        first.spawn(EssentialsFolder.HUB, "spawn", 1);

        ImportReport report = run(NORMAL);

        assertEquals(ImportReport.SpawnResult.LOBBY, report.spawn());
        assertEquals("spawn", report.spawnWorld());
        assertEquals(List.of(), spawns().all("survival-1"));
        assertFalse(Files.exists(spawnFile));
    }

    @Test
    void aDryRunPromisesTheSameAndWritesNothing() {
        store().set(ALEX, new Home("home", at("lobby", 9), ""), NETWORK, 1);
        first.user(ALEX, EssentialsFolder.home("home", 1), EssentialsFolder.home("_x", 2),
                        EssentialsFolder.home("x", 3))
                .write("warps/first.yml", EssentialsFolder.place("", "world", "", 1) + "name: a b\n")
                .warp("a_b", EssentialsFolder.WORLD, "world", 2)
                .warpPermissions(true).spawn(EssentialsFolder.HUB, "spawn", 4);
        Map<String, String> before = EssentialsFolder.contents(directory);

        ImportReport dry = run(DRY);

        assertEquals(before, EssentialsFolder.contents(directory));
        assertEquals(ImportReport.DefaultWorld.SET, dry.defaultWorld());
        List<String> promised = List.copyOf(log);

        ImportReport real = run(NORMAL);

        assertEquals(promised, log);
        assertEquals(dry.summary(), real.summary());
        assertEquals("homes 3 new, 0 already there, 0 imported earlier, 0 skipped; warps 2 new, 0 already there, "
                + "0 imported earlier, 0 skipped; spawns 1 new, 0 already there, 0 imported earlier, 0 skipped",
                real.summary());
        assertEquals(Map.of("home", "lobby 9", "home-2", "survival-1 1", "x", "survival-1 3", "x-2",
                "survival-1 2"), homes());
    }

    @Test
    void stoppingLeavesWholePlayersAndTheNextRunFinishes() {
        for (int number = 1; number <= 3; number++) {
            first.user(player(number), EssentialsFolder.home("home", number));
        }
        stopping = () -> store().all(player(1)).size() == 1;

        ImportReport report = run(NORMAL);

        assertTrue(report.stopped());
        assertEquals(1, report.done());
        assertEquals(3, report.total());
        assertTrue(report.summary().endsWith("; stopped after 1 of 3 players"), report.summary());

        stopping = () -> false;
        ImportReport rest = run(NORMAL);

        assertEquals(2, rest.count(ImportReport.Kind.HOME, ImportStatus.CREATED));
        assertEquals(1, rest.count(ImportReport.Kind.HOME, ImportStatus.KNOWN));
    }

    @Test
    void aFailingStorageEndsTheRunAfterAFewPlayers() {
        for (int number = 1; number <= 8; number++) {
            first.user(player(number), EssentialsFolder.home("home", number));
        }
        DocumentStore working = documents;
        failingUpdates(HomeStore.COLLECTION);

        assertThrows(IllegalStateException.class, () -> run(NORMAL));

        assertEquals(5, log.stream().filter(line -> line.startsWith("failed: home home of ")
                && line.endsWith(", the storage failed: connection lost")).count());
        documents = working;
        assertEquals(8, run(NORMAL).count(ImportReport.Kind.HOME, ImportStatus.CREATED));
    }

    @Test
    void anAnswerOfTheStorageStartsTheCountAgain() {
        for (int number = 1; number <= 9; number++) {
            first.user(player(number), EssentialsFolder.home("home", number));
        }
        documents.save(HomeStore.COLLECTION, player(5).toString(), "{broken");
        DocumentStore working = documents;
        failingUpdates(HomeStore.COLLECTION);
        doAnswer(invocation -> working.update(HomeStore.COLLECTION, invocation.getArgument(1),
                invocation.getArgument(2))).when(documents)
                .update(eq(HomeStore.COLLECTION), eq(player(5).toString()), any());

        ImportReport report = run(NORMAL);

        assertEquals(8, report.count(ImportReport.Kind.HOME, ImportStatus.FAILED));
        assertEquals(1, report.count(ImportReport.Kind.HOME, ImportStatus.SKIPPED));
        assertEquals(9, report.done());
    }

    @Test
    void entriesWithoutTheStorageDoNotStartTheCountAgain() {
        first.warp("c", EssentialsFolder.WORLD, "world", 3).warpPermissions(false);
        run(NORMAL);
        for (String name : List.of("a", "b", "d", "e", "f", "g")) {
            first.warp(name, EssentialsFolder.WORLD, "world", 1);
        }
        failingUpdates(WarpStore.COLLECTION);

        assertThrows(IllegalStateException.class, () -> run(NORMAL));

        assertEquals(1, latest.count(ImportReport.Kind.WARP, ImportStatus.KNOWN));
        assertEquals(5, latest.count(ImportReport.Kind.WARP, ImportStatus.FAILED));
        assertTrue(log.stream().noneMatch(line -> line.contains("warp g")), log.toString());
    }

    @Test
    void aStoredSpawnIsNoFailedOneEvenWhenItsNoteIsTheLastStraw() {
        for (String name : List.of("a", "b", "c", "d")) {
            first.warp(name, EssentialsFolder.WORLD, "world", 1);
        }
        first.warpPermissions(false).spawn(EssentialsFolder.HUB, "spawn", 4)
                .user(ALEX, EssentialsFolder.home("home", 1));
        failingUpdates(ImportLedger.COLLECTION);

        assertThrows(IllegalStateException.class, () -> run(NORMAL));

        assertEquals(ImportReport.SpawnResult.CREATED, latest.spawn());
        assertEquals("spawn", latest.spawnWorld());
        assertEquals(ImportReport.DefaultWorld.SET, latest.defaultWorld());
        assertEquals(1, latest.count(ImportReport.Kind.SPAWN, ImportStatus.CREATED));
        assertEquals(0, latest.count(ImportStatus.FAILED));
        assertEquals(5, latest.failures());
        assertEquals(Map.of(), homes());
    }

    @Test
    void whatIsStoredButNotNotedCountsAsAFailure() {
        first.user(ALEX, EssentialsFolder.home("home", 1), EssentialsFolder.home("base", 2))
                .warp("shop", EssentialsFolder.WORLD, "world", 3).warpPermissions(false)
                .spawn(EssentialsFolder.WORLD, "world", 4);
        DocumentStore working = documents;
        failingUpdates(ImportLedger.COLLECTION);

        ImportReport report = run(NORMAL);

        assertEquals(4, report.failures());
        assertEquals(4, report.count(ImportStatus.CREATED));
        assertTrue(report.summary().endsWith("; storage failures 4"), report.summary());
        assertTrue(log.contains("new: warp shop at world 3 64 0, stored, but not noted as imported, the storage "
                + "failed: connection lost"), log.toString());
        assertEquals(Map.of("home", "survival-1 1", "base", "survival-1 2"), homes());

        documents = working;
        ImportReport next = run(NORMAL);

        assertEquals(0, next.failures());
        assertEquals(4, next.count(ImportStatus.PRESENT));
        assertEquals(Map.of("home", "survival-1 1", "base", "survival-1 2"), homes());
        assertEquals(4, run(NORMAL).count(ImportStatus.KNOWN));
    }

    @Test
    void aFailingWarpOrSpawnDoesNotStopTheHomes() {
        first.user(ALEX, EssentialsFolder.home("home", 1)).warp("shop", EssentialsFolder.WORLD, "world", 3)
                .warpPermissions(false).spawn(EssentialsFolder.HUB, "spawn", 4);
        failingUpdates(WarpStore.COLLECTION);
        failingUpdates(SpawnStore.COLLECTION);

        ImportReport report = run(NORMAL);

        assertEquals(1, report.count(ImportReport.Kind.WARP, ImportStatus.FAILED));
        assertEquals(1, report.count(ImportReport.Kind.SPAWN, ImportStatus.FAILED));
        assertEquals(ImportReport.SpawnResult.FAILED, report.spawn());
        assertEquals(2, report.failures());
        assertEquals(Map.of("home", "survival-1 1"), homes());
        assertFalse(Files.exists(spawnFile));
    }

    @Test
    void aFailedWarpKeepsItsNameForTheNextRun() {
        first.write("warps/first.yml", EssentialsFolder.place("", "world", "", 1) + "name: my shop\n")
                .warp("my_shop", EssentialsFolder.WORLD, "world", 2).warpPermissions(false);
        beforeFirstUpdate(WarpStore.COLLECTION, () -> {
            throw new IllegalStateException("connection lost");
        });

        assertEquals(1, run(NORMAL).count(ImportReport.Kind.WARP, ImportStatus.FAILED));
        assertEquals(List.of("my_shop-2"), warps());

        assertEquals(0, run(NORMAL).failures());
        assertEquals(List.of("my_shop", "my_shop-2"), warps());
        assertEquals(2, warp("my_shop").location().x());
        assertEquals(1, warp("my_shop-2").location().x());
    }

    @Test
    void aWarpSetMeanwhileIsNeverOverwritten() {
        Warp foreign = Warp.of("shop", at("lobby", 9), null);
        first.warp("shop", EssentialsFolder.WORLD, "world", 1).warp("farm", EssentialsFolder.WORLD, "world", 2)
                .warpPermissions(false);
        WarpStore other = new WarpStore(documents);
        beforeFirstUpdate(WarpStore.COLLECTION, () -> assertTrue(other.insert(foreign)));

        ImportReport report = run(NORMAL);

        assertEquals(foreign, warp("shop"));
        assertEquals("shop", report.taken().text());
        assertEquals(List.of("farm", "shop"), warps());
        assertEquals("survival-1", warp("farm").location().server());
        assertEquals(1, run(NORMAL).count(ImportReport.Kind.WARP, ImportStatus.KNOWN));
    }

    @Test
    void aNumberTakenMeanwhileLeadsToTheNextOne() {
        Warp foreign = Warp.of("my_shop-2", at("lobby", 9), null);
        first.write("warps/first.yml", EssentialsFolder.place("", "world", "", 1) + "name: my shop\n")
                .warp("my_shop", EssentialsFolder.WORLD, "world", 2).warpPermissions(false);
        WarpStore other = new WarpStore(documents);
        beforeFirstUpdate(WarpStore.COLLECTION, () -> assertTrue(other.insert(foreign)));

        ImportReport report = run(NORMAL);

        assertEquals(foreign, warp("my_shop-2"));
        assertEquals(List.of("my_shop", "my_shop-2", "my_shop-3"), warps());
        assertEquals("my shop \u00bb my_shop-3", report.adjusted().text());
    }

    @Test
    void aHomeSetMeanwhileKeepsItsName() {
        first.user(ALEX, EssentialsFolder.home("home", 1));
        HomeStore other = new HomeStore(documents);
        beforeFirstUpdate(HomeStore.COLLECTION, () -> other.set(ALEX, new Home("home", at("lobby", 9), "BED"),
                NETWORK, 3));

        run(NORMAL);

        assertEquals(Map.of("home", "lobby 9", "home-2", "survival-1 1"), homes());
        assertEquals("BED", store().find(ALEX, "home", NETWORK).orElseThrow().icon());
    }

    @Test
    void aSpawnSetMeanwhileStays() {
        first.spawn(EssentialsFolder.WORLD, "world", 1);
        SpawnStore other = new SpawnStore(documents);
        beforeFirstUpdate(SpawnStore.COLLECTION, () -> other.set(at("survival-1", 9)));

        assertEquals(ImportReport.SpawnResult.KEPT, run(NORMAL).spawn());

        assertEquals(List.of(at("survival-1", 9)), spawns().all("survival-1"));
    }

    @Test
    void anUpdateTheDatabaseRepeatsCountsOnce() {
        first.user(ALEX, EssentialsFolder.home("home", 1)).warp("shop", EssentialsFolder.WORLD, "world", 2)
                .warpPermissions(false).spawn(EssentialsFolder.WORLD, "world", 3);
        DocumentStore working = documents;
        documents = mock(DocumentStore.class, delegatesTo(working));
        doAnswer(invocation -> {
            invocation.<UnaryOperator<String>>getArgument(2).apply(null);
            return working.update(invocation.getArgument(0), invocation.getArgument(1), invocation.getArgument(2));
        }).when(documents).update(any(), any(), any());

        ImportReport report = run(NORMAL);

        assertEquals(3, report.count(ImportStatus.CREATED));
        assertEquals(Map.of("home", "survival-1 1"), homes());
        assertEquals(3, run(NORMAL).count(ImportStatus.KNOWN));
    }

    @Test
    void offlineModeIdsAreNoticed() {
        first.user(UUID.nameUUIDFromBytes(new byte[] {1}), EssentialsFolder.home("home", 1));
        assertTrue(run(NORMAL).mostlyOfflineIds());

        second.user(ALEX, EssentialsFolder.home("home", 1));
        assertFalse(run("survival-2", NORMAL).mostlyOfflineIds());
    }

    private void failingUpdates(String collection) {
        documents = mock(DocumentStore.class, delegatesTo(documents));
        doThrow(new IllegalStateException("connection lost")).when(documents).update(eq(collection), any(), any());
    }

    private void beforeFirstUpdate(String collection, Runnable meanwhile) {
        DocumentStore working = documents;
        AtomicBoolean waiting = new AtomicBoolean(true);
        documents = mock(DocumentStore.class, delegatesTo(working));
        doAnswer(invocation -> {
            if (waiting.getAndSet(false)) {
                meanwhile.run();
            }
            return working.update(collection, invocation.getArgument(1), invocation.getArgument(2));
        }).when(documents).update(eq(collection), any(), any());
    }

    private ImportReport run(ImportOptions options) {
        return run("survival-1", options);
    }

    private ImportReport run(String server, ImportOptions options) {
        log.clear();
        ImportReport report = new ImportReport(log::add);
        latest = report;
        EssentialsFiles files = (server.equals("survival-1") ? first : second).files();
        new ImportRun(files, new ImportRun.Stores(store(), warpStore(), spawns(), new ImportLedger(documents)),
                new ImportRun.Target(server, scope, worlds, spawnFile, "coins"), options, report, stopping, () -> { })
                .run();
        return report;
    }

    private HomeStore store() {
        return new HomeStore(documents);
    }

    private WarpStore warpStore() {
        return new WarpStore(documents);
    }

    private SpawnStore spawns() {
        return new SpawnStore(documents);
    }

    private Map<String, String> homes() {
        Map<String, String> homes = new TreeMap<>();
        store().all(ALEX).forEach(home -> homes.put(home.name(), home.location().server() + " "
                + (int) home.location().x()));
        return homes;
    }

    private Warp warp(String name) {
        return warpStore().find(name).orElseThrow();
    }

    private List<String> warps() {
        return warpStore().all().stream().map(Warp::name).toList();
    }

    private static UUID player(int number) {
        return new UUID(0x1000_4000L, 0x8000_0000_0000_0000L | number);
    }

    private static NetworkLocation at(String server, double x) {
        return new NetworkLocation(server, "world", x, 64, 0.5, 90f, -10f);
    }
}

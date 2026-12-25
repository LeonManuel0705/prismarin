// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.spawn;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SpawnStoreTest {

    private static final NetworkLocation WORLD = new NetworkLocation("survival-1", "world", 0.5, 64, 0.5, 180f, -10f);
    private static final NetworkLocation NETHER = new NetworkLocation("survival-1", "world_nether", 8.5, 70, -3.25,
            90f, 0f);

    @TempDir
    Path directory;

    private JsonFileDocumentStore documents;
    private SpawnStore store;

    @BeforeEach
    void setUp() {
        documents = new JsonFileDocumentStore(directory);
        store = new SpawnStore(documents);
    }

    @Test
    void spawnsSurviveTheStorageWithTheirRotation() {
        assertEquals(Optional.empty(), store.set(WORLD));
        store.set(NETHER);

        SpawnStore fresh = new SpawnStore(new JsonFileDocumentStore(directory));
        assertEquals(List.of(WORLD, NETHER), fresh.all("survival-1"));
        assertEquals(Optional.of(NETHER), fresh.find("Survival-1", "WORLD_NETHER"));
        assertEquals(180f, fresh.find("survival-1", "world").orElseThrow().yaw());
        assertEquals(-10f, fresh.find("survival-1", "world").orElseThrow().pitch());
        assertEquals(List.of(), fresh.all("lobby"));
        assertTrue(documents.find(SpawnStore.COLLECTION, "survival-1").isPresent());
    }

    @Test
    void oneSpawnPerWorldIsKept() {
        store.set(WORLD);
        NetworkLocation moved = WORLD.withPosition(100.5, 80, -20.5);

        assertEquals(Optional.of(WORLD), store.set(moved));

        assertEquals(List.of(moved), store.all("survival-1"));
    }

    @Test
    void everyServerHasItsOwnSpawns() {
        NetworkLocation lobby = new NetworkLocation("lobby", "world", 1, 100, 1, 0f, 0f);
        store.set(WORLD);
        store.set(lobby);

        assertEquals(List.of(WORLD), store.all("survival-1"));
        assertEquals(List.of(lobby), store.all("lobby"));
    }

    @Test
    void clearingRemovesOnlyThatWorld() {
        store.set(WORLD);
        store.set(NETHER);

        assertEquals(Optional.of(NETHER), store.clear("survival-1", "World_Nether"));
        assertEquals(Optional.empty(), store.clear("survival-1", "world_nether"));
        assertEquals(Optional.empty(), store.clear("lobby", "world"));

        assertEquals(List.of(WORLD), store.all("survival-1"));
    }

    @Test
    void brokenDocumentsAreReadAsFarAsPossible() {
        documents.save(SpawnStore.COLLECTION, "survival-1", """
                {"spawns":[{"server":"survival-1","world":"world","x":1,"y":2,"z":3},
                  {"server":"survival-1","world":"world","x":9,"y":9,"z":9},
                  {"world":"nowhere"}, 5]}""");
        documents.save(SpawnStore.COLLECTION, "lobby", "not json");

        assertEquals(List.of(new NetworkLocation("survival-1", "world", 1, 2, 3, 0f, 0f)),
                store.all("survival-1"));
        assertEquals(List.of(), store.all("lobby"));
    }

    @Test
    void anInsertNeverReplacesASpawn() {
        assertEquals(new SpawnStore.Insertion(true, Optional.empty()), store.inspect("survival-1", "world"));
        assertEquals(new SpawnStore.Insertion(true, Optional.empty()), store.insert(WORLD));
        assertEquals(new SpawnStore.Insertion(true, Optional.empty()), store.insert(NETHER));

        NetworkLocation other = new NetworkLocation("Survival-1", "World", 9, 9, 9, 0f, 0f);
        assertEquals(new SpawnStore.Insertion(true, Optional.of(WORLD)), store.insert(other));

        assertEquals(new SpawnStore.Insertion(true, Optional.of(WORLD)), store.inspect("survival-1", "WORLD"));
        assertEquals(List.of(WORLD, NETHER), store.all("survival-1"));
    }

    @Test
    void anInsertLeavesBrokenSpawnsAlone() {
        for (String broken : List.of("not json", "[]", "{\"spawns\":[{\"world\":\"nowhere\"}]}")) {
            documents.save(SpawnStore.COLLECTION, "survival-1", broken);

            assertFalse(store.insert(WORLD).readable(), broken);
            assertFalse(store.inspect("survival-1", "world").readable(), broken);
            assertEquals(Optional.of(broken), documents.find(SpawnStore.COLLECTION, "survival-1"));
        }
    }

    @Test
    void theCacheIndexesByWorldWithoutCase() {
        Map<String, NetworkLocation> index = SpawnStore.byWorld(List.of(WORLD,
                new NetworkLocation("survival-1", "World_Nether", 1, 1, 1, 0f, 0f), NETHER));

        assertEquals(WORLD, index.get("world"));
        assertEquals("World_Nether", index.get("world_nether").world());
        assertEquals(2, index.size());
    }
}

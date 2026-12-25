// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.importer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.prismarin.api.teleport.NetworkLocation;
import org.junit.jupiter.api.Test;

class ImportWorldsTest {

    private static final String GONE = "99999999-9999-4999-8999-999999999999";

    private final ImportWorlds worlds = new ImportWorlds(List.of(
            new ImportWorlds.Loaded(EssentialsFolder.WORLD, "world"),
            new ImportWorlds.Loaded(EssentialsFolder.NETHER, "World_Nether")), false, Set.of());

    @Test
    void theUuidOfALoadedWorldCountsMoreThanItsOldName() {
        assertEquals(Optional.of("world true"), resolve(EssentialsFolder.WORLD.toString(), "renamed"));
        assertEquals(Optional.of("World_Nether true"), resolve(EssentialsFolder.NETHER.toString(), ""));
    }

    @Test
    void namesFindALoadedWorldWithoutCase() {
        assertEquals(Optional.of("World_Nether true"), resolve("world_nether", ""));
        assertEquals(Optional.of("world true"), resolve(GONE, "World"));
        assertEquals(Optional.of("world true"), resolve("", "world"));
    }

    @Test
    void aWorldThatIsNotLoadedKeepsItsName() {
        assertEquals(Optional.of("farm false"), resolve(GONE, "farm"));
        assertEquals(Optional.of("farm false"), resolve("farm", ""));
        assertEquals(Optional.of("farm false"), resolve("old", "farm"));
    }

    @Test
    void anUnknownUuidWithoutANameLeadsNowhere() {
        assertEquals(Optional.empty(), resolve(GONE, ""));
    }

    @Test
    void theFirstWorldIsTheMainWorld() {
        assertTrue(worlds.main("WORLD"));
        assertFalse(worlds.main("world_nether"));
        assertFalse(new ImportWorlds(List.of(), false, Set.of()).main("world"));
    }

    @Test
    void listedLobbyWorldsOnlyCountOnALobbyServer() {
        assertFalse(worlds.withLobbies(List.of("world")).lobby("world"));

        ImportWorlds lobby = new ImportWorlds(worlds.loaded(), true, Set.of("Hub")).withLobbies(List.of("World"));

        assertTrue(lobby.lobby("world"));
        assertTrue(lobby.lobby("hub"));
        assertFalse(lobby.lobby("world_nether"));
    }

    @Test
    void aPlaceIsTheSameWithoutItsRotation() {
        NetworkLocation place = new NetworkLocation("survival-1", "world", 10.5, 64, -3, 0f, 0f);

        assertTrue(ImportWorlds.same(place, new NetworkLocation("Survival-1", "World", 10.5001, 64, -3, 90f, 9f)));
        assertFalse(ImportWorlds.same(place, new NetworkLocation("survival-2", "world", 10.5, 64, -3, 0f, 0f)));
        assertFalse(ImportWorlds.same(place, new NetworkLocation("survival-1", "farm", 10.5, 64, -3, 0f, 0f)));
        assertFalse(ImportWorlds.same(place, new NetworkLocation("survival-1", "world", 10.6, 64, -3, 0f, 0f)));
    }

    private Optional<String> resolve(String world, String worldName) {
        return worlds.resolve("survival-1", new EssentialsFiles.Place(world, worldName, 1, 2, 3, 0f, 0f))
                .map(resolved -> resolved.at().world() + " " + resolved.loaded());
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.home;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.prismarin.api.home.Home;
import net.prismarin.api.home.HomeSetResult;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HomeStoreTest {

    private static final Function<String, Optional<String>> GROUPS = server -> Optional.ofNullable(Map.of(
            "survival-1", "survival", "survival-2", "survival", "lobby", "lobby").get(server));
    private static final Predicate<Home> NETWORK = HomeScope.NETWORK.partition("survival-1", "survival", GROUPS);

    @TempDir
    Path directory;

    private JsonFileDocumentStore documents;
    private HomeStore store;
    private final UUID owner = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        documents = new JsonFileDocumentStore(directory);
        store = new HomeStore(documents);
    }

    @Test
    void homesSurviveTheStorage() {
        Home base = new Home("base", new NetworkLocation("survival-1", "world_nether", 12.5, 70, -4.25, 90f, -15f),
                "CHEST");

        assertEquals(HomeSetResult.CREATED, store.set(owner, base, NETWORK, 3).result());

        assertEquals(List.of(base), new HomeStore(new JsonFileDocumentStore(directory)).all(owner));
        assertEquals(Optional.of(base), store.find(owner, "BASE", NETWORK));
        assertEquals(List.of(), store.all(UUID.randomUUID()));
    }

    @Test
    void anExistingNameIsMovedAndKeepsItsIcon() {
        store.set(owner, home("base", "survival-1", 0, ""), NETWORK, 1);
        store.icon(owner, "base", "BEACON", NETWORK);

        HomeStore.SetOutcome moved = store.set(owner, home("base", "survival-1", 100, ""), NETWORK, 1);

        assertEquals(HomeSetResult.REPLACED, moved.result());
        assertEquals(Optional.of(0.0), moved.previous().map(previous -> previous.location().x()));
        Home now = store.find(owner, "base", NETWORK).orElseThrow();
        assertEquals(100.0, now.location().x());
        assertEquals("BEACON", now.icon());
        assertEquals(1, store.all(owner).size());
    }

    @Test
    void theLimitStopsNewHomesButNotMoves() {
        store.set(owner, home("a", "survival-1", 0, ""), NETWORK, 2);
        store.set(owner, home("b", "lobby", 0, ""), NETWORK, 2);

        assertEquals(HomeSetResult.LIMIT_REACHED, store.set(owner, home("c", "survival-1", 0, ""), NETWORK, 2)
                .result());
        assertEquals(HomeSetResult.REPLACED, store.set(owner, home("a", "survival-1", 5, ""), NETWORK, 2)
                .result());
        assertEquals(HomeSetResult.CREATED, store.set(owner, home("c", "survival-1", 0, ""), NETWORK,
                HomeLimits.UNLIMITED).result());
        assertEquals(HomeSetResult.LIMIT_REACHED, store.set(owner, home("d", "survival-1", 0, ""), NETWORK, 0)
                .result());
        assertEquals(3, store.all(owner).size());
    }

    @Test
    void everyServerHasItsOwnHomesWithTheServerScope() {
        Predicate<Home> survival = HomeScope.SERVER.partition("survival-1", "survival", GROUPS);
        Predicate<Home> lobby = HomeScope.SERVER.partition("lobby", "lobby", GROUPS);
        store.set(owner, home("base", "survival-1", 1, ""), survival, 1);

        assertEquals(HomeSetResult.CREATED, store.set(owner, home("base", "lobby", 2, ""), lobby, 1).result());
        assertEquals(HomeSetResult.LIMIT_REACHED, store.set(owner, home("farm", "lobby", 3, ""), lobby, 1)
                .result());

        assertEquals(Optional.of(1.0), store.find(owner, "base", survival).map(home -> home.location().x()));
        assertEquals(Optional.of(2.0), store.find(owner, "base", lobby).map(home -> home.location().x()));
        assertEquals(2, store.visible(owner, NETWORK).size());
        assertEquals(1, store.visible(owner, survival).size());
    }

    @Test
    void theGroupScopeSharesHomesWithinTheGroup() {
        Predicate<Home> second = HomeScope.GROUP.partition("survival-2", "survival", GROUPS);
        Predicate<Home> lobby = HomeScope.GROUP.partition("lobby", "lobby", GROUPS);
        store.set(owner, home("base", "survival-1", 1, ""), second, 3);

        assertTrue(store.find(owner, "base", second).isPresent());
        assertEquals(Optional.empty(), store.find(owner, "base", lobby));
    }

    @Test
    void duplicateNamesFromAnEarlierScopeAreTouchedOneAtATime() {
        Predicate<Home> survival = HomeScope.SERVER.partition("survival-1", "survival", GROUPS);
        Predicate<Home> lobby = HomeScope.SERVER.partition("lobby", "lobby", GROUPS);
        store.set(owner, home("base", "survival-1", 1, ""), survival, 3);
        store.set(owner, home("base", "lobby", 2, ""), lobby, 3);

        assertEquals(HomeSetResult.REPLACED, store.set(owner, home("base", "survival-1", 3, ""), NETWORK, 3)
                .result());

        assertEquals(List.of(3.0, 2.0), store.all(owner).stream().map(home -> home.location().x()).toList());
        assertEquals(Optional.of(3.0), store.delete(owner, "base", NETWORK).map(home -> home.location().x()));
        assertEquals(List.of("lobby"), store.all(owner).stream().map(home -> home.location().server()).toList());
        assertEquals(Optional.of(2.0), store.find(owner, "base", NETWORK).map(home -> home.location().x()));
    }

    @Test
    void deleteRemovesOnlyTheNamedHome() {
        store.set(owner, home("a", "survival-1", 0, ""), NETWORK, 3);
        store.set(owner, home("b", "survival-1", 0, ""), NETWORK, 3);

        assertEquals(Optional.of("a"), store.delete(owner, "A", NETWORK).map(Home::name));
        assertEquals(Optional.empty(), store.delete(owner, "a", NETWORK));
        assertEquals(Optional.empty(), store.delete(UUID.randomUUID(), "a", NETWORK));
        assertEquals(List.of("b"), store.all(owner).stream().map(Home::name).toList());
    }

    @Test
    void renameRefusesTakenNames() {
        store.set(owner, home("a", "survival-1", 0, "CHEST"), NETWORK, 3);
        store.set(owner, home("b", "survival-1", 0, ""), NETWORK, 3);

        assertEquals(HomeStore.RenameResult.NAME_TAKEN, store.rename(owner, "a", "B", NETWORK).result());
        assertEquals(HomeStore.RenameResult.NOT_FOUND, store.rename(owner, "c", "d", NETWORK).result());
        HomeStore.RenameOutcome renamed = store.rename(owner, "a", "farm", NETWORK);

        assertEquals(HomeStore.RenameResult.RENAMED, renamed.result());
        assertEquals(Optional.of("a"), renamed.before().map(Home::name));
        assertEquals(Optional.of("farm"), renamed.after().map(Home::name));
        assertEquals(Optional.of("CHEST"), store.find(owner, "farm", NETWORK).map(Home::icon));
        assertEquals(HomeStore.RenameResult.RENAMED, store.rename(owner, "farm", "farm", NETWORK).result());
    }

    @Test
    void theIconChangesOnlyAnExistingHome() {
        store.set(owner, home("a", "survival-1", 0, ""), NETWORK, 3);

        assertEquals(Optional.of("TNT"), store.icon(owner, "a", "tnt", NETWORK).map(Home::icon));
        assertEquals(Optional.empty(), store.icon(owner, "b", "TNT", NETWORK));
        assertEquals("TNT", store.find(owner, "a", NETWORK).orElseThrow().icon());
    }

    @Test
    void movingNeverBringsBackADeletedHome() {
        store.set(owner, home("a", "survival-1", 0, ""), NETWORK, 1);
        store.icon(owner, "a", "BEACON", NETWORK);
        NetworkLocation here = new NetworkLocation("survival-1", "world", 40, 70, 8, 90f, 0f);

        assertEquals(HomeStore.MoveResult.MOVED, store.move(owner, "A", here, NETWORK));
        Home moved = store.find(owner, "a", NETWORK).orElseThrow();
        assertEquals(here, moved.location());
        assertEquals("BEACON", moved.icon());

        store.delete(owner, "a", NETWORK);
        assertEquals(HomeStore.MoveResult.NOT_FOUND, store.move(owner, "a", here, NETWORK));
        assertEquals(List.of(), store.all(owner));
    }

    @Test
    void brokenEntriesAreSkipped() {
        String json = "{\"homes\":[{\"name\":\"ok\",\"server\":\"lobby\",\"world\":\"world\",\"x\":1,\"y\":2,"
                + "\"z\":3,\"yaw\":0,\"pitch\":0,\"icon\":\"bad icon\"},{\"name\":\"no.dots\",\"server\":\"lobby\","
                + "\"world\":\"world\",\"x\":1,\"y\":2,\"z\":3},{\"name\":\"nowhere\"},7]}";

        List<Home> homes = HomeStore.decode(json);

        assertEquals(List.of("ok"), homes.stream().map(Home::name).toList());
        assertEquals("", homes.getFirst().icon());
        assertEquals(List.of(), HomeStore.decode("not json"));
        assertEquals(List.of(), HomeStore.decode("[]"));
        assertEquals(homes, HomeStore.decode(HomeStore.encode(homes)));
    }

    @Test
    void insertedHomesJoinTheStoredOnesUnchanged() {
        String stored = "{\"note\":\"kept\",\"homes\":[{\"name\":\"a\",\"server\":\"lobby\",\"world\":\"world\","
                + "\"x\":1,\"y\":2,\"z\":3,\"yaw\":0,\"pitch\":0,\"icon\":\"\",\"later\":true}]}";
        documents.save(HomeStore.COLLECTION, owner.toString(), stored);

        assertTrue(store.insert(owner, existing -> {
            assertEquals(List.of("a"), existing.stream().map(Home::name).toList());
            return List.of(home("b", "survival-1", 5, "BED"));
        }));

        assertEquals(List.of("a", "b"), store.all(owner).stream().map(Home::name).toList());
        String now = documents.find(HomeStore.COLLECTION, owner.toString()).orElseThrow();
        assertTrue(now.contains("\"note\":\"kept\""), now);
        assertTrue(now.contains("\"later\":true"), now);
    }

    @Test
    void homesInAFileAPowerCutEmptiedSurviveTheNextSethome() throws IOException {
        for (String name : List.of("base", "farm", "mine")) {
            store.set(owner, home(name, "survival-1", 1, ""), NETWORK, 10);
        }
        documents.close();
        Path file;
        try (Stream<Path> files = Files.list(directory.resolve("documents").resolve(HomeStore.COLLECTION))) {
            file = files.filter(path -> path.toString().endsWith(".json")).findFirst().orElseThrow();
        }
        for (byte[] damage : List.of(new byte[0], new byte[300])) {
            Files.write(file, damage);

            store.set(owner, home("new", "survival-1", 1, ""), NETWORK, 10);

            assertEquals(List.of("base", "farm", "mine", "new"), store.all(owner).stream().map(Home::name).toList());
            store.delete(owner, "new", NETWORK);
            documents.close();
        }
    }

    @Test
    void insertingNothingOrIntoBrokenHomesWritesNothing() {
        assertTrue(store.insert(owner, existing -> List.of()));
        assertEquals(Optional.empty(), documents.find(HomeStore.COLLECTION, owner.toString()));
        assertEquals(Optional.of(List.of()), store.complete(owner));

        for (String broken : List.of("not json", "[]", "{}", "{\"homes\":[7]}")) {
            documents.save(HomeStore.COLLECTION, owner.toString(), broken);

            assertFalse(store.insert(owner, existing -> List.of(home("b", "survival-1", 5, ""))), broken);
            assertEquals(Optional.empty(), store.complete(owner), broken);
            assertEquals(Optional.of(broken), documents.find(HomeStore.COLLECTION, owner.toString()));
        }
    }

    private static Home home(String name, String server, double x, String icon) {
        return new Home(name, new NetworkLocation(server, "world", x, 64, 0, 0f, 0f), icon);
    }
}

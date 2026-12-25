// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.warp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.api.warp.Warp;
import net.prismarin.api.warp.WarpCost;
import net.prismarin.api.warp.WarpRules;
import net.prismarin.api.warp.WarpSetResult;
import net.prismarin.shared.storage.DocumentStore;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WarpStoreTest {

    private static final NetworkLocation SPAWN = new NetworkLocation("lobby", "world", 0.5, 64, 0.5, 180f, 0f);
    private static final NetworkLocation FARM = new NetworkLocation("survival-1", "world", 100, 70, -20, 0f, 10f);

    @TempDir
    Path directory;

    private WarpStore store;
    private final UUID admin = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        store = new WarpStore(new JsonFileDocumentStore(directory));
    }

    @Test
    void everyPartSurvivesTheStorage() {
        Warp warp = Warp.of("shop", SPAWN, admin)
                .withDisplayName("<gold>Big Shop")
                .withDescription("Buy<newline>and sell")
                .withIcon("EMERALD")
                .withCategory("shops")
                .withPermission("server.vip")
                .withCost(new WarpCost(50, "gems"))
                .withRules(new WarpRules(WarpRules.Mode.WHITELIST, List.of("group:lobby", "*/world")))
                .withUpdatedBy(other);

        assertEquals(WarpSetResult.CREATED, store.set(warp).result());

        assertEquals(Optional.of(warp), new WarpStore(new JsonFileDocumentStore(directory)).find("SHOP"));
        assertEquals(List.of(warp), store.all());
        assertEquals(Optional.empty(), store.find("farm"));
        assertEquals(Optional.empty(), store.find("not a name"));
    }

    @Test
    void aRenamedWarpKeepsEverythingButItsName() {
        Warp shop = Warp.of("shop", SPAWN, admin)
                .withDisplayName("<gold>Big Shop")
                .withCost(new WarpCost(50, "gems"))
                .withRules(new WarpRules(WarpRules.Mode.WHITELIST, List.of("group:lobby")));
        store.set(shop);

        WarpStore.RenameOutcome outcome = store.rename("Shop", "Market", other);

        assertEquals(WarpStore.RenameResult.RENAMED, outcome.result());
        assertEquals(Optional.of(shop), outcome.before());
        Warp market = outcome.after().orElseThrow();
        assertEquals("market", market.name());
        assertEquals("<gold>Big Shop", market.displayName());
        assertEquals(shop.location(), market.location());
        assertEquals(shop.cost(), market.cost());
        assertEquals(shop.rules(), market.rules());
        assertEquals(Optional.of(admin), market.createdBy());
        assertEquals(Optional.of(other), market.updatedBy());
        assertEquals(Optional.of(market), store.find("market"));
        assertEquals(Optional.empty(), store.find("shop"));
        assertEquals(List.of(market), store.all());
    }

    @Test
    void renamingNeedsTheWarpAndAFreeName() {
        Warp shop = Warp.of("shop", SPAWN, admin);
        Warp farm = Warp.of("farm", FARM, admin);
        store.set(shop);
        store.set(farm);

        assertEquals(WarpStore.RenameResult.NAME_TAKEN, store.rename("shop", "farm", other).result());
        assertEquals(WarpStore.RenameResult.NAME_TAKEN, store.rename("shop", "SHOP", other).result());
        assertEquals(WarpStore.RenameResult.NOT_FOUND, store.rename("mine", "cave", other).result());
        assertEquals(WarpStore.RenameResult.NOT_FOUND, store.rename("shop", "not a name", other).result());
        assertEquals(Optional.of(shop), store.find("shop"));
        assertEquals(Optional.of(farm), store.find("farm"));
        assertEquals(farm.location(), WarpStore.renamed(farm, "fields", other).location());
        assertEquals("fields", WarpStore.renamed(farm, "fields", other).name());
    }

    @Test
    void aRenameNeverLosesAnEditMadeMeanwhile() {
        store.set(Warp.of("shop", SPAWN, admin));
        WarpStore.Snapshot seen = store.snapshot("SHOP").orElseThrow();
        store.change("shop", warp -> warp.withIcon("DIAMOND"));

        WarpStore.RenameOutcome outcome = store.rename(seen, "market", other);

        assertEquals(WarpStore.RenameResult.CHANGED, outcome.result());
        assertEquals(Optional.empty(), outcome.after());
        assertEquals("DIAMOND", store.find("shop").orElseThrow().icon());
        assertEquals(Optional.empty(), store.find("market"));
        assertEquals(Optional.empty(), store.snapshot("market"));
    }

    @Test
    void anEditBetweenWritingTheNewNameAndRemovingTheOldOneStopsTheRename() {
        store.set(Warp.of("shop", SPAWN, admin));
        WarpStore racing = new WarpStore(new Racing(new JsonFileDocumentStore(directory),
                () -> store.change("shop", warp -> warp.withCategory("shops"))));

        assertEquals(WarpStore.RenameResult.CHANGED, racing.rename("shop", "market", other).result());

        assertEquals("shops", store.find("shop").orElseThrow().category());
        assertEquals(List.of("shop"), store.all().stream().map(Warp::name).toList());
    }

    @Test
    void aStorageErrorWhileRemovingTheOldNameTakesTheNewOneBack() {
        store.set(Warp.of("shop", SPAWN, admin));
        WarpStore failing = new WarpStore(new Racing(new JsonFileDocumentStore(directory), () -> {
            throw new IllegalStateException("connection lost");
        }));

        assertThrows(IllegalStateException.class, () -> failing.rename("shop", "market", other));

        assertEquals(List.of("shop"), store.all().stream().map(Warp::name).toList());
    }

    @Test
    void ofTwoParallelRenamesOnlyOneWins() {
        store.set(Warp.of("shop", SPAWN, admin));
        WarpStore.RenameOutcome[] first = new WarpStore.RenameOutcome[1];
        WarpStore racing = new WarpStore(new Racing(new JsonFileDocumentStore(directory),
                () -> first[0] = store.rename("shop", "store", admin)));

        WarpStore.RenameOutcome second = racing.rename("shop", "market", other);

        assertEquals(WarpStore.RenameResult.RENAMED, first[0].result());
        assertEquals(WarpStore.RenameResult.CHANGED, second.result());
        assertEquals(List.of("store"), store.all().stream().map(Warp::name).toList());
    }

    @Test
    void aWarpDeletedMeanwhileDoesNotComeBackUnderTheNewName() {
        store.set(Warp.of("shop", SPAWN, admin));
        WarpStore racing = new WarpStore(new Racing(new JsonFileDocumentStore(directory),
                () -> store.delete("shop")));

        assertEquals(WarpStore.RenameResult.CHANGED, racing.rename("shop", "market", other).result());

        assertEquals(List.of(), store.all());
    }

    @Test
    void warpsAreListedByName() {
        store.set(Warp.of("spawn", SPAWN, admin));
        store.set(Warp.of("farm", FARM, admin));
        store.set(Warp.of("arena", SPAWN, admin));

        assertEquals(List.of("arena", "farm", "spawn"), store.all().stream().map(Warp::name).toList());
    }

    @Test
    void replacingAWarpKeepsItsCreator() {
        store.set(Warp.of("shop", SPAWN, admin));

        WarpStore.SetOutcome replaced = store.set(Warp.of("shop", FARM, other));

        assertEquals(WarpSetResult.REPLACED, replaced.result());
        assertEquals(Optional.of(SPAWN), replaced.previous().map(Warp::location));
        Warp now = store.find("shop").orElseThrow();
        assertEquals(FARM, now.location());
        assertEquals(Optional.of(admin), now.createdBy());
        assertEquals(Optional.of(other), now.updatedBy());
    }

    @Test
    void placingCreatesOrMovesAndKeepsTheRest() {
        WarpStore.SetOutcome created = store.place("Shop", SPAWN, admin);
        assertEquals(WarpSetResult.CREATED, created.result());
        assertEquals(Optional.of(Warp.of("shop", SPAWN, admin)), created.stored());
        store.change("shop", warp -> warp.withIcon("EMERALD").withCategory("shops"));

        WarpStore.SetOutcome moved = store.place("shop", FARM, other);

        assertEquals(WarpSetResult.REPLACED, moved.result());
        Warp now = store.find("shop").orElseThrow();
        assertEquals(FARM, now.location());
        assertEquals("EMERALD", now.icon());
        assertEquals("shops", now.category());
        assertEquals(Optional.of(admin), now.createdBy());
        assertEquals(Optional.of(other), now.updatedBy());
        assertEquals(now, WarpStore.placed(Optional.of(now), "shop", FARM, other));
    }

    @Test
    void changesTouchOnlyAnExistingWarp() {
        store.set(Warp.of("shop", SPAWN, admin));

        WarpStore.ChangeOutcome changed = store.change("SHOP", warp -> warp.withPermission("server.vip"));
        WarpStore.ChangeOutcome same = store.change("shop", warp -> warp);
        WarpStore.ChangeOutcome missing = store.change("farm", warp -> warp.withIcon("WHEAT"));

        assertTrue(changed.found());
        assertEquals(Optional.of(""), changed.before().map(Warp::permission));
        assertEquals(Optional.of("server.vip"), changed.after().map(Warp::permission));
        assertTrue(same.found());
        assertEquals(same.before(), same.after());
        assertFalse(missing.found());
        assertEquals("server.vip", store.find("shop").orElseThrow().permission());
        assertFalse(store.change("no name", warp -> warp).found());
    }

    @Test
    void deleteRemovesOnlyTheNamedWarp() {
        store.set(Warp.of("shop", SPAWN, admin));
        store.set(Warp.of("farm", FARM, admin));

        assertEquals(Optional.of("shop"), store.delete("SHOP").map(Warp::name));
        assertEquals(Optional.empty(), store.delete("shop"));
        assertEquals(List.of("farm"), store.all().stream().map(Warp::name).toList());
    }

    @Test
    void brokenEntriesAreSkippedAndBadPartsDropped() {
        String location = "\"location\":{\"server\":\"lobby\",\"world\":\"world\",\"x\":1,\"y\":2,\"z\":3}";
        Optional<Warp> partly = WarpStore.decode("{\"name\":\"Shop\"," + location + ",\"icon\":\"bad icon\","
                + "\"category\":\"my shops\",\"permission\":\"server.vip\",\"cost\":{\"amount\":-5,\"currency\":"
                + "\"coins\"},\"rules\":{\"mode\":\"whitelist\",\"list\":[\"group:lobby\",7,\"two words\"]},"
                + "\"createdBy\":\"nope\"}");

        assertTrue(partly.isPresent());
        Warp warp = partly.get();
        assertEquals("shop", warp.name());
        assertEquals("", warp.icon());
        assertEquals("", warp.category());
        assertEquals("server.vip", warp.permission());
        assertEquals(Optional.empty(), warp.cost());
        assertEquals(Optional.of(new WarpRules(WarpRules.Mode.WHITELIST, List.of("group:lobby"))), warp.rules());
        assertEquals(Optional.empty(), warp.createdBy());
        assertEquals(Optional.empty(), WarpStore.decode("{\"name\":\"no.dots\"," + location + "}"));
        assertEquals(Optional.empty(), WarpStore.decode("{\"name\":\"nowhere\"}"));
        assertEquals(Optional.empty(), WarpStore.decode("not json"));
        assertEquals(Optional.empty(), WarpStore.decode("[]"));
        assertEquals(partly, WarpStore.decode(WarpStore.encode(warp)));
    }

    @Test
    void anInsertNeverReplacesAWarp() {
        JsonFileDocumentStore documents = new JsonFileDocumentStore(directory);
        documents.save(WarpStore.COLLECTION, "broken", "not json");
        Warp shop = Warp.of("shop", SPAWN, admin);

        assertTrue(store.insert(shop));
        assertFalse(store.insert(Warp.of("shop", FARM, other)));
        assertFalse(store.insert(Warp.of("broken", FARM, other)));

        assertEquals(Map.of("shop", Optional.of(shop), "broken", Optional.empty()), store.index());
        assertEquals(Optional.of("not json"), documents.find(WarpStore.COLLECTION, "broken"));
    }

    private static final class Racing implements DocumentStore {

        private final DocumentStore delegate;
        private Runnable otherServer;

        private Racing(DocumentStore delegate, Runnable otherServer) {
            this.delegate = delegate;
            this.otherServer = otherServer;
        }

        @Override
        public boolean deleteIf(String collection, String id, Predicate<String> condition) {
            if (otherServer != null) {
                Runnable race = otherServer;
                otherServer = null;
                race.run();
            }
            return delegate.deleteIf(collection, id, condition);
        }

        @Override
        public void save(String collection, String id, String json) {
            delegate.save(collection, id, json);
        }

        @Override
        public Optional<String> find(String collection, String id) {
            return delegate.find(collection, id);
        }

        @Override
        public List<String> findAll(String collection) {
            return delegate.findAll(collection);
        }

        @Override
        public Map<String, String> entries(String collection) {
            return delegate.entries(collection);
        }

        @Override
        public List<String> findBy(String collection, String field, String value) {
            return delegate.findBy(collection, field, value);
        }

        @Override
        public boolean delete(String collection, String id) {
            return delegate.delete(collection, id);
        }

        @Override
        public Optional<String> update(String collection, String id, UnaryOperator<String> change) {
            return delegate.update(collection, id, change);
        }

        @Override
        public List<String> collections() {
            return delegate.collections();
        }

        @Override
        public void close() {
            delegate.close();
        }
    }
}

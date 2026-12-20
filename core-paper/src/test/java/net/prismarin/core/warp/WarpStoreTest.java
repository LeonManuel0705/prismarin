package net.prismarin.core.warp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.api.warp.Warp;
import net.prismarin.api.warp.WarpCost;
import net.prismarin.api.warp.WarpRules;
import net.prismarin.api.warp.WarpSetResult;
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
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.importer;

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

class ImportLedgerTest {

    private static final ImportLedger.Entry SHOP = new ImportLedger.Entry("shop",
            new NetworkLocation("survival-1", "world", 1, 64, 1, 0f, 0f));
    private static final ImportLedger.Entry ARENA = new ImportLedger.Entry("pvp_arena",
            new NetworkLocation("survival-1", "world_nether", -5.5, 70, 8, 90f, -10f));

    @TempDir
    Path directory;

    private JsonFileDocumentStore documents;
    private ImportLedger ledger;

    @BeforeEach
    void setUp() {
        documents = new JsonFileDocumentStore(directory);
        ledger = new ImportLedger(documents);
    }

    @Test
    void namesAddUpPerServerAndSubject() {
        ledger.add("Survival-1", "warps", Map.of("shop", SHOP));
        ledger.add("survival-1", "warps", Map.of("PvP Arena", ARENA));

        assertEquals(Optional.of(Map.of("shop", SHOP, "PvP Arena", ARENA)), ledger.read("SURVIVAL-1", "warps"));
        assertEquals(Optional.of(Map.of()), ledger.read("survival-2", "warps"));
        assertEquals(Optional.of(Map.of()), ledger.read("survival-1", "spawn"));
    }

    @Test
    void nothingToAddWritesNothing() {
        ledger.add("survival-1", "warps", Map.of());

        assertEquals(List.of(), documents.collections());
    }

    @Test
    void anUnreadableLedgerIsNoEmptyLedger() {
        for (String broken : List.of("not json", "[]", "{}", "{\"entries\":[]}", "{\"entries\":{\"home\":{}}}",
                "{\"entries\":{\"home\":{\"name\":\"home\",\"place\":{\"world\":\"world\"}}}}")) {
            documents.save(ImportLedger.COLLECTION, "survival-1/warps", broken);

            assertTrue(ledger.read("survival-1", "warps").isEmpty(), broken);
        }

        ledger.add("survival-1", "warps", Map.of("shop", SHOP));

        assertEquals(Optional.of(Map.of("shop", SHOP)), ledger.read("survival-1", "warps"));
    }

    @Test
    void onlyAnotherPlaceCountsAsMoved() {
        assertFalse(SHOP.moved(Optional.empty()));
        assertFalse(SHOP.moved(at(new NetworkLocation("Survival-1", "world", 1, 64, 1, 180f, 45f))));
        assertTrue(SHOP.moved(at(new NetworkLocation("survival-1", "world", 2, 64, 1, 0f, 0f))));
        assertTrue(SHOP.moved(at(new NetworkLocation("survival-1", "farm", 1, 64, 1, 0f, 0f))));
    }

    private static Optional<ImportWorlds.Resolved> at(NetworkLocation place) {
        return Optional.of(new ImportWorlds.Resolved(place, true));
    }
}

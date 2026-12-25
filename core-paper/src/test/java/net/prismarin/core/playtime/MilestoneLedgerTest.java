// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.playtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MilestoneLedgerTest {

    @TempDir
    Path directory;

    private final UUID leon = UUID.randomUUID();
    private final TestClock clock = new TestClock(1_700_000_000_000L);
    private JsonFileDocumentStore documents;
    private MilestoneLedger ledger;

    @BeforeEach
    void setUp() {
        documents = new JsonFileDocumentStore(directory);
        ledger = new MilestoneLedger(documents, clock);
    }

    @Test
    void everyMilestoneIsClaimedOnce() {
        assertEquals(List.of(1L, 10L), ledger.claim(leon, "Leon", List.of(10L, 1L)));
        assertEquals(List.of(50L), ledger.claim(leon, "Leon", List.of(1L, 10L, 50L)));
        assertEquals(List.of(), ledger.claim(leon, "Leon", List.of(50L)));

        assertEquals(Set.of(1L, 10L, 50L), ledger.reached(leon));
    }

    @Test
    void aSecondServerOnTheSameStorageLosesTheClaim() {
        MilestoneLedger other = new MilestoneLedger(new JsonFileDocumentStore(directory), clock);

        assertEquals(List.of(10L), ledger.claim(leon, "Leon", List.of(10L)));
        assertEquals(List.of(), other.claim(leon, "Leon", List.of(10L)));
        assertEquals(Set.of(10L), other.reached(leon));
    }

    @Test
    void theDocumentKeepsTheNameAndWhenEachMilestoneWasReached() {
        ledger.claim(leon, "Leon", List.of(1L));

        JsonObject stored = JsonParser.parseString(documents.find(MilestoneLedger.COLLECTION, leon.toString())
                .orElseThrow()).getAsJsonObject();

        assertEquals(leon.toString(), stored.get("player").getAsString());
        assertEquals("Leon", stored.get("name").getAsString());
        assertEquals(clock.millis(), stored.getAsJsonObject("reached").get("1").getAsLong());
    }

    @Test
    void unknownPlayersAndEmptyClaimsReachNothing() {
        assertTrue(ledger.reached(leon).isEmpty());
        assertEquals(List.of(), ledger.claim(leon, "Leon", List.of()));
        assertEquals(List.of(), ledger.claim(leon, "Leon", List.of(0L, -4L)));
        assertTrue(documents.find(MilestoneLedger.COLLECTION, leon.toString()).isEmpty());
    }

    @Test
    void aBrokenDocumentStartsOverInsteadOfFailing() {
        documents.save(MilestoneLedger.COLLECTION, leon.toString(), "{ not json");

        assertTrue(ledger.reached(leon).isEmpty());
        assertEquals(List.of(5L), ledger.claim(leon, "Leon", List.of(5L)));
        assertEquals(Set.of(5L), ledger.reached(leon));
    }

    @Test
    void keysThatAreNoHoursAreIgnored() {
        documents.save(MilestoneLedger.COLLECTION, leon.toString(),
                "{\"reached\":{\"1\":5,\"soon\":6,\"-2\":7}}");

        assertEquals(Set.of(1L), ledger.reached(leon));
    }
}

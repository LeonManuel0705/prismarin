// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import net.prismarin.velocity.discord.DiscordTargets.Place;
import org.junit.jupiter.api.Test;

class DiscordTargetsTest {

    private static final Place BEDWARS = Place.server("BW-1", "bedwars");
    private static final Place GROUP = Place.group("Bedwars");

    private static DiscordTargets targets(boolean whitelist, String... entries) {
        List<String> problems = new ArrayList<>();
        DiscordTargets targets = DiscordTargets.of(whitelist, List.of(entries), "targets.list", problems);
        assertEquals(List.of(), problems);
        return targets;
    }

    @Test
    void aBlacklistSendsForEverythingElse() {
        assertTrue(targets(false).allows(BEDWARS));
        assertTrue(targets(false).allows(Place.WHOLE_NETWORK));
        DiscordTargets targets = targets(false, "bw-1", "network");
        assertFalse(targets.allows(BEDWARS));
        assertFalse(targets.allows(Place.WHOLE_NETWORK));
        assertTrue(targets.allows(GROUP));
        assertTrue(targets.allows(Place.server("lobby-1", null)));
    }

    @Test
    void aWhitelistSendsOnlyForItsEntries() {
        assertFalse(targets(true).allows(BEDWARS));
        DiscordTargets targets = targets(true, "group:Bedwars");
        assertTrue(targets.allows(BEDWARS));
        assertTrue(targets.allows(GROUP));
        assertFalse(targets.allows(Place.WHOLE_NETWORK));
        assertFalse(targets.allows(Place.server("offline", null)));
        assertTrue(targets(true, "*").allows(Place.WHOLE_NETWORK));
    }

    @Test
    void entriesThatNameNoPlaceAreReported() {
        List<String> problems = new ArrayList<>();
        DiscordTargets targets = DiscordTargets.of(true, List.of("bw-1/world", "group:", "a b", "bw-1"), "x.list",
                problems);

        assertEquals(List.of("bw-1"), targets.entries());
        assertEquals(3, problems.size());
        assertTrue(problems.getFirst().startsWith("x.list entry 'bw-1/world' is no server name"), problems.getFirst());
    }
}

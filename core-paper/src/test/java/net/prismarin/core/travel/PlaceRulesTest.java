// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.travel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class PlaceRulesTest {

    @Test
    void everyEntryFormIsParsed() {
        assertEquals(new PlaceRules.Entry(PlaceRules.Target.SERVER, "lobby-1", Optional.empty()), valid("lobby-1"));
        assertEquals(new PlaceRules.Entry(PlaceRules.Target.GROUP, "survival", Optional.empty()),
                valid("group:survival"));
        assertEquals(new PlaceRules.Entry(PlaceRules.Target.SERVER, "survival-1", Optional.of("world_nether")),
                valid("survival-1/world_nether"));
        assertEquals(new PlaceRules.Entry(PlaceRules.Target.ANY_SERVER, "", Optional.of("world_nether")),
                valid("*/world_nether"));
        assertEquals(new PlaceRules.Entry(PlaceRules.Target.GROUP, "survival", Optional.of("world")),
                valid(" Group:Survival/World "));
        assertEquals(new PlaceRules.Entry(PlaceRules.Target.ANY_SERVER, "", Optional.empty()), valid("*"));
        assertEquals(new PlaceRules.Entry(PlaceRules.Target.SERVER, "lobby", Optional.empty()), valid("lobby/*"));
    }

    @Test
    void badEntriesAreRefusedWithAReason() {
        for (String line : List.of("", "  ", "group:", "/world", "lobby/", "a/b/c", "my server", "group:*",
                "lobby/my world")) {
            assertInstanceOf(PlaceRules.Invalid.class, PlaceRules.parse(line), "'" + line + "'");
        }
        assertInstanceOf(PlaceRules.Invalid.class, PlaceRules.parse(null));
    }

    @Test
    void badEntriesAreLeftOutAndReported() {
        List<String> problems = new ArrayList<>();
        PlaceRules rules = PlaceRules.of(PlaceRules.Mode.BLACKLIST, List.of("lobby", "a/b/c", "group:"),
                "rules.use.list", problems);

        assertEquals(1, rules.entries().size());
        assertEquals(2, problems.size());
        assertTrue(problems.getFirst().startsWith("rules.use.list entry 'a/b/c' has more than one /"),
                problems.getFirst());
        assertTrue(problems.get(1).endsWith("it is left out"), problems.get(1));
    }

    @Test
    void entriesMatchServerGroupAndWorldWithoutCase() {
        PlaceRules.Entry server = valid("Survival-1");
        assertTrue(server.matches("survival-1", "survival", "world"));
        assertFalse(server.matches("survival-2", "survival", "world"));
        PlaceRules.Entry group = valid("group:survival");
        assertTrue(group.matches("survival-2", "Survival", "anything"));
        assertFalse(group.matches("lobby", "lobby", "world"));
        PlaceRules.Entry world = valid("*/World_Nether");
        assertTrue(world.matches("lobby", "lobby", "world_nether"));
        assertFalse(world.matches("lobby", "lobby", "world"));
        PlaceRules.Entry both = valid("survival-1/world_nether");
        assertTrue(both.matches("survival-1", "survival", "world_nether"));
        assertFalse(both.matches("survival-2", "survival", "world_nether"));
        assertFalse(both.matches("survival-1", "survival", "world"));
    }

    @Test
    void blacklistAllowsEverythingButTheListedPlaces() {
        PlaceRules rules = rules(PlaceRules.Mode.BLACKLIST, "lobby", "*/world_the_end");

        assertFalse(rules.allows("lobby", "lobby", "world"));
        assertFalse(rules.allows("survival-1", "survival", "world_the_end"));
        assertTrue(rules.allows("survival-1", "survival", "world"));
        assertTrue(PlaceRules.EVERYWHERE.allows("lobby", "lobby", "world"));
        assertTrue(rules(PlaceRules.Mode.BLACKLIST).allows("any", "group", "world"));
    }

    @Test
    void whitelistAllowsOnlyTheListedPlaces() {
        PlaceRules rules = rules(PlaceRules.Mode.WHITELIST, "group:survival", "creative/plots");

        assertTrue(rules.allows("survival-1", "survival", "world_nether"));
        assertTrue(rules.allows("creative", "build", "plots"));
        assertFalse(rules.allows("creative", "build", "world"));
        assertFalse(rules.allows("lobby", "lobby", "world"));
        assertFalse(rules(PlaceRules.Mode.WHITELIST).allows("lobby", "lobby", "world"));
    }

    @Test
    void modesAreReadWithoutCase() {
        assertEquals(Optional.of(PlaceRules.Mode.WHITELIST), PlaceRules.Mode.byId(" WhiteList "));
        assertEquals(Optional.of(PlaceRules.Mode.BLACKLIST), PlaceRules.Mode.byId("blacklist"));
        assertEquals(Optional.empty(), PlaceRules.Mode.byId("greylist"));
        assertEquals(Optional.empty(), PlaceRules.Mode.byId(null));
    }

    private static PlaceRules rules(PlaceRules.Mode mode, String... lines) {
        List<String> problems = new ArrayList<>();
        PlaceRules rules = PlaceRules.of(mode, List.of(lines), "list", problems);
        assertTrue(problems.isEmpty(), problems.toString());
        return rules;
    }

    private static PlaceRules.Entry valid(String line) {
        return assertInstanceOf(PlaceRules.Valid.class, PlaceRules.parse(line), line).entry();
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.spawn;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import net.prismarin.core.spawn.SpawnArguments.Action;
import org.junit.jupiter.api.Test;

class SpawnArgumentsTest {

    @Test
    void spawnTakesNothingButTheHiddenUnsafeFlag() {
        assertEquals(Action.TELEPORT, SpawnArguments.spawn(new String[0]));
        assertEquals(Action.TELEPORT_UNSAFE, SpawnArguments.spawn(new String[] {"--unsafe"}));
        assertEquals(Action.TELEPORT_UNSAFE, SpawnArguments.spawn(new String[] {"--UNSAFE"}));
        assertEquals(Action.USAGE, SpawnArguments.spawn(new String[] {"world"}));
        assertEquals(Action.USAGE, SpawnArguments.spawn(new String[] {"--unsafe", "x"}));
    }

    @Test
    void setspawnSetsOrClears() {
        assertEquals(Action.SET, SpawnArguments.setspawn(new String[0]));
        assertEquals(Action.CLEAR, SpawnArguments.setspawn(new String[] {"clear"}));
        assertEquals(Action.CLEAR, SpawnArguments.setspawn(new String[] {"Remove"}));
        assertEquals(Action.USAGE, SpawnArguments.setspawn(new String[] {"here"}));
        assertEquals(Action.USAGE, SpawnArguments.setspawn(new String[] {"clear", "world"}));
    }

    @Test
    void onlyClearIsSuggested() {
        assertEquals(List.of("clear"), SpawnArguments.setspawnSuggestions(new String[] {""}));
        assertEquals(List.of("clear"), SpawnArguments.setspawnSuggestions(new String[] {"CL"}));
        assertEquals(List.of(), SpawnArguments.setspawnSuggestions(new String[] {"re"}));
        assertEquals(List.of(), SpawnArguments.setspawnSuggestions(new String[] {"clear", ""}));
        assertEquals(List.of(), SpawnArguments.setspawnSuggestions(new String[0]));
    }

    @Test
    void coordinatesShowOneDecimal() {
        assertEquals("12.5", SpawnArguments.coordinate(12.5));
        assertEquals("-3.3", SpawnArguments.coordinate(-3.26));
        assertEquals("64.0", SpawnArguments.coordinate(64));
    }
}

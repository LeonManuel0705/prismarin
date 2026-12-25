// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class SettingValuesTest {

    private static final List<String> ON_OFF = List.of("on", "off");
    private static final List<String> KICK = List.of("off", "30", "60", "120");

    @Test
    void clickingCyclesForwardAndWrapsAround() {
        assertEquals("off", SettingValues.next(ON_OFF, "on"));
        assertEquals("on", SettingValues.next(ON_OFF, "off"));
        assertEquals("30", SettingValues.next(KICK, "off"));
        assertEquals("120", SettingValues.next(KICK, "60"));
        assertEquals("off", SettingValues.next(KICK, "120"));
    }

    @Test
    void rightClickingCyclesBackward() {
        assertEquals("120", SettingValues.previous(KICK, "off"));
        assertEquals("off", SettingValues.previous(KICK, "30"));
        assertEquals("on", SettingValues.previous(ON_OFF, "off"));
    }

    @Test
    void anOptionThatIsGoneStartsAgainAtTheFirstOne() {
        assertEquals("off", SettingValues.next(KICK, "45"));
        assertEquals("off", SettingValues.previous(KICK, "45"));
        assertEquals("on", SettingValues.next(List.of("on"), "on"));
        assertThrows(IllegalArgumentException.class, () -> SettingValues.next(List.of(), "on"));
    }

    @Test
    void theStoredValueCountsWhileItIsStillAnOption() {
        assertEquals("60", SettingValues.resolve(KICK, "60", "off"));
        assertEquals("off", SettingValues.resolve(KICK, "45", "off"));
        assertEquals("off", SettingValues.resolve(KICK, null, "off"));
        assertEquals("on", SettingValues.resolve(ON_OFF, null, "maybe"));
        assertEquals("on", SettingValues.resolve(ON_OFF, null, null));
        assertEquals("off", SettingValues.fallback(ON_OFF, "off"));
    }

    @Test
    void dynamicOptionListsAreCleanedBeforeUse() {
        assertEquals(List.of("off", "30", "60"), SettingValues.clean(Arrays.asList("off", "30", null, "30", "6 0",
                "", "60", "OFF")));
        assertEquals(List.of(), SettingValues.clean(null));
        assertTrue(SettingValues.validOption("120"));
        assertTrue(SettingValues.validOption("friends-of-friends"));
        assertFalse(SettingValues.validOption("-off"));
        assertFalse(SettingValues.validOption("x".repeat(33)));
    }
}

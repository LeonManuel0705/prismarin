// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;

class SettingRulesTest {

    private static final Predicate<String> NO_PERMISSIONS = permission -> false;
    private static final Predicate<String> ALL_MODULES = module -> true;

    @Test
    void aSettingWithoutRulesIsVisible() {
        assertTrue(SettingRules.visible("playtime-breaks", "", "", Set.of(), NO_PERMISSIONS, ALL_MODULES));
    }

    @Test
    void thePermissionIsChecked() {
        assertFalse(SettingRules.visible("mentions", "prismarin.command.mentions", "", Set.of(), NO_PERMISSIONS,
                ALL_MODULES));
        assertTrue(SettingRules.visible("mentions", "prismarin.command.mentions", "", Set.of(),
                Set.of("prismarin.command.mentions")::contains, ALL_MODULES));
    }

    @Test
    void theModuleMustBeOn() {
        assertFalse(SettingRules.visible("playtime-kick", "", "playtime", Set.of(), NO_PERMISSIONS,
                module -> !module.equals("playtime")));
        assertTrue(SettingRules.visible("playtime-kick", "", "playtime", Set.of(), NO_PERMISSIONS, ALL_MODULES));
    }

    @Test
    void operatorsHideSettingsByKey() {
        assertFalse(SettingRules.visible("announcements", "", "", Set.of("announcements"), NO_PERMISSIONS,
                ALL_MODULES));
        assertFalse(SettingRules.socialVisible("jump", Set.of("social.jump")));
        assertTrue(SettingRules.socialVisible("jump", Set.of("jump")));
        assertTrue(SettingRules.visible("jump", "", "", Set.of("social.jump"), NO_PERMISSIONS, ALL_MODULES));
    }

    @Test
    void configuredGroupsComeFirstAndUnknownOnesAreIgnored() {
        List<String> registered = List.of("social", "chat", "game", "bedwars");

        assertEquals(List.of("game", "social", "chat", "bedwars"),
                SettingRules.groupOrder(registered, List.of("game", "lobby", "social")));
        assertEquals(registered, SettingRules.groupOrder(registered, List.of()));
    }

    @Test
    void settingsOfAnUnknownGroupFallBack() {
        List<String> registered = List.of("social", "chat", "game");

        assertEquals("chat", SettingRules.group("chat", registered, "game"));
        assertEquals("game", SettingRules.group("bedwars", registered, "game"));
    }
}

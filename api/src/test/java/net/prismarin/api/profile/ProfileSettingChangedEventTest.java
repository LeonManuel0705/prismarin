// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.profile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ProfileSettingChangedEventTest {

    private final UUID player = UUID.randomUUID();

    @Test
    void aValueSetsTheSettingAndAnEmptyValueRemovesIt() {
        Map<String, String> settings = new HashMap<>(Map.of("vanished", "true"));

        new ProfileSettingChangedEvent(player, "announcements.hidden", "true").applyTo(settings);
        assertEquals(Map.of("vanished", "true", "announcements.hidden", "true"), settings);

        ProfileSettingChangedEvent removal = new ProfileSettingChangedEvent(player, "announcements.hidden", null);
        assertTrue(removal.removed());
        assertEquals("", removal.value());
        removal.applyTo(settings);
        assertEquals(Map.of("vanished", "true"), settings);
        assertFalse(new ProfileSettingChangedEvent(player, "nick.auto", "true").removed());
    }

    @Test
    void keysFollowTheNamesOfProfileSettings() {
        assertThrows(IllegalArgumentException.class, () -> new ProfileSettingChangedEvent(player, "Bad Key", "x"));
        assertThrows(IllegalArgumentException.class, () -> new ProfileSettingChangedEvent(player, "", "x"));
        assertThrows(IllegalArgumentException.class, () -> new ProfileSettingChangedEvent(player, null, "x"));
        assertThrows(NullPointerException.class, () -> new ProfileSettingChangedEvent(null, "staff-mode", "x"));
        assertEquals("locale-override", new ProfileSettingChangedEvent(player, "locale-override", "true").key());
    }
}

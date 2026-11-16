package net.prismarin.core.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ProfileSettingMappingTest {

    private final Map<String, String> settings = new HashMap<>();

    @Test
    void nothingStoredMeansTheDefault() {
        assertEquals(Optional.empty(), ProfileSettingMapping.read(settings, "playtime-kick"));
        settings.put("playtime-kick", "  ");
        assertEquals(Optional.empty(), ProfileSettingMapping.read(settings, "playtime-kick"));
    }

    @Test
    void aChosenOptionIsStoredUnderTheProfileKey() {
        assertTrue(ProfileSettingMapping.write(settings, "playtime-kick", "60", "off"));

        assertEquals(Map.of("playtime-kick", "60"), settings);
        assertEquals(Optional.of("60"), ProfileSettingMapping.read(settings, "playtime-kick"));
        assertFalse(ProfileSettingMapping.write(settings, "playtime-kick", "60", "off"));
    }

    @Test
    void choosingTheDefaultRemovesTheKey() {
        settings.put("playtime-breaks", "off");
        settings.put("locale", "de");

        assertTrue(ProfileSettingMapping.write(settings, "playtime-breaks", "on", "on"));
        assertEquals(Map.of("locale", "de"), settings);
        assertFalse(ProfileSettingMapping.write(settings, "playtime-breaks", "on", "on"));
    }
}

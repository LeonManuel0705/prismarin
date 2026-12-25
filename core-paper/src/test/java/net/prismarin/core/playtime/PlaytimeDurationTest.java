// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.playtime;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.Locale;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.prismarin.shared.locale.YamlLocaleService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PlaytimeDurationTest {

    @TempDir
    Path directory;

    @Test
    void secondsSplitIntoHoursMinutesAndSeconds() {
        assertEquals(new PlaytimeDuration.Parts(1L, 2L, 3L), PlaytimeDuration.of(3_723L));
        assertEquals(new PlaytimeDuration.Parts(250L, 0L, 0L), PlaytimeDuration.of(900_000L));
        assertEquals(new PlaytimeDuration.Parts(0L, 0L, 0L), PlaytimeDuration.of(-5L));
    }

    @Test
    void theLargestUnitPicksTheText() {
        assertEquals(PlaytimeDuration.HOURS, PlaytimeDuration.of(3_600L).key());
        assertEquals(PlaytimeDuration.MINUTES, PlaytimeDuration.of(125L).key());
        assertEquals(PlaytimeDuration.SECONDS, PlaytimeDuration.of(59L).key());
        assertEquals(PlaytimeDuration.SECONDS, PlaytimeDuration.of(0L).key());
    }

    @Test
    void durationsReadInThePlayersLanguage() {
        YamlLocaleService locale = new YamlLocaleService(directory, "de");

        assertEquals("1 Std. 2 Min.", plain(locale, 3_723L, Locale.GERMAN));
        assertEquals("1h 2m", plain(locale, 3_723L, Locale.ENGLISH));
        assertEquals("5 Min.", plain(locale, 330L, Locale.GERMAN));
        assertEquals("42s", plain(locale, 42L, Locale.ENGLISH));
        assertEquals("1.250 Std. 30 Min.", plain(locale, 1_250L * 3_600L + 1_800L, Locale.GERMAN));
        assertEquals("1,250h 30m", plain(locale, 1_250L * 3_600L + 1_800L, Locale.ENGLISH));
        assertEquals("0 Sek.", plain(locale, 0L, Locale.forLanguageTag("fr")));
    }

    private static String plain(YamlLocaleService locale, long seconds, Locale language) {
        return PlainTextComponentSerializer.plainText().serialize(PlaytimeDuration.render(locale, seconds, language));
    }
}

package net.prismarin.core.playtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class PlaytimePlaceholdersTest {

    private final UUID leon = UUID.randomUUID();
    private final UUID tim = UUID.randomUUID();
    private final FakePlaytime playtime = new FakePlaytime().total(leon, 4_500L).session(leon, 1_200L, true);
    private final PlaytimePlaceholders placeholders = new PlaytimePlaceholders(playtime,
            (player, seconds) -> seconds + " seconds");

    @Test
    void theTotalComesReadableAndAsPlainSeconds() {
        assertEquals("4500 seconds", placeholders.resolve(leon, "playtime"));
        assertEquals("4500", placeholders.resolve(leon, "playtime_seconds"));
    }

    @Test
    void theSessionAndTheAfkStateOfThisServer() {
        assertEquals("1200 seconds", placeholders.resolve(leon, "playtime_session"));
        assertEquals("true", placeholders.resolve(leon, "afk"));
    }

    @Test
    void playersWithoutDataShowZero() {
        assertEquals("0 seconds", placeholders.resolve(tim, "playtime"));
        assertEquals("0", placeholders.resolve(tim, "playtime_seconds"));
        assertEquals("0 seconds", placeholders.resolve(tim, "playtime_session"));
        assertEquals("false", placeholders.resolve(tim, "afk"));
        assertEquals("0", placeholders.resolve(null, "playtime_seconds"));
        assertEquals("false", placeholders.resolve(null, "afk"));
    }

    @Test
    void onlyTheOwnKeysAreClaimed() {
        assertTrue(PlaytimePlaceholders.candidate("playtime"));
        assertTrue(PlaytimePlaceholders.candidate("afk"));
        assertFalse(PlaytimePlaceholders.candidate("playtime_hours"));
        assertFalse(PlaytimePlaceholders.candidate("stat_playtime.total"));
        assertNull(placeholders.resolve(leon, "playtime_hours"));
    }
}

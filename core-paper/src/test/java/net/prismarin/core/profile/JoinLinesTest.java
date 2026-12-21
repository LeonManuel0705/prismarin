package net.prismarin.core.profile;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class JoinLinesTest {

    @Test
    void visiblePlayersGetALine() {
        assertTrue(JoinLines.announce(false, false));
    }

    @Test
    void hiddenPlayersGetNoLine() {
        assertFalse(JoinLines.announce(true, false));
    }

    @Test
    void noLineWhenAnotherPluginAlreadyRemovedTheMessage() {
        assertFalse(JoinLines.announce(false, true));
        assertFalse(JoinLines.announce(true, true));
    }
}

package net.prismarin.core.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ChatPromptTest {

    @Test
    void theWordOfTheLanguageAndCancelStopThePrompt() {
        assertTrue(ChatPrompt.cancels(" Abbrechen ", "abbrechen"));
        assertTrue(ChatPrompt.cancels("CANCEL", "abbrechen"));
        assertFalse(ChatPrompt.cancels("base", "abbrechen"));
        assertFalse(ChatPrompt.cancels("", ""));
        assertFalse(ChatPrompt.cancels(null, "abbrechen"));
    }

    @Test
    void aMissingWordFallsBackToCancel() {
        assertEquals("abbrechen", ChatPrompt.cancelWord(" Abbrechen "));
        assertEquals("cancel", ChatPrompt.cancelWord(""));
        assertEquals("cancel", ChatPrompt.cancelWord((String) null));
        assertEquals("cancel", ChatPrompt.cancelWord("menu.prompt.cancel-word"));
    }
}

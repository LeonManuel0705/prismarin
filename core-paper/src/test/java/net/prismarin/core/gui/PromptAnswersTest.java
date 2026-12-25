// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PromptAnswersTest {

    private static final long NOW = 1_000_000L;

    private final PromptAnswers<String> answers = new PromptAnswers<>();
    private final UUID player = UUID.randomUUID();

    @Test
    void theLegacyEventTakesTheAnswerAndTheModernOneOnlyHidesIt() {
        answers.ask(player, "rename");

        assertEquals(Optional.of("rename"), answers.claim(player, PromptAnswers.Source.LEGACY, NOW));
        assertEquals(Optional.empty(), answers.claim(player, PromptAnswers.Source.MODERN, NOW));
        assertTrue(answers.echo(player, PromptAnswers.Source.MODERN, NOW + 5L));
        assertFalse(answers.echo(player, PromptAnswers.Source.MODERN, NOW + 5L));
        assertFalse(answers.waiting(player));
    }

    @Test
    void withoutLegacyListenersTheModernEventTakesItAlone() {
        answers.ask(player, "rename");

        assertEquals(Optional.of("rename"), answers.claim(player, PromptAnswers.Source.MODERN, NOW));
        assertFalse(answers.echo(player, PromptAnswers.Source.MODERN, NOW + 5L));
        assertEquals(Optional.empty(), answers.claim(player, PromptAnswers.Source.LEGACY, NOW + 5L));
    }

    @Test
    void theNextMessageIsNormalChatAgain() {
        answers.ask(player, "rename");
        answers.claim(player, PromptAnswers.Source.LEGACY, NOW);

        assertFalse(answers.echo(player, PromptAnswers.Source.LEGACY, NOW + 10L));
        assertTrue(answers.echo(player, PromptAnswers.Source.MODERN, NOW + 10L));
        assertFalse(answers.echo(player, PromptAnswers.Source.LEGACY, NOW + 20L));
        assertFalse(answers.echo(player, PromptAnswers.Source.MODERN, NOW + 20L));
    }

    @Test
    void anOldAnswerIsNoEchoAnyMore() {
        answers.ask(player, "rename");
        answers.claim(player, PromptAnswers.Source.LEGACY, NOW);

        assertFalse(answers.echo(player, PromptAnswers.Source.MODERN, NOW + PromptAnswers.ECHO_MILLIS + 1L));
        assertFalse(answers.echo(player, PromptAnswers.Source.MODERN, NOW + 1L));
    }

    @Test
    void aNewQuestionReplacesTheOldOneAndForgetsTheLastAnswer() {
        answers.ask(player, "rename");
        answers.claim(player, PromptAnswers.Source.LEGACY, NOW);

        assertEquals(Optional.empty(), answers.ask(player, "cost"));
        assertFalse(answers.echo(player, PromptAnswers.Source.MODERN, NOW + 1L));
        assertEquals(Optional.of("cost"), answers.ask(player, "rules"));
        assertEquals(Set.of(player), answers.players());
        assertFalse(answers.expire(player, "cost"));
        assertTrue(answers.expire(player, "rules"));
        assertFalse(answers.waiting(player));
    }

    @Test
    void droppingThePlayerClearsEverything() {
        answers.ask(player, "rename");

        assertEquals(Optional.of("rename"), answers.drop(player));
        assertEquals(Optional.empty(), answers.drop(player));
        assertEquals(Set.of(), answers.players());
    }
}

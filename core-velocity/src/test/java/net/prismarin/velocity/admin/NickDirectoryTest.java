// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executor;
import net.prismarin.shared.storage.DocumentStore;
import org.junit.jupiter.api.Test;

class NickDirectoryTest {

    private static final UUID NICKED = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID PLAIN = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final Duration LIMIT = Duration.ofMillis(50);
    private static final Executor HANGING = task -> {
    };

    private final DocumentStore documents = mock(DocumentStore.class);
    private final NickDirectory nicks = new NickDirectory(documents);

    private void stored() {
        when(documents.findAll("nick-claims")).thenReturn(List.of("{\"uuid\":\"" + NICKED + "\",\"name\":\"Fox\"}"));
    }

    @Test
    void onlyAnAnswerOfTheStorageProvesThatSomebodyHasNoNick() {
        stored();

        assertFalse(nicks.surelyWithoutNick(PLAIN, LIMIT, HANGING));
        assertTrue(nicks.surelyWithoutNick(PLAIN, LIMIT, Runnable::run));
        assertFalse(nicks.surelyWithoutNick(NICKED, LIMIT, Runnable::run));
        assertTrue(nicks.surelyWithoutNick(PLAIN, LIMIT, HANGING));
        assertEquals(Optional.of("Fox"), nicks.shownNick(NICKED));
    }

    @Test
    void aStorageThatFailsProvesNothing() {
        when(documents.findAll("nick-claims")).thenThrow(new IllegalStateException("down"));

        assertFalse(nicks.surelyWithoutNick(PLAIN, LIMIT, Runnable::run));
        assertEquals(Optional.empty(), nicks.shownNick(PLAIN));
        assertFalse(nicks.surelyWithoutNick(PLAIN, LIMIT, Runnable::run));
    }

    @Test
    void withoutASharedStorageOnlyTheServerOfThePlayerProvesThatThereIsNoNick() {
        ReportedNicks reported = new ReportedNicks();
        NickDirectory local = new NickDirectory(documents, reported, false);
        when(documents.findAll("nick-claims")).thenReturn(List.of());

        assertFalse(local.surelyWithoutNick(PLAIN, LIMIT, Runnable::run));
        reported.report(PLAIN, null);
        reported.report(NICKED, "Fox");

        assertTrue(local.surelyWithoutNick(PLAIN, LIMIT, Runnable::run));
        assertFalse(local.surelyWithoutNick(NICKED, LIMIT, Runnable::run));
        assertEquals(Optional.of("Fox"), local.shownNick(NICKED));
        assertEquals(Optional.of(NICKED), local.ownerOf("fox"));
        assertEquals(Optional.empty(), local.ownerOf(""));

        reported.forget(NICKED);
        assertEquals(Optional.empty(), local.shownNick(NICKED));
        assertEquals(Optional.empty(), local.ownerOf("fox"));
    }
}

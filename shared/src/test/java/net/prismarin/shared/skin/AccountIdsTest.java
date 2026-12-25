// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.skin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

class AccountIdsTest {

    private final List<URI> asked = new ArrayList<>();

    @Test
    void readsTheIdOfAnAccount() {
        assertEquals(Optional.of(UUID.fromString("f69a79f4-44e9-4726-a5be-fca90e38aaf5")),
                answering("{\n  \"id\" : \"f69a79f444e94726a5befca90e38aaf5\",\n  \"name\" : \"Notch\"\n}")
                        .find("Notch").join());
        assertEquals(List.of(URI.create(AccountIds.LOOKUP + "Notch")), asked);
    }

    @Test
    void anUnknownNameOrABrokenAnswerFindsNothing() {
        assertTrue(answering("").find("Nobody").join().isEmpty());
        assertTrue(answering("{\"id\":\"f69a\"}").find("Notch").join().isEmpty());
        assertTrue(new AccountIds(uri -> CompletableFuture.failedFuture(new IllegalStateException("offline")))
                .find("Notch").join().isEmpty());
    }

    @Test
    void aNameNoAccountCanHaveIsNeverAsked() {
        AccountIds ids = answering("{\"id\":\"f69a79f444e94726a5befca90e38aaf5\"}");
        for (String name : List.of("", "two words", "../profile", "seventeen_letters", "Jürgen")) {
            assertTrue(ids.find(name).join().isEmpty(), name);
        }
        assertTrue(ids.find(null).join().isEmpty());
        assertTrue(asked.isEmpty());
    }

    private AccountIds answering(String body) {
        return new AccountIds(uri -> {
            asked.add(uri);
            return CompletableFuture.completedFuture(body);
        });
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.social;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.UUID;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SocialStoreTest {

    @TempDir
    Path folder;

    private final UUID player = UUID.randomUUID();
    private final UUID first = UUID.randomUUID();
    private final UUID second = UUID.randomUUID();

    @Test
    void friendsAddedOnTwoProxiesAreBothKept() {
        JsonFileDocumentStore documents = new JsonFileDocumentStore(folder);
        SocialStore here = new SocialStore(documents);
        SocialStore there = new SocialStore(documents);
        here.load(player);
        there.load(player);

        there.change(player, profile -> profile.withFriend(first, 1L));
        SocialProfile changed = here.change(player, profile -> profile.withFriend(second, 2L));

        assertTrue(changed.friendsWith(first));
        assertTrue(changed.friendsWith(second));
        assertEquals(changed.toJson(), new SocialStore(documents).load(player).toJson());
        assertEquals(changed.toJson(), here.load(player).toJson());
    }
}

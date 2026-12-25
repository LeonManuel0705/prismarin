// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.profile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.destroystokyo.paper.profile.PlayerProfile;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.prismarin.shared.skin.AccountIds;
import org.bukkit.Server;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AccountProfilesTest {

    private static final UUID ACCOUNT = UUID.randomUUID();

    private final Server server = mock(Server.class);
    private final AccountIds ids = mock(AccountIds.class);
    private final PlayerProfile byName = mock(PlayerProfile.class);
    private final PlayerProfile byId = mock(PlayerProfile.class);
    private final AccountProfiles profiles = new AccountProfiles(server, ids);

    @BeforeEach
    void setUp() {
        when(server.createProfile("Notch")).thenReturn(byName);
        when(server.createProfile(ACCOUNT, "Notch")).thenReturn(byId);
        when(ids.find("Notch")).thenReturn(CompletableFuture.completedFuture(Optional.of(ACCOUNT)));
    }

    @Test
    void takesWhatPaperFindsWithoutAskingAgain() {
        when(byName.complete(true)).thenReturn(true);
        when(byName.hasTextures()).thenReturn(true);
        assertEquals(Optional.of(byName), profiles.withSkin("Notch"));
        verify(ids, never()).find(any());
    }

    @Test
    void asksForTheRealIdWhenPaperCallsAProfileWithoutASkinComplete() {
        when(byName.complete(true)).thenReturn(true);
        when(byId.complete(true, true)).thenReturn(true);
        when(byId.hasTextures()).thenReturn(true);
        assertEquals(Optional.of(byId), profiles.withSkin("Notch"));
    }

    @Test
    void anUnknownAccountOrOneWithoutASkinStaysEmpty() {
        when(byId.complete(true, true)).thenReturn(true);
        assertTrue(profiles.withSkin("Notch").isEmpty());
        when(ids.find("Notch")).thenReturn(CompletableFuture.completedFuture(Optional.empty()));
        assertTrue(profiles.withSkin("Notch").isEmpty());
    }
}

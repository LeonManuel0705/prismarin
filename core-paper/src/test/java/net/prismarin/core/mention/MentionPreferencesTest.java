// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.mention;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.prismarin.api.profile.PlayerProfile;
import net.prismarin.api.profile.ProfileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MentionPreferencesTest {

    private final UUID uuid = UUID.randomUUID();
    private final PlayerProfile profile = PlayerProfile.create(uuid, "Leon", "de");
    private final ProfileService profiles = mock(ProfileService.class);
    private final MentionPreferences preferences = new MentionPreferences(profiles);

    @BeforeEach
    void setUp() {
        when(profiles.getCached(uuid)).thenReturn(Optional.of(profile));
        when(profiles.modify(eq(uuid), any())).thenAnswer(invocation -> {
            Consumer<PlayerProfile> action = invocation.getArgument(1);
            action.accept(profile);
            return CompletableFuture.completedFuture(profile);
        });
    }

    @Test
    void mentionsAreOnUntilThePlayerTurnsThemOff() {
        assertTrue(preferences.enabled(uuid));

        profile.getSettings().put(MentionPreferences.SETTING, "FALSE");
        assertFalse(preferences.enabled(uuid));

        profile.getSettings().put(MentionPreferences.SETTING, "true");
        assertTrue(preferences.enabled(uuid));
    }

    @Test
    void playersWithoutALoadedProfileCountAsOn() {
        UUID stranger = UUID.randomUUID();
        when(profiles.getCached(stranger)).thenReturn(Optional.empty());

        assertTrue(preferences.enabled(stranger));
    }

    @Test
    void theSwitchIsSavedInTheProfileSettings() {
        preferences.setEnabled(uuid, false).join();
        assertEquals("false", profile.getSettings().get(MentionPreferences.SETTING));
        assertFalse(preferences.enabled(uuid));

        preferences.setEnabled(uuid, true).join();
        assertNull(profile.getSettings().get(MentionPreferences.SETTING));
        verify(profiles, times(2)).modify(eq(uuid), any());
    }

    @Test
    void toggleAnswersWithTheNewState() {
        assertFalse(preferences.toggle(uuid).join());
        assertFalse(preferences.enabled(uuid));
        assertTrue(preferences.toggle(uuid).join());
        assertTrue(preferences.enabled(uuid));
    }

    @Test
    void aFailedSaveReachesTheCaller() {
        UUID stranger = UUID.randomUUID();
        when(profiles.modify(eq(stranger), any()))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("no profile stored")));

        assertTrue(preferences.setEnabled(stranger, false).isCompletedExceptionally());
        assertThrows(NullPointerException.class, () -> preferences.enabled(null));
    }
}

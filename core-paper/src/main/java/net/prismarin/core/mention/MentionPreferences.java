// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.mention;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.prismarin.api.mention.MentionService;
import net.prismarin.api.profile.ProfileService;

@Singleton
public final class MentionPreferences implements MentionService {

    public static final String SETTING = "mentions";

    private static final String OFF = "false";

    private final ProfileService profiles;

    @Inject
    public MentionPreferences(ProfileService profiles) {
        this.profiles = profiles;
    }

    @Override
    public boolean enabled(UUID player) {
        Objects.requireNonNull(player, "player");
        return profiles.getCached(player)
                .map(profile -> !OFF.equalsIgnoreCase(profile.getSettings().get(SETTING)))
                .orElse(true);
    }

    @Override
    public CompletableFuture<Void> setEnabled(UUID player, boolean enabled) {
        Objects.requireNonNull(player, "player");
        return profiles.modify(player, profile -> {
            if (enabled) {
                profile.getSettings().remove(SETTING);
            } else {
                profile.getSettings().put(SETTING, OFF);
            }
        }).thenApply(profile -> null);
    }
}

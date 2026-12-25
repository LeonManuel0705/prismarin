// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.profile;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.UUID;
import net.prismarin.api.event.EventBus;
import net.prismarin.api.profile.PlayerProfile;
import net.prismarin.api.profile.ProfileLoadedEvent;
import net.prismarin.api.profile.ProfileService;

@Singleton
public final class FirstJoins {

    static final String SETTING = "first-join";

    private static final String PENDING = "pending";

    private final ProfileService profiles;

    @Inject
    public FirstJoins(ProfileService profiles, EventBus events) {
        this.profiles = profiles;
        events.subscribe(ProfileLoadedEvent.class, event -> {
            if (event.created()) {
                event.profile().getSettings().put(SETTING, PENDING);
                profiles.save(event.profile());
            }
        });
    }

    public boolean consume(UUID player, boolean playedBefore) {
        PlayerProfile profile = profiles.getCached(player).orElse(null);
        if (profile == null || profile.getSettings().remove(SETTING) == null) {
            return false;
        }
        profiles.save(profile);
        return !playedBefore;
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.player;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import net.prismarin.api.profile.ProfileService;
import org.bukkit.OfflinePlayer;

public final class PlayerNames {

    private PlayerNames() {
        throw new AssertionError();
    }

    public static CompletableFuture<Optional<UUID>> find(ProfileService profiles, String name,
                                                         Supplier<OfflinePlayer> userCache) {
        return profiles.lookup(name).thenCompose(known -> known.isPresent() ? CompletableFuture.completedFuture(known)
                : cached(profiles, name, userCache.get()));
    }

    // A login with a nick writes the nick into the user cache of the server, so a hit there may be somebody else.
    private static CompletableFuture<Optional<UUID>> cached(ProfileService profiles, String name, OfflinePlayer hit) {
        if (hit == null) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        UUID player = hit.getUniqueId();
        return profiles.find(player).thenApply(profile -> profile
                .filter(value -> !value.getName().equalsIgnoreCase(name)).isPresent()
                ? Optional.empty() : Optional.of(player));
    }
}

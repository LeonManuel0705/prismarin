// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.profile;

import com.destroystokyo.paper.profile.PlayerProfile;
import java.util.Optional;
import java.util.UUID;
import net.prismarin.shared.skin.AccountIds;
import org.bukkit.Server;

public final class AccountProfiles {

    private final Server server;
    private final AccountIds ids;

    public AccountProfiles(Server server) {
        this(server, AccountIds.mojang());
    }

    AccountProfiles(Server server, AccountIds ids) {
        this.server = server;
        this.ids = ids;
    }

    // With online mode off Paper makes up an id for every name and calls a profile without a skin complete.
    public Optional<PlayerProfile> withSkin(String name) {
        PlayerProfile profile = server.createProfile(name);
        if (profile.complete(true) && profile.hasTextures()) {
            return Optional.of(profile);
        }
        Optional<UUID> account = ids.find(name).join();
        if (account.isEmpty()) {
            return Optional.empty();
        }
        PlayerProfile known = server.createProfile(account.get(), name);
        return known.complete(true, true) && known.hasTextures() ? Optional.of(known) : Optional.empty();
    }
}

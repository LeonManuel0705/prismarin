// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.npc;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import net.prismarin.core.profile.AccountProfiles;
import net.prismarin.lobby.LobbyPlugin;
import net.prismarin.lobby.api.LobbyNpc;
import net.prismarin.shared.skin.SkinTextures;
import org.bukkit.entity.Player;

@Singleton
public final class NpcSkins {

    static final String TEXTURES = "textures";

    private final LobbyPlugin plugin;
    private final ExecutorService executor;
    private final AccountProfiles profiles;

    @Inject
    public NpcSkins(LobbyPlugin plugin, ExecutorService executor) {
        this.plugin = plugin;
        this.executor = executor;
        this.profiles = new AccountProfiles(plugin.getServer());
    }

    public Optional<LobbyNpc.Skin> of(Player player) {
        return textures(player.getPlayerProfile(), player.getName());
    }

    public CompletableFuture<Optional<LobbyNpc.Skin>> fetch(String name) {
        if (name == null || !NpcArguments.PLAYER_NAME.matcher(name).matches()) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        if (plugin.getServer().isPrimaryThread()) {
            Player online = plugin.getServer().getPlayerExact(name);
            Optional<LobbyNpc.Skin> current = online == null ? Optional.empty() : of(online);
            if (current.isPresent()) {
                return CompletableFuture.completedFuture(current);
            }
        }
        return CompletableFuture.supplyAsync(() -> lookup(name), executor);
    }

    Optional<LobbyNpc.Skin> lookup(String name) {
        try {
            return profiles.withSkin(name).flatMap(profile -> textures(profile, name));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private static Optional<LobbyNpc.Skin> textures(PlayerProfile profile, String fallbackName) {
        String name = profile.getName() == null ? fallbackName : profile.getName();
        for (ProfileProperty property : profile.getProperties()) {
            if (TEXTURES.equals(property.getName()) && SkinTextures.parse(property.getValue()).isPresent()) {
                return Optional.of(new LobbyNpc.Skin(name, property.getValue(),
                        property.getSignature() == null ? "" : property.getSignature()));
            }
        }
        return Optional.empty();
    }
}

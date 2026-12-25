// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.npc;

import com.destroystokyo.paper.SkinParts;
import com.destroystokyo.paper.profile.ProfileProperty;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.prismarin.lobby.api.LobbyNpc;
import net.prismarin.shared.skin.SkinTextures;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Pose;

final class MannequinLook {

    private MannequinLook() {
        throw new AssertionError();
    }

    static void apply(Entity entity, LobbyNpc npc, BiConsumer<String, String> warn) {
        if (!(entity instanceof Mannequin mannequin)) {
            return;
        }
        mannequin.setImmovable(true);
        mannequin.setDescription(null);
        mannequin.setSkinParts(SkinParts.allParts());
        profile(npc.skin()).ifPresent(mannequin::setProfile);
        Optional<String> pose = NpcBodyType.pose(npc.pose());
        if (pose.isEmpty()) {
            warn.accept(npc.id() + ".pose", "npcs." + npc.id() + ".pose: a mannequin cannot " + npc.pose()
                    + ", it stands");
        } else if (!pose.get().equals(Pose.STANDING.name())) {
            mannequin.setPose(Pose.valueOf(pose.get()), true);
        }
    }

    private static Optional<ResolvableProfile> profile(LobbyNpc.Skin skin) {
        Optional<SkinTextures.Skin> texture = SkinTextures.parse(skin.value());
        if (texture.isEmpty()) {
            return Optional.empty();
        }
        ResolvableProfile.Builder builder = ResolvableProfile.resolvableProfile()
                .uuid(UUID.nameUUIDFromBytes(texture.get().hash().getBytes(StandardCharsets.UTF_8)))
                .addProperty(new ProfileProperty(NpcSkins.TEXTURES, skin.value(),
                        skin.signature().isEmpty() ? null : skin.signature()));
        if (NpcArguments.PLAYER_NAME.matcher(skin.player()).matches()) {
            builder.name(skin.player());
        }
        return Optional.of(builder.build());
    }
}

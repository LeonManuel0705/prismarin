// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.npc;

import java.util.List;
import java.util.Map;
import net.prismarin.lobby.action.ItemAction;
import net.prismarin.lobby.api.LobbyNpc;
import net.prismarin.lobby.api.LobbyNpcClick;
import net.prismarin.shared.skin.SkinTextures;

public final class NpcChecks {

    private NpcChecks() {
        throw new AssertionError();
    }

    public static void require(LobbyNpc npc) {
        for (Map.Entry<LobbyNpcClick, List<String>> entry : npc.actions().entrySet()) {
            for (String raw : entry.getValue()) {
                try {
                    ItemAction.parse(raw);
                } catch (IllegalArgumentException e) {
                    throw new IllegalArgumentException("NPC " + npc.id() + ", " + entry.getKey().id() + ": "
                            + e.getMessage(), e);
                }
            }
        }
        for (String slot : npc.equipment().keySet()) {
            if (NpcBodyType.slot(slot).isEmpty()) {
                throw new IllegalArgumentException("NPC " + npc.id() + ": unknown equipment slot '" + slot
                        + "', use head, chest, legs, feet, hand or off-hand");
            }
        }
        if (NpcBodyType.pose(npc.pose()).isEmpty()) {
            throw new IllegalArgumentException("NPC " + npc.id() + ": unknown pose '" + npc.pose()
                    + "', use standing, crouching, swimming, fall_flying or sleeping");
        }
        if (!NpcBodyType.wellFormed(npc.entity())) {
            throw new IllegalArgumentException("NPC " + npc.id() + ": '" + npc.entity() + "' is no entity type");
        }
        if (npc.skin().present() && SkinTextures.parse(npc.skin().value()).isEmpty()) {
            throw new IllegalArgumentException("NPC " + npc.id() + ": the skin value is no skin texture of Mojang");
        }
    }
}

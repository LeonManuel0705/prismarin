// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.social;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.prismarin.api.social.Clan;
import net.prismarin.api.social.ClanAccess;
import net.prismarin.api.social.ClanMember;
import net.prismarin.api.social.ClanRole;
import org.junit.jupiter.api.Test;

class ClanMergeTest {

    private final UUID id = UUID.randomUUID();
    private final UUID leader = UUID.randomUUID();
    private final UUID alex = UUID.randomUUID();
    private final UUID steve = UUID.randomUUID();
    private final Clan before = clan("gold", leader, Map.of("wars:points", "7"), member(leader, ClanRole.LEADER),
            member(alex, ClanRole.MEMBER), member(steve, ClanRole.MODERATOR));

    private Clan clan(String color, UUID leader, Map<String, String> data, ClanMember... members) {
        return new Clan(id, "Nightowls", "OWL", color, ClanAccess.OPEN, leader, List.of(members), Set.of(), data, 1L);
    }

    private static ClanMember member(UUID uuid, ClanRole role) {
        return new ClanMember(uuid, "name", role, 1L);
    }

    @Test
    void onlyTheOwnStepGoesOnTopOfTheStoredClan() {
        Clan stored = clan("gold", leader, Map.of("wars:points", "9", "wars:wins", "1"),
                member(leader, ClanRole.LEADER), member(steve, ClanRole.MODERATOR));
        Clan after = clan("aqua", leader, Map.of("level", "2"), member(leader, ClanRole.LEADER),
                member(alex, ClanRole.MEMBER), member(steve, ClanRole.CO_LEADER));

        Clan merged = ClanMerge.onto(stored, before, after);

        assertEquals("aqua", merged.color());
        assertFalse(merged.contains(alex));
        assertEquals(Optional.of(ClanRole.CO_LEADER), merged.role(steve));
        assertEquals(Map.of("wars:wins", "1", "level", "2"), merged.data());
    }

    @Test
    void joinsAndLeavesOfTwoProxiesAddUp() {
        UUID eve = UUID.randomUUID();
        Clan stored = clan("gold", leader, before.data(), member(leader, ClanRole.LEADER),
                member(alex, ClanRole.MEMBER), member(steve, ClanRole.MODERATOR), member(eve, ClanRole.MEMBER));
        Clan after = clan("gold", leader, before.data(), member(leader, ClanRole.LEADER),
                member(steve, ClanRole.MODERATOR));

        assertEquals(List.of(leader, steve, eve), ClanMerge.onto(stored, before, after).memberIds());
    }

    @Test
    void aClanAlwaysKeepsExactlyOneLeaderWhoIsAMember() {
        Clan toAlex = clan("gold", alex, before.data(), member(leader, ClanRole.CO_LEADER),
                member(alex, ClanRole.LEADER), member(steve, ClanRole.MODERATOR));
        Clan withoutAlex = clan("gold", leader, before.data(), member(leader, ClanRole.LEADER),
                member(steve, ClanRole.MODERATOR));
        Clan ledBySteve = clan("gold", steve, before.data(), member(leader, ClanRole.CO_LEADER),
                member(alex, ClanRole.MEMBER), member(steve, ClanRole.LEADER));

        assertTrue(ClanMerge.same(withoutAlex, ClanMerge.onto(withoutAlex, before, toAlex)));
        Clan both = ClanMerge.onto(ledBySteve, before, toAlex);
        assertEquals(alex, both.leader());
        assertEquals(List.of(alex), both.withRole(ClanRole.LEADER).stream().map(ClanMember::uuid).toList());
        Clan withoutSteve = clan("gold", leader, before.data(), member(leader, ClanRole.LEADER),
                member(alex, ClanRole.MEMBER));
        assertTrue(ClanMerge.onto(ledBySteve, before, withoutSteve).isLeader(steve));
        assertTrue(ClanMerge.onto(ledBySteve, before, withoutSteve).contains(steve));
    }

    @Test
    void invitesDoNotCountAsAStoredDifference() {
        Clan invited = new Clan(id, before.name(), before.tag(), before.color(), before.access(), leader,
                before.members(), Set.of(UUID.randomUUID()), before.data(), 1L);
        assertTrue(ClanMerge.same(before, invited));
        assertTrue(ClanMerge.same(null, null));
        assertFalse(ClanMerge.same(before, null));
    }
}

// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.social;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import net.prismarin.api.social.Clan;
import net.prismarin.api.social.ClanMember;
import net.prismarin.api.social.ClanRole;

final class ClanMerge {

    private ClanMerge() {
        throw new AssertionError();
    }

    // Another proxy may have changed the stored clan in the meantime, so only the step from before to after goes on
    // top of it.
    static Clan onto(Clan stored, Clan before, Clan after) {
        Map<UUID, ClanMember> members = new LinkedHashMap<>();
        stored.members().forEach(member -> members.put(member.uuid(), member));
        for (ClanMember member : before.members()) {
            if (!after.contains(member.uuid()) && !stored.isLeader(member.uuid())) {
                members.remove(member.uuid());
            }
        }
        for (ClanMember next : after.members()) {
            ClanMember last = before.member(next.uuid()).orElse(null);
            if (last == null) {
                members.putIfAbsent(next.uuid(), next);
            } else {
                members.computeIfPresent(next.uuid(), (uuid, member) -> new ClanMember(uuid,
                        step(last.name(), next.name(), member.name()), step(last.role(), next.role(), member.role()),
                        step(last.joined(), next.joined(), member.joined())));
            }
        }
        UUID wanted = step(before.leader(), after.leader(), stored.leader());
        UUID leader = members.containsKey(wanted) ? wanted : stored.leader();
        members.replaceAll((uuid, member) -> new ClanMember(uuid, member.name(), uuid.equals(leader) ? ClanRole.LEADER
                : member.role() == ClanRole.LEADER ? ClanRole.CO_LEADER : member.role(), member.joined()));
        Map<String, String> data = new LinkedHashMap<>(stored.data());
        before.data().keySet().stream().filter(key -> !after.data().containsKey(key)).forEach(data::remove);
        after.data().forEach((key, value) -> {
            if (!value.equals(before.data().get(key))) {
                data.put(key, value);
            }
        });
        return new Clan(stored.id(), step(before.name(), after.name(), stored.name()),
                step(before.tag(), after.tag(), stored.tag()), step(before.color(), after.color(), stored.color()),
                step(before.access(), after.access(), stored.access()), leader, List.copyOf(members.values()),
                stored.invited(), data, stored.created());
    }

    static boolean same(Clan first, Clan second) {
        return first == null || second == null ? first == second : saved(first).equals(saved(second));
    }

    private static Clan saved(Clan clan) {
        return new Clan(clan.id(), clan.name(), clan.tag(), clan.color(), clan.access(), clan.leader(),
                clan.members(), Set.of(), clan.data(), clan.created());
    }

    private static <T> T step(T before, T after, T stored) {
        return Objects.equals(before, after) ? stored : after;
    }
}

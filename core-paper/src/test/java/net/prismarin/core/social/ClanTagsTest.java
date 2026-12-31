// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.social;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.prismarin.api.nick.NickApi;
import net.prismarin.api.nick.NickService;
import net.prismarin.api.social.Clan;
import net.prismarin.api.social.ClanAccess;
import net.prismarin.api.social.ClanMember;
import net.prismarin.api.social.ClanRole;
import net.prismarin.core.api.TablistContributor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

class ClanTagsTest {

    private final UUID leader = UUID.randomUUID();
    private final UUID member = UUID.randomUUID();
    private final Clan clan = new Clan(UUID.randomUUID(), "Nightowls", "OWL", "gold", ClanAccess.OPEN, leader,
            List.of(new ClanMember(leader, "Leon", ClanRole.LEADER, 1L),
                    new ClanMember(member, "Alex", ClanRole.MEMBER, 2L)), Set.of(), Map.of(), 1L);
    private final BackendClanService clans = mock(BackendClanService.class);
    private final NickService nicks = mock(NickService.class);
    private final MockedStatic<Bukkit> server = mockStatic(Bukkit.class);
    private TablistContributor tablist;

    @BeforeEach
    void setUp() {
        ClanMirror mirror = new ClanMirror();
        mirror.apply(clan.id(), clan, Set.of(), false, uuid -> true);
        when(clans.formatTag(any(Clan.class))).thenReturn(Component.text("[OWL]"));
        NickApi.register(nicks);
        tablist = new ClanTags(mirror, clans).tablist();
    }

    @AfterEach
    void tearDown() {
        NickApi.unregister();
        server.close();
    }

    private static Player player(UUID uuid) {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(uuid);
        return player;
    }

    @Test
    void aTagIsRenderedOncePerTickForAllViewersAndMembers() {
        for (int viewer = 0; viewer < 5; viewer++) {
            Player watching = player(UUID.randomUUID());
            assertEquals(Component.text("[OWL]"), tablist.suffix(watching, player(leader)));
            assertEquals(Component.text("[OWL]"), tablist.suffix(watching, player(member)));
            assertEquals(Component.empty(), tablist.prefix(watching, player(leader)));
        }
        verify(clans, times(1)).formatTag(clan);

        server.when(Bukkit::getCurrentTick).thenReturn(1);
        tablist.suffix(player(member), player(leader));

        verify(clans, times(2)).formatTag(clan);
    }

    @Test
    void aNewNickHidesTheTagInTheSameTick() {
        assertEquals(Component.text("[OWL]"), tablist.suffix(player(member), player(leader)));

        when(nicks.isNicked(leader)).thenReturn(true);

        assertEquals(Component.empty(), tablist.suffix(player(member), player(leader)));
    }
}

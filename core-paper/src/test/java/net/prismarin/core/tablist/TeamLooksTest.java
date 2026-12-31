// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.tablist;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.prismarin.core.api.TablistContributor;
import net.prismarin.core.display.PriorityRegistry;
import net.prismarin.core.rank.RankFormatProvider;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TeamLooksTest {

    private final RankFormatProvider ranks = mock(RankFormatProvider.class);
    private final PriorityRegistry<TablistContributor> contributors = new PriorityRegistry<>("contributor");
    private final TeamLooks looks = new TeamLooks(ranks, contributors);
    private final Player alex = player("Alex");
    private final Player sam = player("Sam");
    private final Player mia = player("Mia");

    private static Player player(String name) {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.nameUUIDFromBytes(name.getBytes()));
        when(player.getName()).thenReturn(name);
        return player;
    }

    @BeforeEach
    void setUp() {
        when(ranks.prefix(any())).thenReturn(Component.text("Admin"));
        when(ranks.suffix(any())).thenReturn(Component.empty());
        when(ranks.weight(any())).thenReturn(100);
    }

    @Test
    void theRankOfAPlayerIsReadOnceForAllViewers() {
        TeamLook first = looks.of(alex, mia);
        TeamLook second = looks.of(sam, mia);

        assertSame(first, second);
        assertEquals("psm0900Mia", first.key());
        verify(ranks, times(1)).prefix(mia);
        verify(ranks, times(1)).weight(mia);
        verify(ranks, times(1)).nameColor(mia);
    }

    @Test
    void everyViewerGetsHisOwnDecorations() {
        contributors.register(new TablistContributor() {
            @Override
            public Component suffix(Player viewer, Player target) {
                return viewer == sam ? Component.text("friend") : Component.empty();
            }
        }, 0);

        assertEquals(List.of("Admin |", "Admin | friend", "Admin |"),
                List.of(text(looks.of(alex, mia)), text(looks.of(sam, mia)), text(looks.of(mia, mia))));
    }

    private static String text(TeamLook look) {
        PlainTextComponentSerializer plain = PlainTextComponentSerializer.plainText();
        return plain.serialize(look.prefix()) + "|" + plain.serialize(look.suffix());
    }
}

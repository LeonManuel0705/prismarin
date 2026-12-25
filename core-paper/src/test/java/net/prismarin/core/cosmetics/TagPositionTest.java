// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.cosmetics;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

class TagPositionTest {

    private final Component rank = Component.text("Admin");
    private final Component suffix = Component.text("AFK");
    private final Component tag = Component.text("[Pro]");

    @Test
    void positionsAreReadFromTheirIds() {
        assertEquals(Optional.of(TagPosition.BEFORE_RANK), TagPosition.byId(" Before_Rank "));
        assertEquals(Optional.of(TagPosition.AFTER_RANK), TagPosition.byId("after-rank"));
        assertEquals(Optional.of(TagPosition.AFTER_NAME), TagPosition.byId("AFTER-NAME"));
        assertEquals(Optional.empty(), TagPosition.byId("behind"));
        assertEquals(Optional.empty(), TagPosition.byId(null));
        assertEquals(TagPosition.AFTER_NAME, TagPosition.DEFAULT);
        assertEquals("before-rank, after-rank, after-name", TagPosition.ids());
    }

    @Test
    void theTagSitsNextToTheRankOrBehindTheName() {
        assertEquals("[Pro] Admin ", plain(TagPosition.BEFORE_RANK.prefix(rank, tag)));
        assertEquals(" AFK", plain(TagPosition.BEFORE_RANK.suffix(suffix, tag)));
        assertEquals("Admin [Pro] ", plain(TagPosition.AFTER_RANK.prefix(rank, tag)));
        assertEquals(" AFK", plain(TagPosition.AFTER_RANK.suffix(suffix, tag)));
        assertEquals("Admin ", plain(TagPosition.AFTER_NAME.prefix(rank, tag)));
        assertEquals(" AFK [Pro]", plain(TagPosition.AFTER_NAME.suffix(suffix, tag)));
    }

    @Test
    void playersWithoutRankOrTagGetNoStraySpaces() {
        assertEquals("[Pro] ", plain(TagPosition.AFTER_RANK.prefix(Component.empty(), tag)));
        assertEquals(" [Pro]", plain(TagPosition.AFTER_NAME.suffix(Component.empty(), tag)));
        assertEquals("Admin ", plain(TagPosition.BEFORE_RANK.prefix(rank, Component.empty())));
        assertEquals(Component.empty(), TagPosition.AFTER_NAME.suffix(Component.empty(), Component.empty()));
        assertEquals(Component.empty(), TagPosition.BEFORE_RANK.prefix(Component.empty(), Component.empty()));
    }

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }
}

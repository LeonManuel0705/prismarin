// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.npc;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class NpcArgumentsTest {

    private static final NpcArguments.Invalid USAGE = new NpcArguments.Invalid("lobby.npc.usage", "");

    private static NpcArguments.Result parse(String... args) {
        return NpcArguments.parse(args);
    }

    @Test
    void everyActionIsUnderstood() {
        assertEquals(new NpcArguments.Create("bedwars", ""), parse("create", "BedWars"));
        assertEquals(new NpcArguments.Create("bw", "bedwars"), parse("CREATE", "bw", "BedWars"));
        assertEquals(new NpcArguments.Remove("bw"), parse("remove", "BW"));
        assertEquals(new NpcArguments.Move("bw"), parse("move", "bw"));
        assertEquals(new NpcArguments.Skin("bw", "Notch_2"), parse("skin", "bw", "Notch_2"));
        assertEquals(new NpcArguments.Name("bw", "&#EF4444Bed Wars"), parse("name", "bw", "&#EF4444Bed", "Wars"));
        assertEquals(new NpcArguments.Name("bw", ""), parse("name", "bw"));
        assertEquals(new NpcArguments.Listing(), parse("list"));
        assertEquals(new NpcArguments.Reload(), parse("reload"));
    }

    @Test
    void wrongArgumentCountsShowTheUsage() {
        assertEquals(USAGE, parse());
        assertEquals(USAGE, parse("spawn"));
        assertEquals(USAGE, parse("create"));
        assertEquals(USAGE, parse("create", "a", "bedwars", "extra"));
        assertEquals(USAGE, parse("remove"));
        assertEquals(USAGE, parse("move", "a", "b"));
        assertEquals(USAGE, parse("skin", "a"));
        assertEquals(USAGE, parse("skin", "a", "Notch", "extra"));
        assertEquals(USAGE, parse("name"));
    }

    @Test
    void badNamesNameTheirMessage() {
        assertEquals(new NpcArguments.Invalid("lobby.npc.invalid-id", "-x"), parse("create", "-x"));
        assertEquals(new NpcArguments.Invalid("lobby.npc.invalid-id", "bed_wars"), parse("remove", "bed_wars"));
        assertEquals(new NpcArguments.Invalid("lobby.npc.invalid-id", "a".repeat(33)), parse("move", "a".repeat(33)));
        assertEquals(new NpcArguments.Invalid("lobby.npc.invalid-id", "x!"), parse("name", "x!", "Hi"));
        assertEquals(new NpcArguments.Invalid("lobby.npc.invalid-player", "Not-A-Name"),
                parse("skin", "bw", "Not-A-Name"));
        assertEquals(new NpcArguments.Invalid("lobby.npc.invalid-player", "SeventeenLetters1"),
                parse("skin", "bw", "SeventeenLetters1"));
    }
}

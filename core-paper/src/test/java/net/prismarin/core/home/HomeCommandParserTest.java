// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.home;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class HomeCommandParserTest {

    @Test
    void homeWithoutANameLeavesTheChoiceOpen() {
        assertEquals(new HomeCommandParser.Self(Optional.empty(), false), HomeCommandParser.home(args()));
    }

    @Test
    void homeWithANameIsCaseInsensitive() {
        assertEquals(new HomeCommandParser.Self(Optional.of("base"), false), HomeCommandParser.home(args("Base")));
    }

    @Test
    void staffNameAnotherPlayersHome() {
        assertEquals(new HomeCommandParser.Other("Leon", Optional.of("farm"), false),
                HomeCommandParser.home(args("Leon:Farm")));
        assertEquals(new HomeCommandParser.Other(".Bedrock_1", Optional.of("base"), false),
                HomeCommandParser.home(args(".Bedrock_1:base")));
    }

    @Test
    void theHiddenUnsafeFlagOnlyCountsAtTheEnd() {
        assertEquals(new HomeCommandParser.Self(Optional.of("base"), true),
                HomeCommandParser.home(args("base", "--unsafe")));
        assertEquals(new HomeCommandParser.Other("Leon", Optional.of("base"), true),
                HomeCommandParser.home(args("Leon:base", "--UNSAFE")));
        assertEquals(new HomeCommandParser.Self(Optional.empty(), true), HomeCommandParser.home(args("--unsafe")));
        assertInstanceOf(HomeCommandParser.Usage.class, HomeCommandParser.home(args("--unsafe", "base")));
        assertInstanceOf(HomeCommandParser.Usage.class, HomeCommandParser.home(args("a", "b")));
    }

    @Test
    void badNamesAndPlayersAreRefused() {
        assertEquals(new HomeCommandParser.BadName("a.b"), HomeCommandParser.home(args("a.b")));
        assertEquals(new HomeCommandParser.BadName(""), HomeCommandParser.home(args("Leon:")));
        assertEquals(new HomeCommandParser.BadName("x".repeat(25)), HomeCommandParser.home(args("x".repeat(25))));
        assertEquals(new HomeCommandParser.BadPlayer(""), HomeCommandParser.home(args(":base")));
        assertEquals(new HomeCommandParser.BadName("b:c"), HomeCommandParser.home(args("a:b:c")));
        assertEquals(new HomeCommandParser.BadName("_base"), HomeCommandParser.home(args("_base")));
        assertEquals(new HomeCommandParser.BadName("-farm"), HomeCommandParser.home(args("Leon:-farm")));
    }

    @Test
    void sethomeWithoutANameUsesHome() {
        assertEquals(new HomeCommandParser.Self(Optional.of("home"), false), HomeCommandParser.sethome(args()));
        assertEquals(new HomeCommandParser.Self(Optional.of("farm"), false), HomeCommandParser.sethome(args("FARM")));
        assertEquals(new HomeCommandParser.BadName("Leon:farm"), HomeCommandParser.sethome(args("Leon:farm")));
        assertEquals(new HomeCommandParser.BadName("--unsafe"), HomeCommandParser.sethome(args("--unsafe")));
        assertInstanceOf(HomeCommandParser.Usage.class, HomeCommandParser.sethome(args("a", "b")));
    }

    @Test
    void delhomeNeedsExactlyOneTarget() {
        assertInstanceOf(HomeCommandParser.Usage.class, HomeCommandParser.delhome(args()));
        assertEquals(new HomeCommandParser.Self(Optional.of("base"), false), HomeCommandParser.delhome(args("base")));
        assertEquals(new HomeCommandParser.Other("Tim", Optional.of("base"), false),
                HomeCommandParser.delhome(args("Tim:base")));
        assertEquals(new HomeCommandParser.BadName("a.b"), HomeCommandParser.delhome(args("a.b")));
        assertEquals(new HomeCommandParser.BadName("--unsafe"), HomeCommandParser.delhome(args("--unsafe")));
        assertInstanceOf(HomeCommandParser.Usage.class, HomeCommandParser.delhome(args("a", "b")));
    }

    @Test
    void homesOptionallyNamesAPlayer() {
        assertEquals(new HomeCommandParser.Self(Optional.empty(), false), HomeCommandParser.homes(args()));
        assertEquals(new HomeCommandParser.Other("Leon", Optional.empty(), false),
                HomeCommandParser.homes(args("Leon")));
        assertEquals(new HomeCommandParser.BadPlayer("Leon:base"), HomeCommandParser.homes(args("Leon:base")));
        assertInstanceOf(HomeCommandParser.Usage.class, HomeCommandParser.homes(args("a", "b")));
    }

    private static String[] args(String... values) {
        return values;
    }
}

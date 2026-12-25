// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.jumppad;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.OptionalDouble;
import org.junit.jupiter.api.Test;

class JumpPadArgumentsTest {

    private static JumpPadArguments.Result parse(String... args) {
        return JumpPadArguments.parse(args);
    }

    @Test
    void createTakesAnOptionalPowerAndHeight() {
        assertEquals(new JumpPadArguments.Create("spawn", OptionalDouble.empty(), OptionalDouble.empty()),
                parse("create", "Spawn"));
        assertEquals(new JumpPadArguments.Create("spawn", OptionalDouble.of(2.5), OptionalDouble.empty()),
                parse("create", "spawn", "2.5"));
        assertEquals(new JumpPadArguments.Create("spawn", OptionalDouble.of(2.5), OptionalDouble.of(1.25)),
                parse("CREATE", "spawn", "2,5", "1.25"));
    }

    @Test
    void theOtherActionsTakeTheirArguments() {
        assertEquals(new JumpPadArguments.Remove("spawn"), parse("remove", "SPAWN"));
        assertEquals(new JumpPadArguments.Listing(), parse("list"));
        assertEquals(new JumpPadArguments.Reload(), parse("reload"));
    }

    @Test
    void mistakesNameTheirMessage() {
        JumpPadArguments.Invalid usage = new JumpPadArguments.Invalid("lobby.jump-pad.usage", "");
        assertEquals(usage, parse());
        assertEquals(usage, parse("launch"));
        assertEquals(usage, parse("create"));
        assertEquals(usage, parse("create", "a", "1", "1", "1"));
        assertEquals(usage, parse("list", "all"));
        assertEquals(usage, parse("remove"));
        assertEquals(new JumpPadArguments.Invalid("lobby.jump-pad.invalid-id", "a b"), parse("create", "a b"));
        assertEquals(new JumpPadArguments.Invalid("lobby.jump-pad.invalid-id", "-x"), parse("remove", "-x"));
        assertEquals(new JumpPadArguments.Invalid("lobby.jump-pad.invalid-power", "4"), parse("create", "x", "4"));
        assertEquals(new JumpPadArguments.Invalid("lobby.jump-pad.invalid-power", "-1"), parse("create", "x", "-1"));
        assertEquals(new JumpPadArguments.Invalid("lobby.jump-pad.invalid-height", "up"),
                parse("create", "x", "1", "up"));
    }
}

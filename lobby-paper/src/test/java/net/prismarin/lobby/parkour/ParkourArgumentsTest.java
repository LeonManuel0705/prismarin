// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.parkour;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.OptionalDouble;
import org.junit.jupiter.api.Test;

class ParkourArgumentsTest {

    private static ParkourArguments.Result parse(String... args) {
        return ParkourArguments.parse(args);
    }

    private static ParkourArguments.Action action(ParkourArguments.Kind kind, String course) {
        return new ParkourArguments.Action(kind, course, 0, OptionalDouble.empty());
    }

    @Test
    void everyActionReadsItsArguments() {
        assertEquals(action(ParkourArguments.Kind.CREATE, "jungle"), parse("create", "Jungle"));
        assertEquals(action(ParkourArguments.Kind.SET_START, "jungle"), parse("SetStart", "jungle"));
        assertEquals(action(ParkourArguments.Kind.ADD_CHECKPOINT, "jungle"), parse("addcheckpoint", "jungle"));
        assertEquals(action(ParkourArguments.Kind.SET_FINISH, "jungle"), parse("setfinish", "jungle"));
        assertEquals(action(ParkourArguments.Kind.REMOVE, "jungle"), parse("remove", "jungle"));
        assertEquals(action(ParkourArguments.Kind.INFO, "jungle"), parse("info", "jungle"));
        assertEquals(action(ParkourArguments.Kind.TOP, "jungle"), parse("top", "jungle"));
        assertEquals(action(ParkourArguments.Kind.LIST, ""), parse("list"));
        assertEquals(action(ParkourArguments.Kind.RELOAD, ""), parse("reload"));
        assertEquals(action(ParkourArguments.Kind.LEAVE, ""), parse("leave"));
        assertEquals(action(ParkourArguments.Kind.CHECKPOINT, ""), parse("checkpoint"));
        assertEquals(action(ParkourArguments.Kind.RESTART, ""), parse("restart"));
        assertEquals(new ParkourArguments.Action(ParkourArguments.Kind.REMOVE_CHECKPOINT, "jungle", 3,
                OptionalDouble.empty()), parse("removecheckpoint", "jungle", "3"));
    }

    @Test
    void theFallHeightTakesNumbersOrOff() {
        assertEquals(new ParkourArguments.Action(ParkourArguments.Kind.SET_FALL, "jungle", 0, OptionalDouble.of(52.5)),
                parse("setfall", "jungle", "52,5"));
        assertEquals(new ParkourArguments.Action(ParkourArguments.Kind.SET_FALL, "jungle", 0, OptionalDouble.of(-10)),
                parse("setfall", "jungle", "-10"));
        assertEquals(action(ParkourArguments.Kind.SET_FALL, "jungle"), parse("setfall", "jungle", "OFF"));
    }

    @Test
    void mistakesNameTheirMessage() {
        assertEquals(new ParkourArguments.Invalid("lobby.parkour.usage", "", false), parse());
        assertEquals(new ParkourArguments.Invalid("lobby.parkour.usage", "jump", false), parse("jump"));
        assertEquals(new ParkourArguments.Invalid("lobby.parkour.usage", "", false), parse("leave", "now"));
        assertEquals(new ParkourArguments.Invalid("lobby.parkour.usage", "", false), parse("top"));
        assertEquals(new ParkourArguments.Invalid("lobby.parkour.usage-admin", "", true), parse("create"));
        assertEquals(new ParkourArguments.Invalid("lobby.parkour.usage-admin", "", true),
                parse("removecheckpoint", "jungle"));
        assertEquals(new ParkourArguments.Invalid("lobby.parkour.invalid-id", "-jungle", true),
                parse("create", "-jungle"));
        assertEquals(new ParkourArguments.Invalid("lobby.parkour.invalid-id", "a.b", false), parse("top", "a.b"));
        assertEquals(new ParkourArguments.Invalid("lobby.parkour.invalid-number", "0", true),
                parse("removecheckpoint", "jungle", "0"));
        assertEquals(new ParkourArguments.Invalid("lobby.parkour.invalid-number", "two", true),
                parse("removecheckpoint", "jungle", "two"));
        assertEquals(new ParkourArguments.Invalid("lobby.parkour.invalid-height", "high", true),
                parse("setfall", "jungle", "high"));
        assertEquals(new ParkourArguments.Invalid("lobby.parkour.invalid-height", "99999", true),
                parse("setfall", "jungle", "99999"));
        assertEquals(new ParkourArguments.Invalid("lobby.parkour.invalid-height", "NaN", true),
                parse("setfall", "jungle", "NaN"));
    }

    @Test
    void playersOnlyGetThePlayerActions() {
        assertEquals(List.of(ParkourArguments.Kind.LEAVE, ParkourArguments.Kind.CHECKPOINT,
                ParkourArguments.Kind.RESTART, ParkourArguments.Kind.TOP), ParkourArguments.Kind.forPlayers());
        assertTrue(ParkourArguments.Kind.CREATE.admin());
        assertFalse(ParkourArguments.Kind.TOP.admin());
        assertTrue(ParkourArguments.Kind.TOP.takesCourse());
        assertFalse(ParkourArguments.Kind.LEAVE.takesCourse());
    }
}

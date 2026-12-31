// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.tablist;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.junit.jupiter.api.Test;

class NameTeamsTest {

    private static final TeamLook PLAYER = look("psm1000Alex", "", "", NamedTextColor.GRAY);
    private static final TeamLook ADMIN = look("psm0900Alex", "Admin ", " [OWL]", NamedTextColor.RED);

    private final FakeBoard view = new FakeBoard();

    private static TeamLook look(String key, String prefix, String suffix, NamedTextColor color) {
        return new TeamLook(key, Component.text(prefix), Component.text(suffix), color);
    }

    @Test
    void aNewTeamIsDressedBeforeTheNameJoinsIt() {
        NameTeams.show(view.board, "Alex", ADMIN);

        assertEquals(List.of("new psm0900Alex", "prefix psm0900Alex", "suffix psm0900Alex", "color psm0900Alex",
                "join psm0900Alex"), view.packets);
        assertEquals(List.of("psm0900Alex: Admin Alex [OWL]"), view.shown());
        assertEquals(0, view.waypoints);
    }

    @Test
    void anUnchangedNameSendsNothing() {
        NameTeams.show(view.board, "Alex", ADMIN);
        view.sent();

        NameTeams.show(view.board, "Alex", look("psm0900Alex", "Admin ", " [OWL]", NamedTextColor.RED));

        assertEquals(List.of(), view.packets);
    }

    @Test
    void aNewTagKeepsTheNameInItsTeamAndSendsNoWaypoints() {
        NameTeams.show(view.board, "Alex", ADMIN);
        view.sent();

        NameTeams.show(view.board, "Alex", look("psm0900Alex", "Admin ", " [FOX]", NamedTextColor.RED));

        assertEquals(List.of("leave psm0900Alex", "suffix psm0900Alex", "join psm0900Alex"), view.packets);
        assertEquals(List.of("psm0900Alex: Admin Alex [FOX]"), view.shown());
        assertEquals(0, view.waypoints);
    }

    @Test
    void aNewRankMovesTheNameAndRemovesTheEmptyTeam() {
        NameTeams.show(view.board, "Alex", PLAYER);

        NameTeams.show(view.board, "Alex", ADMIN);

        assertEquals(List.of("psm0900Alex: Admin Alex [OWL]"), view.shown());
        assertEquals(0, view.waypoints);
    }

    @Test
    void aTeamWithAnotherNameInItStays() {
        NameTeams.show(view.board, "Alex", PLAYER);
        view.board.getTeam("psm1000Alex").addEntries(List.of("Sam"));

        NameTeams.show(view.board, "Alex", ADMIN);
        assertEquals(List.of("psm0900Alex: Admin Alex [OWL]", "psm1000Alex: Sam"), view.shown());

        NameTeams.remove(view.board, "Sam");
        assertEquals(List.of("psm0900Alex: Admin Alex [OWL]"), view.shown());
    }

    @Test
    void whatAnotherPluginChangedComesBack() {
        NameTeams.show(view.board, "Alex", ADMIN);

        view.board.getTeam("psm0900Alex").prefix(Component.text("Hacker "));
        NameTeams.show(view.board, "Alex", ADMIN);
        assertEquals(List.of("psm0900Alex: Admin Alex [OWL]"), view.shown());

        view.board.getTeam("psm0900Alex").unregister();
        NameTeams.show(view.board, "Alex", ADMIN);
        assertEquals(List.of("psm0900Alex: Admin Alex [OWL]"), view.shown());
    }

    @Test
    void aTeamOfAnotherPluginIsNeverRemoved() {
        view.board.registerNewTeam("red").addEntries(List.of("Alex"));

        NameTeams.remove(view.board, "Alex");
        assertEquals(List.of("red: Alex"), view.shown());

        NameTeams.show(view.board, "Alex", ADMIN);
        assertEquals(List.of("psm0900Alex: Admin Alex [OWL]", "red: "), view.shown());
    }

    @Test
    void aNameWithoutColorLosesTheOldOne() {
        NameTeams.show(view.board, "Alex", ADMIN);

        NameTeams.show(view.board, "Alex", look("psm0900Alex", "Admin ", " [OWL]", null));

        assertFalse(view.board.getTeam("psm0900Alex").hasColor());
    }
}

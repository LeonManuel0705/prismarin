// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.announcement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.function.Predicate;
import net.prismarin.api.announcement.Announcement;
import org.junit.jupiter.api.Test;

class AnnouncementRotationTest {

    private static final Predicate<Announcement> EVERYONE = announcement -> true;

    private static AnnouncementSettings settings(AnnouncementSettings.Order order, int minPlayers) {
        return new AnnouncementSettings(300, order, minPlayers, new AnnouncementSettings.Toggle(true, ""),
                List.of("announcements"), List.of(), List.of());
    }

    private static List<Announcement> announcements(String... ids) {
        List<Announcement> announcements = new ArrayList<>();
        for (String id : ids) {
            announcements.add(Announcement.of(id, "en", id));
        }
        return List.copyOf(announcements);
    }

    private static List<String> rounds(AnnouncementRotation rotation, List<Announcement> announcements,
                                       AnnouncementSettings settings, Predicate<Announcement> reachable, int rounds) {
        List<String> shown = new ArrayList<>();
        for (int round = 0; round < rounds; round++) {
            rotation.next(announcements, settings, 10, reachable).ifPresent(announcement -> shown.add(announcement.id()));
        }
        return shown;
    }

    @Test
    void sequentialOrderGoesRoundFromTopToBottom() {
        AnnouncementRotation rotation = new AnnouncementRotation(new Random(1));

        assertEquals(List.of("a", "b", "c", "a", "b", "c", "a"), rounds(rotation, announcements("a", "b", "c"),
                settings(AnnouncementSettings.Order.SEQUENTIAL, 0), EVERYONE, 7));
    }

    @Test
    void announcementsWithoutReceiversAreSkippedAndNobodyMeansNoRound() {
        AnnouncementRotation rotation = new AnnouncementRotation(new Random(1));
        AnnouncementSettings settings = settings(AnnouncementSettings.Order.SEQUENTIAL, 0);
        List<Announcement> three = announcements("a", "b", "c");

        assertEquals(List.of("a", "c", "a", "c"), rounds(rotation, three, settings,
                announcement -> !announcement.id().equals("b"), 4));
        assertEquals(Optional.empty(), rotation.next(three, settings, 10, announcement -> false));
        assertEquals(List.of("a", "b"), rounds(rotation, three, settings, EVERYONE, 2));
    }

    @Test
    void sequentialOrderContinuesAfterTheListChanged() {
        AnnouncementRotation rotation = new AnnouncementRotation(new Random(1));
        AnnouncementSettings settings = settings(AnnouncementSettings.Order.SEQUENTIAL, 0);

        assertEquals(List.of("a"), rounds(rotation, announcements("a", "b", "c"), settings, EVERYONE, 1));
        assertEquals(List.of("c"), rounds(rotation, announcements("a", "c"), settings, EVERYONE, 1));
        assertEquals(List.of("d", "b"), rounds(rotation, announcements("b", "c", "d"), settings, EVERYONE, 2));
        assertEquals(List.of("y", "z"), rounds(rotation, announcements("x", "y", "z"), settings, EVERYONE, 2));
    }

    @Test
    void randomOrderShowsEveryAnnouncementOnceBeforeAnyRepeats() {
        AnnouncementRotation rotation = new AnnouncementRotation(new Random(42));
        List<Announcement> five = announcements("a", "b", "c", "d", "e");

        List<String> shown = rounds(rotation, five, settings(AnnouncementSettings.Order.RANDOM, 0), EVERYONE, 100);

        assertEquals(100, shown.size());
        for (int cycle = 0; cycle < 20; cycle++) {
            assertEquals(Set.of("a", "b", "c", "d", "e"), new HashSet<>(shown.subList(cycle * 5, cycle * 5 + 5)));
        }
        for (int index = 1; index < shown.size(); index++) {
            assertNotEquals(shown.get(index - 1), shown.get(index), "repeat at " + index + " in " + shown);
        }
        assertFalse(shown.subList(0, 5).equals(List.of("a", "b", "c", "d", "e"))
                && shown.subList(5, 10).equals(List.of("a", "b", "c", "d", "e")));
    }

    @Test
    void randomOrderSkipsAnnouncementsWithoutReceiversAndPicksNewOnesUp() {
        AnnouncementRotation rotation = new AnnouncementRotation(new Random(7));
        AnnouncementSettings settings = settings(AnnouncementSettings.Order.RANDOM, 0);

        assertEquals(List.of("c", "c", "c"), rounds(rotation, announcements("a", "b", "c"), settings,
                announcement -> announcement.id().equals("c"), 3));
        List<String> next = rounds(rotation, announcements("a", "b", "c", "d"), settings, EVERYONE, 8);
        assertEquals(8, next.size());
        assertTrue(next.containsAll(List.of("a", "b", "c", "d")), next.toString());
        assertEquals(List.of(), rounds(rotation, announcements("a"), settings, announcement -> false, 2));
    }

    @Test
    void randomOrderDoesNotRepeatWhileAnotherAnnouncementHasReceivers() {
        for (long seed = 0; seed < 50; seed++) {
            AnnouncementRotation rotation = new AnnouncementRotation(new Random(seed));
            Predicate<Announcement> withoutC = announcement -> !announcement.id().equals("c");

            List<String> shown = rounds(rotation, announcements("a", "b", "c"),
                    settings(AnnouncementSettings.Order.RANDOM, 0), withoutC, 60);

            assertEquals(60, shown.size());
            assertFalse(shown.contains("c"));
            for (int index = 1; index < shown.size(); index++) {
                assertNotEquals(shown.get(index - 1), shown.get(index), "seed " + seed + ": " + shown);
            }
        }
        AnnouncementRotation rotation = new AnnouncementRotation(new Random(3));
        List<String> shown = rounds(rotation, announcements("a", "b", "c", "d", "e"),
                settings(AnnouncementSettings.Order.RANDOM, 0), announcement -> !announcement.id().equals("b"), 40);
        assertTrue(shown.containsAll(List.of("a", "c", "d", "e")), shown.toString());
        for (int index = 1; index < shown.size(); index++) {
            assertNotEquals(shown.get(index - 1), shown.get(index), shown.toString());
        }
    }

    @Test
    void roundsWaitForTheMinimumOfPlayersWithoutLosingTheirPlace() {
        AnnouncementRotation rotation = new AnnouncementRotation(new Random(1));
        AnnouncementSettings settings = settings(AnnouncementSettings.Order.SEQUENTIAL, 5);
        List<Announcement> three = announcements("a", "b", "c");

        assertEquals("a", rotation.next(three, settings, 5, EVERYONE).orElseThrow().id());
        assertEquals(Optional.empty(), rotation.next(three, settings, 4, EVERYONE));
        assertEquals(Optional.empty(), rotation.next(three, settings, 0, EVERYONE));
        assertEquals("b", rotation.next(three, settings, 6, EVERYONE).orElseThrow().id());
        assertFalse(AnnouncementRotation.due(0, 0));
        assertTrue(AnnouncementRotation.due(1, 0));
        assertFalse(AnnouncementRotation.due(4, 5));
        assertTrue(AnnouncementRotation.due(5, 5));
    }

    @Test
    void anEmptyListGivesNothingInEitherOrder() {
        AnnouncementRotation rotation = new AnnouncementRotation(new Random(1));

        assertEquals(Optional.empty(), rotation.next(List.of(), settings(AnnouncementSettings.Order.SEQUENTIAL, 0), 10,
                EVERYONE));
        assertEquals(Optional.empty(), rotation.next(List.of(), settings(AnnouncementSettings.Order.RANDOM, 0), 10,
                EVERYONE));
    }
}

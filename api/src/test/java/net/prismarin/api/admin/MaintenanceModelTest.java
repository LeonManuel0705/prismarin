// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.Test;

class MaintenanceModelTest {

    private static final Instant NOW = Instant.parse("2026-12-21T12:00:00Z");
    private static final MaintenanceTarget SERVER = MaintenanceTarget.server("bw-1");
    private static final MaintenanceTarget GROUP = MaintenanceTarget.group("bedwars");

    private static MaintenanceWindow window(MaintenanceTarget target, int start, Integer end, boolean active) {
        return new MaintenanceWindow(target.id() + start, target, "", "", NOW.plusSeconds(start),
                Optional.ofNullable(end).map(NOW::plusSeconds), "Leon", active, false);
    }

    @Test
    void aTargetIsNormalisedAndReadFromItsId() {
        assertEquals(SERVER, MaintenanceTarget.server(" BW-1 "));
        assertEquals(new MaintenanceTarget(MaintenanceTarget.Kind.SERVER, "BW-1"), SERVER);
        assertEquals(MaintenanceTarget.NETWORK, new MaintenanceTarget(MaintenanceTarget.Kind.NETWORK, "x"));
        for (MaintenanceTarget target : List.of(SERVER, GROUP, MaintenanceTarget.NETWORK)) {
            assertEquals(Optional.of(target), MaintenanceTarget.parse(target.id()));
        }
        assertEquals(Optional.empty(), MaintenanceTarget.parse("server:a b"));
        assertThrows(IllegalArgumentException.class, () -> MaintenanceTarget.group("a:b"));
    }

    @Test
    void theOverviewFindsWhatClosesAServerAndWhatComesNext() {
        MaintenanceWindow shorter = window(SERVER, -60, 600, true);
        MaintenanceWindow longer = window(GROUP, -30, 3_600, true);
        MaintenanceWindow later = window(MaintenanceTarget.NETWORK, 7_200, null, false);
        MaintenanceWindow sooner = window(SERVER, 900, null, false);
        MaintenanceOverview overview = new MaintenanceOverview(List.of(shorter, longer, later, sooner));

        assertEquals(Optional.of(longer), overview.closing("bw-1", "bedwars"));
        assertEquals(Optional.of(shorter), overview.active(SERVER));
        assertEquals(Optional.of(sooner), overview.next("BW-1", "bedwars"));
        assertEquals(Optional.of(later), overview.next("bw-2", "bedwars"));
        assertEquals(Optional.of(sooner), overview.planned(SERVER));
        assertEquals(Optional.empty(), overview.closing("lobby", "lobby"));
        assertEquals(Optional.empty(), overview.planned(GROUP));
    }

    @Test
    void aGroupIsClosedByItselfOrWhenEveryServerIs() {
        MaintenanceWindow first = window(SERVER, 0, 600, true);
        MaintenanceWindow second = window(MaintenanceTarget.server("bw-2"), 0, null, true);
        List<String> servers = List.of("bw-1", "bw-2");

        assertEquals(Optional.empty(), new MaintenanceOverview(List.of(first)).closingGroup("bedwars", servers));
        assertEquals(Optional.of(first),
                new MaintenanceOverview(List.of(first, second)).closingGroup("bedwars", servers));
        assertEquals(Optional.empty(),
                new MaintenanceOverview(List.of(first, second)).closingGroup("bedwars", List.of()));
        MaintenanceWindow group = window(GROUP, 0, 3_600, true);
        assertEquals(Optional.of(group),
                new MaintenanceOverview(List.of(first, group)).closingGroup("bedwars", servers));
    }

    @Test
    void aRealMaintenanceCountsMoreThanAClosureByAPlugin() {
        MaintenanceWindow real = window(GROUP, 0, 600, true);
        MaintenanceWindow plugin = new MaintenanceWindow("p", SERVER, "", "", NOW, Optional.empty(), "Reset", true,
                true);
        MaintenanceWindow second = new MaintenanceWindow("q", GROUP, "", "", NOW, Optional.empty(), "Reset", true,
                true);
        MaintenanceOverview overview = new MaintenanceOverview(List.of(plugin, real, second));

        assertEquals(Optional.of(real), overview.closing("bw-1", "bedwars"));
        assertEquals(Optional.of(real), overview.active(GROUP));
        assertEquals(Optional.of(plugin), overview.active(SERVER));
    }

    @Test
    void timesNeverRunBelowZero() {
        MaintenanceWindow window = window(SERVER, 60, 600, false);

        assertEquals(Duration.ofSeconds(60), window.startsIn(NOW));
        assertEquals(Duration.ZERO, window.startsIn(NOW.plusSeconds(61)));
        assertEquals(Optional.of(Duration.ZERO), window.left(NOW.plusSeconds(601)));
        assertEquals(Optional.empty(), window(SERVER, 0, null, true).left(NOW));
        assertTrue(window.planned());
    }

    @Test
    void aScheduleIsCheckedBeforeItTravels() {
        MaintenanceSchedule schedule = MaintenanceSchedule.of(SERVER).withKind(" Build ")
                .withReason(" New\nmap ").startingAt(NOW).endingAt(NOW.plusSeconds(60));

        assertEquals("build", schedule.kind());
        assertEquals("New map", schedule.reason());
        assertEquals(schedule.id(), schedule.withReason("x").id());
        assertThrows(IllegalArgumentException.class, () -> schedule.withReason("x".repeat(201)));
        assertThrows(IllegalArgumentException.class, () -> schedule.withKind("a b"));
        assertThrows(IllegalArgumentException.class, () -> schedule.endingAt(NOW));
    }

    @Test
    void phasesAreReadFromTheirIds() {
        for (MaintenancePhase phase : MaintenancePhase.values()) {
            assertEquals(Optional.of(phase), MaintenancePhase.byId(phase.id()));
        }
        assertEquals(Optional.empty(), MaintenancePhase.byId("paused"));
    }

    @Test
    void aServiceFromBeforeSaysThatItCannotPlan() {
        MaintenanceService old = new MaintenanceService() {
            @Override
            public CompletableFuture<MaintenanceState> state() {
                return CompletableFuture.completedFuture(MaintenanceState.OPEN);
            }

            @Override
            public CompletableFuture<Boolean> setNetwork(boolean active, String actor) {
                return CompletableFuture.completedFuture(true);
            }

            @Override
            public CompletableFuture<Boolean> setServer(String server, boolean active, String actor) {
                return CompletableFuture.completedFuture(true);
            }

            @Override
            public CompletableFuture<Boolean> setGroup(String group, boolean active, String actor) {
                return CompletableFuture.completedFuture(true);
            }
        };

        for (CompletableFuture<?> answer : List.of(old.overview(), old.schedule(MaintenanceSchedule.of(SERVER), "x"),
                old.extend(SERVER, NOW, "x"), old.cancel(SERVER, "x"), old.end(SERVER, "x"))) {
            assertInstanceOf(UnsupportedOperationException.class,
                    assertThrows(CompletionException.class, answer::join).getCause());
        }
        assertFalse(old.state().join().anything());
    }
}

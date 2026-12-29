// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.velocity.maintenance.MaintenanceRequest.Open;
import net.prismarin.velocity.maintenance.MaintenanceRequest.Problem;
import org.junit.jupiter.api.Test;

class MaintenanceArgumentsTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final long NOW = at(2026, 12, 21, 17, 0);

    private final MaintenanceSettings settings = new MaintenanceSettings(Set.of("build"), List.of(), 0L, 0L, 60, 10, BERLIN,
            Map.of(), List.of());
    private final MaintenanceNames names = MaintenanceNames.of(List.of("BW-1", "lobby"), List.of("bedwars"),
            List.of("Steve"));
    private final MaintenanceArguments arguments = arguments(true, true);

    private MaintenanceArguments arguments(boolean network, boolean servers) {
        return new MaintenanceArguments(settings, names, new MaintenanceScope(network, servers));
    }

    private static long at(int year, int month, int day, int hour, int minute) {
        return ZonedDateTime.of(year, month, day, hour, minute, 0, 0, BERLIN).toInstant().toEpochMilli();
    }

    private MaintenanceRequest parse(String line) {
        return parse(line, NOW);
    }

    private MaintenanceRequest parse(String line, long now) {
        return arguments.parse(line.split(" "), now);
    }

    private Open open(String line) {
        return assertInstanceOf(Open.class, parse(line), line);
    }

    private String problem(String line) {
        return assertInstanceOf(Problem.class, parse(line), line).key();
    }

    @Test
    void onWithoutAnythingStartsNowWithoutAnEnd() {
        Open open = open("on");

        assertEquals(new MaintenanceOrder(MaintenanceTarget.NETWORK, "", "", NOW, 0L), open.order());
        assertFalse(open.timed());
        assertFalse(open.confirmed());
        assertEquals(open("network on"), open);
    }

    @Test
    void everyOptionTogether() {
        Open open = open("server bw-1 on build in 10m for 1d12h confirm reason New map until 18:00 & confirm");

        long start = NOW + Duration.ofMinutes(10).toMillis();
        assertEquals(new MaintenanceOrder(MaintenanceTarget.server("bw-1"), "build",
                "New map until 18:00 & confirm", start, start + Duration.ofHours(36).toMillis()), open.order());
        assertTrue(open.timed());
        assertTrue(open.confirmed());
        assertEquals(MaintenanceTarget.group("bedwars"), open("group BEDWARS on for 2h in 5m").order().target());
    }

    @Test
    void untilMeansTheNextTimeAfterTheStart() {
        assertEquals(at(2026, 12, 21, 18, 0), open("on until 18:00").order().endAt());
        assertEquals(at(2026, 12, 22, 17, 0), open("on until 17:00").order().endAt());
        assertEquals(at(2026, 12, 22, 18, 0), open("on until 18:00 in 2h").order().endAt());
        assertEquals(at(2026, 12, 28, 18, 0), open("on until 28.12. 18:00").order().endAt());
        assertEquals(at(2027, 1, 2, 9, 30), open("on until 2.1. 9:30").order().endAt());
        assertEquals(at(2027, 3, 1, 9, 30), open("on until 01.03.2027 09:30").order().endAt());
    }

    @Test
    void untilFollowsTheClocksOnTheDayTheyChange() {
        long evening = at(2027, 3, 27, 20, 0);

        Open open = assertInstanceOf(Open.class, parse("on until 08:00", evening));

        assertEquals(at(2027, 3, 28, 8, 0), open.order().endAt());
        assertEquals(Duration.ofHours(11).toMillis(), open.order().endAt() - evening);
    }

    @Test
    void wrongOptionsAreNamed() {
        assertEquals("maintenance.error-past", problem("on until 20.12. 18:00"));
        assertEquals("maintenance.error-past", problem("on until 20.12.2025 18:00"));
        assertEquals("maintenance.error-time", problem("on until 25:00"));
        assertEquals("maintenance.error-time", problem("on until 31.02. 18:00"));
        assertEquals("maintenance.error-time", problem("on until tomorrow"));
        assertEquals("maintenance.error-value", problem("on until 28.12."));
        assertEquals("maintenance.error-value", problem("on in"));
        assertEquals("maintenance.error-value", problem("on reason"));
        assertEquals("maintenance.error-duration", problem("on in soon"));
        assertEquals("maintenance.error-duration", problem("on for 0m"));
        assertEquals("maintenance.error-twice", problem("on for 2h until 18:00"));
        assertEquals("maintenance.error-twice", problem("on until 18:00 for 2h"));
        assertEquals(new Problem("maintenance.error-repeated", Map.of("option", "in")), parse("on in 5m in 6m"));
        assertEquals("maintenance.error-repeated", problem("on build in 5m build"));
        assertEquals("maintenance.error-delay", problem("on in 15d"));
        assertInstanceOf(Open.class, parse("on in 14d"));
        assertEquals("maintenance.error-reason", problem("on reason " + "x".repeat(201)));
        assertEquals(new Problem("maintenance.error-option", Map.of("option", "event")), parse("on event"));
        assertEquals("maintenance.error-server", problem("server bw-9 on"));
        assertEquals("maintenance.error-group", problem("group skywars off"));
        assertEquals("maintenance.error-option", problem("off now"));
        assertEquals("maintenance.error-value", problem("extend"));
    }

    @Test
    void theWordKindIsNoKind() {
        assertEquals(new Problem("maintenance.error-option", Map.of("option", "kind")), parse("on kind"));
        assertEquals("maintenance.error-option", problem("on kind build"));
        assertEquals("build", open("on build").order().kind());
        assertEquals(List.of("build"), suggest("on b"));
    }

    @Test
    void theLeapDayIsFoundOnlyWithinThePlanningLimits() {
        long before = at(2028, 2, 20, 12, 0);
        long after = at(2028, 3, 1, 12, 0);

        assertEquals(at(2028, 2, 29, 9, 0),
                assertInstanceOf(Open.class, parse("on until 29.2. 9:00", before)).order().endAt());
        assertEquals(new Problem("maintenance.error-far", Map.of("value", "29.2. 9:00")), parse("on until 29.2. 9:00"));
        assertEquals("maintenance.error-past",
                assertInstanceOf(Problem.class, parse("on until 29.2. 9:00", after)).key());
        assertEquals(at(2028, 2, 29, 9, 0), open("on until 29.2.2028 9:00").order().endAt());
        assertEquals("maintenance.error-time", problem("on until 29.2.2027 9:00"));
    }

    @Test
    void theOtherActions() {
        MaintenanceTarget server = MaintenanceTarget.server("bw-1");
        assertEquals(new MaintenanceRequest.Extend(MaintenanceTarget.NETWORK, Duration.ofMinutes(30)),
                parse("extend 30m"));
        assertEquals(new MaintenanceRequest.Off(server), parse("server BW-1 off"));
        assertEquals(new MaintenanceRequest.Cancel(server), parse("server bw-1 cancel"));
        assertEquals(new MaintenanceRequest.Grant("Steve", Optional.empty()), parse("add Steve"));
        assertEquals(new MaintenanceRequest.Grant("Steve", Optional.of(server)), parse("add Steve server bw-1"));
        assertEquals(new MaintenanceRequest.Grant("Steve", Optional.of(server)), parse("add Steve server:bw-1"));
        assertEquals(new MaintenanceRequest.Revoke("Steve", Optional.of(MaintenanceTarget.NETWORK)),
                parse("remove Steve network"));
        assertEquals(new MaintenanceRequest.Confirm("ab12"), parse("confirm ab12"));
        assertEquals(new MaintenanceRequest.Status(), parse("status"));
        assertEquals(new MaintenanceRequest.Listing(), parse("list"));
        assertEquals(new MaintenanceRequest.Help(), parse(""));
        assertEquals(new MaintenanceRequest.Help(), parse("server bw-1"));
        assertEquals(new MaintenanceRequest.Help(), parse("please"));
    }

    @Test
    void aModuleThatIsOffRefusesItsTargets() {
        String[] network = {"on"};
        String[] server = {"server", "bw-1", "on"};

        assertEquals(new Problem("maintenance.module-off", Map.of("module", "maintenance")),
                arguments(false, true).parse(network, NOW));
        assertEquals(new Problem("maintenance.module-off", Map.of("module", "server-maintenance")),
                arguments(true, false).parse(server, NOW));
        assertInstanceOf(Open.class, arguments(false, true).parse(server, NOW));
        assertEquals(List.of("status", "server", "group", "add", "remove", "list"),
                arguments(false, true).suggest(new String[]{""}));
    }

    @Test
    void theTimerButtonPutsTheDelayWhereItCanBeTyped() {
        assertEquals("/maintenance on in ", MaintenanceArguments.timerCommand(new String[]{"on"}));
        assertEquals("/maintenance server bw-1 on build for 2h in 10m reason New map",
                MaintenanceArguments.timerCommand("server bw-1 on build for 2h reason New map".split(" ")));
    }

    @Test
    void completionFollowsTheCommand() {
        assertEquals(List.of("on", "off"), suggest("o"));
        assertEquals(List.of("bw-1", "lobby"), suggest("server "));
        assertEquals(List.of("bedwars"), suggest("group b"));
        assertEquals(List.of("on", "off", "extend", "cancel", "status"), suggest("server bw-1 "));
        assertEquals(List.of("build", "in", "for", "until", "confirm", "reason"), suggest("on "));
        assertEquals(List.of("in", "confirm", "reason"), suggest("on build for 2h "));
        assertEquals(List.of("30m"), suggest("on in 3"));
        assertEquals(List.of("12:00", "18:00", "22:00"), suggest("on until 28.12. "));
        assertEquals(List.of(), suggest("on reason we "));
        assertEquals(List.of("Steve"), suggest("remove s"));
        assertEquals(List.of("network", "server", "group"), suggest("add Alex "));
        assertEquals(List.of("bedwars"), suggest("add Alex group "));
        assertEquals(List.of(), suggest("status "));
    }

    private List<String> suggest(String line) {
        return arguments.suggest(line.split(" ", -1));
    }
}
